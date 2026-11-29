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

    val voiceErrNoMatch = SpokenText(
        hi = "आवाज़ समझ नहीं आई। बोलें बटन या वॉल्यूम-अप दबाकर फिर बोलें।",
        en = "No matching command heard. Press Voice or Volume Up to try again."
    )

    val voiceErrTimeout = SpokenText(
        hi = "कोई आवाज़ नहीं सुनाई दी। जब तैयार हों तब बोलें दबाएँ।",
        en = "No speech heard. Press Voice when ready."
    )

    val voiceErrBusy = SpokenText(
        hi = "आवाज़ सेवा व्यस्त थी और रीसेट कर दी गई है। फिर कोशिश करें।",
        en = "Voice service was busy and has been reset. Please try again."
    )

    val voiceErrNetworkOrOfflinePack = SpokenText(
        hi = "ऑफ़लाइन आवाज़ पैक उपलब्ध नहीं है। फ़ोन सेटिंग्स में हिन्दी या अंग्रेज़ी ऑफ़लाइन आवाज़ डाउनलोड करें।",
        en = "Offline voice pack is missing. Download offline Hindi or English speech in phone Settings."
    )

    val voiceErrAudio = SpokenText(
        hi = "माइक्रोफ़ोन ऑडियो त्रुटि हुई। फिर कोशिश करें।",
        en = "Microphone audio error. Please try again."
    )

    val voiceErrService = SpokenText(
        hi = "आवाज़ पहचान सेवा रीसेट की गई है। फिर कोशिश करें।",
        en = "Voice recognition service was reset. Please try again."
    )

    fun micLanguagePackMissing(language: AppLanguage): SpokenText =
        if (language == AppLanguage.HINDI) {
            SpokenText(
                hi = "फ़ोन में हिन्दी आवाज़ पहचान पैक इंस्टॉल नहीं है। आवाज़ सेटिंग्स में हिन्दी ऑफ़लाइन पैक डाउनलोड करें।",
                en = "Hindi voice recognition pack is not installed on this phone. Download the offline Hindi pack in Speech settings."
            )
        } else {
            SpokenText(
                hi = "फ़ोन में अंग्रेज़ी आवाज़ पहचान पैक इंस्टॉल नहीं है। आवाज़ सेटिंग्स में ऑफ़लाइन पैक डाउनलोड करें।",
                en = "English voice recognition pack is not installed on this phone. Download the offline English pack in Speech settings."
            )
        }

    val detectorModelLabel = SpokenText(
        hi = "ऑब्जेक्ट डिटेक्टर मॉडल",
        en = "Object detector model"
    )

    val modelSwitchedToEfficientDet = SpokenText(
        hi = "डिटेक्टर बदला गया: EfficientDet-Lite2 चालू है।",
        en = "Detector switched: EfficientDet-Lite2 is active."
    )

    val modelSwitchedToYolo26n = SpokenText(
        hi = "डिटेक्टर बदला गया: YOLO26n चालू है।",
        en = "Detector switched: YOLO26n is active."
    )

    val yolo26AgplLicenseWarning = SpokenText(
        hi = "लाइसेंस चेतावनी: Ultralytics YOLO26n AGPL-3.0 के अंतर्गत है। किसी भी व्यावसायिक या क्लोज़्ड-सोर्स रिलीज़ से पहले इस मॉडल को हटाया जाना चाहिए।",
        en = "License warning: Ultralytics YOLO26n is licensed under AGPL-3.0 unless a commercial license is used. This model must be removed before any commercial or closed-source release."
    )

    val modelSwitchedToFastDetector = modelSwitchedToEfficientDet

    val modelSwitchedToSceneVlm = SpokenText(
        hi = "मॉडल बदला गया: विस्तृत दृश्य मॉडल (Gemma 4 E2B) चालू है।",
        en = "Model switched: Detailed scene model (Gemma 4 E2B) is active."
    )

    val modelSwitchSceneVlmNotInstalled = SpokenText(
        hi = "तेज़ ऑब्जेक्ट डिटेक्टर चालू है। विस्तृत दृश्य मॉडल (Gemma 4 E2B) अभी इंस्टॉल नहीं है; सेटिंग्स में इंस्टॉल करें।",
        en = "Fast object detector is active. The detailed scene model (Gemma 4 E2B) is not installed yet; install it in Settings."
    )

    val voiceDebugButton = SpokenText("आवाज़ डिबग (Voice Debug)", "Voice debug")
    val voiceDebugTitle = SpokenText("आवाज़ पहचान डिबग", "Voice recognition debug")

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
    val debugEvalRun = SpokenText("दोनों डिटेक्टर मॉडल का मूल्यांकन चलाएँ", "Run evaluation for both models")
    val debugEvalRunning = SpokenText("मूल्यांकन चल रहा है...", "Running evaluation...")
    val debugEvalNoImages = SpokenText(
        "फ़ोल्डर में कोई लेबल वाली तस्वीर नहीं मिली। कोई कृत्रिम संख्या नहीं दिखाई गई है।",
        "No labelled images found in folder. No synthetic numbers are shown."
    )

    val debugFaceEvalTitle = SpokenText("चेहरा मूल्यांकन (FAR / FRR)", "Face evaluation (FAR / FRR)")
    val debugFaceEvalRun = SpokenText("चेहरा मूल्यांकन चलाएँ", "Run face evaluation")
    val debugFaceEvalNoImages = SpokenText(
        "चेहरा परीक्षण फ़ोल्डर (enrolled/ और probes/) में कोई तस्वीर नहीं मिली।",
        "No face test photos found in enrolled/ and probes/ folders."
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

    fun debugDualEvalSummary(
        evaluatedImages: Int,
        efficientDetAvgMs: Long,
        yolo26AvgMs: Long
    ): SpokenText = SpokenText(
        hi = "दोनों मॉडल का मूल्यांकन पूरा हुआ। $evaluatedImages तस्वीरें। EfficientDet औसत $efficientDetAvgMs मिलीसेकंड, YOLO26n औसत $yolo26AvgMs मिलीसेकंड।",
        en = "Both models evaluated on $evaluatedImages images. EfficientDet average latency $efficientDetAvgMs milliseconds, YOLO26n average latency $yolo26AvgMs milliseconds."
    )

    fun debugFaceEvalSummary(probes: Int): SpokenText =
        if (probes <= 0) {
            debugFaceEvalNoImages
        } else {
            SpokenText(
                hi = "चेहरा मूल्यांकन पूरा हुआ। $probes परीक्षण तस्वीरें जाँची गईं।",
                en = "Face evaluation complete. $probes probe images evaluated."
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

    // Scene explanation diagnostic stage spoken messages (Hindi + English)
    fun sceneStageModelPresent(sizeMb: Long): SpokenText = SpokenText(
        hi = "मॉडल फ़ाइल मौजूद है, $sizeMb मेगाबाइट।",
        en = "Model file present, $sizeMb megabytes."
    )

    fun sceneStageModelLoaded(loadTimeMs: Long): SpokenText = SpokenText(
        hi = "मॉडल $loadTimeMs मिलीसेकंड में लोड हुआ।",
        en = "Model loaded in $loadTimeMs milliseconds."
    )

    fun sceneStageModelLoadFailed(reason: String): SpokenText = SpokenText(
        hi = if (reason.isBlank()) {
            "दृश्य मॉडल लोड नहीं हो सका। फ़ाइल या मेमोरी जाँचें।"
        } else {
            "दृश्य मॉडल लोड नहीं हो सका। $reason"
        },
        en = if (reason.isBlank()) {
            "Scene model failed to load. Check the model file or device memory."
        } else {
            "Scene model failed to load. $reason"
        }
    )

    val sceneStageFrameCaptured = SpokenText(
        hi = "फ़्रेम लिया गया।",
        en = "Frame captured."
    )

    val sceneStageInferenceStarted = SpokenText(
        hi = "मॉडल विश्लेषण शुरू हुआ।",
        en = "Inference started."
    )

    fun sceneStageFirstToken(ttftMs: Long): SpokenText = SpokenText(
        hi = "पहला टोकन $ttftMs मिलीसेकंड में मिला।",
        en = "First token in $ttftMs milliseconds."
    )

    val sceneStageFinished = SpokenText(
        hi = "दृश्य विवरण पूरा हुआ।",
        en = "Scene explanation finished."
    )

    fun sceneStageTimeout(timeoutSec: Long): SpokenText = SpokenText(
        hi = "$timeoutSec सेकंड में दृश्य विवरण का समय समाप्त हुआ।",
        en = "Scene explanation timed out after $timeoutSec seconds."
    )

    fun sceneStageError(reason: String): SpokenText = SpokenText(
        hi = if (reason.isBlank()) {
            "दृश्य विवरण में त्रुटि आई।"
        } else {
            "दृश्य विवरण में त्रुटि: $reason"
        },
        en = if (reason.isBlank()) {
            "Scene explanation encountered an error."
        } else {
            "Scene explanation error: $reason"
        }
    )

    val sceneDebugButton = SpokenText(
        hi = "दृश्य डीबग (Scene VLM Debug)",
        en = "Scene Explanation Debug"
    )

    val sceneDebugTitle = SpokenText(
        hi = "दृश्य विवरण डीबग",
        en = "Scene Explanation Debug"
    )

    val sceneModelSectionTitle = SpokenText(
        hi = "दृश्य विवरण मॉडल (SmolVLM2 / Gemma 4)",
        en = "Scene explanation model (SmolVLM2 / Gemma 4)"
    )

    val sceneModelConsentNotice = SpokenText(
        hi = "दृष्टि मित्र में इंटरनेट अनुमति नहीं है; चुना गया अपाचे-2.0 मॉडल फ़ोन के ब्राउज़र से एक बार डाउनलोड करें, फिर फ़ाइल चुनकर इंस्टॉल करें। 8 GB RAM फ़ोन (जैसे Samsung F15) के लिए छोटा SmolVLM2-500M (~363 MB) अनुशंसित है।",
        en = "Drishti Mitra has no internet permission; download the selected Apache-2.0 model once in your browser, then select the file to install. For 8 GB RAM phones (like Samsung F15), the compact SmolVLM2-500M (~363 MB) is recommended."
    )

    val sceneVlmAutoReleaseLabel = SpokenText(
        hi = "उपयोग के बाद दृश्य मॉडल मेमोरी तुरंत खाली करें (8 GB RAM के लिए)",
        en = "Release scene model memory after use (recommended for 8 GB RAM)"
    )

    fun sceneVlmLowRamWarning(totalRamGb: Long): SpokenText = SpokenText(
        hi = "चेतावनी: इस फ़ोन में कुल ~${totalRamGb} GB RAM है। 2.58 GB Gemma 4 E2B से ऐप बंद हो सकता है; स्थिर चलने के लिए SmolVLM2-500M (~363 MB) चुनें।",
        en = "Warning: This phone has ~${totalRamGb} GB total RAM. 2.58 GB Gemma 4 E2B can trigger out-of-memory crashes; pick SmolVLM2-500M (~363 MB) for stability."
    )

    val sceneModelDeleteButton = SpokenText(
        hi = "इंस्टॉल किया गया दृश्य मॉडल हटाएँ (स्टोरेज व RAM खाली करें)",
        en = "Remove installed scene model (free storage)"
    )

    val sceneModelDeletedConfirmation = SpokenText(
        hi = "दृश्य मॉडल फ़ाइल हटा दी गई है।",
        en = "Installed scene model removed."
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

    // Phase 4: Known People (voice-first, privacy-first face recognition) strings (Hindi + English).
    val knownPeopleSectionTitle = SpokenText(
        hi = "परिचित लोग (चेहरा पहचान)",
        en = "Known people (face recognition)"
    )

    val knownPeopleConsentNotice = SpokenText(
        hi = "परिचित लोगों की पहचान डिफ़ॉल्ट रूप से बंद है। चालू करने पर अन्य लोगों के चेहरे के कोड केवल इसी फ़ोन पर एन्क्रिप्ट करके रखे जाते हैं। कुछ भी अपलोड नहीं होता, और आप कभी भी 'सबको हटाओ' बोलकर सभी डेटा मिटा सकते हैं। यह सुविधा पहचान की पक्की पुष्टि नहीं है।",
        en = "Known people recognition is off by default. When enabled, face data of other people is stored encrypted on this phone only. Nothing is uploaded, and you can delete everyone at any time by voice. This is a convenience feature, not identity verification."
    )

    val knownPeopleReadConsentButton = SpokenText(
        hi = "चेहरा पहचान सहमति सुनें",
        en = "Hear face recognition consent"
    )

    val knownPeopleEnableButton = SpokenText(
        hi = "मैं सहमत हूँ, परिचित लोग चालू करें",
        en = "I agree, turn on Known People"
    )

    val knownPeopleDisableButton = SpokenText(
        hi = "परिचित लोग बंद करें",
        en = "Turn off Known People"
    )

    val knownPeopleEnabledConfirmation = SpokenText(
        hi = "परिचित लोगों की पहचान चालू है। बंद करने के लिए 'चेहरा पहचान बंद करो' बोलें।",
        en = "Known people recognition is now on. Say 'turn off face recognition' at any time to disable it."
    )

    val knownPeopleDisabledConfirmation = SpokenText(
        hi = "परिचित लोगों की पहचान बंद कर दी गई है।",
        en = "Known people recognition is now turned off."
    )

    val knownPeopleThumbnailsToggleLabel = SpokenText(
        hi = "देखभालकर्ता मोड के लिए छोटी फ़ोटो (64x64) सेव करें",
        en = "Save small thumbnails (64x64) for Caregiver Mode"
    )

    val continuousListeningLabel = SpokenText(
        hi = "ऐप खुलने पर लगातार सुनें (हैंड्स-फ़्री वॉइस)",
        en = "Always-on hands-free voice listening while app is open"
    )

    val passiveListeningBadge = SpokenText(
        hi = "हैंड्स-फ़्री सुनना चालू है",
        en = "Hands-free voice standby active"
    )

    val knownPeopleEmbedderPendingNotice = SpokenText(
        hi = "चेहरा डिटेक्टर तैयार है। सटीक पहचान के लिए नीचे FaceNet-512 (~90 MB, सर्वश्रेष्ठ) या MobileFaceNet (~5 MB) मॉडल डाउनलोड कर चुनें।",
        en = "Face detector is ready. Download and select FaceNet-512 (~90 MB, best accuracy) or MobileFaceNet (~5 MB) below."
    )

    val faceModelSectionTitle = SpokenText(
        hi = "चेहरा पहचान मॉडल (.tflite)",
        en = "Face recognition model (.tflite)"
    )

    val faceModelConsentNotice = SpokenText(
        hi = "ऐप बिना इंटरनेट अनुमति के काम करता है। चेहरा पहचानने के लिए आप अपने फ़ोन के ब्राउज़र से FaceNet-512 (सर्वश्रेष्ठ सटीकता) या MobileFaceNet एक बार डाउनलोड करके यहाँ फ़ाइल चुन सकते हैं। डेटा पूरी तरह इसी फ़ोन पर रहता है।",
        en = "The app uses no internet permission. To recognize faces locally, you can download FaceNet-512 (best accuracy) or MobileFaceNet once in your phone browser and select the .tflite file here. Face data never leaves this phone."
    )

    val faceModelConsentButton = SpokenText(
        hi = "मैं सहमत हूँ — चेहरा मॉडल डाउनलोड व सेटअप खोलें",
        en = "I understand — unlock face model setup"
    )

    val faceModelDownloadBrowserButton = SpokenText(
        hi = "1. ब्राउज़र में चेहरा मॉडल डाउनलोड करें",
        en = "1. Download face model in browser"
    )

    val faceModelImportFileButton = SpokenText(
        hi = "2. डाउनलोड की गई .tflite फ़ाइल चुनें",
        en = "2. Select downloaded .tflite file"
    )

    val faceModelDeleteButton = SpokenText(
        hi = "चेहरा मॉडल हटाएँ",
        en = "Delete face model"
    )

    val faceModelNotInstalledLabel = SpokenText(
        hi = "चेहरा मॉडल इंस्टॉल नहीं है (BlazeFace डिटेक्टर सक्रिय है)",
        en = "No face recognition model installed yet (BlazeFace detector ready)"
    )

    val faceModelImporting = SpokenText(
        hi = "चेहरा पहचान मॉडल इंपोर्ट हो रहा है...",
        en = "Importing face recognition model..."
    )

    val faceModelInstalledReady = SpokenText(
        hi = "चेहरा पहचान मॉडल तैयार है।",
        en = "Face recognition model installed and ready."
    )

    val faceModelImportFailed = SpokenText(
        hi = "चेहरा मॉडल इंपोर्ट नहीं हो सका। कृपया सही .tflite फ़ाइल चुनें।",
        en = "Could not import face model. Please select a valid .tflite file."
    )

    val faceModelDeletedConfirmation = SpokenText(
        hi = "चेहरा पहचान मॉडल हटा दिया गया है।",
        en = "Face recognition model deleted."
    )

    val faceEmbeddingModelMissing = SpokenText(
        hi = "चेहरा दिखा, लेकिन चेहरा पहचानने का मॉडल इंस्टॉल नहीं है। कृपया सेटिंग्स में FaceNet-512 डाउनलोड कर जोड़ें।",
        en = "Face detected, but no face recognition model is installed. Download and add FaceNet-512 in Settings."
    )

    val faceDebugButton = SpokenText(
        hi = "चेहरा पहचान डिबग (Face Debug)",
        en = "Face Pipeline Debug"
    )

    val faceDebugTitle = SpokenText(
        hi = "चेहरा पहचान डिबग",
        en = "Face Pipeline Debug"
    )

    val faceRegisterOffer = SpokenText(
        hi = "सामने कोई नया व्यक्ति है। क्या आप उनका नाम जोड़ना चाहते हैं? हाँ या नहीं बोलें।",
        en = "Someone new. Register them? Say yes or no."
    )

    val faceRegisterYesNoRetry = SpokenText(
        hi = "सुनाई नहीं दिया। क्या इनका नाम सेव करें? हाँ या नहीं बोलें।",
        en = "Didn't catch that. Save this person? Please say yes or no."
    )

    val faceRegisterCapturing = SpokenText(
        hi = "कृपया फ़ोन को एक क्षण स्थिर रखें।",
        en = "Please hold the phone steady for a moment."
    )

    val faceRegisterAskName = SpokenText(
        hi = "कृपया उनका नाम बोलें।",
        en = "Please say their name."
    )

    val faceRegisterNameRetry = SpokenText(
        hi = "नाम ठीक से सुनाई नहीं दिया। कृपया नाम फिर से बोलें या अक्षर बोलें।",
        en = "I did not catch the name. Please say the name again or spell it out."
    )

    val faceRegisterRetryOrCaregiver = SpokenText(
        hi = "नाम स्पष्ट नहीं हुआ। आप अक्षर बोल सकते हैं या देखभालकर्ता मोड में नाम टाइप कर सकते हैं।",
        en = "Could not confirm the name by voice. You can spell it out or type the name in Caregiver Mode."
    )

    val faceRegisterDeclined = SpokenText(
        hi = "ठीक है, नाम नहीं जोड़ा गया। अस्थायी डेटा मिटा दिया गया है।",
        en = "Okay, not registered. Temporary face data was discarded."
    )

    val faceRegisterSuppressedToday = SpokenText(
        hi = "ठीक है, आज किसी नए चेहरे के लिए फिर नहीं पूछूँगा।",
        en = "Okay, I will not ask to register new people again today."
    )

    val faceRegisterTimeout = SpokenText(
        hi = "10 सेकंड तक कोई जवाब नहीं मिला। समय समाप्त हुआ और अस्थायी डेटा मिटा दिया गया।",
        en = "No response for 10 seconds. Registration timed out and temporary face data was discarded."
    )

    fun faceRegisterConfirmName(name: String): SpokenText = SpokenText(
        hi = "मैंने $name सुना। क्या यह सही है? हाँ या नहीं बोलें।",
        en = "I heard $name. Is that correct? Say yes or no."
    )

    fun faceRegisteredSuccess(name: String): SpokenText = SpokenText(
        hi = "$name का नाम इस फ़ोन पर सेव कर लिया गया है।",
        en = "$name has been registered on this phone."
    )

    fun looksLikePerson(
        name: String,
        direction: Direction,
        distance: DistanceBand
    ): SpokenText = SpokenText(
        hi = "शायद $name ${direction.labelHi} ${distance.labelHi} हैं।",
        en = "Looks like $name ${direction.labelEn}, ${distance.labelEn}."
    )

    fun looksLikePeople(announcements: List<RecognizedPersonAnnouncement>): SpokenText {
        val limited = announcements.take(FaceMatchingPolicy.MAX_ANNOUNCED_FACES)
        if (limited.isEmpty()) return empty
        val hi = limited.joinToString(" ") { looksLikePerson(it.name, it.direction, it.distance).hi }
        val en = limited.joinToString(" ") { looksLikePerson(it.name, it.direction, it.distance).en }
        return SpokenText(hi, en)
    }

    fun faceForgetConfirmPrompt(name: String): SpokenText = SpokenText(
        hi = "क्या आप $name को हटाना चाहते हैं? हाँ या नहीं बोलें।",
        en = "Do you want to forget $name? Say yes or no."
    )

    fun faceForgotConfirmation(name: String): SpokenText = SpokenText(
        hi = "$name का डेटा इस फ़ोन से मिटा दिया गया है।",
        en = "$name has been forgotten and deleted from this phone."
    )

    fun faceNotFoundToForget(name: String): SpokenText = SpokenText(
        hi = "$name नाम का कोई व्यक्ति सेव नहीं मिला।",
        en = "No registered person named $name was found."
    )

    val faceDeleteEveryoneConfirmPrompt = SpokenText(
        hi = "क्या आप सभी परिचित लोगों का डेटा मिटाना चाहते हैं? हाँ या नहीं बोलें।",
        en = "Do you want to delete all registered people from this phone? Say yes or no."
    )

    val faceDeletedEveryoneConfirmation = SpokenText(
        hi = "सभी परिचित लोगों का डेटा इस फ़ोन से पूरी तरह मिटा दिया गया है।",
        en = "All registered people and face data have been deleted from this phone."
    )

    val faceDeleteCancelledConfirmation = SpokenText(
        hi = "ठीक है, किसी का डेटा नहीं मिटाया गया।",
        en = "Okay, no face data was deleted."
    )

    // Caregiver Mode labels (Hindi + English)
    val caregiverModeButton = SpokenText("देखभालकर्ता मोड (PIN)", "Caregiver Mode (PIN)")
    val caregiverTitle = SpokenText("देखभालकर्ता मोड", "Caregiver Mode")
    val caregiverCreatePinPrompt = SpokenText(
        "4 से 8 अंकों का नया पिन बनाएँ",
        "Create a new 4 to 8 digit PIN"
    )
    val caregiverEnterPinPrompt = SpokenText(
        "देखभालकर्ता पिन दर्ज करें",
        "Enter Caregiver PIN"
    )
    val caregiverUnlockButton = SpokenText("खोलें", "Unlock")
    val caregiverSavePinButton = SpokenText("पिन सेव करें", "Save PIN")
    val caregiverRenameButton = SpokenText("नाम बदलें", "Rename")
    val caregiverDeleteButton = SpokenText("हटाएँ", "Delete")
    val caregiverDeleteAllButton = SpokenText("सबको हटाएँ", "Delete everyone")
    val caregiverCompletePendingButton = SpokenText("नाम सेव करें", "Save typed name")
    val caregiverNoPeopleRegistered = SpokenText(
        "अभी कोई परिचित व्यक्ति सेव नहीं है।",
        "No registered people stored on this phone."
    )

    fun caregiverPinInvalid(remainingAttempts: Int): SpokenText = SpokenText(
        hi = "गलत पिन। $remainingAttempts प्रयास बाकी हैं।",
        en = "Incorrect PIN. $remainingAttempts attempts remaining."
    )

    fun caregiverLockedOut(remainingSeconds: Long): SpokenText = SpokenText(
        hi = "बहुत सारे गलत प्रयास। कृपया $remainingSeconds सेकंड बाद कोशिश करें।",
        en = "Too many wrong attempts. Locked out for $remainingSeconds seconds."
    )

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

    fun isDescribeCommand(transcript: String): Boolean =
        VoiceCommandMatcher.match(transcript) is VoiceCommand.DescribeScene

    fun isReadTextCommand(transcript: String): Boolean =
        VoiceCommandMatcher.match(transcript) is VoiceCommand.ReadText

    fun isSwitchModelCommand(transcript: String): Boolean =
        VoiceCommandMatcher.match(transcript) is VoiceCommand.SwitchModel

    fun isRepeatCommand(transcript: String): Boolean =
        VoiceCommandMatcher.match(transcript) is VoiceCommand.Repeat

    fun isStopCommand(transcript: String): Boolean =
        VoiceCommandMatcher.match(transcript) is VoiceCommand.Stop

    fun isTurnOffFaceRecognitionCommand(transcript: String): Boolean =
        VoiceCommandMatcher.match(transcript) is VoiceCommand.TurnOffFaceRecognition

    fun isDeleteEveryoneCommand(transcript: String): Boolean =
        VoiceCommandMatcher.match(transcript) is VoiceCommand.DeleteEveryone

    /**
     * Parses `"<name> को भूल जाओ"` / `"<name> को हटाओ"` / `"forget <name>"` / `"delete <name>"`
     * and returns the extracted `<name>` (or `null` if not a forget-person command).
     */
    fun parseForgetPersonCommand(transcript: String): String? {
        val cleaned = transcript.trim()
            .replace(Regex("[.,!?।\"'`]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return null
        val lowerCleaned = cleaned.lowercase(Locale.ROOT)
        val deleteAllTriggers = listOf(
            "delete everyone", "forget everyone", "remove everyone", "clear all faces",
            "delete all faces", "sabko hatao", "sab ko hatao", "sabko bhool jao",
            "सबको हटाओ", "सब को हटाओ", "सबको हटा दो", "सभी को हटाओ", "सबको भूल जाओ"
        )
        if (deleteAllTriggers.any { lowerCleaned.contains(it) }) return null

        val patterns = listOf(
            Regex("^(.+?)\\s+को\\s+(?:भूल\\s+जाओ|भूल\\s+जाइए|हटाओ|हटा\\s+दो|हटाइए)$", RegexOption.IGNORE_CASE),
            Regex("^(?:भूल\\s+जाओ|हटाओ)\\s+(.+?)(?:\\s+को)?$", RegexOption.IGNORE_CASE),
            Regex("^(.+?)\\s+ko\\s+(?:bhool\\s+jao|bhul\\s+jao|hatao|hata\\s+do)$", RegexOption.IGNORE_CASE),
            Regex("^(?:forget|delete|remove)\\s+(.+)$", RegexOption.IGNORE_CASE)
        )
        for (pattern in patterns) {
            val match = pattern.find(cleaned)
            if (match != null) {
                val target = match.groupValues[1].trim()
                val lower = target.lowercase(Locale.ROOT)
                if (target.isNotEmpty() &&
                    lower !in setOf("everyone", "all", "सब", "सबको", "सभी")
                ) {
                    return target
                }
            }
        }
        return null
    }

    fun isYesResponse(transcript: String): Boolean =
        VoiceCommandMatcher.match(transcript) is VoiceCommand.Yes

    fun isNoResponse(transcript: String): Boolean =
        VoiceCommandMatcher.match(transcript) is VoiceCommand.No

    fun isDontAskTodayResponse(transcript: String): Boolean =
        VoiceCommandMatcher.match(transcript) is VoiceCommand.DontAskToday

    fun isCancelCommand(transcript: String): Boolean =
        VoiceCommandMatcher.match(transcript) is VoiceCommand.Stop

    // QA & Release Readiness UI strings (Hindi + English)
    val selfTestButton = SpokenText("सेल्फ़-टेस्ट चलाएँ (Self-Test)", "Self-Test Diagnostics")
    val selfTestTitle = SpokenText("डिवाइस सेल्फ़-टेस्ट", "Device Self-Test")
    val selfTestRunButton = SpokenText("स्व-जाँच चलाएँ", "Run Self-Test")
    val selfTestRunning = SpokenText("जाँच चल रही है...", "Running diagnostics...")
    val benchmarkButton = SpokenText("बेंचमार्क और सोक टेस्ट (Benchmark)", "Benchmark & Soak Tests")
    val benchmarkTitle = SpokenText("बेंचमार्क और स्ट्रेस टेस्ट", "Benchmark & Soak Runner")
    val demoReplaySectionTitle = SpokenText("दोहराव डेमो मोड (वीडियो रीप्ले)", "Repeatable Demo Mode (Video Replay)")
    val demoPickVideoButton = SpokenText("डेमो वीडियो फ़ाइल चुनें", "Select Demo Video File")
    val demoStopVideoButton = SpokenText("वीडियो रीप्ले बंद करें (लाइव कैमरा)", "Stop Replay (Restore Live Camera)")
    val demoReplayStarted = SpokenText(
        hi = "डेमो वीडियो रीप्ले शुरू हुआ।",
        en = "Demo video replay started."
    )
    val demoReplayStopped = SpokenText(
        hi = "डेमो वीडियो रीप्ले बंद हुआ। लाइव कैमरा सक्रिय है।",
        en = "Demo video replay stopped. Live camera active."
    )
    val qaExportJsonButton = SpokenText("रिपोर्ट JSON / टेबल सेव करें", "Export Report JSON & Table")
    val qaShareSummaryButton = SpokenText("टेबल शेयर करें", "Share Readable Table")

    fun selfTestSpokenSummary(passed: Int, failed: Int, firstFix: String?): SpokenText =
        if (failed == 0) {
            SpokenText(
                hi = "सेल्फ़-टेस्ट पूरा। सभी $passed जाँच पास हुईं।",
                en = "Self-test complete. All $passed checks passed."
            )
        } else {
            val fixEn = firstFix?.let { " First fix: $it" }.orEmpty()
            val fixHi = firstFix?.let { " पहला सुधार: $it" }.orEmpty()
            SpokenText(
                hi = "सेल्फ़-टेस्ट पूरा। $passed पास, $failed विफल।$fixHi",
                en = "Self-test complete. $passed passed, $failed failed.$fixEn"
            )
        }
}
