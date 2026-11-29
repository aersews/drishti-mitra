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

    // Phase 2: On-device scene explanation and explicit model setup strings (Hindi + English).
    val sceneExplainingPausedAlerts = SpokenText(
        hi = "दृश्य समझ रहे हैं। स्वचालित चेतावनी रुकी है। रोकने के लिए स्क्रीन छुएँ।",
        en = "Analyzing scene. Automatic alerts paused. Tap screen to cancel."
    )

    val sceneModelNotInstalled = SpokenText(
        hi = "दृश्य विवरण मॉडल अभी इंस्टॉल नहीं है। सेटिंग्स में जाकर मॉडल इंस्टॉल करें।",
        en = "The scene explanation model is not installed yet. Install the model in Settings."
    )

    val sceneLowMemoryFallback = SpokenText(
        hi = "इस फ़ोन में बड़े दृश्य मॉडल के लिए पर्याप्त मेमोरी नहीं है। डिटेक्टर का संक्षिप्त विवरण सुनें।",
        en = "This phone does not have enough memory for the scene model. Hearing short detector summary instead."
    )

    val sceneErrorFallback = SpokenText(
        hi = "दृश्य विवरण पूरा नहीं हो सका। डिटेक्टर का संक्षिप्त विवरण सुनें।",
        en = "Scene explanation could not complete. Hearing short detector summary instead."
    )

    val sceneNoFrame = SpokenText(
        hi = "कैमरा फ़्रेम अभी उपलब्ध नहीं है। एक क्षण बाद फिर कोशिश करें।",
        en = "No camera frame is ready yet. Try again in a moment."
    )

    val sceneCancelled = SpokenText(
        hi = "विवरण रोका गया।",
        en = "Description stopped."
    )

    val sceneUnsure = SpokenText(
        hi = "मुझे पक्का नहीं पता। सावधानी से चलें और छड़ी का उपयोग करें।",
        en = "I'm not sure. Move carefully and use your cane."
    )

    val sceneStopButton = SpokenText(
        hi = "विवरण रोकें",
        en = "Stop description"
    )

    val sceneStopSubtitle = SpokenText(
        hi = "चल रहा दृश्य विवरण रोकने के लिए दबाएँ",
        en = "Tap to cancel active scene explanation"
    )

    val sceneLongPressHint = SpokenText(
        hi = "विस्तृत दृश्य सुनने के लिए स्क्रीन को दबाए रखें",
        en = "Long-press anywhere on screen for detailed scene explanation"
    )

    val sceneModelSectionTitle = SpokenText(
        hi = "दृश्य विवरण मॉडल (Gemma 4 E2B)",
        en = "Scene explanation model (Gemma 4 E2B)"
    )

    val sceneModelConsentNotice = SpokenText(
        hi = "यह 2.58 जीबी का अपाचे-2.0 मॉडल एक बार डाउनलोड होता है। दृष्टि मित्र में इंटरनेट अनुमति नहीं है; डाउनलोड फ़ोन के ब्राउज़र से होगा और फिर आप फ़ाइल चुनकर इंस्टॉल कर सकते हैं।",
        en = "This 2.58 GB Apache-2.0 model is a one-time download. Drishti Mitra has no internet permission; download it in your browser, then select the file to install."
    )

    val sceneModelConsentButton = SpokenText(
        hi = "एक बार मॉडल सेटअप चालू करें",
        en = "Enable one-time model setup"
    )

    val sceneModelDownloadBrowserButton = SpokenText(
        hi = "1. ब्राउज़र में मॉडल डाउनलोड खोलें",
        en = "1. Open model download in browser"
    )

    val sceneModelImportFileButton = SpokenText(
        hi = "2. डाउनलोड की गई .litertlm फ़ाइल चुनें",
        en = "2. Select downloaded .litertlm file"
    )

    val sceneModelImporting = SpokenText(
        hi = "मॉडल फ़ाइल जाँची और कॉपी की जा रही है...",
        en = "Verifying and copying model file..."
    )

    val sceneModelInstalledReady = SpokenText(
        hi = "दृश्य मॉडल इंस्टॉल और तैयार है।",
        en = "Scene model is installed and ready."
    )

    val sceneModelNotInstalledLabel = SpokenText(
        hi = "मॉडल अभी इंस्टॉल नहीं है",
        en = "Model not installed yet"
    )

    val sceneModelImportFailed = SpokenText(
        hi = "मॉडल फ़ाइल इंस्टॉल नहीं हो सकी।",
        en = "Could not install the model file."
    )

    // Phase 3: On-device text reading (OCR) strings (Hindi + English).
    val readTextButton = SpokenText(
        hi = "पढ़ें",
        en = "Read"
    )

    val readTextNoText = SpokenText(
        hi = "कोई लिखावट नहीं दिखी। फ़ोन को लिखावट की तरफ़ सीधा रखें।",
        en = "No text detected. Point the phone toward the text."
    )

    val readTextBlurry = SpokenText(
        hi = "लिखावट धुँधली है। फ़ोन को स्थिर रखें या थोड़ा पीछे करें।",
        en = "Text is blurry. Hold the phone steady or move it slightly back."
    )

    val readTextCutOffLeft = SpokenText(
        hi = "लिखावट बाईं तरफ़ से कटी है। फ़ोन को थोड़ा बाएँ या पीछे करें।",
        en = "Text is cut off on the left. Move the phone slightly left or back."
    )

    val readTextCutOffRight = SpokenText(
        hi = "लिखावट दाईं तरफ़ से कटी है। फ़ोन को थोड़ा दाएँ या पीछे करें।",
        en = "Text is cut off on the right. Move the phone slightly right or back."
    )

    val readTextCutOffTop = SpokenText(
        hi = "लिखावट ऊपर से कटी है। फ़ोन को थोड़ा ऊपर या पीछे करें।",
        en = "Text is cut off at the top. Move the phone slightly up or back."
    )

    val readTextCutOffBottom = SpokenText(
        hi = "लिखावट नीचे से कटी है। फ़ोन को थोड़ा नीचे या पीछे करें।",
        en = "Text is cut off at the bottom. Move the phone slightly down or back."
    )

    val readTextCutOffMultiple = SpokenText(
        hi = "लिखावट किनारों से कटी है। पूरी लिखावट देखने के लिए फ़ोन को थोड़ा पीछे करें।",
        en = "Text is cut off at the edges. Move the phone slightly back to fit all the text."
    )

    val readTextError = SpokenText(
        hi = "लिखावट पढ़ी नहीं जा सकी। फिर कोशिश करें।",
        en = "Could not read the text. Please try again."
    )

    fun readTextCutOffGuidance(edges: Set<org.drishtimitra.app.vision.CutOffEdge>): SpokenText {
        if (edges.isEmpty()) return readTextCutOffMultiple
        if (edges.size > 1) return readTextCutOffMultiple
        return when (edges.first()) {
            org.drishtimitra.app.vision.CutOffEdge.LEFT -> readTextCutOffLeft
            org.drishtimitra.app.vision.CutOffEdge.RIGHT -> readTextCutOffRight
            org.drishtimitra.app.vision.CutOffEdge.TOP -> readTextCutOffTop
            org.drishtimitra.app.vision.CutOffEdge.BOTTOM -> readTextCutOffBottom
        }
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

    fun isReadTextCommand(transcript: String): Boolean {
        val text = transcript.trim().lowercase(Locale.ROOT)
        if (text.isEmpty()) return false
        val triggers = listOf(
            "read", "read text", "read this", "what does it say", "what is written",
            "padho", "padhen", "padhiye", "padh kar", "padh ke", "kya likha", "likha hai",
            "पढ़ो", "पढ़ें", "पढ़िए", "पढ़कर", "पढ़ के", "क्या लिखा", "लिखा है", "लिखावट"
        )
        return triggers.any { text.contains(it) }
    }
}
