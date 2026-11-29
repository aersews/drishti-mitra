package org.drishtimitra.app.domain

import java.util.Locale

/**
 * Pure Kotlin state machine for unknown-person registration prompts and voice/typed
 * enrollment in Phase 4: Known People.
 *
 * Explicit state flow:
 * `Idle -> UnknownFaceStable -> AskRegister ("Someone new. Register them?") ->
 *  AwaitYesNo (voice) -> AwaitName (voice) -> ConfirmName (read back, yes/no) -> Save`
 *
 * Non-negotiable policy rules enforced here:
 * - Offer registration at most ONCE per tracked face (`offeredTrackKeys`), and only
 *   when the face is close (`VERY_CLOSE` or `CLOSE`), stable, and clearly visible.
 * - Saying "no" suppresses re-asking for that person for the session (both by track key
 *   and by face embedding similarity `>= 0.68f` in `declinedSessionEmbeddings`).
 * - Time out after 10 seconds of silence ([DEFAULT_STEP_TIMEOUT_MS] = 10,000 ms) and say so.
 * - Immediately zero out (`fill(0f)`) and discard any temporary embeddings if the user
 *   says no, cancels, is interrupted by another voice command, or times out.
 */
class FaceRegistrationStateMachine(
    private val targetEmbeddingsCount: Int = DEFAULT_TARGET_EMBEDDINGS,
    val stepTimeoutMs: Long = DEFAULT_STEP_TIMEOUT_MS,
    private val suppressTodayDurationMs: Long = DEFAULT_SUPPRESS_TODAY_MS,
    private val maxVoiceNameAttempts: Int = DEFAULT_MAX_VOICE_NAME_ATTEMPTS,
    private val logger: (String) -> Unit = {}
) {
    companion object {
        const val DEFAULT_TARGET_EMBEDDINGS = 1
        const val DEFAULT_STEP_TIMEOUT_MS = 10_000L
        const val DEFAULT_SUPPRESS_TODAY_MS = 24L * 60L * 60L * 1000L
        const val DEFAULT_MAX_VOICE_NAME_ATTEMPTS = 2
        const val DECLINED_PERSON_SIMILARITY_THRESHOLD = 0.68f
    }

    /**
     * Explicit state machine stages displayed on the Face Debug screen and logged under `"DrishtiFace"`.
     */
    enum class Stage(val label: String) {
        IDLE("Idle"),
        UNKNOWN_FACE_STABLE("UnknownFaceStable"),
        ASK_REGISTER("AskRegister"),
        AWAIT_YES_NO("AwaitYesNo"),
        CAPTURING_EMBEDDINGS("CapturingEmbeddings"),
        AWAIT_NAME("AwaitName"),
        CONFIRM_NAME("ConfirmName"),
        AWAIT_CAREGIVER_TYPED_NAME("AwaitCaregiverTypedName"),
        SAVE("Save")
    }

    sealed interface State {
        val stage: Stage

        data object Idle : State {
            override val stage: Stage = Stage.IDLE
        }

        data class UnknownFaceStable(
            val trackKey: String,
            val initialEmbedding: FloatArray,
            val thumbnailJpeg: ByteArray?,
            val detectedAtMs: Long
        ) : State {
            override val stage: Stage = Stage.UNKNOWN_FACE_STABLE
        }

        data class AskRegister(
            val trackKey: String,
            val initialEmbedding: FloatArray,
            val thumbnailJpeg: ByteArray?,
            val askedAtMs: Long
        ) : State {
            override val stage: Stage = Stage.ASK_REGISTER
        }

        data class OfferingRegistration(
            val trackKey: String,
            val initialEmbedding: FloatArray,
            val thumbnailJpeg: ByteArray?,
            val askedAtMs: Long,
            val preCollectedEmbeddings: List<FloatArray> = emptyList(),
            val attempt: Int = 1
        ) : State {
            override val stage: Stage = Stage.AWAIT_YES_NO
        }

        data class CapturingEmbeddings(
            val trackKey: String,
            val capturedEmbeddings: MutableList<FloatArray>,
            val thumbnailJpeg: ByteArray?,
            val targetCount: Int,
            val startedAtMs: Long
        ) : State {
            override val stage: Stage = Stage.CAPTURING_EMBEDDINGS
        }

        data class AwaitingName(
            val trackKey: String,
            val capturedEmbeddings: MutableList<FloatArray>,
            val thumbnailJpeg: ByteArray?,
            val attempt: Int,
            val askedAtMs: Long
        ) : State {
            override val stage: Stage = Stage.AWAIT_NAME
        }

        data class ConfirmingName(
            val trackKey: String,
            val candidateName: String,
            val capturedEmbeddings: MutableList<FloatArray>,
            val thumbnailJpeg: ByteArray?,
            val attempt: Int,
            val askedAtMs: Long
        ) : State {
            override val stage: Stage = Stage.CONFIRM_NAME
        }

        /**
         * Entered when voice name recognition fails twice and the user is invited
         * to either spell the name or type it in Caregiver Mode before timeout.
         */
        data class AwaitingCaregiverTypedName(
            val trackKey: String,
            val capturedEmbeddings: MutableList<FloatArray>,
            val thumbnailJpeg: ByteArray?,
            val startedAtMs: Long
        ) : State {
            override val stage: Stage = Stage.AWAIT_CAREGIVER_TYPED_NAME
        }

        data class Save(
            val trackKey: String,
            val confirmedName: String,
            val savedAtMs: Long
        ) : State {
            override val stage: Stage = Stage.SAVE
        }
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

    val currentStage: Stage
        get() = state.stage

    val stage: Stage
        get() = state.stage

    private val _transitionHistory = mutableListOf(Stage.IDLE)
    val transitionHistory: List<Stage>
        get() = _transitionHistory.toList()

    var lastTransitionSummary: String = Stage.IDLE.label
        private set

    private val offeredTrackKeys = HashSet<String>()
    private val declinedTrackKeys = HashSet<String>()
    private val declinedSessionEmbeddings = mutableListOf<FloatArray>()
    private var suppressedUntilMs: Long = -1L

    val isActive: Boolean
        get() = state !is State.Idle && state !is State.Save

    val hasPendingCaregiverRegistration: Boolean
        get() = state !is State.Idle && state !is State.Save

    fun hasOfferedForTrack(trackKey: String): Boolean = trackKey in offeredTrackKeys

    fun isPersonDeclinedInSession(trackKey: String, embedding: FloatArray): Boolean {
        if (trackKey in declinedTrackKeys) return true
        if (embedding.isEmpty()) return false
        return declinedSessionEmbeddings.any { declined ->
            declined.size == embedding.size &&
                FaceMatchingPolicy.cosineSimilarity(embedding, declined) >= DECLINED_PERSON_SIMILARITY_THRESHOLD
        }
    }

    fun isSuppressed(nowMs: Long): Boolean = suppressedUntilMs > 0L && nowMs < suppressedUntilMs

    private fun recordStage(nextStage: Stage, detail: String = "") {
        val prevStage = _transitionHistory.lastOrNull() ?: Stage.IDLE
        if (prevStage != nextStage) {
            _transitionHistory.add(nextStage)
            while (_transitionHistory.size > 12) {
                _transitionHistory.removeAt(0)
            }
        }
        lastTransitionSummary = _transitionHistory.takeLast(5).joinToString(" -> ") { it.label }
        val logMsg = if (detail.isNotBlank()) {
            "State transition: ${prevStage.label} -> ${nextStage.label} ($detail)"
        } else {
            "State transition: ${prevStage.label} -> ${nextStage.label}"
        }
        logger(logMsg)
    }

    /**
     * Resets the silence timer start timestamp for the current interactive voice step
     * right when TTS finishes speaking the question, so the user gets a full
     * [stepTimeoutMs] (10 seconds) of silence to answer.
     */
    fun markPromptSpoken(nowMs: Long) {
        state = when (val current = state) {
            is State.OfferingRegistration -> current.copy(askedAtMs = nowMs)
            is State.AwaitingName -> current.copy(askedAtMs = nowMs)
            is State.ConfirmingName -> current.copy(askedAtMs = nowMs)
            is State.AskRegister -> current.copy(askedAtMs = nowMs)
            else -> current
        }
    }

    /**
     * Checks if the active state has timed out after [stepTimeoutMs] (10 seconds of silence).
     * If so, zeros all temporary embeddings immediately and returns a spoken timeout message.
     */
    fun checkTimeout(nowMs: Long): Transition {
        val current = state
        val startedAt = when (current) {
            is State.Idle, is State.Save -> return Transition.None
            is State.UnknownFaceStable -> current.detectedAtMs
            is State.AskRegister -> current.askedAtMs
            is State.OfferingRegistration -> current.askedAtMs
            is State.CapturingEmbeddings -> current.startedAtMs
            is State.AwaitingName -> current.askedAtMs
            is State.ConfirmingName -> current.askedAtMs
            is State.AwaitingCaregiverTypedName -> current.startedAtMs
        }
        if (nowMs - startedAt >= stepTimeoutMs) {
            logger("Silence timeout (${stepTimeoutMs}ms) in stage ${current.stage.label} -> cancelling registration")
            zeroAndDiscardCurrentState()
            return Transition.SpeakOnly(PhraseBook.faceRegisterTimeout)
        }
        return Transition.None
    }

    /**
     * Considers a [StableUnknownFace] from [KnownPersonTracker].
     *
     * Executes explicit state machine transitions:
     * `Idle -> UnknownFaceStable -> AskRegister -> AwaitYesNo`
     *
     * Rules enforced:
     * - Ask at most ONCE per `trackKey`.
     * - Never re-ask for a person who was declined with "no" during this session.
     * - Only when `state is Idle`, not suppressed for today, and the face is close (`VERY_CLOSE` or `CLOSE`).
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
        if (isPersonDeclinedInSession(candidate.trackKey, candidate.embedding)) {
            logger("Suppressing registration offer for ${candidate.trackKey}: person already declined in this session")
            offeredTrackKeys.add(candidate.trackKey)
            return Transition.None
        }
        if (candidate.distance != DistanceBand.VERY_CLOSE && candidate.distance != DistanceBand.CLOSE) {
            return Transition.None
        }
        if (!FaceMatchingPolicy.isQualitySufficient(candidate.face)) {
            return Transition.None
        }

        offeredTrackKeys.add(candidate.trackKey)
        val embeddingCopy = FaceMatchingPolicy.l2Normalize(candidate.embedding.copyOf())
        val preCollected = candidate.collectedEmbeddings
            .filter { it.isNotEmpty() }
            .map { FaceMatchingPolicy.l2Normalize(it.copyOf()) }
        val thumbCopy = candidate.thumbnailJpeg?.copyOf()

        // Step 1: Idle -> UnknownFaceStable
        state = State.UnknownFaceStable(
            trackKey = candidate.trackKey,
            initialEmbedding = embeddingCopy,
            thumbnailJpeg = thumbCopy,
            detectedAtMs = nowMs
        )
        recordStage(Stage.UNKNOWN_FACE_STABLE, "track=${candidate.trackKey}, frames=${candidate.consecutiveFrames}")

        // Step 2: UnknownFaceStable -> AskRegister ("Someone new. Register them?")
        state = State.AskRegister(
            trackKey = candidate.trackKey,
            initialEmbedding = embeddingCopy,
            thumbnailJpeg = thumbCopy,
            askedAtMs = nowMs
        )
        recordStage(Stage.ASK_REGISTER, "prompt='Someone new. Register them?'")

        // Step 3: AskRegister -> AwaitYesNo (voice)
        state = State.OfferingRegistration(
            trackKey = candidate.trackKey,
            initialEmbedding = embeddingCopy,
            thumbnailJpeg = thumbCopy,
            askedAtMs = nowMs,
            preCollectedEmbeddings = preCollected
        )
        recordStage(Stage.AWAIT_YES_NO, "awaiting voice yes/no")

        return Transition.SpeakAndListen(
            prompt = PhraseBook.faceRegisterOffer,
            shouldStartListening = true
        )
    }

    /**
     * Feeds a new frame embedding while in [State.CapturingEmbeddings].
     * Once [targetEmbeddingsCount] embeddings are collected, prompts the user
     * to speak the person's name ([Stage.AWAIT_NAME]).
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
            recordStage(Stage.AWAIT_NAME, "captured=${current.capturedEmbeddings.size}")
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
     */
    fun onVoiceTranscript(transcript: String, nowMs: Long): Transition {
        val timeout = checkTimeout(nowMs)
        if (timeout !is Transition.None) return timeout

        val trimmed = transcript.trim()
        if (trimmed.isEmpty()) return Transition.None

        return when (val current = state) {
            is State.Idle, is State.Save -> Transition.None

            is State.UnknownFaceStable, is State.AskRegister -> Transition.None

            is State.OfferingRegistration -> {
                when {
                    PhraseBook.isDontAskTodayResponse(trimmed) -> {
                        suppressedUntilMs = nowMs + suppressTodayDurationMs
                        rememberDeclinedPerson(current.trackKey, current.initialEmbedding)
                        zeroAndDiscardCurrentState("don't ask again today")
                        Transition.SpeakOnly(PhraseBook.faceRegisterSuppressedToday)
                    }
                    PhraseBook.isNoResponse(trimmed) -> {
                        rememberDeclinedPerson(current.trackKey, current.initialEmbedding)
                        zeroAndDiscardCurrentState("user said no -> suppressed for session")
                        Transition.SpeakOnly(PhraseBook.faceRegisterDeclined)
                    }
                    PhraseBook.isYesResponse(trimmed) -> {
                        val list = mutableListOf(current.initialEmbedding.copyOf())
                        if (targetEmbeddingsCount <= 1) {
                            // Include any extra stable frames already collected during UnknownFaceStable
                            for (extra in current.preCollectedEmbeddings) {
                                if (list.size < 3) {
                                    list.add(extra.copyOf())
                                }
                            }
                            state = State.AwaitingName(
                                trackKey = current.trackKey,
                                capturedEmbeddings = list,
                                thumbnailJpeg = current.thumbnailJpeg,
                                attempt = 1,
                                askedAtMs = nowMs
                            )
                            recordStage(Stage.AWAIT_NAME, "user said yes")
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
                            recordStage(Stage.CAPTURING_EMBEDDINGS, "target=$targetEmbeddingsCount")
                            Transition.SpeakOnly(PhraseBook.faceRegisterCapturing)
                        }
                    }
                    else -> {
                        // Repeat yes/no instruction once; if still unclear, cancel safely.
                        if (current.attempt < 2) {
                            state = current.copy(attempt = current.attempt + 1, askedAtMs = nowMs)
                            recordStage(Stage.AWAIT_YES_NO, "retry yes/no attempt=${current.attempt + 1}")
                            Transition.SpeakAndListen(
                                prompt = PhraseBook.faceRegisterYesNoRetry,
                                shouldStartListening = true
                            )
                        } else {
                            rememberDeclinedPerson(current.trackKey, current.initialEmbedding)
                            zeroAndDiscardCurrentState("unrecognized response in AwaitYesNo")
                            Transition.SpeakOnly(PhraseBook.faceRegisterDeclined)
                        }
                    }
                }
            }

            is State.CapturingEmbeddings -> {
                if (PhraseBook.isNoResponse(trimmed) || PhraseBook.isDontAskTodayResponse(trimmed)) {
                    if (PhraseBook.isDontAskTodayResponse(trimmed)) {
                        suppressedUntilMs = nowMs + suppressTodayDurationMs
                    }
                    current.capturedEmbeddings.firstOrNull()?.let {
                        rememberDeclinedPerson(current.trackKey, it)
                    }
                    zeroAndDiscardCurrentState("user cancelled during CapturingEmbeddings")
                    Transition.SpeakOnly(PhraseBook.faceRegisterDeclined)
                } else {
                    Transition.None
                }
            }

            is State.AwaitingName -> {
                if (PhraseBook.isNoResponse(trimmed) || PhraseBook.isCancelCommand(trimmed)) {
                    current.capturedEmbeddings.firstOrNull()?.let {
                        rememberDeclinedPerson(current.trackKey, it)
                    }
                    zeroAndDiscardCurrentState("user cancelled during AwaitName")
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
                    recordStage(Stage.CONFIRM_NAME, "name='$candidateName'")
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
                        state = State.Save(
                            trackKey = current.trackKey,
                            confirmedName = confirmedName,
                            savedAtMs = nowMs
                        )
                        recordStage(Stage.SAVE, "name='$confirmedName'")
                        current.capturedEmbeddings.forEach { it.fill(0f) }
                        current.capturedEmbeddings.clear()
                        current.thumbnailJpeg?.fill(0)
                        state = State.Idle
                        recordStage(Stage.IDLE, "saved '$confirmedName'")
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
                            recordStage(Stage.CONFIRM_NAME, "correctedName='$corrected'")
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
                    current.capturedEmbeddings.firstOrNull()?.let {
                        rememberDeclinedPerson(current.trackKey, it)
                    }
                    zeroAndDiscardCurrentState("cancelled in AwaitCaregiverTypedName")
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
                        recordStage(Stage.CONFIRM_NAME, "spelled='$spelled'")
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
            is State.Idle, is State.Save -> return null
            is State.UnknownFaceStable -> {
                embeddings = listOf(current.initialEmbedding.copyOf())
                thumbnail = current.thumbnailJpeg?.copyOf()
            }
            is State.AskRegister -> {
                embeddings = listOf(current.initialEmbedding.copyOf())
                thumbnail = current.thumbnailJpeg?.copyOf()
            }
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

        recordStage(Stage.SAVE, "caregiverTyped='$cleaned'")
        zeroAndDiscardCurrentState("saved via Caregiver Mode")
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
        zeroAndDiscardCurrentState("cancelAndDiscard")
    }

    fun resetAll() {
        zeroAndDiscardCurrentState("resetAll")
        offeredTrackKeys.clear()
        declinedTrackKeys.clear()
        declinedSessionEmbeddings.forEach { it.fill(0f) }
        declinedSessionEmbeddings.clear()
        suppressedUntilMs = -1L
        _transitionHistory.clear()
        _transitionHistory.add(Stage.IDLE)
        lastTransitionSummary = Stage.IDLE.label
    }

    private fun rememberDeclinedPerson(trackKey: String, embedding: FloatArray) {
        declinedTrackKeys.add(trackKey)
        if (embedding.isNotEmpty()) {
            declinedSessionEmbeddings.add(FaceMatchingPolicy.l2Normalize(embedding.copyOf()))
        }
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
            recordStage(Stage.AWAIT_NAME, "retry attempt=${attempt + 1}")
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
            recordStage(Stage.AWAIT_CAREGIVER_TYPED_NAME, "max voice attempts reached")
            Transition.SpeakOnly(PhraseBook.faceRegisterRetryOrCaregiver)
        }
    }

    private fun zeroAndDiscardCurrentState(reason: String = "") {
        val wasNotIdle = state !is State.Idle
        when (val current = state) {
            is State.Idle, is State.Save -> Unit
            is State.UnknownFaceStable -> {
                current.initialEmbedding.fill(0f)
                current.thumbnailJpeg?.fill(0)
            }
            is State.AskRegister -> {
                current.initialEmbedding.fill(0f)
                current.thumbnailJpeg?.fill(0)
            }
            is State.OfferingRegistration -> {
                current.initialEmbedding.fill(0f)
                current.preCollectedEmbeddings.forEach { it.fill(0f) }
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
        if (wasNotIdle) {
            recordStage(Stage.IDLE, reason)
        }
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
