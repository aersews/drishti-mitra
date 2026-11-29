package org.drishtimitra.app.domain

import java.util.Locale

/**
 * Pure Kotlin state machine for unknown-person registration prompts and voice/typed
 * enrollment in Phase 4: Known People.
 *
 * Non-negotiable policy rules enforced here:
 * - Offer registration at most ONCE per tracked face (`offeredTrackKeys`), and only
 *   when the face is close (`VERY_CLOSE` or `CLOSE`), stable, and clearly visible.
 * - Voice flow:
 *   1. Offer: "Someone new is in front of you. Do you want to register them? Say yes or no."
 *      Supports "no" and "don't ask again today".
 *   2. On "yes": capture several embeddings ([targetEmbeddingsCount] = 3) across frames/angles,
 *      then ask for the name by speech.
 *   3. Read the name back and ask for confirmation ("I heard <name>. Is that correct? Say yes or no.").
 *   4. Handle misrecognized Hindi/English names with a retry and a spelled/typed fallback
 *      in Caregiver Mode.
 * - Never register automatically.
 * - Immediately zero out (`fill(0f)`) and discard any temporary embeddings if the user
 *   says no, cancels, is interrupted by another voice command, or times out.
 */
class FaceRegistrationStateMachine(
    private val targetEmbeddingsCount: Int = DEFAULT_TARGET_EMBEDDINGS,
    private val stepTimeoutMs: Long = DEFAULT_STEP_TIMEOUT_MS,
    private val suppressTodayDurationMs: Long = DEFAULT_SUPPRESS_TODAY_MS,
    private val maxVoiceNameAttempts: Int = DEFAULT_MAX_VOICE_NAME_ATTEMPTS
) {
    companion object {
        const val DEFAULT_TARGET_EMBEDDINGS = 3
        const val DEFAULT_STEP_TIMEOUT_MS = 15_000L
        const val DEFAULT_SUPPRESS_TODAY_MS = 24L * 60L * 60L * 1000L
        const val DEFAULT_MAX_VOICE_NAME_ATTEMPTS = 2
    }

    sealed interface State {
        data object Idle : State

        data class OfferingRegistration(
            val trackKey: String,
            val initialEmbedding: FloatArray,
            val thumbnailJpeg: ByteArray?,
            val askedAtMs: Long
        ) : State

        data class CapturingEmbeddings(
            val trackKey: String,
            val capturedEmbeddings: MutableList<FloatArray>,
            val thumbnailJpeg: ByteArray?,
            val targetCount: Int,
            val startedAtMs: Long
        ) : State

        data class AwaitingName(
            val trackKey: String,
            val capturedEmbeddings: MutableList<FloatArray>,
            val thumbnailJpeg: ByteArray?,
            val attempt: Int,
            val askedAtMs: Long
        ) : State

        data class ConfirmingName(
            val trackKey: String,
            val candidateName: String,
            val capturedEmbeddings: MutableList<FloatArray>,
            val thumbnailJpeg: ByteArray?,
            val attempt: Int,
            val askedAtMs: Long
        ) : State

        /**
         * Entered when voice name recognition fails twice and the user is invited
         * to either spell the name or type it in Caregiver Mode before timeout.
         */
        data class AwaitingCaregiverTypedName(
            val trackKey: String,
            val capturedEmbeddings: MutableList<FloatArray>,
            val thumbnailJpeg: ByteArray?,
            val startedAtMs: Long
        ) : State
    }

    sealed interface Transition {
        data object None : Transition

        data class SpeakAndListen(
            val prompt: SpokenText,
            val shouldStartListening: Boolean
        ) : Transition

        data class SpeakOnly(
            val message: SpokenText
        ) : Transition

        data class CompleteRegistration(
            val name: String,
            val embeddings: List<FloatArray>,
            val thumbnailJpeg: ByteArray?,
            val announcement: SpokenText
        ) : Transition
    }

    var state: State = State.Idle
        private set

    private val offeredTrackKeys = HashSet<String>()
    private var suppressedUntilMs: Long = -1L

    val isActive: Boolean
        get() = state !is State.Idle

    val hasPendingCaregiverRegistration: Boolean
        get() = state !is State.Idle

    fun hasOfferedForTrack(trackKey: String): Boolean = trackKey in offeredTrackKeys

    fun isSuppressed(nowMs: Long): Boolean = suppressedUntilMs > 0L && nowMs < suppressedUntilMs

    /**
     * Checks if the active state has timed out. If so, zeros all temporary embeddings
     * immediately and returns a spoken timeout message.
     */
    fun checkTimeout(nowMs: Long): Transition {
        val current = state
        val startedAt = when (current) {
            is State.Idle -> return Transition.None
            is State.OfferingRegistration -> current.askedAtMs
            is State.CapturingEmbeddings -> current.startedAtMs
            is State.AwaitingName -> current.askedAtMs
            is State.ConfirmingName -> current.askedAtMs
            is State.AwaitingCaregiverTypedName -> current.startedAtMs
        }
        if (nowMs - startedAt >= stepTimeoutMs) {
            zeroAndDiscardCurrentState()
            return Transition.SpeakOnly(PhraseBook.faceRegisterTimeout)
        }
        return Transition.None
    }

    /**
     * Considers a [StableUnknownFace] from [KnownPersonTracker].
     * Offers registration at most ONCE per `trackKey`, only when `state is Idle`,
     * not suppressed for today, and the face is close (`VERY_CLOSE` or `CLOSE`).
     */
    fun considerUnknownFace(
        candidate: StableUnknownFace,
        nowMs: Long,
        userBusy: Boolean = false
    ): Transition {
        checkTimeout(nowMs)
        if (userBusy) return Transition.None
        if (state !is State.Idle) return Transition.None
        if (isSuppressed(nowMs)) return Transition.None
        if (candidate.trackKey in offeredTrackKeys) return Transition.None
        if (candidate.distance != DistanceBand.VERY_CLOSE && candidate.distance != DistanceBand.CLOSE) {
            return Transition.None
        }
        if (!FaceMatchingPolicy.isQualitySufficient(candidate.face)) {
            return Transition.None
        }

        offeredTrackKeys.add(candidate.trackKey)
        val embeddingCopy = FaceMatchingPolicy.l2Normalize(candidate.embedding.copyOf())
        val thumbCopy = candidate.thumbnailJpeg?.copyOf()
        state = State.OfferingRegistration(
            trackKey = candidate.trackKey,
            initialEmbedding = embeddingCopy,
            thumbnailJpeg = thumbCopy,
            askedAtMs = nowMs
        )
        return Transition.SpeakAndListen(
            prompt = PhraseBook.faceRegisterOffer,
            shouldStartListening = true
        )
    }

    /**
     * Feeds a new frame embedding while in [State.CapturingEmbeddings].
     * Once [targetEmbeddingsCount] embeddings are collected, prompts the user
     * to speak the person's name.
     */
    fun onFrameDuringCapture(
        embedding: FloatArray,
        thumbnailJpeg: ByteArray? = null,
        nowMs: Long
    ): Transition {
        val timeout = checkTimeout(nowMs)
        if (timeout !is Transition.None) return timeout

        val current = state as? State.CapturingEmbeddings ?: return Transition.None
        if (embedding.isEmpty()) return Transition.None

        current.capturedEmbeddings.add(FaceMatchingPolicy.l2Normalize(embedding.copyOf()))
        val updatedThumb = current.thumbnailJpeg ?: thumbnailJpeg?.copyOf()

        if (current.capturedEmbeddings.size >= current.targetCount) {
            state = State.AwaitingName(
                trackKey = current.trackKey,
                capturedEmbeddings = current.capturedEmbeddings,
                thumbnailJpeg = updatedThumb,
                attempt = 1,
                askedAtMs = nowMs
            )
            return Transition.SpeakAndListen(
                prompt = PhraseBook.faceRegisterAskName,
                shouldStartListening = true
            )
        } else {
            state = current.copy(thumbnailJpeg = updatedThumb)
            return Transition.None
        }
    }

    /**
     * Processes a voice transcript while registration is active.
     *
     * If the user utters an unrelated system command (like "describe around me",
     * "read text", or "turn off face recognition"), callers should call
     * [cancelAndDiscard] so temporary embeddings are immediately wiped.
     */
    fun onVoiceTranscript(transcript: String, nowMs: Long): Transition {
        val timeout = checkTimeout(nowMs)
        if (timeout !is Transition.None) return timeout

        val trimmed = transcript.trim()
        if (trimmed.isEmpty()) return Transition.None

        return when (val current = state) {
            is State.Idle -> Transition.None

            is State.OfferingRegistration -> {
                when {
                    PhraseBook.isDontAskTodayResponse(trimmed) -> {
                        suppressedUntilMs = nowMs + suppressTodayDurationMs
                        zeroAndDiscardCurrentState()
                        Transition.SpeakOnly(PhraseBook.faceRegisterSuppressedToday)
                    }
                    PhraseBook.isNoResponse(trimmed) -> {
                        zeroAndDiscardCurrentState()
                        Transition.SpeakOnly(PhraseBook.faceRegisterDeclined)
                    }
                    PhraseBook.isYesResponse(trimmed) -> {
                        val list = mutableListOf(current.initialEmbedding.copyOf())
                        if (targetEmbeddingsCount <= 1) {
                            state = State.AwaitingName(
                                trackKey = current.trackKey,
                                capturedEmbeddings = list,
                                thumbnailJpeg = current.thumbnailJpeg,
                                attempt = 1,
                                askedAtMs = nowMs
                            )
                            Transition.SpeakAndListen(
                                prompt = PhraseBook.faceRegisterAskName,
                                shouldStartListening = true
                            )
                        } else {
                            state = State.CapturingEmbeddings(
                                trackKey = current.trackKey,
                                capturedEmbeddings = list,
                                thumbnailJpeg = current.thumbnailJpeg,
                                targetCount = targetEmbeddingsCount,
                                startedAtMs = nowMs
                            )
                            Transition.SpeakOnly(PhraseBook.faceRegisterCapturing)
                        }
                    }
                    else -> {
                        // Repeat yes/no instruction once; if still unclear, cancel safely.
                        zeroAndDiscardCurrentState()
                        Transition.SpeakOnly(PhraseBook.faceRegisterDeclined)
                    }
                }
            }

            is State.CapturingEmbeddings -> {
                if (PhraseBook.isNoResponse(trimmed) || PhraseBook.isDontAskTodayResponse(trimmed)) {
                    if (PhraseBook.isDontAskTodayResponse(trimmed)) {
                        suppressedUntilMs = nowMs + suppressTodayDurationMs
                    }
                    zeroAndDiscardCurrentState()
                    Transition.SpeakOnly(PhraseBook.faceRegisterDeclined)
                } else {
                    Transition.None
                }
            }

            is State.AwaitingName -> {
                if (PhraseBook.isNoResponse(trimmed) || PhraseBook.isCancelCommand(trimmed)) {
                    zeroAndDiscardCurrentState()
                    return Transition.SpeakOnly(PhraseBook.faceRegisterDeclined)
                }
                val candidateName = normalizeSpokenOrSpelledName(trimmed)
                if (candidateName == null) {
                    handleFailedNameAttempt(
                        trackKey = current.trackKey,
                        captured = current.capturedEmbeddings,
                        thumbnail = current.thumbnailJpeg,
                        attempt = current.attempt,
                        nowMs = nowMs
                    )
                } else {
                    state = State.ConfirmingName(
                        trackKey = current.trackKey,
                        candidateName = candidateName,
                        capturedEmbeddings = current.capturedEmbeddings,
                        thumbnailJpeg = current.thumbnailJpeg,
                        attempt = current.attempt,
                        askedAtMs = nowMs
                    )
                    Transition.SpeakAndListen(
                        prompt = PhraseBook.faceRegisterConfirmName(candidateName),
                        shouldStartListening = true
                    )
                }
            }

            is State.ConfirmingName -> {
                when {
                    PhraseBook.isYesResponse(trimmed) -> {
                        val finalEmbeddings = current.capturedEmbeddings.map { it.copyOf() }
                        val finalThumb = current.thumbnailJpeg?.copyOf()
                        val confirmedName = current.candidateName
                        zeroAndDiscardCurrentState()
                        Transition.CompleteRegistration(
                            name = confirmedName,
                            embeddings = finalEmbeddings,
                            thumbnailJpeg = finalThumb,
                            announcement = PhraseBook.faceRegisteredSuccess(confirmedName)
                        )
                    }
                    PhraseBook.isNoResponse(trimmed) -> {
                        handleFailedNameAttempt(
                            trackKey = current.trackKey,
                            captured = current.capturedEmbeddings,
                            thumbnail = current.thumbnailJpeg,
                            attempt = current.attempt,
                            nowMs = nowMs
                        )
                    }
                    else -> {
                        // Treat a new spoken name or spelling during confirmation as a direct name correction.
                        val corrected = normalizeSpokenOrSpelledName(trimmed)
                        if (corrected != null && !corrected.equals(current.candidateName, ignoreCase = true)) {
                            state = current.copy(
                                candidateName = corrected,
                                askedAtMs = nowMs
                            )
                            Transition.SpeakAndListen(
                                prompt = PhraseBook.faceRegisterConfirmName(corrected),
                                shouldStartListening = true
                            )
                        } else {
                            handleFailedNameAttempt(
                                trackKey = current.trackKey,
                                captured = current.capturedEmbeddings,
                                thumbnail = current.thumbnailJpeg,
                                attempt = current.attempt,
                                nowMs = nowMs
                            )
                        }
                    }
                }
            }

            is State.AwaitingCaregiverTypedName -> {
                if (PhraseBook.isNoResponse(trimmed) || PhraseBook.isCancelCommand(trimmed)) {
                    zeroAndDiscardCurrentState()
                    Transition.SpeakOnly(PhraseBook.faceRegisterDeclined)
                } else {
                    val spelled = normalizeSpokenOrSpelledName(trimmed)
                    if (spelled != null) {
                        state = State.ConfirmingName(
                            trackKey = current.trackKey,
                            candidateName = spelled,
                            capturedEmbeddings = current.capturedEmbeddings,
                            thumbnailJpeg = current.thumbnailJpeg,
                            attempt = maxVoiceNameAttempts,
                            askedAtMs = nowMs
                        )
                        Transition.SpeakAndListen(
                            prompt = PhraseBook.faceRegisterConfirmName(spelled),
                            shouldStartListening = true
                        )
                    } else {
                        Transition.SpeakOnly(PhraseBook.faceRegisterRetryOrCaregiver)
                    }
                }
            }
        }
    }

    /**
     * Completes a pending registration using a name typed in Caregiver Mode
     * (the spelled/typed fallback for names that speech recognition misrecognizes).
     */
    fun submitCaregiverTypedName(typedName: String): Transition.CompleteRegistration? {
        val cleaned = typedName.trim().replace(Regex("\\s+"), " ").take(40)
        if (cleaned.isEmpty()) return null

        val embeddings: List<FloatArray>
        val thumbnail: ByteArray?

        when (val current = state) {
            is State.Idle -> return null
            is State.OfferingRegistration -> {
                embeddings = listOf(current.initialEmbedding.copyOf())
                thumbnail = current.thumbnailJpeg?.copyOf()
            }
            is State.CapturingEmbeddings -> {
                embeddings = current.capturedEmbeddings.map { it.copyOf() }
                thumbnail = current.thumbnailJpeg?.copyOf()
            }
            is State.AwaitingName -> {
                embeddings = current.capturedEmbeddings.map { it.copyOf() }
                thumbnail = current.thumbnailJpeg?.copyOf()
            }
            is State.ConfirmingName -> {
                embeddings = current.capturedEmbeddings.map { it.copyOf() }
                thumbnail = current.thumbnailJpeg?.copyOf()
            }
            is State.AwaitingCaregiverTypedName -> {
                embeddings = current.capturedEmbeddings.map { it.copyOf() }
                thumbnail = current.thumbnailJpeg?.copyOf()
            }
        }

        zeroAndDiscardCurrentState()
        return Transition.CompleteRegistration(
            name = cleaned,
            embeddings = embeddings,
            thumbnailJpeg = thumbnail,
            announcement = PhraseBook.faceRegisteredSuccess(cleaned)
        )
    }

    /**
     * Immediately zeros out all temporary embedding buffers and returns to [State.Idle].
     * Called when the user cancels, says no, times out, or interrupts with another command.
     */
    fun cancelAndDiscard() {
        zeroAndDiscardCurrentState()
    }

    fun resetAll() {
        zeroAndDiscardCurrentState()
        offeredTrackKeys.clear()
        suppressedUntilMs = -1L
    }

    private fun handleFailedNameAttempt(
        trackKey: String,
        captured: MutableList<FloatArray>,
        thumbnail: ByteArray?,
        attempt: Int,
        nowMs: Long
    ): Transition {
        return if (attempt < maxVoiceNameAttempts) {
            state = State.AwaitingName(
                trackKey = trackKey,
                capturedEmbeddings = captured,
                thumbnailJpeg = thumbnail,
                attempt = attempt + 1,
                askedAtMs = nowMs
            )
            Transition.SpeakAndListen(
                prompt = PhraseBook.faceRegisterNameRetry,
                shouldStartListening = true
            )
        } else {
            state = State.AwaitingCaregiverTypedName(
                trackKey = trackKey,
                capturedEmbeddings = captured,
                thumbnailJpeg = thumbnail,
                startedAtMs = nowMs
            )
            Transition.SpeakOnly(PhraseBook.faceRegisterRetryOrCaregiver)
        }
    }

    private fun zeroAndDiscardCurrentState() {
        when (val current = state) {
            is State.Idle -> Unit
            is State.OfferingRegistration -> {
                current.initialEmbedding.fill(0f)
                current.thumbnailJpeg?.fill(0)
            }
            is State.CapturingEmbeddings -> {
                current.capturedEmbeddings.forEach { it.fill(0f) }
                current.capturedEmbeddings.clear()
                current.thumbnailJpeg?.fill(0)
            }
            is State.AwaitingName -> {
                current.capturedEmbeddings.forEach { it.fill(0f) }
                current.capturedEmbeddings.clear()
                current.thumbnailJpeg?.fill(0)
            }
            is State.ConfirmingName -> {
                current.capturedEmbeddings.forEach { it.fill(0f) }
                current.capturedEmbeddings.clear()
                current.thumbnailJpeg?.fill(0)
            }
            is State.AwaitingCaregiverTypedName -> {
                current.capturedEmbeddings.forEach { it.fill(0f) }
                current.capturedEmbeddings.clear()
                current.thumbnailJpeg?.fill(0)
            }
        }
        state = State.Idle
    }

    /**
     * Extracts and cleans a person's name from a spoken transcript, supporting:
     * - Hindi and English prefixes ("मेरा नाम राहुल है" -> "राहुल", "उनका नाम प्रिया है" -> "प्रिया",
     *   "name is Priya" -> "Priya", "call them Amit" -> "Amit").
     * - Letter-by-letter spelled names ("A M I T" or "A-M-I-T" -> "Amit").
     */
    internal fun normalizeSpokenOrSpelledName(rawTranscript: String): String? {
        var cleaned = rawTranscript.trim()
            .replace(Regex("[.,!?।\"'`]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return null

        val prefixPatterns = listOf(
            Regex("^(?:उनका नाम|उसका नाम|इनका नाम|मेरा नाम|नाम)\\s+(.+?)(?:\\s+है)?$", RegexOption.IGNORE_CASE),
            Regex("^(?:their name is|his name is|her name is|my name is|name is|call them|call him|call her|register as)\\s+(.+)$", RegexOption.IGNORE_CASE)
        )
        for (pattern in prefixPatterns) {
            val match = pattern.find(cleaned)
            if (match != null) {
                cleaned = match.groupValues[1].trim()
                break
            }
        }
        cleaned = cleaned.replace(Regex("\\s+है$"), "").trim()

        // Check if the user spelled out individual Latin letters e.g. "R A H U L" or "r-a-h-u-l"
        val tokens = cleaned.split(Regex("[\\s\\-]+")).filter { it.isNotBlank() }
        if (tokens.size >= 2 && tokens.all { it.length == 1 && it[0].isLetter() }) {
            val joined = tokens.joinToString("").lowercase(Locale.ROOT)
            return joined.replaceFirstChar { it.titlecase(Locale.ROOT) }
        }

        // Reject transcripts that have no letters or digits, or are just yes/no words
        val hasLetter = cleaned.any { Character.isLetter(it.code) }
        if (!hasLetter) return null
        if (PhraseBook.isYesResponse(cleaned) || PhraseBook.isNoResponse(cleaned) ||
            PhraseBook.isDontAskTodayResponse(cleaned)
        ) {
            return null
        }

        return cleaned.take(40)
    }
}
