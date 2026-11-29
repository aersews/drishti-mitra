package org.drishtimitra.app.domain

import java.util.Locale

/**
 * All user-facing speech and text. The app deliberately uses a small number of
 * complete sentences instead of exposing detector jargon ("confidence 0.62",
 * "frame 4 of 5", class names for 80 unrelated objects).
 *
 * Safety rule: no phrase may claim that a path is clear, safe, or free of
 * obstacles. The app also cannot detect steps, stairs, drop-offs, drains, or
 * heights, so those limitations are stated explicitly in the safety copy.
 */
object PhraseBook {

    val privacy = SpokenText(
        hi = "दृष्टि मित्र आपके कैमरे की तस्वीरें फ़ोन पर ही प्रोसेस करता है। कोई फ़ोटो या वीडियो सेव नहीं होती। ऐप के पास इंटरनेट की अनुमति नहीं है। माइक्रोफ़ोन सिर्फ़ तब चलता है जब आप बोलें बटन दबाते हैं, और आवाज़ सेव नहीं होती। फ़ोन की आवाज़ पहचान और बोलने की सेवा अलग सिस्टम सेवा है; ऑफ़लाइन पैक न हो तो वह इंटरनेट का उपयोग कर सकती है।",
        en = "Drishti Mitra processes camera frames on your phone. No photos or videos are saved. The app has no internet permission. The microphone is used only when you tap Voice, and audio is not saved. The phone's speech recognition and text-to-speech services are separate system services; without an offline language pack they may use the internet."
    )

    val safety = SpokenText(
        hi = "ध्यान दें। यह ऐप सीढ़ियाँ, गड्ढे, खुले नाले, गीला फर्श, या ऊँचाई नहीं पहचान सकता। यह छड़ी की जगह नहीं है। चलते समय हमेशा अपनी छड़ी का उपयोग करें।",
        en = "Important. This app cannot detect steps, stairs, drop-offs, open drains, wet floors, or height. It is not a replacement for a cane. Always use your cane when walking."
    )

    val howTo = SpokenText(
        hi = "फ़ोन को सीने के पास सीधा पकड़ें। बड़ा पीला बटन दबाएँ। ऐप सामने की सबसे ज़रूरी चीज़ें बताएगा। आवाज़ से पूछने के लिए बोलें बटन दबाएँ।",
        en = "Hold the phone upright near your chest. Tap the big yellow button. The app will describe the most important things ahead. To ask by voice, tap Voice."
    )

    val onboarding = SpokenText(
        hi = "दृष्टि मित्र में आपका स्वागत है। " + privacy.hi + " " + safety.hi + " " + howTo.hi,
        en = "Welcome to Drishti Mitra. " + privacy.en + " " + safety.en + " " + howTo.en
    )

    val safetyShort = SpokenText(
        hi = "सीढ़ियाँ और गड्ढे नहीं दिखते। छड़ी का प्रयोग करें।",
        en = "Steps and drop-offs are not detected. Use your cane."
    )

    val empty = SpokenText(
        hi = "सामने कोई वस्तु नहीं दिखी। सीढ़ियाँ या गड्ढे नहीं दिख सकते। छड़ी का उपयोग करें।",
        en = "No object detected ahead. I cannot detect steps or drop-offs. Use your cane."
    )

    val ready = SpokenText(
        hi = "दृष्टि मित्र तैयार है। फ़ोन सामने रखें। बड़ा पीला बटन दबाएँ।",
        en = "Drishti Mitra is ready. Point the phone ahead. Tap the big yellow button."
    )

    val modelLoading = SpokenText(
        hi = "कैमरा तैयार हो रहा है। कृपया एक क्षण रुकें।",
        en = "The camera is getting ready. Please wait a moment."
    )

    val modelError = SpokenText(
        hi = "ऑब्जेक्ट डिटेक्टर लोड नहीं हुआ। ऐप को बंद करके फिर खोलें।",
        en = "The object detector could not load. Close and reopen the app."
    )

    val cameraPermission = SpokenText(
        hi = "कैमरा अनुमति चाहिए। फ़ोन की सेटिंग्स में कैमरा चालू करें।",
        en = "Camera permission is needed. Turn on camera access in phone Settings."
    )

    val cameraError = SpokenText(
        hi = "कैमरा शुरू नहीं हो सका। ऐप को बंद करके फिर खोलें।",
        en = "The camera could not start. Close and reopen the app."
    )

    val listening = SpokenText(
        hi = "सुन रहा हूँ। बोलिए।",
        en = "Listening. Please speak."
    )

    val micPermission = SpokenText(
        hi = "आवाज़ के लिए माइक्रोफ़ोन अनुमति चाहिए। बड़ा पीला बटन दबाएँ।",
        en = "Microphone permission is needed for voice. Use the big yellow button."
    )

    val micPrompt = SpokenText(
        hi = "आवाज़ से पूछने के लिए माइक्रोफ़ोन की अनुमति दें।",
        en = "Allow microphone access to ask by voice."
    )

    val micUnavailable = SpokenText(
        hi = "इस फ़ोन पर आवाज़ पहचान उपलब्ध नहीं है। बड़ा पीला बटन दबाएँ।",
        en = "Voice recognition is not available on this phone. Use the big yellow button."
    )

    val micError = SpokenText(
        hi = "आवाज़ नहीं सुनाई दी। बड़ा पीला बटन दबाएँ।",
        en = "I did not hear that. Use the big yellow button."
    )

    val notUnderstood = SpokenText(
        hi = "समझ नहीं आया। बड़ा पीला बटन दबाएँ।",
        en = "I did not understand. Use the big yellow button."
    )

    val languageChangedHi = SpokenText(
        hi = "भाषा अब हिन्दी है।",
        en = "Language is now Hindi."
    )

    val languageChangedEn = SpokenText(
        hi = "भाषा अब अंग्रेज़ी है।",
        en = "Language is now English."
    )

    val hindiVoiceMissing = SpokenText(
        hi = "फ़ोन में हिन्दी की आवाज़ नहीं है। ऐप अंग्रेज़ी में बोलेगा।",
        en = "Hindi speech is not installed on this phone. The app will speak English."
    )

    // UI labels (shown on screen as well as spoken by TalkBack).
    val describeButton = SpokenText("आस-पास बताएँ", "Describe around me")
    val describeSubtitle = SpokenText(
        "सामने की सबसे ज़रूरी चीज़ें सुनें",
        "Hear the most important things ahead"
    )
    val voiceButton = SpokenText("बोलें", "Voice")
    val settings = SpokenText("सेटिंग्स", "Settings")
    val repeat = SpokenText("फिर से सुनें", "Listen again")
    val start = SpokenText("समझ गया, शुरू करें", "I understand, start")
    val back = SpokenText("वापस", "Back")
    val close = SpokenText("बंद करें", "Close")
    val languageLabel = SpokenText("भाषा", "Language")
    val speedLabel = SpokenText("आवाज़ की गति", "Speech speed")
    val autoAlertsLabel = SpokenText("पास की चीज़ों की चेतावनी", "Warn about close objects")
    val vibrationLabel = SpokenText("कंपन", "Vibration")
    val replayTutorial = SpokenText("ट्यूटोरियल फिर से देखें", "Replay tutorial")
    val safetyLimits = SpokenText("सुरक्षा सीमाएँ", "Safety limits")
    val about = SpokenText("ऐप के बारे में", "About")
    val openSettings = SpokenText("फ़ोन सेटिंग्स खोलें", "Open phone Settings")
    val speechSettings = SpokenText("आवाज़ सेटिंग्स", "Speech settings")
    val tryAgain = SpokenText("फिर कोशिश करें", "Try again")
    val cameraReadyStatus = SpokenText("कैमरा तैयार", "Camera ready")
    val cameraLoadingStatus = SpokenText("कैमरा तैयार हो रहा है", "Camera loading")
    val cameraPermissionStatus = SpokenText("कैमरा अनुमति चाहिए", "Camera permission needed")
    val cameraErrorStatus = SpokenText("कैमरा उपलब्ध नहीं", "Camera unavailable")
    val modelErrorStatus = SpokenText("मॉडल उपलब्ध नहीं", "Model unavailable")
    val offline = SpokenText("ऑफ़लाइन", "Offline")
    val detected = SpokenText("पहचाना", "Detected")

    // Debug-only evaluation harness labels (Hindi + English, never shown in release builds).
    val debugEvalTitle = SpokenText("डिबग मूल्यांकन", "Debug evaluation")
    val debugEvalRun = SpokenText("मूल्यांकन चलाएँ", "Run evaluation")
    val debugEvalRunning = SpokenText("मूल्यांकन चल रहा है...", "Running evaluation...")
    val debugEvalNoImages = SpokenText(
        "फ़ोल्डर में कोई लेबल वाली तस्वीर नहीं मिली। कोई कृत्रिम संख्या नहीं दिखाई गई है।",
        "No labelled images found in folder. No synthetic numbers are shown."
    )

    fun debugEvalSummary(evaluatedImages: Int, avgLatencyMs: Long): SpokenText =
        if (evaluatedImages <= 0) {
            debugEvalNoImages
        } else {
            SpokenText(
                hi = "मूल्यांकन पूरा हुआ। $evaluatedImages तस्वीरें जाँची गईं। औसत समय $avgLatencyMs मिलीसेकंड।",
                en = "Evaluation complete. $evaluatedImages images evaluated. Average latency $avgLatencyMs milliseconds."
            )
        }

    fun describe(objects: List<TrackedObject>): SpokenText {
        val visible = objects
            .filter { it.confidence >= DetectionPolicy.MIN_CONFIDENCE }
            .distinctBy { it.kind }
            .sortedWith(
                compareByDescending<TrackedObject> { it.isPathObstacle }
                    .thenByDescending { it.distance.urgency }
                    .thenByDescending { it.kind.priority }
                    .thenByDescending { it.confidence }
            )
            .take(3)

        if (visible.isEmpty()) return empty

        val hi = visible.map { clause(it, AppLanguage.HINDI) }.joinToString(" ") +
            " सावधानी से चलें और छड़ी का उपयोग करें।"
        val en = visible.map { clause(it, AppLanguage.ENGLISH) }.joinToString(" ") +
            " Move carefully and use your cane."
        return SpokenText(hi, en)
    }

    fun alert(objects: TrackedObject): SpokenText {
        val hiLabel = objects.kind.labelHi
        val enLabel = objects.kind.labelEn
        if (objects.isPathObstacle) {
            val hi = when (objects.distance) {
                DistanceBand.VERY_CLOSE -> "रुकें। सामने $hiLabel बहुत पास है।"
                DistanceBand.CLOSE -> "सामने $hiLabel पास है।"
                DistanceBand.NEARBY -> "सामने $hiLabel है।"
                DistanceBand.FAR -> clause(objects, AppLanguage.HINDI)
            }
            val en = when (objects.distance) {
                DistanceBand.VERY_CLOSE -> "Stop. $enLabel very close ahead."
                DistanceBand.CLOSE -> "$enLabel close ahead."
                DistanceBand.NEARBY -> "$enLabel ahead."
                DistanceBand.FAR -> clause(objects, AppLanguage.ENGLISH)
            }
            return SpokenText(hi, en)
        }
        return SpokenText(
            clause(objects, AppLanguage.HINDI),
            clause(objects, AppLanguage.ENGLISH)
        )
    }

    fun clause(obj: TrackedObject, language: AppLanguage): String {
        val label = obj.kind.label(language)
        val direction = obj.direction.label(language)
        val hiddenByUncertainty = obj.confidence < 0.55f
        return if (language == AppLanguage.HINDI) {
            if (hiddenByUncertainty) {
                "शायद $label $direction है।"
            } else {
                "$label $direction ${obj.distance.labelHi} है।"
            }
        } else {
            if (hiddenByUncertainty) {
                "Possible $label $direction."
            } else {
                "$label $direction, ${obj.distance.labelEn}."
            }
        }
    }

    fun languageConfirmation(language: AppLanguage): SpokenText =
        if (language == AppLanguage.HINDI) languageChangedHi else languageChangedEn

    fun speedConfirmation(speed: SpeechSpeed, language: AppLanguage): String =
        if (language == AppLanguage.HINDI) {
            "आवाज़ की गति ${speed.labelHi} है।"
        } else {
            "Speech speed is ${speed.labelEn.lowercase(Locale.ROOT)}."
        }

    fun isDescribeCommand(transcript: String): Boolean {
        val text = transcript.trim().lowercase(Locale.ROOT)
        if (text.isEmpty()) return false
        val triggers = listOf(
            "around me", "around", "describe", "what is ahead", "what's ahead",
            "aas-paas", "aas paas", "aaspas", "mere aas", "samne kya",
            "आस-पास", "आस पास", "मेरे आस", "सामने क्या", "बताओ", "बताएं", "बताइए"
        )
        return triggers.any { text.contains(it) }
    }
}
