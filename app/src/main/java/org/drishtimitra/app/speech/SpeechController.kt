package org.drishtimitra.app.speech

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.SpeechSpeed
import org.drishtimitra.app.domain.SpokenText
import java.util.ArrayDeque
import java.util.Locale

/**
 * One place for speech output and voice input.
 *
 * It fixes several issues that are easy to miss in an assistive app:
 * - uses accessibility audio attributes and audio focus so speech is audible
 *   over media and does not fight with TalkBack;
 * - chooses English if the phone has no Hindi voice instead of silently
 *   failing;
 * - queues phrases until TTS is initialized;
 * - uses an explicit sequential utterance queue (`utteranceQueue`) so multi-language
 *   utterances (e.g. mixed Hindi Devanagari and English Latin OCR lines or names)
 *   only call `engine.setLanguage(...)` after the previous utterance has completed
 *   in `UtteranceProgressListener.onDone`, never mutating the TTS locale of an
 *   in-flight utterance;
 * - does not claim a phrase was spoken if the engine rejected it;
 * - does not auto-describe on a microphone error. The big button is always
 *   available, and unexpected speech is confusing.
 */
class SpeechController(
    context: Context,
    private val listener: Listener
) : TextToSpeech.OnInitListener {

    interface Listener {
        fun onTtsReady(available: Boolean, hindiAvailable: Boolean, effectiveLanguage: AppLanguage)
        fun onSpeakingChanged(speaking: Boolean)
        fun onListeningChanged(listening: Boolean)
        fun onTranscript(text: String)
        fun onVoiceError(errorCode: Int)
    }

    companion object {
        const val ERROR_RECOGNIZER_UNAVAILABLE = -100
        private const val TAG = "DrishtiSpeech"
        private val HINDI = Locale.forLanguageTag("hi-IN")
        private val ENGLISH = Locale.forLanguageTag("en-IN")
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
    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS ||
            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
        ) {
            focusHeld = false
            utteranceQueue.clear()
            activeUtteranceId = null
            try {
                tts?.stop()
            } catch (_: Throwable) {
            }
            setSpeaking(false)
        }
    }
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(audioAttributes)
        .setOnAudioFocusChangeListener(focusChangeListener)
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
    private var focusHeld = false
    private var utteranceSeq = 0

    private var recognizer: SpeechRecognizer? = null
    private var listening = false

    init {
        try {
            tts = TextToSpeech(appContext, this)
        } catch (t: Throwable) {
            Log.e(TAG, "TTS constructor failed", t)
            listener.onTtsReady(false, false, AppLanguage.ENGLISH)
        }
    }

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
     * Sequentially queues or flushes a single sentence (from the on-device scene explainer,
     * text reader, or known-person registration flow) in its target [language]
     * ([AppLanguage.HINDI] for Devanagari, [AppLanguage.ENGLISH] for Latin).
     *
     * Unlike calling `engine.setLanguage(...)` immediately before `QUEUE_ADD`, this
     * controller maintains an explicit sequential queue and applies [language] only when
     * the previous utterance finishes in [onUtteranceFinished].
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
            utteranceQueue.clear()
            activeUtteranceId = null
            try {
                tts?.stop()
            } catch (_: Throwable) {
            }
            abandonFocus()
            setSpeaking(false)
        }
    }

    /**
     * Plays a short, immediate accessibility earcon tone upon long-pressing for scene explanation.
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
        requestFocus()
        engine.setSpeechRate(speed.rate)
        val result = engine.setLanguage(if (language == AppLanguage.HINDI) HINDI else ENGLISH)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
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
                abandonFocus()
                setSpeaking(false)
            }
        } else {
            setSpeaking(true)
        }
    }

    private fun onUtteranceFinished(utteranceId: String?, interrupted: Boolean) {
        mainHandler.post {
            if (utteranceId != null && activeUtteranceId != null && utteranceId != activeUtteranceId) {
                // Ignore completion callbacks from an earlier flushed utterance.
                return@post
            }
            activeUtteranceId = null
            if (interrupted) {
                utteranceQueue.clear()
                setSpeaking(false)
                return@post
            }
            val engine = tts
            if (ttsReady && engine != null && utteranceQueue.isNotEmpty()) {
                val next = utteranceQueue.removeFirst()
                dispatchSingleUtterance(engine, next.text, next.language)
            } else {
                setSpeaking(false)
            }
        }
    }

    fun startListening(language: AppLanguage) {
        mainHandler.post {
            stopListeningInternal()
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                listener.onVoiceError(ERROR_RECOGNIZER_UNAVAILABLE)
                return@post
            }
            try {
                val speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
                recognizer = speechRecognizer
                speechRecognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = setListening(true)
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit

                    override fun onError(error: Int) {
                        finishListening()
                        listener.onVoiceError(error)
                    }

                    override fun onResults(results: Bundle?) {
                        val text = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                        finishListening()
                        if (text.isBlank()) {
                            listener.onVoiceError(SpeechRecognizer.ERROR_NO_MATCH)
                        } else {
                            listener.onTranscript(text)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.tag)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                }
                speechRecognizer.startListening(intent)
                setListening(true)
            } catch (t: Throwable) {
                Log.w(TAG, "Could not start speech recognition", t)
                finishListening()
                listener.onVoiceError(ERROR_RECOGNIZER_UNAVAILABLE)
            }
        }
    }

    fun stopListening() {
        mainHandler.post { stopListeningInternal() }
    }

    private fun stopListeningInternal() {
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Throwable) {
        }
        recognizer = null
        setListening(false)
    }

    private fun finishListening() {
        try {
            recognizer?.destroy()
        } catch (_: Throwable) {
        }
        recognizer = null
        setListening(false)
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
            if (!value) abandonFocus()
        }
    }

    private fun setListening(value: Boolean) {
        if (listening != value) {
            listening = value
            listener.onListeningChanged(value)
        }
    }

    private fun requestFocus() {
        if (focusHeld) return
        val result = try {
            audioManager.requestAudioFocus(focusRequest)
        } catch (_: Throwable) {
            AudioManager.AUDIOFOCUS_REQUEST_FAILED
        }
        focusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        if (!focusHeld) return
        try {
            audioManager.abandonAudioFocusRequest(focusRequest)
        } catch (_: Throwable) {
        }
        focusHeld = false
    }

    fun shutdown() {
        stopListeningInternal()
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
        abandonFocus()
    }
}
