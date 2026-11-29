package org.drishtimitra.app.speech

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.domain.SpeechSpeed
import org.drishtimitra.app.domain.SpokenText
import org.drishtimitra.app.domain.VoiceRecognizerState
import java.util.ArrayDeque
import java.util.Locale

/**
 * One place for speech output and push-to-talk voice input.
 *
 * Push-to-talk & reliability rules enforced here:
 * - Stops TTS before listening and never listens while TTS is speaking;
 * - Requests dedicated audio focus for TTS (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`)
 *   and exclusive transient focus for push-to-talk microphone capture
 *   (`AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE`);
 * - Checks both `SpeechRecognizer.isRecognitionAvailable(context)` and (on API 31+)
 *   `SpeechRecognizer.isOnDeviceRecognitionAvailable(context)`;
 * - Uses a session token (`activeListenSessionId`) so Android's duplicate
 *   `onError(ERROR_NO_MATCH)` -> `onError(ERROR_CLIENT)` callbacks cannot cause
 *   error cascades or crash loops;
 * - Logs all voice recognition lifecycle events under tag `"DrishtiVoice"`.
 */
class SpeechController(
    context: Context,
    private val listener: Listener
) : TextToSpeech.OnInitListener {

    interface Listener {
        fun onTtsReady(available: Boolean, hindiAvailable: Boolean, effectiveLanguage: AppLanguage)
        fun onSpeakingChanged(speaking: Boolean)
        fun onListeningChanged(listening: Boolean)
        fun onPassiveStandbyChanged(passiveStandby: Boolean) {}
        fun onRecognizerStateChanged(
            state: VoiceRecognizerState,
            recognitionAvailable: Boolean = true,
            onDeviceAvailable: Boolean = true
        ) {}
        fun onTranscript(text: String)
        fun onTranscriptCandidates(candidates: List<String>) {
            if (candidates.isNotEmpty()) {
                onTranscript(candidates.first())
            }
        }
        fun onTranscriptCandidates(candidates: List<String>, fromInteractiveSession: Boolean) {
            onTranscriptCandidates(candidates)
        }
        fun onVoiceError(errorCode: Int, errorName: String = errorCodeToName(errorCode))
        fun onVoiceError(
            errorCode: Int,
            errorName: String = errorCodeToName(errorCode),
            fromInteractiveSession: Boolean
        ) {
            onVoiceError(errorCode, errorName)
        }
        fun onListeningSessionFinished(wasInteractive: Boolean, errorCode: Int?) {}
    }

    data class AvailabilityStatus(
        val recognitionAvailable: Boolean,
        val onDeviceRecognitionAvailable: Boolean
    )

    data class TtsDiagnostics(
        val ttsReady: Boolean,
        val hindiAvailable: Boolean,
        val englishAvailable: Boolean
    )

    companion object {
        const val ERROR_RECOGNIZER_UNAVAILABLE = -100
        const val ERROR_LANGUAGE_PACK_MISSING = -101
        const val VOICE_TAG = "DrishtiVoice"
        private const val TAG = "DrishtiSpeech"
        private const val POST_TTS_STOP_DELAY_MS = 320L
        private val HINDI = Locale.forLanguageTag("hi-IN")
        private val ENGLISH = Locale.forLanguageTag("en-IN")

        fun errorCodeToName(errorCode: Int): String = when (errorCode) {
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ERROR_NETWORK_TIMEOUT(1)"
            SpeechRecognizer.ERROR_NETWORK -> "ERROR_NETWORK(2)"
            SpeechRecognizer.ERROR_AUDIO -> "ERROR_AUDIO(3)"
            SpeechRecognizer.ERROR_SERVER -> "ERROR_SERVER(4)"
            SpeechRecognizer.ERROR_CLIENT -> "ERROR_CLIENT(5)"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "ERROR_SPEECH_TIMEOUT(6)"
            SpeechRecognizer.ERROR_NO_MATCH -> "ERROR_NO_MATCH(7)"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ERROR_RECOGNIZER_BUSY(8)"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "ERROR_INSUFFICIENT_PERMISSIONS(9)"
            10 -> "ERROR_TOO_MANY_REQUESTS(10)"
            11 -> "ERROR_SERVER_DISCONNECTED(11)"
            12 -> "ERROR_LANGUAGE_NOT_SUPPORTED(12)"
            13 -> "ERROR_LANGUAGE_UNAVAILABLE(13)"
            14 -> "ERROR_CANNOT_CHECK_SUPPORT(14)"
            ERROR_RECOGNIZER_UNAVAILABLE -> "ERROR_RECOGNIZER_UNAVAILABLE(-100)"
            ERROR_LANGUAGE_PACK_MISSING -> "ERROR_LANGUAGE_PACK_MISSING(-101)"
            else -> "ERROR_UNKNOWN($errorCode)"
        }

        /**
         * Maps every [SpeechRecognizer] error code to a short, actionable spoken message
         * in Hindi and English.
         */
        fun spokenMessageForError(errorCode: Int, language: AppLanguage): SpokenText = when (errorCode) {
            SpeechRecognizer.ERROR_NO_MATCH -> PhraseBook.voiceErrNoMatch
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> PhraseBook.voiceErrTimeout
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> PhraseBook.voiceErrBusy
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> PhraseBook.voiceErrNetworkOrOfflinePack
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> PhraseBook.micPermission
            SpeechRecognizer.ERROR_AUDIO -> PhraseBook.voiceErrAudio
            12, // ERROR_LANGUAGE_NOT_SUPPORTED
            13, // ERROR_LANGUAGE_UNAVAILABLE
            14, // ERROR_CANNOT_CHECK_SUPPORT
            ERROR_LANGUAGE_PACK_MISSING -> PhraseBook.micLanguagePackMissing(language)
            ERROR_RECOGNIZER_UNAVAILABLE -> PhraseBook.micUnavailable
            SpeechRecognizer.ERROR_CLIENT,
            SpeechRecognizer.ERROR_SERVER,
            10, // ERROR_TOO_MANY_REQUESTS
            11  // ERROR_SERVER_DISCONNECTED
            -> PhraseBook.voiceErrService
            else -> PhraseBook.micError
        }
    }

    private data class Pending(val text: SpokenText, val language: AppLanguage, val flush: Boolean)
    private data class QueuedUtterance(val text: String, val language: AppLanguage)

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val ttsFocusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS ||
            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
        ) {
            ttsFocusHeld = false
            utteranceQueue.clear()
            activeUtteranceId = null
            try {
                tts?.stop()
            } catch (_: Throwable) {
            }
            lastTtsEndedAtMs = SystemClock.elapsedRealtime()
            setSpeaking(false)
        }
    }
    private val ttsFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(audioAttributes)
        .setOnAudioFocusChangeListener(ttsFocusChangeListener)
        .build()

    private val micFocusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS ||
            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
        ) {
            Log.d(VOICE_TAG, "Mic audio focus lost ($change); stopping active recognizer cleanly")
            micFocusHeld = false
            stopListeningInternal()
        }
    }
    private val micFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(audioAttributes)
        .setOnAudioFocusChangeListener(micFocusChangeListener)
        .build()

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var hindiAvailable = false
    private var desiredLanguage = AppLanguage.HINDI
    private var effectiveLanguage = AppLanguage.ENGLISH
    private var speed = SpeechSpeed.NORMAL
    private val pendingBeforeInit = ArrayDeque<Pending>()
    private val utteranceQueue = ArrayDeque<QueuedUtterance>()
    private var activeUtteranceId: String? = null
    private var speaking = false
    private var ttsFocusHeld = false
    private var micFocusHeld = false
    private var utteranceSeq = 0
    private var lastTtsEndedAtMs = 0L

    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var passiveStandby = false
    private var currentSessionInteractive = false
    private var hindiFallbackToEnglish = false
    private var listenSessionSeq = 0
    private var activeListenSessionId: Int? = null
    private var pendingStartRunnable: Runnable? = null

    init {
        try {
            tts = TextToSpeech(appContext, this)
        } catch (t: Throwable) {
            Log.e(TAG, "TTS constructor failed", t)
            listener.onTtsReady(false, false, AppLanguage.ENGLISH)
        }
    }

    /**
     * Queries both standard and Android 12+ on-device speech recognition availability.
     */
    fun checkAvailability(): AvailabilityStatus {
        val standardAvailable = try {
            SpeechRecognizer.isRecognitionAvailable(appContext)
        } catch (t: Throwable) {
            Log.w(VOICE_TAG, "isRecognitionAvailable threw", t)
            false
        }
        val onDeviceAvailable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
            } catch (t: Throwable) {
                Log.w(VOICE_TAG, "isOnDeviceRecognitionAvailable threw", t)
                false
            }
        } else {
            false
        }
        Log.d(
            VOICE_TAG,
            "Recognition availability check: standard=$standardAvailable, onDevice=$onDeviceAvailable"
        )
        return AvailabilityStatus(
            recognitionAvailable = standardAvailable,
            onDeviceRecognitionAvailable = onDeviceAvailable
        )
    }

    fun checkTtsDiagnostics(): TtsDiagnostics {
        val engine = tts
        if (!ttsReady || engine == null) {
            return TtsDiagnostics(
                ttsReady = false,
                hindiAvailable = false,
                englishAvailable = false
            )
        }
        val hiResult = try {
            engine.isLanguageAvailable(HINDI)
        } catch (_: Throwable) {
            TextToSpeech.LANG_NOT_SUPPORTED
        }
        val enResult = try {
            engine.isLanguageAvailable(ENGLISH)
        } catch (_: Throwable) {
            TextToSpeech.LANG_NOT_SUPPORTED
        }
        val hiOk = hindiAvailable || isLangAvailableCode(hiResult)
        val enOk = isLangAvailableCode(enResult)
        return TtsDiagnostics(
            ttsReady = true,
            hindiAvailable = hiOk,
            englishAvailable = enOk
        )
    }

    fun hasActiveOrPendingSpeech(): Boolean =
        speaking || activeUtteranceId != null || utteranceQueue.isNotEmpty() || pendingBeforeInit.isNotEmpty()

    fun isActivelyListening(): Boolean = listening

    fun isInPassiveStandby(): Boolean = passiveStandby

    private fun isLangAvailableCode(code: Int): Boolean =
        code == TextToSpeech.LANG_AVAILABLE ||
            code == TextToSpeech.LANG_COUNTRY_AVAILABLE ||
            code == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            ttsReady = false
            listener.onTtsReady(false, false, AppLanguage.ENGLISH)
            return
        }

        val engine = tts ?: run {
            listener.onTtsReady(false, false, AppLanguage.ENGLISH)
            return
        }

        ttsReady = true
        try {
            engine.setAudioAttributes(audioAttributes)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = setSpeaking(true)

                override fun onDone(utteranceId: String?) = onUtteranceFinished(utteranceId, interrupted = false)

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) = onUtteranceFinished(utteranceId, interrupted = false)

                override fun onError(utteranceId: String?, errorCode: Int) =
                    onUtteranceFinished(utteranceId, interrupted = false)

                override fun onStop(utteranceId: String?, interrupted: Boolean) =
                    onUtteranceFinished(utteranceId, interrupted = interrupted)
            })
        } catch (t: Throwable) {
            Log.w(TAG, "Could not configure TTS", t)
        }

        val hindiResult = try {
            engine.setLanguage(HINDI)
        } catch (_: Throwable) {
            TextToSpeech.LANG_NOT_SUPPORTED
        }
        hindiAvailable = hindiResult == TextToSpeech.LANG_AVAILABLE ||
            hindiResult == TextToSpeech.LANG_COUNTRY_AVAILABLE ||
            hindiResult == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE

        effectiveLanguage = applyLanguage(desiredLanguage)
        listener.onTtsReady(true, hindiAvailable, effectiveLanguage)

        while (pendingBeforeInit.isNotEmpty()) {
            val item = pendingBeforeInit.removeFirst()
            speak(item.text, item.language, item.flush)
        }
    }

    fun setDesiredLanguage(language: AppLanguage) {
        desiredLanguage = language
        hindiFallbackToEnglish = false
        if (!ttsReady) return
        if (!speaking && utteranceQueue.isEmpty()) {
            effectiveLanguage = applyLanguage(language)
        } else {
            effectiveLanguage = resolveLanguage(language)
        }
        listener.onTtsReady(true, hindiAvailable, effectiveLanguage)
    }

    fun setSpeed(speed: SpeechSpeed) {
        this.speed = speed
        tts?.setSpeechRate(speed.rate)
    }

    fun speak(text: SpokenText, language: AppLanguage, flush: Boolean = true) {
        desiredLanguage = language
        if (!ttsReady) {
            if (flush) pendingBeforeInit.clear()
            pendingBeforeInit.addLast(Pending(text, language, flush))
            return
        }
        val targetLang = resolveLanguage(language)
        speakRaw(text.forLanguage(targetLang), targetLang, flush)
    }

    /**
     * Sequentially queues or flushes a single sentence in its target [language].
     */
    fun speakSentence(sentence: String, language: AppLanguage, flush: Boolean) {
        val trimmed = sentence.trim()
        if (trimmed.isEmpty()) return
        if (!ttsReady) {
            if (flush) pendingBeforeInit.clear()
            pendingBeforeInit.addLast(Pending(SpokenText(trimmed, trimmed), language, flush))
            return
        }
        val targetLang = resolveLanguage(language)
        speakRaw(trimmed, targetLang, flush)
    }

    private fun resolveLanguage(requested: AppLanguage): AppLanguage =
        if (requested == AppLanguage.HINDI && !hindiAvailable) {
            AppLanguage.ENGLISH
        } else {
            requested
        }

    /**
     * Immediately stops active TTS playback and clears any queued sequential utterances.
     */
    fun stopSpeaking() {
        pendingBeforeInit.clear()
        mainHandler.post {
            stopSpeakingOnMainThread()
        }
    }

    private fun stopSpeakingOnMainThread(): Boolean {
        val wasSpeaking = speaking || activeUtteranceId != null || utteranceQueue.isNotEmpty()
        pendingBeforeInit.clear()
        utteranceQueue.clear()
        activeUtteranceId = null
        try {
            tts?.stop()
        } catch (_: Throwable) {
        }
        if (wasSpeaking || speaking) {
            lastTtsEndedAtMs = SystemClock.elapsedRealtime()
        }
        abandonTtsFocus()
        if (speaking) {
            speaking = false
            listener.onSpeakingChanged(false)
        }
        return wasSpeaking
    }

    /**
     * Plays a short, immediate accessibility earcon tone.
     */
    fun playEarcon() {
        mainHandler.post {
            try {
                val toneGen = android.media.ToneGenerator(AudioManager.STREAM_ACCESSIBILITY, 80)
                toneGen.startTone(android.media.ToneGenerator.TONE_PROP_ACK, 120)
                mainHandler.postDelayed({
                    try {
                        toneGen.release()
                    } catch (_: Throwable) {
                    }
                }, 200L)
            } catch (_: Throwable) {
            }
        }
    }

    private fun speakRaw(text: String, language: AppLanguage, flush: Boolean) {
        if (text.isBlank()) return
        mainHandler.post {
            val recognizerBusyOrScheduled =
                listening || passiveStandby || activeListenSessionId != null || pendingStartRunnable != null
            if (recognizerBusyOrScheduled) {
                if (!currentSessionInteractive) {
                    // Passive continuous standby yields seamlessly to ANY spoken TTS (flushed or queued).
                    Log.d(VOICE_TAG, "Pausing passive continuous recognizer before TTS output")
                    stopListeningInternal(notifyIdle = true)
                } else if (flush) {
                    Log.d(VOICE_TAG, "Stopping interactive recognizer before speaking new flushed utterance")
                    stopListeningInternal(notifyIdle = true)
                } else {
                    Log.d(VOICE_TAG, "Skipping non-flushed TTS utterance while interactive recognizer is listening")
                    return@post
                }
            }
            val engine = tts
            if (!ttsReady || engine == null) return@post
            if (flush) {
                utteranceQueue.clear()
                activeUtteranceId = null
                dispatchSingleUtterance(engine, text, language)
            } else {
                if (activeUtteranceId == null && !speaking && utteranceQueue.isEmpty()) {
                    dispatchSingleUtterance(engine, text, language)
                } else {
                    utteranceQueue.addLast(QueuedUtterance(text, language))
                }
            }
        }
    }

    private fun dispatchSingleUtterance(engine: TextToSpeech, text: String, language: AppLanguage) {
        requestTtsFocus()
        engine.setSpeechRate(speed.rate)
        val result = engine.setLanguage(if (language == AppLanguage.HINDI) HINDI else ENGLISH)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            Log.w(VOICE_TAG, "TTS language ${language.tag} missing/unsupported ($result); falling back to en-IN")
            effectiveLanguage = AppLanguage.ENGLISH
            engine.setLanguage(ENGLISH)
            listener.onTtsReady(true, hindiAvailable, effectiveLanguage)
        }
        val utteranceId = "drishti-${++utteranceSeq}"
        activeUtteranceId = utteranceId
        val speakResult = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (speakResult == TextToSpeech.ERROR) {
            activeUtteranceId = null
            if (utteranceQueue.isNotEmpty()) {
                val next = utteranceQueue.removeFirst()
                dispatchSingleUtterance(engine, next.text, next.language)
            } else {
                abandonTtsFocus()
                setSpeaking(false)
            }
        } else {
            setSpeaking(true)
        }
    }

    private fun onUtteranceFinished(utteranceId: String?, interrupted: Boolean) {
        mainHandler.post {
            if (utteranceId != null && activeUtteranceId != null && utteranceId != activeUtteranceId) {
                return@post
            }
            activeUtteranceId = null
            if (interrupted) {
                utteranceQueue.clear()
                lastTtsEndedAtMs = SystemClock.elapsedRealtime()
                setSpeaking(false)
                return@post
            }
            val engine = tts
            if (ttsReady && engine != null && utteranceQueue.isNotEmpty()) {
                val next = utteranceQueue.removeFirst()
                dispatchSingleUtterance(engine, next.text, next.language)
            } else {
                lastTtsEndedAtMs = SystemClock.elapsedRealtime()
                setSpeaking(false)
            }
        }
    }

    /**
     * Starts speech recognition for [language].
     *
     * When [interactive] is `true` (Push-to-Talk, Volume-Up, or face-registration prompt):
     * - Immediately stops TTS and requests exclusive transient mic audio focus;
     * - Sets `isListening = true` immediately and surfaces any recognition errors aloud.
     *
     * When [interactive] is `false` (always-on hands-free standby while the app is open):
     * - Never interrupts ongoing TTS or an active interactive session;
     * - Sets `isPassiveStandby = true` without blocking background alerts/UI (`isListening` flips
     *   `true` only once the user actually starts speaking in `onBeginningOfSpeech()`).
     */
    fun startListening(language: AppLanguage, interactive: Boolean = true) {
        mainHandler.post {
            if (!interactive) {
                if (speaking || activeUtteranceId != null || utteranceQueue.isNotEmpty()) {
                    Log.d(VOICE_TAG, "Deferring continuous standby start while TTS is speaking")
                    return@post
                }
                if ((listening || activeListenSessionId != null) && currentSessionInteractive) {
                    Log.d(VOICE_TAG, "Ignoring continuous standby request while interactive session is active")
                    return@post
                }
                if (activeListenSessionId != null || pendingStartRunnable != null) {
                    return@post
                }
            }

            pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingStartRunnable = null

            val wasTtsSpeaking = if (interactive) {
                listener.onRecognizerStateChanged(VoiceRecognizerState.STOPPING_TTS)
                val stopped = stopSpeakingOnMainThread()
                stopListeningInternal(notifyIdle = false)
                stopped
            } else {
                false
            }

            currentSessionInteractive = interactive

            // Check SpeechRecognizer availability (standard + on-device variant).
            if (interactive) {
                listener.onRecognizerStateChanged(VoiceRecognizerState.CHECKING_AVAILABILITY)
            }
            val availability = checkAvailability()
            if (!availability.recognitionAvailable && !availability.onDeviceRecognitionAvailable) {
                Log.w(VOICE_TAG, "Speech recognition is not available on this device")
                setListening(false)
                setPassiveStandby(false)
                listener.onRecognizerStateChanged(
                    state = VoiceRecognizerState.UNAVAILABLE,
                    recognitionAvailable = false,
                    onDeviceAvailable = false
                )
                listener.onVoiceError(
                    ERROR_RECOGNIZER_UNAVAILABLE,
                    errorCodeToName(ERROR_RECOGNIZER_UNAVAILABLE),
                    interactive
                )
                listener.onListeningSessionFinished(interactive, ERROR_RECOGNIZER_UNAVAILABLE)
                return@post
            }

            val effectiveStartLang = if (
                !interactive &&
                hindiFallbackToEnglish &&
                language == AppLanguage.HINDI
            ) {
                AppLanguage.ENGLISH
            } else {
                language
            }

            // Wait long enough after TTS stops or finishes so the audio HAL releases the
            // output stream cleanly before opening microphone capture.
            val msSinceTtsEnded = if (lastTtsEndedAtMs > 0L) {
                (SystemClock.elapsedRealtime() - lastTtsEndedAtMs).coerceAtLeast(0L)
            } else {
                POST_TTS_STOP_DELAY_MS
            }
            val delayMs = if (wasTtsSpeaking) {
                POST_TTS_STOP_DELAY_MS
            } else {
                (POST_TTS_STOP_DELAY_MS - msSinceTtsEnded).coerceIn(0L, POST_TTS_STOP_DELAY_MS)
            }
            val startAction = Runnable {
                pendingStartRunnable = null
                if (!interactive && (speaking || activeUtteranceId != null)) {
                    return@Runnable
                }
                launchRecognizerOnMainThread(
                    language = effectiveStartLang,
                    availability = availability,
                    interactive = interactive,
                    isRetryAttempt = false
                )
            }
            pendingStartRunnable = startAction
            if (delayMs > 0L) {
                Log.d(VOICE_TAG, "Waiting ${delayMs}ms after TTS before opening mic (interactive=$interactive)")
                mainHandler.postDelayed(startAction, delayMs)
            } else {
                startAction.run()
            }
        }
    }

    private fun launchRecognizerOnMainThread(
        language: AppLanguage,
        availability: AvailabilityStatus,
        interactive: Boolean,
        isRetryAttempt: Boolean = false
    ) {
        if (interactive) {
            if (speaking) stopSpeakingOnMainThread()
        } else if (speaking || activeUtteranceId != null) {
            return
        }

        val sessionId = ++listenSessionSeq
        activeListenSessionId = sessionId
        currentSessionInteractive = interactive
        var latestPartialCandidates: List<String> = emptyList()

        if (interactive) {
            requestMicFocus()
        }

        try {
            val speechRecognizer = if (!availability.recognitionAvailable &&
                availability.onDeviceRecognitionAvailable &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            } else {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            }
            recognizer = speechRecognizer
            speechRecognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (activeListenSessionId != sessionId) return
                    Log.d(VOICE_TAG, "onReadyForSpeech (session=$sessionId, lang=${language.tag}, interactive=$interactive)")
                    if (interactive) {
                        setPassiveStandby(false)
                        setListening(true)
                    } else {
                        setPassiveStandby(true)
                    }
                    listener.onRecognizerStateChanged(
                        state = VoiceRecognizerState.READY_FOR_SPEECH,
                        recognitionAvailable = availability.recognitionAvailable,
                        onDeviceAvailable = availability.onDeviceRecognitionAvailable
                    )
                }

                override fun onBeginningOfSpeech() {
                    if (activeListenSessionId != sessionId) return
                    Log.d(VOICE_TAG, "onBeginningOfSpeech (session=$sessionId, interactive=$interactive)")
                    setListening(true)
                    listener.onRecognizerStateChanged(
                        state = VoiceRecognizerState.LISTENING,
                        recognitionAvailable = availability.recognitionAvailable,
                        onDeviceAvailable = availability.onDeviceRecognitionAvailable
                    )
                }

                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    if (activeListenSessionId != sessionId) return
                    Log.d(VOICE_TAG, "onEndOfSpeech (session=$sessionId)")
                    listener.onRecognizerStateChanged(
                        state = VoiceRecognizerState.PROCESSING,
                        recognitionAvailable = availability.recognitionAvailable,
                        onDeviceAvailable = availability.onDeviceRecognitionAvailable
                    )
                }

                override fun onError(error: Int) {
                    if (activeListenSessionId != sessionId) {
                        Log.d(VOICE_TAG, "Ignoring stale onError(${errorCodeToName(error)}) for closed session=$sessionId")
                        return
                    }
                    activeListenSessionId = null
                    val errName = errorCodeToName(error)
                    Log.w(VOICE_TAG, "Recognizer error: $errName (session=$sessionId, lang=${language.tag}, interactive=$interactive)")
                    cleanupRecognizerAsync()

                    if (
                        (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                        latestPartialCandidates.isNotEmpty()
                    ) {
                        Log.d(VOICE_TAG, "Using partial STT results on $errName: $latestPartialCandidates")
                        listener.onRecognizerStateChanged(
                            state = VoiceRecognizerState.COMPLETED,
                            recognitionAvailable = availability.recognitionAvailable,
                            onDeviceAvailable = availability.onDeviceRecognitionAvailable
                        )
                        listener.onTranscriptCandidates(latestPartialCandidates, interactive)
                        listener.onListeningSessionFinished(interactive, null)
                        return
                    }

                    val isHindiPackOrNetworkFailure = error in listOf(
                        12, 13, 14, ERROR_LANGUAGE_PACK_MISSING,
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        SpeechRecognizer.ERROR_SERVER, 11
                    )
                    if (!isRetryAttempt && language == AppLanguage.HINDI && isHindiPackOrNetworkFailure) {
                        hindiFallbackToEnglish = true
                        Log.w(VOICE_TAG, "Hindi STT unavailable ($errName) -> retrying once with en-IN")
                        mainHandler.postDelayed({
                            if (!interactive && hasActiveOrPendingSpeech()) {
                                listener.onListeningSessionFinished(false, error)
                                return@postDelayed
                            }
                            launchRecognizerOnMainThread(
                                language = AppLanguage.ENGLISH,
                                availability = availability,
                                interactive = interactive,
                                isRetryAttempt = true
                            )
                        }, 120L)
                        return
                    }

                    if (!interactive &&
                        (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    ) {
                        listener.onRecognizerStateChanged(
                            state = VoiceRecognizerState.IDLE,
                            recognitionAvailable = availability.recognitionAvailable,
                            onDeviceAvailable = availability.onDeviceRecognitionAvailable
                        )
                        listener.onListeningSessionFinished(false, error)
                        return
                    }

                    val errorState = when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> VoiceRecognizerState.PERMISSION_DENIED
                        12, 13, 14, ERROR_LANGUAGE_PACK_MISSING -> VoiceRecognizerState.LANGUAGE_PACK_MISSING
                        else -> VoiceRecognizerState.ERROR
                    }
                    listener.onRecognizerStateChanged(
                        state = errorState,
                        recognitionAvailable = availability.recognitionAvailable,
                        onDeviceAvailable = availability.onDeviceRecognitionAvailable
                    )
                    listener.onVoiceError(error, errName, interactive)
                    listener.onListeningSessionFinished(interactive, error)
                }

                override fun onResults(results: Bundle?) {
                    if (activeListenSessionId != sessionId) return
                    activeListenSessionId = null
                    val finalCandidates = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.map { it.trim() }
                        ?.filter { it.isNotEmpty() }
                        .orEmpty()
                    val candidates = if (finalCandidates.isNotEmpty()) {
                        finalCandidates
                    } else {
                        latestPartialCandidates
                    }
                    Log.d(VOICE_TAG, "onResults (session=$sessionId, interactive=$interactive, count=${candidates.size}, top='${candidates.firstOrNull().orEmpty()}')")
                    cleanupRecognizerAsync()
                    if (candidates.isEmpty()) {
                        if (!interactive) {
                            listener.onRecognizerStateChanged(
                                state = VoiceRecognizerState.IDLE,
                                recognitionAvailable = availability.recognitionAvailable,
                                onDeviceAvailable = availability.onDeviceRecognitionAvailable
                            )
                            listener.onListeningSessionFinished(false, SpeechRecognizer.ERROR_NO_MATCH)
                            return
                        }
                        listener.onRecognizerStateChanged(
                            state = VoiceRecognizerState.ERROR,
                            recognitionAvailable = availability.recognitionAvailable,
                            onDeviceAvailable = availability.onDeviceRecognitionAvailable
                        )
                        listener.onVoiceError(
                            SpeechRecognizer.ERROR_NO_MATCH,
                            errorCodeToName(SpeechRecognizer.ERROR_NO_MATCH),
                            interactive
                        )
                        listener.onListeningSessionFinished(interactive, SpeechRecognizer.ERROR_NO_MATCH)
                    } else {
                        listener.onRecognizerStateChanged(
                            state = VoiceRecognizerState.COMPLETED,
                            recognitionAvailable = availability.recognitionAvailable,
                            onDeviceAvailable = availability.onDeviceRecognitionAvailable
                        )
                        listener.onTranscriptCandidates(candidates, interactive)
                        listener.onListeningSessionFinished(interactive, null)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    if (activeListenSessionId != sessionId) return
                    val partials = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.map { it.trim() }
                        ?.filter { it.isNotEmpty() }
                        .orEmpty()
                    if (partials.isNotEmpty()) {
                        latestPartialCandidates = partials
                        Log.d(VOICE_TAG, "onPartialResults (session=$sessionId, partials=$partials)")
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.tag)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            }
            Log.d(
                VOICE_TAG,
                "Starting SpeechRecognizer (session=$sessionId, lang=${language.tag}, interactive=$interactive, retry=$isRetryAttempt)"
            )
            speechRecognizer.startListening(intent)
            if (interactive) {
                setPassiveStandby(false)
                setListening(true)
                listener.onRecognizerStateChanged(
                    state = VoiceRecognizerState.LISTENING,
                    recognitionAvailable = availability.recognitionAvailable,
                    onDeviceAvailable = availability.onDeviceRecognitionAvailable
                )
            } else {
                setPassiveStandby(true)
                listener.onRecognizerStateChanged(
                    state = VoiceRecognizerState.READY_FOR_SPEECH,
                    recognitionAvailable = availability.recognitionAvailable,
                    onDeviceAvailable = availability.onDeviceRecognitionAvailable
                )
            }
        } catch (t: Throwable) {
            activeListenSessionId = null
            Log.e(VOICE_TAG, "Could not start speech recognition", t)
            cleanupRecognizerAsync()
            listener.onRecognizerStateChanged(
                state = VoiceRecognizerState.UNAVAILABLE,
                recognitionAvailable = availability.recognitionAvailable,
                onDeviceAvailable = availability.onDeviceRecognitionAvailable
            )
            listener.onVoiceError(
                ERROR_RECOGNIZER_UNAVAILABLE,
                errorCodeToName(ERROR_RECOGNIZER_UNAVAILABLE),
                interactive
            )
            listener.onListeningSessionFinished(interactive, ERROR_RECOGNIZER_UNAVAILABLE)
        }
    }

    fun stopListening() {
        mainHandler.post { stopListeningInternal(notifyIdle = true) }
    }

    private fun stopListeningInternal(notifyIdle: Boolean = true) {
        pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingStartRunnable = null
        activeListenSessionId = null
        currentSessionInteractive = false
        val old = recognizer
        recognizer = null
        setListening(false)
        setPassiveStandby(false)
        abandonMicFocus()
        if (old != null) {
            try {
                old.cancel()
            } catch (_: Throwable) {
            }
            try {
                old.destroy()
            } catch (_: Throwable) {
            }
        }
        if (notifyIdle) {
            listener.onRecognizerStateChanged(VoiceRecognizerState.IDLE)
        }
    }

    /**
     * Posts recognizer destruction to the next main-looper tick so `destroy()` is not
     * invoked re-entrantly inside `RecognitionListener.onError()` or `onResults()`.
     */
    private fun cleanupRecognizerAsync() {
        val old = recognizer
        recognizer = null
        currentSessionInteractive = false
        setListening(false)
        setPassiveStandby(false)
        abandonMicFocus()
        if (old != null) {
            mainHandler.post {
                try {
                    old.destroy()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun applyLanguage(language: AppLanguage): AppLanguage {
        val engine = tts ?: return AppLanguage.ENGLISH
        val wanted = if (language == AppLanguage.HINDI) HINDI else ENGLISH
        val result = try {
            engine.setLanguage(wanted)
        } catch (_: Throwable) {
            TextToSpeech.LANG_NOT_SUPPORTED
        }
        return if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            try {
                engine.setLanguage(ENGLISH)
            } catch (_: Throwable) {
            }
            AppLanguage.ENGLISH
        } else {
            language
        }
    }

    private fun setSpeaking(value: Boolean) {
        mainHandler.post {
            if (speaking != value) {
                speaking = value
                listener.onSpeakingChanged(value)
            }
            if (!value) abandonTtsFocus()
        }
    }

    private fun setListening(value: Boolean) {
        if (listening != value) {
            listening = value
            listener.onListeningChanged(value)
        }
    }

    private fun setPassiveStandby(value: Boolean) {
        if (passiveStandby != value) {
            passiveStandby = value
            listener.onPassiveStandbyChanged(value)
        }
    }

    private fun requestTtsFocus() {
        if (ttsFocusHeld) return
        val manager = audioManager ?: return
        val result = try {
            manager.requestAudioFocus(ttsFocusRequest)
        } catch (_: Throwable) {
            AudioManager.AUDIOFOCUS_REQUEST_FAILED
        }
        ttsFocusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonTtsFocus() {
        if (!ttsFocusHeld) return
        try {
            audioManager?.abandonAudioFocusRequest(ttsFocusRequest)
        } catch (_: Throwable) {
        }
        ttsFocusHeld = false
    }

    private fun requestMicFocus() {
        if (micFocusHeld) return
        val manager = audioManager ?: return
        val result = try {
            manager.requestAudioFocus(micFocusRequest)
        } catch (_: Throwable) {
            AudioManager.AUDIOFOCUS_REQUEST_FAILED
        }
        micFocusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        Log.d(VOICE_TAG, "Requested exclusive mic audio focus: granted=$micFocusHeld")
    }

    private fun abandonMicFocus() {
        if (!micFocusHeld) return
        try {
            audioManager?.abandonAudioFocusRequest(micFocusRequest)
        } catch (_: Throwable) {
        }
        micFocusHeld = false
        Log.d(VOICE_TAG, "Abandoned mic audio focus")
    }

    fun shutdown() {
        stopListeningInternal(notifyIdle = false)
        pendingBeforeInit.clear()
        utteranceQueue.clear()
        activeUtteranceId = null
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Throwable) {
        }
        tts = null
        ttsReady = false
        abandonTtsFocus()
        abandonMicFocus()
    }
}
