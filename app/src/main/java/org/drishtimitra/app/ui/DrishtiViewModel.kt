package org.drishtimitra.app.ui

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.drishtimitra.app.BuildConfig
import org.drishtimitra.app.domain.AlertTracker
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.CaregiverPinManager
import org.drishtimitra.app.domain.DistanceBand
import org.drishtimitra.app.domain.EmbeddedFaceObservation
import org.drishtimitra.app.domain.FaceMatchingPolicy
import org.drishtimitra.app.domain.FaceRegistrationStateMachine
import org.drishtimitra.app.domain.FrameResult
import org.drishtimitra.app.domain.KnownPersonTracker
import org.drishtimitra.app.domain.ObjectKind
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.domain.RegisteredPerson
import org.drishtimitra.app.domain.SpeechSpeed
import org.drishtimitra.app.domain.SpokenText
import org.drishtimitra.app.domain.VoiceCommand
import org.drishtimitra.app.domain.VoiceCommandMatcher
import org.drishtimitra.app.domain.VoiceRecognizerState
import org.drishtimitra.app.speech.SpeechController
import org.drishtimitra.app.vision.AndroidMemoryGuard
import org.drishtimitra.app.vision.BenchmarkRunner
import org.drishtimitra.app.vision.CameraAnalyzer
import org.drishtimitra.app.vision.Detector
import org.drishtimitra.app.vision.DetectorBenchmarkMetrics
import org.drishtimitra.app.vision.DetectorConfig
import org.drishtimitra.app.vision.DetectorEvaluator
import org.drishtimitra.app.vision.DetectorFactory
import org.drishtimitra.app.vision.DetectorModelChoice
import org.drishtimitra.app.vision.DeviceBenchmarkBundle
import org.drishtimitra.app.vision.EncryptedFaceStore
import org.drishtimitra.app.vision.EvaluationReport
import org.drishtimitra.app.vision.FACE_TAG
import org.drishtimitra.app.vision.FaceDetectorEngine
import org.drishtimitra.app.vision.FaceEvaluationReport
import org.drishtimitra.app.vision.FaceEvaluator
import org.drishtimitra.app.vision.FaceEmbedder
import org.drishtimitra.app.vision.FaceModelChoice
import org.drishtimitra.app.vision.FaceModelStore
import org.drishtimitra.app.vision.FacePipelineFrameResult
import org.drishtimitra.app.vision.FacePipelineRunner
import org.drishtimitra.app.vision.FakeFaceEmbedder
import org.drishtimitra.app.vision.FrameSource
import org.drishtimitra.app.vision.LabelledImageSample
import org.drishtimitra.app.vision.LiteRtSceneExplainer
import org.drishtimitra.app.vision.MediaPipeFaceDetectorEngine
import org.drishtimitra.app.vision.MediaPipeFaceEmbedder
import org.drishtimitra.app.vision.MlKitBundledDevanagariLatinOcrEngine
import org.drishtimitra.app.vision.MlKitTextReader
import org.drishtimitra.app.vision.OcrEngine
import org.drishtimitra.app.vision.SCENE_TAG
import org.drishtimitra.app.vision.SceneDiagnosticsCollector
import org.drishtimitra.app.vision.SceneExplainResult
import org.drishtimitra.app.vision.SceneExplainer
import org.drishtimitra.app.vision.SceneModelStore
import org.drishtimitra.app.vision.SceneStage
import org.drishtimitra.app.vision.SceneVlmChoice
import org.drishtimitra.app.vision.SelfTestCheckItem
import org.drishtimitra.app.vision.SelfTestReport
import org.drishtimitra.app.vision.SelfTestRunner
import org.drishtimitra.app.vision.SimulatedSceneLmRunner
import org.drishtimitra.app.vision.SoakRunMetrics
import org.drishtimitra.app.vision.TextReadResult
import org.drishtimitra.app.vision.TextReader
import org.drishtimitra.app.vision.VideoReplayFrameSource
import org.drishtimitra.app.vision.VideoReplayProgress
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToLong

enum class Screen {
    ONBOARDING,
    MAIN,
    SETTINGS,
    CAREGIVER,
    VOICE_DEBUG,
    FACE_DEBUG,
    SCENE_DEBUG,
    DEBUG_EVAL,
    SELF_TEST,
    BENCHMARK
}

enum class VisionModelMode(val label: String) {
    FAST_DETECTOR("EfficientDet-Lite2 (Fast Detector)"),
    SCENE_VLM("Gemma 4 E2B (Detailed Scene VLM)")
}

data class DrishtiUiState(
    val screen: Screen = Screen.ONBOARDING,
    val language: AppLanguage = AppLanguage.HINDI,
    val spokenLanguage: AppLanguage = AppLanguage.HINDI,
    val speed: SpeechSpeed = SpeechSpeed.NORMAL,
    val autoAlerts: Boolean = true,
    val vibration: Boolean = true,
    val modelReady: Boolean = false,
    val modelError: String? = null,
    val cameraPermission: Boolean = false,
    val cameraReady: Boolean = false,
    val cameraError: String? = null,
    val ttsAvailable: Boolean = true,
    val ttsReady: Boolean = false,
    val hindiAvailable: Boolean = true,
    val isListening: Boolean = false,
    val continuousVoiceListening: Boolean = true,
    val isPassiveVoiceStandby: Boolean = false,
    val isSpeaking: Boolean = false,
    val isExplainingScene: Boolean = false,
    val isReadingText: Boolean = false,
    val sceneModelInstalled: Boolean = false,
    val sceneModelConsentGranted: Boolean = false,
    val sceneModelImporting: Boolean = false,
    val sceneModelStatusText: String = "",
    val sceneModelSideloadPath: String = "",
    val sceneVlmChoice: SceneVlmChoice = SceneVlmChoice.SMOLVLM2_500M,
    val autoReleaseSceneModelAfterUse: Boolean = true,
    val deviceTotalRamMb: Long = 0L,
    val sceneCurrentStage: SceneStage = SceneStage.IDLE,
    val sceneStageLabel: String = SceneStage.IDLE.label,
    val sceneStageHistoryText: String = SceneStage.IDLE.label,
    val sceneModelLoadTimeMs: Long = 0L,
    val sceneFirstTokenTimeMs: Long = 0L,
    val sceneTotalDurationMs: Long = 0L,
    val sceneFrameInfoText: String = "None",
    val sceneMemoryThermalText: String = "",
    val sceneLastErrorText: String = "",
    val sceneSpokenDiagnosticsEnabled: Boolean = true,
    val usingSimulatedSceneRunner: Boolean = false,
    // Phase 4: Known People state (OFF by default until explicit user consent)
    val knownPeopleEnabled: Boolean = false,
    val knownPeopleSaveThumbnails: Boolean = true,
    val faceModelChoice: FaceModelChoice = FaceModelChoice.FACENET_512,
    val faceModelInstalled: Boolean = false,
    val faceModelConsentGranted: Boolean = false,
    val faceModelImporting: Boolean = false,
    val faceModelStatusText: String = "",
    val faceModelSideloadPath: String = "",
    val faceEmbedderAvailable: Boolean = false,
    val faceEmbedderDescription: String = "",
    val usingTestFakeEmbedder: Boolean = false,
    val faceRegistrationStage: FaceRegistrationStateMachine.Stage = FaceRegistrationStateMachine.Stage.IDLE,
    val faceStateLabel: String = FaceRegistrationStateMachine.Stage.IDLE.label,
    val faceTransitionHistoryText: String = FaceRegistrationStateMachine.Stage.IDLE.label,
    val lastFaceSimilarity: Float? = null,
    val lastFaceSimilarityText: String = "N/A (no face embedding compared yet)",
    val lastDetectedFacesCount: Int = 0,
    val registeredPeople: List<RegisteredPerson> = emptyList(),
    val caregiverPinConfigured: Boolean = false,
    val caregiverUnlocked: Boolean = false,
    val caregiverLockoutSeconds: Long = 0L,
    val caregiverPinError: String = "",
    val hasPendingFaceRegistration: Boolean = false,
    val hasMicPermission: Boolean = false,
    val voiceRecognizerState: VoiceRecognizerState = VoiceRecognizerState.IDLE,
    val lastRecognizedText: String = "",
    val lastMatchedCommand: String = "",
    val lastVoiceErrorText: String = "",
    val speechRecognitionAvailable: Boolean = true,
    val onDeviceRecognitionAvailable: Boolean = false,
    val detectorModelChoice: DetectorModelChoice = DetectorModelChoice.EFFICIENTDET_LITE2,
    val activeVisionModelLabel: String = DetectorModelChoice.EFFICIENTDET_LITE2.modelDescription,
    val lastMessage: String = "",
    val lastLatencyMs: Long = 0L,
    val debugEvalFolderPath: String = "",
    val debugEvalRunning: Boolean = false,
    val debugEvalProgress: String = "",
    val debugEvalReport: EvaluationReport? = null,
    val debugEvalSecondaryReport: EvaluationReport? = null,
    val debugEvalReports: List<EvaluationReport> = emptyList(),
    val debugFaceEvalFolderPath: String = "",
    val debugFaceEvalReport: FaceEvaluationReport? = null,
    val debugEvalExportPath: String = "",
    val selfTestRunning: Boolean = false,
    val selfTestChecks: List<SelfTestCheckItem> = emptyList(),
    val selfTestReport: SelfTestReport? = null,
    val benchmarkRunning: Boolean = false,
    val benchmarkProgressText: String = "",
    val benchmarkDetectorResults: List<DetectorBenchmarkMetrics> = emptyList(),
    val benchmarkSoakResults: List<SoakRunMetrics> = emptyList(),
    val benchmarkExportPath: String = "",
    val videoReplayProgress: VideoReplayProgress = VideoReplayProgress(),
    val micPermissionRequestTrigger: Int = 0
)

private class SharedPreferencesPinStorage(
    private val prefs: SharedPreferences
) : CaregiverPinManager.PinStorage {
    companion object {
        private const val KEY_SALT = "pin_salt_b64"
        private const val KEY_HASH = "pin_hash_b64"
        private const val KEY_ITER = "pin_iterations"
        private const val KEY_FAILED = "pin_failed_attempts"
        private const val KEY_LOCKOUT_UNTIL = "pin_lockout_until_ms"
    }

    override var saltBase64: String?
        get() = prefs.getString(KEY_SALT, null)
        set(value) = prefs.edit().putString(KEY_SALT, value).apply()

    override var hashBase64: String?
        get() = prefs.getString(KEY_HASH, null)
        set(value) = prefs.edit().putString(KEY_HASH, value).apply()

    override var iterationCount: Int
        get() = prefs.getInt(KEY_ITER, CaregiverPinManager.PBKDF2_ITERATIONS)
        set(value) = prefs.edit().putInt(KEY_ITER, value).apply()

    override var failedAttempts: Int
        get() = prefs.getInt(KEY_FAILED, 0)
        set(value) = prefs.edit().putInt(KEY_FAILED, value).apply()

    override var lockoutUntilEpochMs: Long
        get() = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        set(value) = prefs.edit().putLong(KEY_LOCKOUT_UNTIL, value).apply()
}

class DrishtiViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val PREFS = "drishti_mitra_v2"
        private const val FACE_SECURITY_PREFS = "drishti_face_security"
        private const val KEY_ONBOARDING = "onboarding_done"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_SPEED = "speed"
        private const val KEY_AUTO_ALERTS = "auto_alerts"
        private const val KEY_VIBRATION = "vibration"
        private const val KEY_SCENE_MODEL_CONSENT = "scene_model_consent"
        private const val KEY_SCENE_VLM_CHOICE = "scene_vlm_choice"
        private const val KEY_SCENE_AUTO_RELEASE = "scene_vlm_auto_release"
        private const val KEY_KNOWN_PEOPLE_ENABLED = "known_people_enabled"
        private const val KEY_KNOWN_PEOPLE_THUMBNAILS = "known_people_thumbnails"
        private const val KEY_FACE_MODEL_CONSENT = "face_model_consent"
        private const val KEY_FACE_MODEL_CHOICE = "face_model_choice"
        private const val KEY_CONTINUOUS_VOICE = "continuous_voice_listening"
        private const val KEY_DETECTOR_MODEL = "detector_model_id"
        const val DEFAULT_EVAL_DIR_NAME = "eval_dataset"
        const val DEFAULT_FACE_EVAL_DIR_NAME = "face_eval_dataset"
    }

    private sealed interface PendingVoiceDelete {
        data class ForgetPerson(val targetName: String) : PendingVoiceDelete
        data object DeleteEveryone : PendingVoiceDelete
    }

    private val prefs = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val securityPrefs = application.getSharedPreferences(FACE_SECURITY_PREFS, Context.MODE_PRIVATE)
    private val tracker = AlertTracker()
    private val evaluator = DetectorEvaluator()
    private val faceEvaluator = FaceEvaluator()
    val sceneModelStore = SceneModelStore(application)
    val faceModelStore = FaceModelStore(application)
    private val initialFaceModelChoice: FaceModelChoice =
        FaceModelChoice.fromId(prefs.getString(KEY_FACE_MODEL_CHOICE, null)) ?: FaceModelChoice.FACENET_512

    init {
        faceModelStore.preferredChoice = initialFaceModelChoice
    }

    val encryptedFaceStore = EncryptedFaceStore(application)
    val knownPersonTracker = KnownPersonTracker()
    val registrationStateMachine = FaceRegistrationStateMachine(
        logger = { msg -> Log.d(FACE_TAG, msg) }
    )
    val caregiverPinManager = CaregiverPinManager(SharedPreferencesPinStorage(securityPrefs))

    @Volatile
    private var pendingVoiceDelete: PendingVoiceDelete? = null

    @Volatile
    private var visionModelMode: VisionModelMode = VisionModelMode.FAST_DETECTOR

    @Volatile
    private var lastRepeatableSpokenText: SpokenText = PhraseBook.ready

    @Volatile
    private var sceneExplainer: SceneExplainer = LiteRtSceneExplainer(
        context = application,
        modelStore = sceneModelStore,
        autoReleaseAfterUseProvider = { _uiState.value.autoReleaseSceneModelAfterUse }
    )

    @Volatile
    private var textReader: TextReader = MlKitTextReader()

    @Volatile
    private var faceDetector: FaceDetectorEngine? = null

    @Volatile
    private var faceEmbedder: FaceEmbedder =
        MediaPipeFaceEmbedder.createOrFallback(application, initialFaceModelChoice)

    private val facePipelineRunner = FacePipelineRunner(
        faceDetectorProvider = { getOrLoadFaceDetector() },
        faceEmbedderProvider = { faceEmbedder }
    )

    private var sceneExplainJob: Job? = null
    private var readTextJob: Job? = null
    private var facePipelineJob: Job? = null
    private var registrationTimeoutJob: Job? = null
    private var selfTestJob: Job? = null
    private var benchmarkJob: Job? = null

    @Volatile
    private var benchmarkStopRequested: Boolean = false

    @Volatile
    private var videoReplaySource: VideoReplayFrameSource? = null

    @Volatile
    private var ocrEngineProviderForSelfTest: () -> OcrEngine = { MlKitBundledDevanagariLatinOcrEngine() }

    @Volatile
    private var autoListenAfterTts: Boolean = false

    @Volatile
    private var registrationVoiceRetryCount: Int = 0

    @Volatile
    private var lastMissingEmbedderAnnouncedAtMs: Long = 0L

    @Volatile
    private var lastFaceHandledAtMs: Long = 0L

    private val initialDetectorChoice: DetectorModelChoice =
        DetectorModelChoice.fromModelId(prefs.getString(KEY_DETECTOR_MODEL, null))

    @Volatile
    private var detectorConfig: DetectorConfig = initialDetectorChoice.toConfig()

    @Volatile
    private var detector: Detector? = null

    private var detectorReloadJob: Job? = null

    val cameraAnalyzer = CameraAnalyzer(
        engineProvider = { detector },
        onResult = ::onFrame,
        onError = ::onAnalyzerError
    )

    private var isHostPaused: Boolean = false
    private val voiceLoopHandler = Handler(Looper.getMainLooper())
    private var continuousRetryRunnable: Runnable? = null
    private var continuousErrorStreak: Int = 0
    private var continuousRecognizerUnavailable: Boolean = false

    private val speech: SpeechController
    private var lastLatencyUpdateAt = 0L

    private val initialDiagnostics = SceneDiagnosticsCollector.collect(application)
    private val initialTotalRamMb = initialDiagnostics.totalRamMb
    private val initialSceneVlmChoice: SceneVlmChoice =
        SceneVlmChoice.fromId(prefs.getString(KEY_SCENE_VLM_CHOICE, null))
            ?: if (initialTotalRamMb in 1L until AndroidMemoryGuard.HIGH_RAM_KEEP_RESIDENT_MB ||
                !sceneModelStore.isSpecificModelInstalled(SceneVlmChoice.GEMMA4_E2B)
            ) {
                SceneVlmChoice.SMOLVLM2_500M
            } else {
                SceneVlmChoice.GEMMA4_E2B
            }
    private val initialAutoReleaseSceneModel: Boolean = if (prefs.contains(KEY_SCENE_AUTO_RELEASE)) {
        prefs.getBoolean(KEY_SCENE_AUTO_RELEASE, true)
    } else {
        initialTotalRamMb == 0L || initialTotalRamMb < AndroidMemoryGuard.HIGH_RAM_KEEP_RESIDENT_MB
    }

    init {
        sceneModelStore.preferredChoice = initialSceneVlmChoice
    }

    private val initialLanguage = AppLanguage.fromTag(prefs.getString(KEY_LANGUAGE, null))
    private val initialSpeed = runCatching {
        SpeechSpeed.valueOf(prefs.getString(KEY_SPEED, SpeechSpeed.NORMAL.name)!!)
    }.getOrDefault(SpeechSpeed.NORMAL)
    private val initialResolvedSceneFile = sceneModelStore.resolveInstalledModelFile()
    private val initialSceneModelInstalled = initialResolvedSceneFile != null
    private val initialResolvedFaceFile = faceModelStore.resolveInstalledModelFile(initialFaceModelChoice)
    private val initialFaceModelInstalled = faceEmbedder.isAvailable || initialResolvedFaceFile != null
    private val initialKnownPeopleEnabled = prefs.getBoolean(KEY_KNOWN_PEOPLE_ENABLED, false)
    private val initialSaveThumbnails = prefs.getBoolean(KEY_KNOWN_PEOPLE_THUMBNAILS, true)
    private val initialContinuousVoice = prefs.getBoolean(KEY_CONTINUOUS_VOICE, true)

    private val _uiState = MutableStateFlow(
        DrishtiUiState(
            screen = if (prefs.getBoolean(KEY_ONBOARDING, false)) Screen.MAIN else Screen.ONBOARDING,
            language = initialLanguage,
            spokenLanguage = initialLanguage,
            speed = initialSpeed,
            autoAlerts = prefs.getBoolean(KEY_AUTO_ALERTS, true),
            vibration = prefs.getBoolean(KEY_VIBRATION, true),
            continuousVoiceListening = initialContinuousVoice,
            sceneModelInstalled = initialSceneModelInstalled,
            sceneModelConsentGranted = prefs.getBoolean(KEY_SCENE_MODEL_CONSENT, false),
            sceneModelStatusText = if (initialSceneModelInstalled) {
                PhraseBook.sceneModelInstalledReady.forLanguage(initialLanguage)
            } else {
                PhraseBook.sceneModelNotInstalledLabel.forLanguage(initialLanguage)
            },
            sceneModelSideloadPath = initialResolvedSceneFile?.let { file ->
                val sizeMb = (file.length() / (1024L * 1024L)).coerceAtLeast(1L)
                "${file.absolutePath} (${sizeMb} MB)"
            } ?: sceneModelStore.modelFileFor(initialSceneVlmChoice).absolutePath,
            sceneVlmChoice = initialSceneVlmChoice,
            autoReleaseSceneModelAfterUse = initialAutoReleaseSceneModel,
            deviceTotalRamMb = initialTotalRamMb,
            sceneMemoryThermalText = initialDiagnostics.toCompactSummary(),
            knownPeopleEnabled = initialKnownPeopleEnabled,
            knownPeopleSaveThumbnails = initialSaveThumbnails,
            faceModelChoice = initialFaceModelChoice,
            faceModelInstalled = initialFaceModelInstalled,
            faceModelConsentGranted = prefs.getBoolean(KEY_FACE_MODEL_CONSENT, false),
            faceModelStatusText = if (faceEmbedder.isAvailable) {
                "${PhraseBook.faceModelInstalledReady.forLanguage(initialLanguage)} (${faceEmbedder.modelDescription})"
            } else {
                PhraseBook.faceModelNotInstalledLabel.forLanguage(initialLanguage)
            },
            faceModelSideloadPath = initialResolvedFaceFile?.let { file ->
                val sizeMb = (file.length() / (1024L * 1024L)).coerceAtLeast(1L)
                "${file.name} (${sizeMb} MB) · ${file.absolutePath}"
            } ?: faceModelStore.searchedPathsDescription(initialFaceModelChoice),
            faceEmbedderAvailable = faceEmbedder.isAvailable,
            faceEmbedderDescription = faceEmbedder.modelDescription,
            registeredPeople = encryptedFaceStore.listPeople(),
            caregiverPinConfigured = caregiverPinManager.isPinConfigured(),
            detectorModelChoice = initialDetectorChoice,
            activeVisionModelLabel = initialDetectorChoice.modelDescription,
            lastMessage = if (prefs.getBoolean(KEY_ONBOARDING, false)) {
                PhraseBook.ready.forLanguage(initialLanguage)
            } else {
                PhraseBook.onboarding.forLanguage(initialLanguage)
            }
        )
    )
    val uiState: StateFlow<DrishtiUiState> = _uiState.asStateFlow()

    init {
        speech = SpeechController(application, object : SpeechController.Listener {
            override fun onTtsReady(
                available: Boolean,
                hindiAvailable: Boolean,
                effectiveLanguage: AppLanguage
            ) {
                val state = _uiState.value
                val fallbackToEnglish = available &&
                    state.language == AppLanguage.HINDI &&
                    !hindiAvailable
                val newLanguage = if (fallbackToEnglish) AppLanguage.ENGLISH else state.language
                _uiState.update {
                    it.copy(
                        ttsAvailable = available,
                        ttsReady = available,
                        hindiAvailable = hindiAvailable,
                        spokenLanguage = if (available) effectiveLanguage else it.spokenLanguage,
                        language = newLanguage,
                        lastMessage = when {
                            fallbackToEnglish -> defaultStatus(it).forLanguage(AppLanguage.ENGLISH)
                            it.lastMessage.isBlank() -> defaultStatus(it).forLanguage(
                                if (available) effectiveLanguage else it.spokenLanguage
                            )
                            else -> it.lastMessage
                        }
                    )
                }
                if (fallbackToEnglish) {
                    prefs.edit().putString(KEY_LANGUAGE, AppLanguage.ENGLISH.tag).apply()
                }
            }

            override fun onSpeakingChanged(speaking: Boolean) {
                _uiState.update { it.copy(isSpeaking = speaking) }
                if (!speaking) {
                    if (autoListenAfterTts && registrationStateMachine.isActive) {
                        autoListenAfterTts = false
                        val now = SystemClock.elapsedRealtime()
                        registrationStateMachine.markPromptSpoken(now)
                        if (_uiState.value.hasMicPermission) {
                            scheduleRegistrationSilenceTimeout()
                            Log.d(
                                FACE_TAG,
                                "Prompt finished speaking -> auto-starting voice recognizer for ${registrationStateMachine.stage.label}"
                            )
                            speech.startListening(_uiState.value.language, interactive = true)
                        } else {
                            scheduleRegistrationSilenceTimeout(extraGraceMs = 10_000L)
                            Log.w(
                                FACE_TAG,
                                "Prompt finished speaking in ${registrationStateMachine.stage.label} without RECORD_AUDIO -> requesting mic permission"
                            )
                            _uiState.update { it.copy(micPermissionRequestTrigger = it.micPermissionRequestTrigger + 1) }
                        }
                    } else if (pendingVoiceDelete != null && _uiState.value.hasMicPermission) {
                        Log.d(FACE_TAG, "Delete prompt finished speaking -> auto-starting voice recognizer")
                        speech.startListening(_uiState.value.language, interactive = true)
                    } else {
                        syncContinuousListening(delayMs = 200L)
                    }
                } else {
                    cancelPendingContinuousRetry()
                }
            }

            override fun onListeningChanged(listening: Boolean) {
                _uiState.update { it.copy(isListening = listening) }
            }

            override fun onPassiveStandbyChanged(passiveStandby: Boolean) {
                _uiState.update { it.copy(isPassiveVoiceStandby = passiveStandby) }
            }

            override fun onRecognizerStateChanged(
                state: VoiceRecognizerState,
                recognitionAvailable: Boolean,
                onDeviceAvailable: Boolean
            ) {
                _uiState.update {
                    it.copy(
                        voiceRecognizerState = state,
                        speechRecognitionAvailable = recognitionAvailable,
                        onDeviceRecognitionAvailable = onDeviceAvailable,
                        lastVoiceErrorText = if (
                            state == VoiceRecognizerState.READY_FOR_SPEECH ||
                            state == VoiceRecognizerState.LISTENING ||
                            state == VoiceRecognizerState.COMPLETED
                        ) {
                            ""
                        } else {
                            it.lastVoiceErrorText
                        }
                    )
                }
            }

            override fun onTranscript(text: String) = handleTranscript(text)

            override fun onTranscriptCandidates(candidates: List<String>) {
                handleTranscriptCandidates(candidates, fromInteractiveSession = true)
            }

            override fun onTranscriptCandidates(
                candidates: List<String>,
                fromInteractiveSession: Boolean
            ) {
                handleTranscriptCandidates(candidates, fromInteractiveSession)
            }

            override fun onVoiceError(errorCode: Int, errorName: String) {
                handleVoiceError(errorCode, errorName, fromInteractiveSession = true)
            }

            override fun onVoiceError(
                errorCode: Int,
                errorName: String,
                fromInteractiveSession: Boolean
            ) {
                handleVoiceError(errorCode, errorName, fromInteractiveSession)
            }

            override fun onListeningSessionFinished(wasInteractive: Boolean, errorCode: Int?) {
                when (errorCode) {
                    SpeechController.ERROR_RECOGNIZER_UNAVAILABLE -> {
                        continuousRecognizerUnavailable = true
                        cancelPendingContinuousRetry()
                        return
                    }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        cancelPendingContinuousRetry()
                        return
                    }
                    null,
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                        continuousErrorStreak = 0
                    }
                    else -> {
                        continuousErrorStreak = (continuousErrorStreak + 1).coerceAtMost(5)
                    }
                }
                val retryDelay = when {
                    continuousErrorStreak > 0 -> when (continuousErrorStreak) {
                        1 -> 600L
                        2 -> 1200L
                        3 -> 2500L
                        else -> 5000L
                    }
                    errorCode == null -> 350L
                    else -> 200L
                }
                if (!autoListenAfterTts &&
                    !registrationStateMachine.isActive &&
                    pendingVoiceDelete == null &&
                    !speech.hasActiveOrPendingSpeech()
                ) {
                    syncContinuousListening(delayMs = retryDelay)
                }
            }
        })

        speech.setSpeed(initialSpeed)
        speech.setDesiredLanguage(initialLanguage)

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val engine = DetectorFactory.create(getApplication(), detectorConfig)
                detector = engine
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(modelReady = true, modelError = null) }
                    if (_uiState.value.screen == Screen.MAIN) {
                        speak(PhraseBook.ready)
                    }
                }
            } catch (t: Throwable) {
                detector = null
                withContext(Dispatchers.Main) {
                    _uiState.update {
                        it.copy(modelReady = false, modelError = t.message ?: "model load failed")
                    }
                    if (_uiState.value.screen == Screen.MAIN) {
                        speak(PhraseBook.modelError)
                    }
                }
            }
        }

        if (_uiState.value.screen == Screen.ONBOARDING) {
            speak(PhraseBook.onboarding)
        }
    }

    private fun getOrLoadFaceDetector(): FaceDetectorEngine? {
        faceDetector?.let { return it }
        return synchronized(this) {
            faceDetector ?: runCatching {
                MediaPipeFaceDetectorEngine(getApplication())
            }.getOrNull().also { faceDetector = it }
        }
    }

    fun setCameraPermission(granted: Boolean, announceIfDenied: Boolean = false) {
        val changed = _uiState.value.cameraPermission != granted
        if (!granted && changed) {
            sceneExplainJob?.cancel()
            sceneExplainJob = null
            sceneExplainer.cancel()
            readTextJob?.cancel()
            readTextJob = null
            facePipelineJob?.cancel()
            facePipelineJob = null
            registrationTimeoutJob?.cancel()
            autoListenAfterTts = false
            registrationVoiceRetryCount = 0
            registrationStateMachine.cancelAndDiscard()
            if (_uiState.value.isListening) {
                speech.stopListening()
            }
            if (_uiState.value.benchmarkRunning && cameraAnalyzer.activeFrameSource === cameraAnalyzer.phoneFrameSource) {
                cancelBenchmark()
            }
            cameraAnalyzer.isPaused = false
            tracker.clear()
            knownPersonTracker.clear()
        }
        _uiState.update {
            it.copy(
                cameraPermission = granted,
                cameraReady = if (granted) it.cameraReady else false,
                cameraError = if (granted) null else it.cameraError,
                isExplainingScene = if (granted) it.isExplainingScene else false,
                isReadingText = if (granted) it.isReadingText else false
            )
        }
        if (!granted && announceIfDenied) {
            speak(PhraseBook.cameraPermission)
        } else if (granted && changed && _uiState.value.modelReady) {
            speak(PhraseBook.ready)
        }
        syncContinuousListening()
    }

    fun onHostResume() {
        isHostPaused = false
        continuousRecognizerUnavailable = false
        continuousErrorStreak = 0
        syncContinuousListening(delayMs = 250L)
    }

    fun onHostPause() {
        isHostPaused = true
        cancelPendingContinuousRetry()
        autoListenAfterTts = false
        registrationTimeoutJob?.cancel()
        if (_uiState.value.isListening || _uiState.value.isPassiveVoiceStandby) {
            speech.stopListening()
        }
        if (_uiState.value.isExplainingScene || sceneExplainJob?.isActive == true) {
            cancelSceneExplanation()
        }
    }

    fun onHostStop() {
        onHostPause()
        speech.stopSpeaking()
        tracker.clear()
        knownPersonTracker.clear()
    }

    fun onTrimMemory(level: Int) {
        val critical = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE
        val moderate = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        if (moderate) {
            tracker.clear()
            knownPersonTracker.clear()
            if (!_uiState.value.isExplainingScene) {
                runCatching { sceneExplainer.releaseMemory() }
            }
        }
        if (critical) {
            facePipelineJob?.cancel()
            facePipelineJob = null
            synchronized(this) {
                try {
                    faceDetector?.close()
                } catch (_: Throwable) {
                }
                faceDetector = null
            }
            if (_uiState.value.isExplainingScene) {
                cancelSceneExplanation()
            }
            runCatching { sceneExplainer.releaseMemory() }
        }
    }

    fun speakCameraPermission() {
        speak(PhraseBook.cameraPermission)
    }

    fun setMicPermission(granted: Boolean, announceIfDenied: Boolean = false) {
        _uiState.update {
            it.copy(
                hasMicPermission = granted,
                voiceRecognizerState = if (!granted && announceIfDenied) {
                    VoiceRecognizerState.PERMISSION_DENIED
                } else if (granted && it.voiceRecognizerState == VoiceRecognizerState.PERMISSION_DENIED) {
                    VoiceRecognizerState.IDLE
                } else {
                    it.voiceRecognizerState
                },
                lastVoiceErrorText = if (!granted && announceIfDenied) {
                    "RECORD_AUDIO_PERMISSION_DENIED"
                } else if (granted) {
                    ""
                } else {
                    it.lastVoiceErrorText
                }
            )
        }
        if (!granted && announceIfDenied) {
            Log.w(SpeechController.VOICE_TAG, "RECORD_AUDIO permission denied by user")
            cancelPendingContinuousRetry()
            speak(PhraseBook.micPermission, repeatable = false)
        } else if (granted) {
            continuousErrorStreak = 0
            continuousRecognizerUnavailable = false
            syncContinuousListening(delayMs = 200L)
        }
    }

    fun speakMicPermission() {
        setMicPermission(granted = false, announceIfDenied = true)
    }

    fun speakMicPrompt() {
        Log.d(SpeechController.VOICE_TAG, "Speaking RECORD_AUDIO runtime permission explanation")
        speak(PhraseBook.micPrompt, repeatable = false)
    }

    fun resumeRegistrationListeningAfterPermission() {
        val state = _uiState.value
        if (!registrationStateMachine.isActive || !state.hasMicPermission) return
        if (state.isSpeaking || state.isListening) return
        autoListenAfterTts = false
        val now = SystemClock.elapsedRealtime()
        registrationStateMachine.markPromptSpoken(now)
        scheduleRegistrationSilenceTimeout()
        Log.d(
            FACE_TAG,
            "Mic permission granted during registration -> starting recognizer for ${registrationStateMachine.stage.label}"
        )
        speech.startListening(state.language, interactive = true)
    }

    internal fun handleVoiceError(
        errorCode: Int,
        errorName: String = SpeechController.errorCodeToName(errorCode),
        fromInteractiveSession: Boolean = true
    ) {
        Log.w(
            SpeechController.VOICE_TAG,
            "ViewModel received voice error: $errorName (interactive=$fromInteractiveSession, regActive=${registrationStateMachine.isActive}, stage=${registrationStateMachine.stage})"
        )
        _uiState.update { it.copy(lastVoiceErrorText = errorName) }

        if (errorCode == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            cancelPendingContinuousRetry()
            _uiState.update {
                it.copy(
                    hasMicPermission = false,
                    micPermissionRequestTrigger = it.micPermissionRequestTrigger + 1
                )
            }
            speak(PhraseBook.micPermission, repeatable = false)
            vibrate(critical = false)
            return
        }

        val isRecoverableNoMatch =
            errorCode == SpeechRecognizer.ERROR_NO_MATCH ||
                errorCode == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                errorCode == SpeechRecognizer.ERROR_AUDIO ||
                errorCode == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                errorCode == SpeechRecognizer.ERROR_CLIENT

        if (registrationStateMachine.isActive && isRecoverableNoMatch && registrationVoiceRetryCount < 2) {
            registrationVoiceRetryCount++
            val now = SystemClock.elapsedRealtime()
            registrationStateMachine.markPromptSpoken(now)
            scheduleRegistrationSilenceTimeout(extraGraceMs = 8_000L)
            val retryPrompt = when (registrationStateMachine.stage) {
                FaceRegistrationStateMachine.Stage.AWAIT_NAME,
                FaceRegistrationStateMachine.Stage.AWAIT_CAREGIVER_TYPED_NAME -> PhraseBook.faceRegisterNameRetry
                else -> PhraseBook.faceRegisterYesNoRetry
            }
            autoListenAfterTts = true
            speak(retryPrompt, flush = true, repeatable = false)
            vibrate(critical = false)
            return
        }

        if (!fromInteractiveSession) {
            // Do not speak repetitive error noises when continuous passive standby hits transient noise.
            return
        }

        val message = SpeechController.spokenMessageForError(errorCode, _uiState.value.language)
        speak(message, repeatable = false)
        vibrate(critical = false)
    }

    fun onCameraReady() {
        _uiState.update { it.copy(cameraReady = true, cameraError = null) }
    }

    fun retryCamera() {
        _uiState.update { it.copy(cameraReady = false, cameraError = null) }
    }

    fun onCameraError() {
        if (_uiState.value.cameraError != null) return
        tracker.clear()
        knownPersonTracker.clear()
        _uiState.update { it.copy(cameraReady = false, cameraError = "Camera bind failed") }
        speak(PhraseBook.cameraError)
    }

    private fun onAnalyzerError(t: Throwable) {
        if (_uiState.value.cameraError != null) return
        tracker.clear()
        knownPersonTracker.clear()
        _uiState.update { it.copy(cameraError = t.message ?: "Frame analysis failed") }
        speak(PhraseBook.cameraError)
    }

    internal fun onFrame(result: FrameResult) {
        val state = _uiState.value
        if (state.screen != Screen.MAIN) return

        val now = SystemClock.elapsedRealtime()
        val snapshot = tracker.ingest(result.detections, now)
        if (now - lastLatencyUpdateAt >= 2_000L) {
            lastLatencyUpdateAt = now
            _uiState.update { it.copy(lastLatencyMs = result.latencyMs) }
        }

        // Phase 4: Run the dedicated face detector & embedding pipeline on a background thread
        // without blocking the camera.
        val hasPersonDetection = result.detections.any {
            it.kind == ObjectKind.PERSON && it.confidence >= org.drishtimitra.app.domain.DetectionPolicy.MIN_CONFIDENCE
        }
        val isCapturingEmbeddings =
            registrationStateMachine.state is FaceRegistrationStateMachine.State.CapturingEmbeddings

        if (facePipelineRunner.shouldRun(
                knownPeopleEnabled = state.knownPeopleEnabled,
                hasPersonDetection = hasPersonDetection,
                registrationCapturing = isCapturingEmbeddings,
                nowMs = now
            ) &&
            !state.isExplainingScene &&
            !state.isReadingText &&
            facePipelineJob?.isActive != true
        ) {
            val frameCopy = cameraAnalyzer.snapshotLatestBitmap()
            if (frameCopy != null) {
                facePipelineJob = viewModelScope.launch(Dispatchers.Default) {
                    try {
                        val frameResult = facePipelineRunner.processFrameDetailed(
                            frameBitmap = frameCopy,
                            includeThumbnails = _uiState.value.knownPeopleSaveThumbnails,
                            nowMs = now
                        )
                        withContext(Dispatchers.Main) {
                            handleFacePipelineFrameResult(frameResult, now)
                        }
                    } finally {
                        if (!frameCopy.isRecycled) {
                            frameCopy.recycle()
                        }
                    }
                }
            }
        }

        val alert = snapshot.alert ?: return
        if (!state.autoAlerts) return
        // During an active Known People registration conversation (including pending TTS prompt
        // auto-listen), never flush TTS or kill the microphone over a PERSON alert (registration
        // subjects are naturally close to the camera). Non-person VERY_CLOSE obstacles still vibrate.
        if (registrationStateMachine.isActive || autoListenAfterTts) {
            if (alert.distance == DistanceBand.VERY_CLOSE && alert.kind != ObjectKind.PERSON) {
                vibrate(critical = true)
            }
            return
        }
        // When Known People is enabled, let the dedicated face pipeline handle non-urgent
        // PERSON detections instead of immediately speaking generic "person" from the object detector.
        // Urgent VERY_CLOSE collision warnings outside active registration are still spoken.
        if (
            state.knownPeopleEnabled &&
            alert.kind == ObjectKind.PERSON &&
            alert.distance != DistanceBand.VERY_CLOSE &&
            (facePipelineJob?.isActive == true ||
                (lastFaceHandledAtMs > 0L && now - lastFaceHandledAtMs < 4_000L))
        ) {
            Log.d(FACE_TAG, "Suppressing generic PERSON alert while face pipeline handles person")
            return
        }
        // Never flush-interrupt an active voice input session with non-urgent object alerts.
        if (state.isListening && alert.distance != DistanceBand.VERY_CLOSE) {
            return
        }
        if (state.isListening) {
            // Do not let the microphone hear our own urgent warning.
            speech.stopListening()
        }

        speak(PhraseBook.alert(alert))
        vibrate(critical = alert.distance == DistanceBand.VERY_CLOSE)
    }

    internal fun handleFacePipelineFrameResult(
        frameResult: FacePipelineFrameResult,
        nowMs: Long = SystemClock.elapsedRealtime()
    ) {
        _uiState.update {
            it.copy(
                lastDetectedFacesCount = frameResult.detectedFaces.size,
                faceEmbedderAvailable = faceEmbedder.isAvailable,
                faceEmbedderDescription = faceEmbedder.modelDescription
            )
        }
        if (frameResult.detectedFaces.isNotEmpty()) {
            lastFaceHandledAtMs = nowMs
        }
        if (frameResult.embedderMissing) {
            _uiState.update {
                it.copy(
                    lastFaceSimilarity = null,
                    lastFaceSimilarityText = "Embedder missing (${faceEmbedder.modelDescription})"
                )
            }
            val state = _uiState.value
            if (
                state.knownPeopleEnabled &&
                (lastMissingEmbedderAnnouncedAtMs == 0L || nowMs - lastMissingEmbedderAnnouncedAtMs >= 30_000L) &&
                !state.isListening &&
                !state.isSpeaking
            ) {
                lastMissingEmbedderAnnouncedAtMs = nowMs
                Log.w(FACE_TAG, "Face detected while face embedding model is missing -> speaking warning aloud")
                speak(PhraseBook.faceEmbeddingModelMissing)
            }
            return
        }
        ingestFaceObservations(frameResult.observations, nowMs)
    }

    /**
     * Feeds [EmbeddedFaceObservation]s into [KnownPersonTracker] and
     * [FaceRegistrationStateMachine]. Also callable directly in unit/integration tests.
     */
    internal fun ingestFaceObservations(
        observations: List<EmbeddedFaceObservation>,
        nowMs: Long = SystemClock.elapsedRealtime()
    ) {
        val state = _uiState.value
        if (!state.knownPeopleEnabled) return

        if (observations.isNotEmpty()) {
            lastFaceHandledAtMs = nowMs
            _uiState.update { it.copy(lastDetectedFacesCount = observations.size) }
        }

        if (registrationStateMachine.isActive && !state.isSpeaking) {
            val timeoutTransition = registrationStateMachine.checkTimeout(nowMs)
            if (timeoutTransition !is FaceRegistrationStateMachine.Transition.None) {
                applyRegistrationTransition(timeoutTransition)
            }
        }

        if (registrationStateMachine.state is FaceRegistrationStateMachine.State.CapturingEmbeddings) {
            val firstQuality = observations.firstOrNull { FaceMatchingPolicy.isQualitySufficient(it.face) }
            if (firstQuality != null) {
                val transition = registrationStateMachine.onFrameDuringCapture(
                    embedding = firstQuality.embedding,
                    thumbnailJpeg = firstQuality.thumbnailJpeg,
                    nowMs = nowMs
                )
                applyRegistrationTransition(transition)
            }
            return
        }

        val people = encryptedFaceStore.listPeople()
        val trackingSnapshot = knownPersonTracker.ingest(
            observations = observations,
            registeredPeople = people,
            nowMs = nowMs
        )

        updateFaceSimilarityUi(
            similarity = trackingSnapshot.lastEvaluatedSimilarity,
            matchedName = trackingSnapshot.lastMatchedPersonName,
            registeredCount = people.size,
            hasObservations = observations.isNotEmpty(),
            hasStabilizingUnknown = trackingSnapshot.hasStabilizingUnknownFace ||
                trackingSnapshot.stableUnknownCandidate != null
        )

        if (trackingSnapshot.announcements.isNotEmpty() && !state.isListening && !registrationStateMachine.isActive) {
            val names = trackingSnapshot.announcements.joinToString(", ") { it.name }
            Log.i(
                FACE_TAG,
                "Known face(s) announced: looks like $names (lastSim=${trackingSnapshot.lastEvaluatedSimilarity})"
            )
            syncFaceDebugState()
            speak(PhraseBook.looksLikePeople(trackingSnapshot.announcements))
            return
        }

        val unknownCandidate = trackingSnapshot.stableUnknownCandidate
        if (unknownCandidate != null && !state.isListening && !state.isSpeaking && !registrationStateMachine.isActive) {
            val transition = registrationStateMachine.considerUnknownFace(
                candidate = unknownCandidate,
                nowMs = nowMs,
                userBusy = state.isExplainingScene || state.isReadingText
            )
            applyRegistrationTransition(transition)
        } else if (registrationStateMachine.isActive) {
            syncFaceDebugState()
        }
    }

    private fun updateFaceSimilarityUi(
        similarity: Float?,
        matchedName: String?,
        registeredCount: Int,
        hasObservations: Boolean,
        hasStabilizingUnknown: Boolean
    ) {
        val formattedSimilarity = when {
            similarity != null -> {
                val scoreStr = String.format(Locale.US, "%.3f", similarity)
                val matchInfo = if (matchedName != null) "best: $matchedName" else "unknown"
                "$scoreStr ($matchInfo, threshold=${FaceMatchingPolicy.MIN_COSINE_SIMILARITY})"
            }
            !faceEmbedder.isAvailable -> "Embedder missing (${faceEmbedder.modelDescription})"
            hasObservations && registeredCount == 0 -> "0.000 (0 enrolled people in store)"
            else -> _uiState.value.lastFaceSimilarityText
        }
        val displayStage = if (
            !registrationStateMachine.isActive &&
            hasStabilizingUnknown &&
            registrationStateMachine.stage == FaceRegistrationStateMachine.Stage.IDLE
        ) {
            FaceRegistrationStateMachine.Stage.UNKNOWN_FACE_STABLE
        } else {
            registrationStateMachine.stage
        }
        _uiState.update {
            it.copy(
                lastFaceSimilarity = similarity ?: it.lastFaceSimilarity,
                lastFaceSimilarityText = formattedSimilarity,
                faceRegistrationStage = displayStage,
                faceStateLabel = displayStage.label,
                faceTransitionHistoryText = registrationStateMachine.transitionHistory
                    .joinToString(" -> ") { stage -> stage.label }
            )
        }
    }

    private fun syncFaceDebugState() {
        val stage = registrationStateMachine.stage
        val history = registrationStateMachine.transitionHistory.joinToString(" -> ") { it.label }
        _uiState.update {
            it.copy(
                hasPendingFaceRegistration = registrationStateMachine.hasPendingCaregiverRegistration,
                faceRegistrationStage = stage,
                faceStateLabel = stage.label,
                faceTransitionHistoryText = history,
                faceEmbedderAvailable = faceEmbedder.isAvailable,
                faceEmbedderDescription = faceEmbedder.modelDescription
            )
        }
    }

    private fun scheduleRegistrationSilenceTimeout(extraGraceMs: Long = 0L) {
        registrationTimeoutJob?.cancel()
        if (!registrationStateMachine.isActive) return
        val timeoutMs = registrationStateMachine.stepTimeoutMs
        registrationTimeoutJob = viewModelScope.launch(Dispatchers.Main) {
            delay(timeoutMs + extraGraceMs + 100L)
            if (registrationStateMachine.isActive && !_uiState.value.isSpeaking) {
                val now = SystemClock.elapsedRealtime()
                val transition = registrationStateMachine.checkTimeout(now)
                if (transition !is FaceRegistrationStateMachine.Transition.None) {
                    Log.i(FACE_TAG, "10-second silence timeout triggered in state machine")
                    if (_uiState.value.isListening) {
                        speech.stopListening()
                    }
                    applyRegistrationTransition(transition)
                }
            }
        }
    }

    private fun applyRegistrationTransition(transition: FaceRegistrationStateMachine.Transition) {
        syncFaceDebugState()
        when (transition) {
            is FaceRegistrationStateMachine.Transition.None -> Unit
            is FaceRegistrationStateMachine.Transition.SpeakOnly -> {
                autoListenAfterTts = false
                registrationVoiceRetryCount = 0
                if (!registrationStateMachine.isActive) {
                    registrationTimeoutJob?.cancel()
                } else {
                    scheduleRegistrationSilenceTimeout(extraGraceMs = 8_000L)
                }
                Log.d(
                    FACE_TAG,
                    "SpeakOnly in stage=${registrationStateMachine.stage.label}: '${transition.message.en}'"
                )
                speak(transition.message)
            }
            is FaceRegistrationStateMachine.Transition.SpeakAndListen -> {
                registrationVoiceRetryCount = 0
                autoListenAfterTts = transition.shouldStartListening
                scheduleRegistrationSilenceTimeout(extraGraceMs = 8_000L)
                Log.d(
                    FACE_TAG,
                    "SpeakAndListen in stage=${registrationStateMachine.stage.label} (listen=${transition.shouldStartListening}): '${transition.prompt.en}'"
                )
                speak(transition.prompt)
                if (!_uiState.value.ttsAvailable && transition.shouldStartListening) {
                    autoListenAfterTts = false
                    if (_uiState.value.hasMicPermission) {
                        speech.startListening(_uiState.value.language, interactive = true)
                    } else {
                        _uiState.update { it.copy(micPermissionRequestTrigger = it.micPermissionRequestTrigger + 1) }
                    }
                }
            }
            is FaceRegistrationStateMachine.Transition.CompleteRegistration -> {
                autoListenAfterTts = false
                registrationVoiceRetryCount = 0
                registrationTimeoutJob?.cancel()
                Log.i(
                    FACE_TAG,
                    "CompleteRegistration: saving '${transition.name}' with ${transition.embeddings.size} embedding(s)"
                )
                encryptedFaceStore.registerPerson(
                    name = transition.name,
                    embeddings = transition.embeddings,
                    thumbnailJpeg = transition.thumbnailJpeg,
                    saveThumbnails = _uiState.value.knownPeopleSaveThumbnails
                )
                refreshRegisteredPeople()
                syncFaceDebugState()
                speak(transition.announcement)
            }
        }
    }

    fun describeAroundMe() {
        if (_uiState.value.isExplainingScene) {
            cancelSceneExplanation()
            return
        }
        val state = _uiState.value
        when {
            !state.cameraPermission -> {
                speak(PhraseBook.cameraPermission)
                return
            }
            state.cameraError != null -> {
                speak(PhraseBook.cameraError)
                return
            }
            !state.modelReady -> {
                speak(if (state.modelError != null) PhraseBook.modelError else PhraseBook.modelLoading)
                return
            }
        }

        val now = SystemClock.elapsedRealtime()
        val objects = tracker.current(now)
        val text = PhraseBook.describe(objects)
        tracker.markDescribed(objects, now)
        speak(text)
    }

    fun explainScene() {
        speech.playEarcon()
        vibrate(critical = false)

        if (_uiState.value.isExplainingScene) {
            cancelSceneExplanation()
            return
        }

        val state = _uiState.value
        val onDebugScreen = state.screen == Screen.SCENE_DEBUG
        if (!onDebugScreen && !state.cameraPermission) {
            speak(PhraseBook.cameraPermission)
            return
        }
        if (!onDebugScreen && state.cameraError != null) {
            speak(PhraseBook.cameraError)
            return
        }

        val stageHistory = mutableListOf<String>()
        fun recordStage(stage: SceneStage, detail: String = "", metricMs: Long = 0L) {
            val diag = SceneDiagnosticsCollector.collect(getApplication())
            val entry = if (detail.isNotBlank()) "${stage.label}: $detail" else stage.label
            synchronized(stageHistory) {
                stageHistory += entry
            }
            val historyStr = synchronized(stageHistory) {
                stageHistory.joinToString("\n -> ")
            }
            Log.i(
                SCENE_TAG,
                "UI stage=${stage.label} detail='$detail' metricMs=$metricMs | ${diag.toCompactSummary()}"
            )
            _uiState.update { current ->
                current.copy(
                    sceneCurrentStage = stage,
                    sceneStageLabel = entry,
                    sceneStageHistoryText = historyStr,
                    sceneMemoryThermalText = diag.toCompactSummary(),
                    sceneFrameInfoText = if (stage == SceneStage.FRAME_CAPTURED && detail.isNotBlank()) {
                        detail
                    } else {
                        current.sceneFrameInfoText
                    },
                    sceneModelLoadTimeMs = if (stage == SceneStage.MODEL_LOADED && metricMs > 0L) {
                        metricMs
                    } else {
                        current.sceneModelLoadTimeMs
                    },
                    sceneFirstTokenTimeMs = if (stage == SceneStage.FIRST_TOKEN && metricMs > 0L) {
                        metricMs
                    } else {
                        current.sceneFirstTokenTimeMs
                    },
                    sceneTotalDurationMs = if (stage == SceneStage.FINISHED && metricMs > 0L) {
                        metricMs
                    } else {
                        current.sceneTotalDurationMs
                    },
                    sceneLastErrorText = if (
                        stage == SceneStage.ERROR ||
                        stage == SceneStage.MODEL_LOAD_FAILED ||
                        stage == SceneStage.MODEL_MISSING ||
                        stage == SceneStage.TIMEOUT
                    ) {
                        detail
                    } else if (stage == SceneStage.MODEL_FILE_PRESENT) {
                        ""
                    } else {
                        current.sceneLastErrorText
                    }
                )
            }

            if (_uiState.value.sceneSpokenDiagnosticsEnabled) {
                val spokenStage: SpokenText? = when (stage) {
                    SceneStage.MODEL_FILE_PRESENT -> PhraseBook.sceneStageModelPresent(metricMs)
                    SceneStage.FRAME_CAPTURED -> PhraseBook.sceneStageFrameCaptured
                    SceneStage.MODEL_LOADED -> PhraseBook.sceneStageModelLoaded(metricMs)
                    SceneStage.INFERENCE_STARTED -> PhraseBook.sceneStageInferenceStarted
                    SceneStage.FIRST_TOKEN -> PhraseBook.sceneStageFirstToken(metricMs)
                    SceneStage.FINISHED -> PhraseBook.sceneStageFinished
                    else -> null
                }
                if (spokenStage != null) {
                    val currentLang = _uiState.value.language
                    speech.speakSentence(
                        sentence = spokenStage.forLanguage(currentLang),
                        language = currentLang,
                        flush = false
                    )
                }
            }
        }

        refreshSceneModelStatus()
        if (!sceneExplainer.isModelInstalled) {
            val searchedPaths = sceneModelStore.searchedPathsDescription()
            recordStage(
                stage = SceneStage.MODEL_MISSING,
                detail = "Missing ($searchedPaths)"
            )
            Log.w(
                SCENE_TAG,
                "Scene explanation aborted: model file missing. Searched: $searchedPaths"
            )
            speak(PhraseBook.sceneModelNotInstalled)
            return
        }

        val snapshot = cameraAnalyzer.snapshotLatestBitmap() ?: if (onDebugScreen) {
            Log.i(
                SCENE_TAG,
                "No live camera frame while on SceneDebugScreen -> creating 320x240 synthetic diagnostic frame"
            )
            Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888)
        } else {
            null
        }
        if (snapshot == null) {
            recordStage(
                stage = SceneStage.ERROR,
                detail = "No camera frame available yet"
            )
            Log.w(SCENE_TAG, "Scene explanation aborted: cameraAnalyzer.snapshotLatestBitmap() returned null")
            speak(PhraseBook.sceneNoFrame)
            return
        }

        val now = SystemClock.elapsedRealtime()
        val detectedObjects = tracker.current(now)
        val language = state.spokenLanguage

        cameraAnalyzer.isPaused = true
        // Free idle face detector native buffers before allocating VLM memory on 8 GB phones.
        facePipelineJob?.cancel()
        facePipelineJob = null
        synchronized(this) {
            try {
                faceDetector?.close()
            } catch (_: Throwable) {
            }
            faceDetector = null
        }

        _uiState.update {
            it.copy(
                isExplainingScene = true,
                sceneModelLoadTimeMs = 0L,
                sceneFirstTokenTimeMs = 0L,
                sceneTotalDurationMs = 0L,
                sceneLastErrorText = "",
                lastMessage = PhraseBook.sceneExplainingPausedAlerts.forLanguage(language)
            )
        }
        speech.speak(PhraseBook.sceneExplainingPausedAlerts, state.language, flush = true)

        val accumulatedSentences = StringBuilder()
        sceneExplainJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val result = sceneExplainer.explainScene(
                    frameBitmap = snapshot,
                    currentDetections = detectedObjects,
                    language = language,
                    onStage = { stage, detail, metricMs ->
                        recordStage(stage, detail, metricMs)
                    },
                    onSentence = { sentence, _ ->
                        if (accumulatedSentences.isNotEmpty()) {
                            accumulatedSentences.append(' ')
                        }
                        accumulatedSentences.append(sentence)
                        val display = accumulatedSentences.toString()
                        _uiState.update { it.copy(lastMessage = display) }
                        val sentenceLang = if (sentence.any { ch -> ch in '\u0900'..'\u097F' }) {
                            AppLanguage.HINDI
                        } else if (sentence.any { ch -> ch in 'A'..'Z' || ch in 'a'..'z' }) {
                            AppLanguage.ENGLISH
                        } else {
                            _uiState.value.language
                        }
                        speech.speakSentence(sentence, sentenceLang, flush = false)
                    }
                )

                withContext(Dispatchers.Main) {
                    when (result) {
                        is SceneExplainResult.Success -> {
                            _uiState.update {
                                it.copy(
                                    sceneModelLoadTimeMs = if (result.modelLoadTimeMs > 0L) {
                                        result.modelLoadTimeMs
                                    } else {
                                        it.sceneModelLoadTimeMs
                                    },
                                    sceneFirstTokenTimeMs = if (result.firstTokenTimeMs > 0L) {
                                        result.firstTokenTimeMs
                                    } else {
                                        it.sceneFirstTokenTimeMs
                                    },
                                    sceneTotalDurationMs = if (result.totalDurationMs > 0L) {
                                        result.totalDurationMs
                                    } else {
                                        it.sceneTotalDurationMs
                                    }
                                )
                            }
                        }
                        is SceneExplainResult.Cancelled -> Unit
                        is SceneExplainResult.NoFrameAvailable -> {
                            speak(PhraseBook.sceneNoFrame)
                        }
                        is SceneExplainResult.ModelNotInstalled -> {
                            speak(PhraseBook.sceneModelNotInstalled)
                        }
                        is SceneExplainResult.ModelLoadFailed -> {
                            val summary = PhraseBook.describe(detectedObjects)
                            val stageMsg = PhraseBook.sceneStageModelLoadFailed(result.reason)
                            val fallback = SpokenText(
                                hi = stageMsg.hi + " " + summary.hi,
                                en = stageMsg.en + " " + summary.en
                            )
                            speak(fallback)
                        }
                        is SceneExplainResult.TimedOut -> {
                            val timeoutSec = (result.timeoutMs / 1000L).coerceAtLeast(1L)
                            val summary = PhraseBook.describe(detectedObjects)
                            val timeoutMsg = PhraseBook.sceneStageTimeout(timeoutSec)
                            val fallback = SpokenText(
                                hi = timeoutMsg.hi + " " + summary.hi,
                                en = timeoutMsg.en + " " + summary.en
                            )
                            speak(fallback)
                        }
                        is SceneExplainResult.LowMemory -> {
                            val summary = PhraseBook.describe(detectedObjects)
                            val fallback = SpokenText(
                                hi = PhraseBook.sceneLowMemoryFallback.hi + " " + summary.hi,
                                en = PhraseBook.sceneLowMemoryFallback.en + " " + summary.en
                            )
                            speak(fallback)
                        }
                        is SceneExplainResult.Failure -> {
                            val summary = PhraseBook.describe(detectedObjects)
                            val errMsg = PhraseBook.sceneStageError(result.reason)
                            val fallback = SpokenText(
                                hi = errMsg.hi + " " + summary.hi,
                                en = errMsg.en + " " + summary.en
                            )
                            speak(fallback)
                        }
                    }
                }
            } finally {
                if (!snapshot.isRecycled) {
                    snapshot.recycle()
                }
                if (_uiState.value.autoReleaseSceneModelAfterUse) {
                    runCatching { sceneExplainer.releaseMemory() }
                }
                val afterDiag = SceneDiagnosticsCollector.collect(getApplication())
                cameraAnalyzer.isPaused = false
                _uiState.update {
                    it.copy(
                        isExplainingScene = false,
                        sceneMemoryThermalText = afterDiag.toCompactSummary()
                    )
                }
                if (!speech.hasActiveOrPendingSpeech()) {
                    syncContinuousListening(delayMs = 300L)
                }
            }
        }
    }

    fun cancelSceneExplanation() {
        if (!_uiState.value.isExplainingScene && sceneExplainJob?.isActive != true) return
        Log.i(SCENE_TAG, "Cancelling active scene explanation on user action")
        sceneExplainer.cancel()
        sceneExplainJob?.cancel()
        sceneExplainJob = null
        if (_uiState.value.autoReleaseSceneModelAfterUse) {
            runCatching { sceneExplainer.releaseMemory() }
        }
        cameraAnalyzer.isPaused = false
        speech.stopSpeaking()
        val diag = SceneDiagnosticsCollector.collect(getApplication())
        _uiState.update {
            it.copy(
                isExplainingScene = false,
                sceneCurrentStage = SceneStage.CANCELLED,
                sceneStageLabel = SceneStage.CANCELLED.label,
                sceneStageHistoryText = it.sceneStageHistoryText + "\n -> " + SceneStage.CANCELLED.label,
                sceneMemoryThermalText = diag.toCompactSummary()
            )
        }
        speak(PhraseBook.sceneCancelled, flush = true)
    }

    fun toggleSceneSpokenDiagnostics() {
        val next = !_uiState.value.sceneSpokenDiagnosticsEnabled
        Log.i(SCENE_TAG, "Spoken stage announcements set to $next")
        _uiState.update { it.copy(sceneSpokenDiagnosticsEnabled = next) }
    }

    fun toggleSimulatedSceneRunner() {
        val enableSimulated = !_uiState.value.usingSimulatedSceneRunner
        try {
            sceneExplainer.close()
        } catch (_: Throwable) {
        }
        val app = getApplication<Application>()
        sceneExplainer = if (enableSimulated) {
            Log.i(SCENE_TAG, "Switched SceneExplainer to SimulatedSceneLmRunner for on-device stage diagnostics")
            LiteRtSceneExplainer(
                modelStore = sceneModelStore,
                memoryGuard = AndroidMemoryGuard(app),
                runner = SimulatedSceneLmRunner(),
                context = app,
                allowSimulatedWithoutModelFile = true,
                autoReleaseAfterUseProvider = { _uiState.value.autoReleaseSceneModelAfterUse }
            )
        } else {
            Log.i(SCENE_TAG, "Switched SceneExplainer to production OfficialLiteRtLmRunner")
            LiteRtSceneExplainer(
                context = app,
                modelStore = sceneModelStore,
                autoReleaseAfterUseProvider = { _uiState.value.autoReleaseSceneModelAfterUse }
            )
        }
        _uiState.update { it.copy(usingSimulatedSceneRunner = enableSimulated) }
        refreshSceneModelStatus()
    }

    fun setSceneExplainerForTesting(explainer: SceneExplainer) {
        sceneExplainer = explainer
        refreshSceneModelStatus()
    }

    fun setFaceEmbedderForTesting(embedder: FaceEmbedder) {
        faceEmbedder = embedder
        _uiState.update {
            it.copy(
                usingTestFakeEmbedder = embedder is FakeFaceEmbedder,
                faceEmbedderAvailable = embedder.isAvailable,
                faceEmbedderDescription = embedder.modelDescription
            )
        }
    }

    fun setFaceDetectorForTesting(detectorEngine: FaceDetectorEngine?) {
        faceDetector = detectorEngine
    }

    fun toggleTestFakeEmbedder() {
        val enableFake = !_uiState.value.usingTestFakeEmbedder
        try {
            faceEmbedder.close()
        } catch (_: Throwable) {
        }
        faceEmbedder = if (enableFake) {
            Log.i(FACE_TAG, "Switched to FakeFaceEmbedder for on-device state machine testing")
            FakeFaceEmbedder()
        } else {
            Log.i(FACE_TAG, "Switched to production MediaPipeFaceEmbedder.createOrFallback")
            MediaPipeFaceEmbedder.createOrFallback(getApplication(), _uiState.value.faceModelChoice)
        }
        _uiState.update {
            it.copy(
                usingTestFakeEmbedder = enableFake,
                faceEmbedderAvailable = faceEmbedder.isAvailable,
                faceEmbedderDescription = faceEmbedder.modelDescription
            )
        }
        refreshFaceModelStatus()
    }

    fun setContinuousVoiceListening(enabled: Boolean, announce: Boolean = true) {
        prefs.edit().putBoolean(KEY_CONTINUOUS_VOICE, enabled).apply()
        continuousErrorStreak = 0
        continuousRecognizerUnavailable = false
        _uiState.update { it.copy(continuousVoiceListening = enabled) }
        if (!enabled) {
            cancelPendingContinuousRetry()
            if (_uiState.value.isPassiveVoiceStandby) {
                speech.stopListening()
            }
        } else {
            syncContinuousListening(delayMs = 200L)
        }
        if (announce) {
            val lang = _uiState.value.spokenLanguage
            _uiState.update {
                it.copy(
                    lastMessage = if (enabled) {
                        PhraseBook.passiveListeningBadge.forLanguage(lang)
                    } else {
                        PhraseBook.ready.forLanguage(lang)
                    }
                )
            }
        }
    }

    fun setFaceModelChoice(choice: FaceModelChoice) {
        if (choice == _uiState.value.faceModelChoice) return
        prefs.edit().putString(KEY_FACE_MODEL_CHOICE, choice.id).apply()
        faceModelStore.preferredChoice = choice
        _uiState.update { it.copy(faceModelChoice = choice) }
        reloadFaceEmbedder(choice)
    }

    fun grantFaceModelDownloadConsent() {
        prefs.edit().putBoolean(KEY_FACE_MODEL_CONSENT, true).apply()
        _uiState.update { it.copy(faceModelConsentGranted = true) }
        speak(PhraseBook.faceModelConsentNotice)
    }

    fun deleteInstalledFaceModel() {
        if (_uiState.value.faceModelImporting) return
        try {
            faceEmbedder.close()
        } catch (_: Throwable) {
        }
        faceModelStore.deleteInstalledModels()
        reloadFaceEmbedder(_uiState.value.faceModelChoice)
        speak(PhraseBook.faceModelDeletedConfirmation, flush = true, repeatable = false)
    }

    fun refreshFaceModelStatus() {
        val selectedChoice = _uiState.value.faceModelChoice
        val resolvedFile = faceModelStore.resolveInstalledModelFile(selectedChoice)
        val installed = faceEmbedder.isAvailable || resolvedFile != null
        val lang = _uiState.value.spokenLanguage
        val pathSummary = resolvedFile?.let { file ->
            val sizeMb = (file.length() / (1024L * 1024L)).coerceAtLeast(1L)
            "${file.name} (${sizeMb} MB) · ${file.absolutePath}"
        } ?: faceModelStore.searchedPathsDescription(selectedChoice)
        _uiState.update {
            it.copy(
                faceModelInstalled = installed,
                faceEmbedderAvailable = faceEmbedder.isAvailable,
                faceEmbedderDescription = faceEmbedder.modelDescription,
                faceModelStatusText = if (faceEmbedder.isAvailable) {
                    "${PhraseBook.faceModelInstalledReady.forLanguage(lang)} (${faceEmbedder.modelDescription})"
                } else {
                    PhraseBook.faceModelNotInstalledLabel.forLanguage(lang)
                },
                faceModelSideloadPath = pathSummary
            )
        }
    }

    private fun reloadFaceEmbedder(choice: FaceModelChoice = _uiState.value.faceModelChoice) {
        if (_uiState.value.usingTestFakeEmbedder) {
            refreshFaceModelStatus()
            return
        }
        try {
            faceEmbedder.close()
        } catch (_: Throwable) {
        }
        faceEmbedder = MediaPipeFaceEmbedder.createOrFallback(getApplication(), choice)
        lastMissingEmbedderAnnouncedAtMs = 0L
        refreshFaceModelStatus()
    }

    fun importFaceModelFromUri(uri: Uri) {
        if (_uiState.value.faceModelImporting) return
        val lang = _uiState.value.spokenLanguage
        val currentChoice = _uiState.value.faceModelChoice
        _uiState.update {
            it.copy(
                faceModelImporting = true,
                faceModelStatusText = PhraseBook.faceModelImporting.forLanguage(lang)
            )
        }
        speak(PhraseBook.faceModelImporting)

        viewModelScope.launch(Dispatchers.IO) {
            val result = faceModelStore.importFromUri(
                uri = uri,
                targetChoice = currentChoice,
                onProgress = { copiedBytes ->
                    val mbCopied = copiedBytes / (1024L * 1024L)
                    val progressText = if (mbCopied > 0L) {
                        "${PhraseBook.faceModelImporting.forLanguage(lang)} ($mbCopied MB)"
                    } else {
                        PhraseBook.faceModelImporting.forLanguage(lang)
                    }
                    _uiState.update { state -> state.copy(faceModelStatusText = progressText) }
                }
            )
            withContext(Dispatchers.Main) {
                val importedFile = result.getOrNull()
                if (importedFile != null) {
                    val matchedChoice = FaceModelChoice.fromFilename(importedFile.name) ?: currentChoice
                    prefs.edit().putString(KEY_FACE_MODEL_CHOICE, matchedChoice.id).apply()
                    faceModelStore.preferredChoice = matchedChoice
                    if (_uiState.value.usingTestFakeEmbedder) {
                        _uiState.update { it.copy(usingTestFakeEmbedder = false) }
                    }
                    reloadFaceEmbedder(matchedChoice)
                    _uiState.update {
                        it.copy(
                            faceModelImporting = false,
                            faceModelChoice = matchedChoice,
                            faceModelInstalled = faceEmbedder.isAvailable
                        )
                    }
                    if (faceEmbedder.isAvailable) {
                        speak(PhraseBook.faceModelInstalledReady)
                    } else {
                        _uiState.update {
                            it.copy(
                                faceModelStatusText = PhraseBook.faceModelImportFailed.forLanguage(it.spokenLanguage)
                            )
                        }
                        speak(PhraseBook.faceModelImportFailed)
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            faceModelImporting = false,
                            faceModelInstalled = faceEmbedder.isAvailable,
                            faceModelStatusText = PhraseBook.faceModelImportFailed.forLanguage(it.spokenLanguage)
                        )
                    }
                    speak(PhraseBook.faceModelImportFailed)
                }
            }
        }
    }

    fun setSceneVlmChoice(choice: SceneVlmChoice) {
        if (choice == _uiState.value.sceneVlmChoice) return
        prefs.edit().putString(KEY_SCENE_VLM_CHOICE, choice.id).apply()
        sceneModelStore.preferredChoice = choice
        runCatching { sceneExplainer.releaseMemory() }
        _uiState.update { it.copy(sceneVlmChoice = choice) }
        refreshSceneModelStatus()
    }

    fun setAutoReleaseSceneModelAfterUse(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SCENE_AUTO_RELEASE, enabled).apply()
        _uiState.update { it.copy(autoReleaseSceneModelAfterUse = enabled) }
        if (enabled && !_uiState.value.isExplainingScene) {
            runCatching { sceneExplainer.releaseMemory() }
        }
    }

    fun deleteInstalledSceneModel() {
        if (_uiState.value.isExplainingScene || _uiState.value.sceneModelImporting) return
        runCatching { sceneExplainer.releaseMemory() }
        sceneModelStore.deleteInstalledModels()
        refreshSceneModelStatus()
        speak(PhraseBook.sceneModelDeletedConfirmation, flush = true, repeatable = false)
    }

    fun refreshSceneModelStatus() {
        val resolvedFile = sceneModelStore.resolveInstalledModelFile()
        val installed = sceneExplainer.isModelInstalled || resolvedFile != null
        val lang = _uiState.value.spokenLanguage
        val diag = SceneDiagnosticsCollector.collect(getApplication())
        val selectedChoice = _uiState.value.sceneVlmChoice
        val pathSummary = resolvedFile?.let { file ->
            val sizeMb = (file.length() / (1024L * 1024L)).coerceAtLeast(1L)
            "${file.name} (${sizeMb} MB) · ${file.absolutePath}"
        } ?: sceneModelStore.searchedPathsDescription(selectedChoice)
        _uiState.update {
            it.copy(
                sceneModelInstalled = installed,
                sceneModelStatusText = if (installed) {
                    val activeName = resolvedFile?.name ?: selectedChoice.filename
                    "${PhraseBook.sceneModelInstalledReady.forLanguage(lang)} ($activeName)"
                } else {
                    PhraseBook.sceneModelNotInstalledLabel.forLanguage(lang)
                },
                sceneModelSideloadPath = pathSummary,
                deviceTotalRamMb = diag.totalRamMb,
                sceneMemoryThermalText = diag.toCompactSummary()
            )
        }
    }

    fun grantSceneModelDownloadConsent() {
        prefs.edit().putBoolean(KEY_SCENE_MODEL_CONSENT, true).apply()
        _uiState.update { it.copy(sceneModelConsentGranted = true) }
        speak(PhraseBook.sceneModelConsentNotice)
    }

    fun importSceneModelFromUri(uri: Uri) {
        if (_uiState.value.sceneModelImporting) return
        val lang = _uiState.value.spokenLanguage
        val currentChoice = _uiState.value.sceneVlmChoice
        _uiState.update {
            it.copy(
                sceneModelImporting = true,
                sceneModelStatusText = PhraseBook.sceneModelImporting.forLanguage(lang)
            )
        }
        speak(PhraseBook.sceneModelImporting)

        viewModelScope.launch(Dispatchers.IO) {
            val result = sceneModelStore.importFromUri(
                uri = uri,
                targetChoice = currentChoice,
                expectedSha256 = null,
                onProgress = { copiedBytes ->
                    val mbCopied = copiedBytes / (1024L * 1024L)
                    val progressText = "${PhraseBook.sceneModelImporting.forLanguage(lang)} ($mbCopied MB)"
                    _uiState.update { it.copy(sceneModelStatusText = progressText) }
                }
            )
            withContext(Dispatchers.Main) {
                val importedFile = result.getOrNull()
                if (importedFile != null) {
                    val matchedChoice = SceneVlmChoice.fromFilename(importedFile.name) ?: currentChoice
                    prefs.edit().putString(KEY_SCENE_VLM_CHOICE, matchedChoice.id).apply()
                    sceneModelStore.preferredChoice = matchedChoice
                    runCatching { sceneExplainer.releaseMemory() }
                    _uiState.update {
                        it.copy(
                            sceneModelImporting = false,
                            sceneVlmChoice = matchedChoice,
                            sceneModelInstalled = true
                        )
                    }
                    refreshSceneModelStatus()
                    speak(PhraseBook.sceneModelInstalledReady)
                } else {
                    _uiState.update {
                        it.copy(
                            sceneModelImporting = false,
                            sceneModelInstalled = sceneModelStore.isModelInstalled(),
                            sceneModelStatusText = PhraseBook.sceneModelImportFailed.forLanguage(it.spokenLanguage)
                        )
                    }
                    speak(PhraseBook.sceneModelImportFailed)
                }
            }
        }
    }

    fun startVoiceCommand() {
        val state = _uiState.value
        if (state.screen == Screen.MAIN && !state.cameraPermission) {
            speak(PhraseBook.cameraPermission)
            return
        }
        if (state.isListening) {
            Log.d(SpeechController.VOICE_TAG, "Push-to-talk pressed while listening -> stopping listening")
            speech.stopListening()
            return
        }
        cancelPendingContinuousRetry()
        Log.d(SpeechController.VOICE_TAG, "Push-to-talk triggered (lang=${state.language.tag})")
        speech.startListening(state.language, interactive = true)
    }

    private fun cancelPendingContinuousRetry() {
        continuousRetryRunnable?.let { voiceLoopHandler.removeCallbacks(it) }
        continuousRetryRunnable = null
    }

    private fun shouldRunContinuousListening(): Boolean {
        val state = _uiState.value
        if (!state.continuousVoiceListening) return false
        if (!state.hasMicPermission || isHostPaused || continuousRecognizerUnavailable) return false
        if (state.isSpeaking || speech.hasActiveOrPendingSpeech()) return false
        if (state.isListening || state.isPassiveVoiceStandby || speech.isActivelyListening()) return false
        if (autoListenAfterTts || registrationStateMachine.isActive || pendingVoiceDelete != null) return false
        if (state.isExplainingScene || state.isReadingText || state.benchmarkRunning || state.selfTestRunning) return false
        val onVoiceEligibleScreen = when (state.screen) {
            Screen.MAIN -> state.cameraPermission
            Screen.VOICE_DEBUG,
            Screen.FACE_DEBUG -> true
            else -> false
        }
        return onVoiceEligibleScreen
    }

    private fun syncContinuousListening(delayMs: Long = 150L) {
        cancelPendingContinuousRetry()
        if (!shouldRunContinuousListening()) {
            if (_uiState.value.isPassiveVoiceStandby &&
                !_uiState.value.continuousVoiceListening
            ) {
                speech.stopListening()
            }
            return
        }
        val action = Runnable {
            continuousRetryRunnable = null
            if (!shouldRunContinuousListening()) return@Runnable
            speech.startListening(_uiState.value.language, interactive = false)
        }
        continuousRetryRunnable = action
        if (delayMs <= 0L) {
            action.run()
        } else {
            voiceLoopHandler.postDelayed(action, delayMs)
        }
    }

    fun readText() {
        if (_uiState.value.isExplainingScene) {
            cancelSceneExplanation()
        }
        if (_uiState.value.isReadingText) return

        val state = _uiState.value
        if (!state.cameraPermission) {
            speak(PhraseBook.cameraPermission)
            return
        }
        if (state.cameraError != null) {
            speak(PhraseBook.cameraError)
            return
        }

        val snapshot = cameraAnalyzer.snapshotLatestBitmap()
        if (snapshot == null) {
            speak(PhraseBook.sceneNoFrame)
            return
        }

        _uiState.update { it.copy(isReadingText = true) }
        val userLanguage = state.spokenLanguage

        readTextJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val result = textReader.readText(
                    frameBitmap = snapshot,
                    fallbackLanguage = userLanguage
                )
                withContext(Dispatchers.Main) {
                    when (result) {
                        is TextReadResult.Success -> {
                            val displayLines = mutableListOf<String>()
                            result.segments.forEachIndexed { index, segment ->
                                displayLines += segment.text
                                speech.speakSentence(
                                    sentence = segment.text,
                                    language = segment.language,
                                    flush = index == 0
                                )
                            }
                            if (result.cutOffEdges.isNotEmpty()) {
                                val guidance = PhraseBook.readTextCutOffGuidance(result.cutOffEdges)
                                    .forLanguage(userLanguage)
                                displayLines += guidance
                                speech.speakSentence(
                                    sentence = guidance,
                                    language = userLanguage,
                                    flush = false
                                )
                            } else if (result.lowSharpnessWarning) {
                                val blurNotice = PhraseBook.readTextBlurry.forLanguage(userLanguage)
                                displayLines += blurNotice
                                speech.speakSentence(
                                    sentence = blurNotice,
                                    language = userLanguage,
                                    flush = false
                                )
                            }
                            _uiState.update {
                                it.copy(lastMessage = displayLines.joinToString(" "))
                            }
                        }
                        is TextReadResult.BlurryFrame -> {
                            speak(PhraseBook.readTextBlurry)
                        }
                        is TextReadResult.CutOffOnly -> {
                            speak(PhraseBook.readTextCutOffGuidance(result.edges))
                        }
                        is TextReadResult.NoTextFound -> {
                            speak(PhraseBook.readTextNoText)
                        }
                        is TextReadResult.NoFrameAvailable -> {
                            speak(PhraseBook.sceneNoFrame)
                        }
                        is TextReadResult.Failure -> {
                            speak(PhraseBook.readTextError)
                        }
                    }
                }
            } finally {
                if (!snapshot.isRecycled) {
                    snapshot.recycle()
                }
                _uiState.update { it.copy(isReadingText = false) }
                if (!speech.hasActiveOrPendingSpeech()) {
                    syncContinuousListening(delayMs = 300L)
                }
            }
        }
    }

    fun setTextReaderForTesting(reader: TextReader) {
        textReader = reader
    }

    // Phase 4: Known People consent, voice commands, and Caregiver Mode actions
    fun speakKnownPeopleConsent() {
        speak(PhraseBook.knownPeopleConsentNotice)
    }

    fun setKnownPeopleEnabled(enabled: Boolean, announce: Boolean = true) {
        prefs.edit().putBoolean(KEY_KNOWN_PEOPLE_ENABLED, enabled).apply()
        if (!enabled) {
            autoListenAfterTts = false
            registrationVoiceRetryCount = 0
            registrationTimeoutJob?.cancel()
            registrationStateMachine.cancelAndDiscard()
            knownPersonTracker.clear()
            pendingVoiceDelete = null
        }
        Log.i(
            FACE_TAG,
            "setKnownPeopleEnabled($enabled), embedderAvailable=${faceEmbedder.isAvailable} (${faceEmbedder.modelDescription})"
        )
        _uiState.update {
            it.copy(
                knownPeopleEnabled = enabled,
                micPermissionRequestTrigger = if (enabled && !it.hasMicPermission && announce) {
                    it.micPermissionRequestTrigger + 1
                } else {
                    it.micPermissionRequestTrigger
                },
                hasPendingFaceRegistration = registrationStateMachine.hasPendingCaregiverRegistration,
                faceRegistrationStage = registrationStateMachine.stage,
                faceStateLabel = registrationStateMachine.stage.label,
                faceTransitionHistoryText = registrationStateMachine.transitionHistory
                    .joinToString(" -> ") { s -> s.label }
            )
        }
        if (announce) {
            if (enabled) {
                if (!faceEmbedder.isAvailable) {
                    Log.w(FACE_TAG, "Known People enabled while face embedding model is missing -> speaking warning aloud")
                    lastMissingEmbedderAnnouncedAtMs = SystemClock.elapsedRealtime()
                    speak(
                        SpokenText(
                            hi = PhraseBook.knownPeopleEnabledConfirmation.hi + " " + PhraseBook.faceEmbeddingModelMissing.hi,
                            en = PhraseBook.knownPeopleEnabledConfirmation.en + " " + PhraseBook.faceEmbeddingModelMissing.en
                        )
                    )
                } else {
                    speak(PhraseBook.knownPeopleEnabledConfirmation)
                }
            } else {
                speak(PhraseBook.knownPeopleDisabledConfirmation)
            }
        }
    }

    fun setKnownPeopleSaveThumbnails(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KNOWN_PEOPLE_THUMBNAILS, enabled).apply()
        if (!enabled) {
            encryptedFaceStore.stripAllThumbnails()
        }
        _uiState.update {
            it.copy(
                knownPeopleSaveThumbnails = enabled,
                registeredPeople = encryptedFaceStore.listPeople()
            )
        }
    }

    fun refreshRegisteredPeople() {
        _uiState.update {
            it.copy(
                registeredPeople = encryptedFaceStore.listPeople(),
                hasPendingFaceRegistration = registrationStateMachine.hasPendingCaregiverRegistration
            )
        }
    }

    fun openCaregiverMode() {
        tracker.clear()
        val lockoutSec = (caregiverPinManager.remainingLockoutMs() + 999L) / 1000L
        _uiState.update {
            it.copy(
                screen = Screen.CAREGIVER,
                cameraReady = false,
                caregiverPinConfigured = caregiverPinManager.isPinConfigured(),
                caregiverUnlocked = false,
                caregiverLockoutSeconds = lockoutSec,
                caregiverPinError = "",
                registeredPeople = encryptedFaceStore.listPeople(),
                hasPendingFaceRegistration = registrationStateMachine.hasPendingCaregiverRegistration
            )
        }
    }

    fun closeCaregiverMode() {
        _uiState.update {
            it.copy(
                screen = Screen.SETTINGS,
                caregiverUnlocked = false,
                caregiverPinError = ""
            )
        }
    }

    fun createCaregiverPin(pin: String) {
        val ok = caregiverPinManager.setPin(pin)
        if (ok) {
            _uiState.update {
                it.copy(
                    caregiverPinConfigured = true,
                    caregiverUnlocked = true,
                    caregiverLockoutSeconds = 0L,
                    caregiverPinError = "",
                    registeredPeople = encryptedFaceStore.listPeople()
                )
            }
        }
    }

    fun unlockCaregiverMode(pin: String) {
        val lang = _uiState.value.spokenLanguage
        when (val result = caregiverPinManager.verifyPin(pin)) {
            is CaregiverPinManager.VerifyResult.Success -> {
                _uiState.update {
                    it.copy(
                        caregiverUnlocked = true,
                        caregiverLockoutSeconds = 0L,
                        caregiverPinError = "",
                        registeredPeople = encryptedFaceStore.listPeople()
                    )
                }
            }
            is CaregiverPinManager.VerifyResult.InvalidPin -> {
                val msg = PhraseBook.caregiverPinInvalid(result.remainingAttempts)
                _uiState.update {
                    it.copy(
                        caregiverUnlocked = false,
                        caregiverPinError = msg.forLanguage(lang)
                    )
                }
                speak(msg)
            }
            is CaregiverPinManager.VerifyResult.LockedOut -> {
                val sec = (result.remainingLockoutMs + 999L) / 1000L
                val msg = PhraseBook.caregiverLockedOut(sec)
                _uiState.update {
                    it.copy(
                        caregiverUnlocked = false,
                        caregiverLockoutSeconds = sec,
                        caregiverPinError = msg.forLanguage(lang)
                    )
                }
                speak(msg)
            }
            is CaregiverPinManager.VerifyResult.PinNotConfigured -> {
                _uiState.update { it.copy(caregiverPinConfigured = false) }
            }
        }
    }

    fun submitCaregiverTypedRegistrationName(typedName: String) {
        val completed = registrationStateMachine.submitCaregiverTypedName(typedName) ?: return
        applyRegistrationTransition(completed)
    }

    fun renamePersonInCaregiverMode(personId: String, newName: String) {
        if (!_uiState.value.caregiverUnlocked) return
        if (encryptedFaceStore.renamePerson(personId, newName)) {
            refreshRegisteredPeople()
        }
    }

    fun deletePersonInCaregiverMode(personId: String) {
        if (!_uiState.value.caregiverUnlocked) return
        val name = encryptedFaceStore.listPeople().firstOrNull { it.id == personId }?.name
        if (encryptedFaceStore.deletePersonById(personId)) {
            knownPersonTracker.forgetPersonCooldown(personId)
            refreshRegisteredPeople()
            if (name != null) {
                speak(PhraseBook.faceForgotConfirmation(name))
            }
        }
    }

    fun deleteEveryoneInCaregiverMode() {
        if (!_uiState.value.caregiverUnlocked) return
        encryptedFaceStore.deleteEveryone()
        knownPersonTracker.clear()
        registrationStateMachine.resetAll()
        refreshRegisteredPeople()
        syncFaceDebugState()
        speak(PhraseBook.faceDeletedEveryoneConfirmation)
    }

    internal fun handleTranscript(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        handleTranscriptCandidates(listOf(trimmed), fromInteractiveSession = true)
    }

    internal fun handleTranscriptCandidates(
        candidates: List<String>,
        fromInteractiveSession: Boolean = true
    ) {
        val now = SystemClock.elapsedRealtime()
        val cleaned = candidates.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) {
            syncContinuousListening()
            return
        }

        val primaryText = cleaned.first()
        val matchedCommand = VoiceCommandMatcher.matchBest(cleaned)
        Log.d(
            SpeechController.VOICE_TAG,
            "Recognized='$primaryText' (interactive=$fromInteractiveSession, candidates=$cleaned) -> command=${matchedCommand.debugLabel}"
        )
        _uiState.update {
            it.copy(
                lastRecognizedText = primaryText,
                lastMatchedCommand = matchedCommand.debugLabel,
                lastVoiceErrorText = ""
            )
        }

        // 0. Always honor STOP immediately across all modes.
        if (matchedCommand is VoiceCommand.Stop) {
            stopAllSpeechAndActions()
            return
        }

        // 1. Always honor global privacy/control commands first (interrupting any active registration
        // and immediately zeroing temporary embeddings).
        if (matchedCommand is VoiceCommand.TurnOffFaceRecognition) {
            setKnownPeopleEnabled(false, announce = true)
            return
        }

        if (matchedCommand is VoiceCommand.DeleteEveryone) {
            registrationStateMachine.cancelAndDiscard()
            syncFaceDebugState()
            pendingVoiceDelete = PendingVoiceDelete.DeleteEveryone
            speak(PhraseBook.faceDeleteEveryoneConfirmPrompt)
            return
        }

        if (matchedCommand is VoiceCommand.ForgetPerson) {
            val forgetTarget = matchedCommand.targetName
            registrationStateMachine.cancelAndDiscard()
            syncFaceDebugState()
            val exists = encryptedFaceStore.listPeople().any { person ->
                val pLower = person.name.lowercase()
                val tLower = forgetTarget.lowercase()
                pLower == tLower || pLower.contains(tLower) || tLower.contains(pLower)
            }
            if (!exists) {
                pendingVoiceDelete = null
                speak(PhraseBook.faceNotFoundToForget(forgetTarget))
            } else {
                pendingVoiceDelete = PendingVoiceDelete.ForgetPerson(forgetTarget)
                speak(PhraseBook.faceForgetConfirmPrompt(forgetTarget))
            }
            return
        }

        // 2. Handle confirmation of pending voice delete ("forget <name>" or "delete everyone")
        val pendingDelete = pendingVoiceDelete
        if (pendingDelete != null) {
            pendingVoiceDelete = null
            if (matchedCommand is VoiceCommand.Yes || PhraseBook.isYesResponse(primaryText)) {
                when (pendingDelete) {
                    is PendingVoiceDelete.ForgetPerson -> {
                        val deletedName = encryptedFaceStore.deletePersonByName(pendingDelete.targetName)
                        refreshRegisteredPeople()
                        if (deletedName != null) {
                            speak(PhraseBook.faceForgotConfirmation(deletedName))
                        } else {
                            speak(PhraseBook.faceNotFoundToForget(pendingDelete.targetName))
                        }
                    }
                    is PendingVoiceDelete.DeleteEveryone -> {
                        encryptedFaceStore.deleteEveryone()
                        knownPersonTracker.clear()
                        registrationStateMachine.resetAll()
                        refreshRegisteredPeople()
                        syncFaceDebugState()
                        speak(PhraseBook.faceDeletedEveryoneConfirmation)
                    }
                }
                return
            } else if (
                matchedCommand is VoiceCommand.No ||
                PhraseBook.isNoResponse(primaryText) ||
                PhraseBook.isCancelCommand(primaryText)
            ) {
                speak(PhraseBook.faceDeleteCancelledConfirmation)
                return
            }
        }

        // 3. Handle core voice commands: repeat, switch model, read text, describe scene.
        when (matchedCommand) {
            is VoiceCommand.Repeat -> {
                repeatLastSpoken()
                return
            }
            is VoiceCommand.SwitchModel -> {
                if (registrationStateMachine.isActive) {
                    registrationStateMachine.cancelAndDiscard()
                    syncFaceDebugState()
                }
                switchVisionModel()
                return
            }
            is VoiceCommand.ReadText -> {
                if (registrationStateMachine.isActive) {
                    registrationStateMachine.cancelAndDiscard()
                    syncFaceDebugState()
                }
                readText()
                return
            }
            is VoiceCommand.DescribeScene -> {
                if (registrationStateMachine.isActive) {
                    registrationStateMachine.cancelAndDiscard()
                    syncFaceDebugState()
                }
                if (visionModelMode == VisionModelMode.SCENE_VLM && sceneExplainer.isModelInstalled) {
                    explainScene()
                } else {
                    describeAroundMe()
                }
                return
            }
            else -> Unit
        }

        // 4. If the registration state machine is active, route the voice response to it.
        if (registrationStateMachine.isActive) {
            val awaitingYesNo =
                registrationStateMachine.stage == FaceRegistrationStateMachine.Stage.AWAIT_YES_NO ||
                    registrationStateMachine.stage == FaceRegistrationStateMachine.Stage.CONFIRM_NAME
            val effectiveTranscript = when {
                awaitingYesNo && matchedCommand is VoiceCommand.Yes && !PhraseBook.isYesResponse(primaryText) -> "yes"
                awaitingYesNo && matchedCommand is VoiceCommand.No && !PhraseBook.isNoResponse(primaryText) -> "no"
                else -> primaryText
            }
            Log.d(
                FACE_TAG,
                "Routing voice transcript '$effectiveTranscript' to FaceRegistrationStateMachine (stage=${registrationStateMachine.stage.label})"
            )
            val transition = registrationStateMachine.onVoiceTranscript(effectiveTranscript, now)
            applyRegistrationTransition(transition)
            return
        }

        // 5. Handle standalone Yes / No when no prompt is active.
        if (matchedCommand is VoiceCommand.Yes) {
            if (fromInteractiveSession) {
                repeatLastSpoken()
            } else {
                syncContinuousListening()
            }
            return
        }
        if (matchedCommand is VoiceCommand.No) {
            if (_uiState.value.isExplainingScene) {
                cancelSceneExplanation()
            } else if (fromInteractiveSession) {
                speak(PhraseBook.sceneCancelled, repeatable = false)
            } else {
                syncContinuousListening()
            }
            return
        }

        if (fromInteractiveSession) {
            speak(PhraseBook.notUnderstood, repeatable = false)
        } else {
            // Passive background standby ignores unrecognized background speech silently.
            syncContinuousListening()
        }
    }

    fun setDetectorModel(choice: DetectorModelChoice, announce: Boolean = true) {
        val newConfig = choice.toConfig()
        prefs.edit().putString(KEY_DETECTOR_MODEL, choice.modelId).apply()
        detectorConfig = newConfig
        tracker.clear()

        val spokenAnnouncement = when (choice) {
            DetectorModelChoice.EFFICIENTDET_LITE2 -> PhraseBook.modelSwitchedToEfficientDet
            DetectorModelChoice.YOLO26N -> PhraseBook.modelSwitchedToYolo26n
        }

        _uiState.update {
            it.copy(
                detectorModelChoice = choice,
                activeVisionModelLabel = choice.modelDescription,
                modelReady = false,
                modelError = null
            )
        }

        if (announce) {
            Log.i(SpeechController.VOICE_TAG, "Switched detector model to ${choice.modelId}")
            speak(spokenAnnouncement)
        }

        detectorReloadJob?.cancel()
        val previousDetector = detector
        detector = null
        detectorReloadJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                previousDetector?.close()
            } catch (_: Throwable) {
            }
            try {
                val engine = DetectorFactory.create(getApplication(), newConfig)
                detector = engine
                withContext(Dispatchers.Main) {
                    _uiState.update {
                        it.copy(
                            detectorModelChoice = choice,
                            activeVisionModelLabel = engine.modelDescription,
                            modelReady = true,
                            modelError = null
                        )
                    }
                }
            } catch (t: Throwable) {
                detector = null
                withContext(Dispatchers.Main) {
                    _uiState.update {
                        it.copy(
                            modelReady = false,
                            modelError = t.message ?: "model load failed"
                        )
                    }
                    speak(PhraseBook.modelError)
                }
            }
        }
    }

    fun switchVisionModel() {
        val nextChoice = _uiState.value.detectorModelChoice.next()
        setDetectorModel(nextChoice, announce = true)
    }

    fun repeatLastSpoken() {
        Log.d(SpeechController.VOICE_TAG, "Repeating last spoken message")
        speak(lastRepeatableSpokenText, flush = true, repeatable = false)
    }

    fun stopAllSpeechAndActions() {
        Log.d(SpeechController.VOICE_TAG, "Stopping active speech/actions on STOP command")
        pendingVoiceDelete = null
        autoListenAfterTts = false
        registrationVoiceRetryCount = 0
        registrationTimeoutJob?.cancel()
        if (registrationStateMachine.isActive) {
            registrationStateMachine.cancelAndDiscard()
            syncFaceDebugState()
        }
        if (_uiState.value.isExplainingScene || sceneExplainJob?.isActive == true) {
            sceneExplainer.cancel()
            sceneExplainJob?.cancel()
            sceneExplainJob = null
            if (_uiState.value.autoReleaseSceneModelAfterUse) {
                runCatching { sceneExplainer.releaseMemory() }
            }
            cameraAnalyzer.isPaused = false
            _uiState.update { it.copy(isExplainingScene = false) }
        }
        if (_uiState.value.isReadingText || readTextJob?.isActive == true) {
            readTextJob?.cancel()
            readTextJob = null
            _uiState.update { it.copy(isReadingText = false) }
        }
        speech.stopSpeaking()
        syncContinuousListening(delayMs = 500L)
    }

    fun openVoiceDebug() {
        tracker.clear()
        val availability = speech.checkAvailability()
        _uiState.update {
            it.copy(
                screen = Screen.VOICE_DEBUG,
                cameraReady = false,
                speechRecognitionAvailable = availability.recognitionAvailable,
                onDeviceRecognitionAvailable = availability.onDeviceRecognitionAvailable
            )
        }
        syncContinuousListening(delayMs = 200L)
    }

    fun closeVoiceDebug() {
        _uiState.update { it.copy(screen = Screen.MAIN) }
        syncContinuousListening(delayMs = 200L)
    }

    fun openFaceDebug() {
        tracker.clear()
        refreshFaceModelStatus()
        syncFaceDebugState()
        _uiState.update {
            it.copy(
                screen = Screen.FACE_DEBUG,
                cameraReady = false
            )
        }
        syncContinuousListening(delayMs = 200L)
    }

    fun closeFaceDebug() {
        _uiState.update { it.copy(screen = Screen.MAIN) }
        syncContinuousListening(delayMs = 200L)
    }

    fun openSceneDebug() {
        cancelPendingContinuousRetry()
        if (_uiState.value.isPassiveVoiceStandby) speech.stopListening()
        tracker.clear()
        refreshSceneModelStatus()
        val diag = SceneDiagnosticsCollector.collect(getApplication())
        Log.i(SCENE_TAG, "Opening SceneDebugScreen | ${diag.toCompactSummary()}")
        _uiState.update {
            it.copy(
                screen = Screen.SCENE_DEBUG,
                cameraReady = false,
                sceneMemoryThermalText = diag.toCompactSummary()
            )
        }
    }

    fun closeSceneDebug() {
        _uiState.update { it.copy(screen = Screen.MAIN) }
        syncContinuousListening(delayMs = 200L)
    }

    fun setLanguage(language: AppLanguage) {
        val state = _uiState.value
        if (language == state.language) return
        if (language == AppLanguage.HINDI && !state.hindiAvailable) {
            speak(PhraseBook.hindiVoiceMissing)
            return
        }
        prefs.edit().putString(KEY_LANGUAGE, language.tag).apply()
        _uiState.update {
            it.copy(
                language = language,
                spokenLanguage = language,
                lastMessage = PhraseBook.languageConfirmation(language).forLanguage(language)
            )
        }
        speech.setDesiredLanguage(language)
        speech.speak(PhraseBook.languageConfirmation(language), language, flush = true)
    }

    fun toggleLanguage() {
        setLanguage(_uiState.value.language.next())
    }

    fun setSpeed(speed: SpeechSpeed) {
        if (speed == _uiState.value.speed) return
        prefs.edit().putString(KEY_SPEED, speed.name).apply()
        _uiState.update { it.copy(speed = speed) }
        speech.setSpeed(speed)
        val text = SpokenText(
            PhraseBook.speedConfirmation(speed, AppLanguage.HINDI),
            PhraseBook.speedConfirmation(speed, AppLanguage.ENGLISH)
        )
        speech.speak(text, _uiState.value.language, flush = true)
        _uiState.update { it.copy(lastMessage = text.forLanguage(it.spokenLanguage)) }
    }

    fun cycleSpeed() {
        setSpeed(_uiState.value.speed.next())
    }

    fun setAutoAlerts(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_ALERTS, enabled).apply()
        _uiState.update { it.copy(autoAlerts = enabled) }
    }

    fun setVibration(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VIBRATION, enabled).apply()
        _uiState.update { it.copy(vibration = enabled) }
    }

    fun completeOnboarding() {
        prefs.edit().putBoolean(KEY_ONBOARDING, true).apply()
        _uiState.update {
            it.copy(
                screen = Screen.MAIN,
                lastMessage = if (it.modelReady) {
                    PhraseBook.ready.forLanguage(it.spokenLanguage)
                } else {
                    PhraseBook.modelLoading.forLanguage(it.spokenLanguage)
                }
            )
        }
        if (_uiState.value.modelReady) {
            speak(PhraseBook.ready)
        } else {
            speak(PhraseBook.modelLoading)
        }
        syncContinuousListening()
    }

    fun openSettings() {
        cancelPendingContinuousRetry()
        if (_uiState.value.isPassiveVoiceStandby) speech.stopListening()
        tracker.clear()
        refreshFaceModelStatus()
        _uiState.update { it.copy(screen = Screen.SETTINGS, cameraReady = false) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(screen = Screen.MAIN) }
        syncContinuousListening(delayMs = 200L)
    }

    fun setFrameSource(source: FrameSource) {
        cameraAnalyzer.bindFrameSource(source)
    }

    fun defaultEvalDirectory(): File {
        val app = getApplication<Application>()
        return app.getExternalFilesDir(DEFAULT_EVAL_DIR_NAME)
            ?: File(app.filesDir, DEFAULT_EVAL_DIR_NAME)
    }

    fun defaultFaceEvalDirectory(): File {
        val app = getApplication<Application>()
        return app.getExternalFilesDir(DEFAULT_FACE_EVAL_DIR_NAME)
            ?: File(app.filesDir, DEFAULT_FACE_EVAL_DIR_NAME)
    }

    fun openDebugEvaluation(customFolderPath: String? = null) {
        if (!BuildConfig.DEBUG) return
        cancelPendingContinuousRetry()
        if (_uiState.value.isPassiveVoiceStandby) speech.stopListening()
        tracker.clear()
        val path = customFolderPath?.takeIf { it.isNotBlank() }
            ?: defaultEvalDirectory().absolutePath
        _uiState.update {
            it.copy(
                screen = Screen.DEBUG_EVAL,
                cameraReady = false,
                debugEvalFolderPath = path,
                debugFaceEvalFolderPath = defaultFaceEvalDirectory().absolutePath
            )
        }
    }

    fun closeDebugEvaluation() {
        _uiState.update { it.copy(screen = Screen.MAIN) }
        syncContinuousListening(delayMs = 200L)
    }

    fun runDebugEvaluation(folderOverride: File? = null) {
        if (!BuildConfig.DEBUG) return
        if (_uiState.value.debugEvalRunning) return
        val folder = folderOverride ?: File(
            _uiState.value.debugEvalFolderPath.ifBlank { defaultEvalDirectory().absolutePath }
        )
        _uiState.update {
            it.copy(
                debugEvalFolderPath = folder.absolutePath,
                debugEvalRunning = true,
                debugEvalProgress = "",
                debugEvalReport = null,
                debugEvalSecondaryReport = null,
                debugEvalReports = emptyList()
            )
        }
        speak(PhraseBook.debugEvalRunning)

        viewModelScope.launch(Dispatchers.IO) {
            val activeChoice = _uiState.value.detectorModelChoice
            val currentDetector = detector
            val folderSamples = evaluator.loadSamplesFromFolder(folder)

            // If the evaluation folder has labelled images on disk, evaluate those images.
            // If no labelled images exist yet in the folder, run a 3-frame device latency benchmark
            // across both EfficientDet-Lite2 and YOLO26n so the evaluation harness always shows
            // real measured on-device inference latency for both models.
            val samplesToEvaluate: List<LabelledImageSample> = if (folderSamples.isNotEmpty()) {
                folderSamples
            } else {
                listOf(1, 2, 3).map { idx ->
                    LabelledImageSample(
                        id = "device_latency_frame_$idx",
                        groundTruth = emptyList(),
                        bitmapLoader = {
                            cameraAnalyzer.snapshotLatestBitmap()
                                ?: Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
                        }
                    )
                }
            }

            val reportsByChoice = LinkedHashMap<DetectorModelChoice, EvaluationReport>()
            for (choice in listOf(DetectorModelChoice.EFFICIENTDET_LITE2, DetectorModelChoice.YOLO26N)) {
                val reuseCurrent = currentDetector != null && choice == activeChoice &&
                    currentDetector.modelId == choice.modelId
                val engine = if (reuseCurrent) {
                    currentDetector!!
                } else {
                    DetectorFactory.create(getApplication(), choice.toConfig())
                }
                try {
                    val report = evaluator.evaluateSamples(
                        datasetPath = folder.absolutePath,
                        samples = samplesToEvaluate,
                        detector = engine,
                        onProgress = { done, total ->
                            _uiState.update { state ->
                                state.copy(debugEvalProgress = "${choice.name}: $done / $total")
                            }
                        }
                    )
                    reportsByChoice[choice] = report
                } finally {
                    if (!reuseCurrent) {
                        try {
                            engine.close()
                        } catch (_: Throwable) {
                        }
                    }
                }
            }

            val primaryReport = reportsByChoice[activeChoice]
                ?: reportsByChoice[DetectorModelChoice.EFFICIENTDET_LITE2]
            val secondaryChoice = activeChoice.next()
            val secondaryReport = reportsByChoice[secondaryChoice]
            val allReports = listOfNotNull(
                reportsByChoice[DetectorModelChoice.EFFICIENTDET_LITE2],
                reportsByChoice[DetectorModelChoice.YOLO26N]
            )
            val effReport = reportsByChoice[DetectorModelChoice.EFFICIENTDET_LITE2]
            val yoloReport = reportsByChoice[DetectorModelChoice.YOLO26N]

            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        debugEvalRunning = false,
                        debugEvalProgress = "",
                        debugEvalReport = primaryReport,
                        debugEvalSecondaryReport = secondaryReport,
                        debugEvalReports = allReports
                    )
                }
                if (effReport != null && yoloReport != null) {
                    speak(
                        PhraseBook.debugDualEvalSummary(
                            evaluatedImages = effReport.evaluatedImages,
                            efficientDetAvgMs = effReport.averageLatencyMs.roundToLong(),
                            yolo26AvgMs = yoloReport.averageLatencyMs.roundToLong()
                        )
                    )
                } else if (primaryReport != null) {
                    speak(
                        PhraseBook.debugEvalSummary(
                            evaluatedImages = primaryReport.evaluatedImages,
                            avgLatencyMs = primaryReport.averageLatencyMs.roundToLong()
                        )
                    )
                }
            }
        }
    }

    /**
     * Phase 4 debug-only FAR/FRR evaluation runner over a local folder of consented
     * test photos (`enrolled/<person>` and `probes/<person_or_unknown>`).
     * Uses the configured [faceEmbedder] if available, or [FakeFaceEmbedder] in the
     * debug harness so the FAR/FRR evaluation pipeline can be verified before commercial
     * embedding weights are installed.
     */
    fun runDebugFaceEvaluation(folderOverride: File? = null) {
        if (!BuildConfig.DEBUG) return
        if (_uiState.value.debugEvalRunning) return

        val folder = folderOverride ?: File(
            _uiState.value.debugFaceEvalFolderPath.ifBlank { defaultFaceEvalDirectory().absolutePath }
        )
        _uiState.update {
            it.copy(
                debugFaceEvalFolderPath = folder.absolutePath,
                debugEvalRunning = true,
                debugFaceEvalReport = null
            )
        }
        speak(PhraseBook.debugEvalRunning)

        viewModelScope.launch(Dispatchers.IO) {
            val evalEmbedder = if (faceEmbedder.isAvailable) faceEmbedder else FakeFaceEmbedder()
            val report = faceEvaluator.evaluateFolder(
                folder = folder,
                embedder = evalEmbedder,
                detector = getOrLoadFaceDetector()
            )
            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        debugEvalRunning = false,
                        debugFaceEvalReport = report
                    )
                }
                speak(PhraseBook.debugFaceEvalSummary(report.totalProbesEvaluated))
            }
        }
    }

    fun exportDebugEvalReports() {
        val reports = _uiState.value.debugEvalReports
        if (reports.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val dir = defaultEvalDirectory()
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, "eval_report_${System.currentTimeMillis()}.json")
            outFile.writeText(DetectorEvaluator.exportReportsToJson(reports), Charsets.UTF_8)
            withContext(Dispatchers.Main) {
                _uiState.update { it.copy(debugEvalExportPath = "Saved: ${outFile.absolutePath}") }
            }
        }
    }

    fun openSelfTest() {
        tracker.clear()
        _uiState.update { it.copy(screen = Screen.SELF_TEST, cameraReady = false) }
    }

    fun closeSelfTest() {
        selfTestJob?.cancel()
        _uiState.update { it.copy(screen = Screen.SETTINGS, selfTestRunning = false) }
    }

    internal fun setSelfTestOcrProviderForTesting(provider: () -> OcrEngine) {
        ocrEngineProviderForSelfTest = provider
    }

    fun runSelfTest() {
        if (_uiState.value.selfTestRunning) return
        _uiState.update {
            it.copy(
                selfTestRunning = true,
                selfTestChecks = emptyList(),
                selfTestReport = null
            )
        }
        selfTestJob = viewModelScope.launch(Dispatchers.IO) {
            val report = SelfTestRunner.runAll(
                context = getApplication(),
                speechDiagnosticsProvider = { speech.checkTtsDiagnostics() },
                speechAvailabilityProvider = { speech.checkAvailability() },
                sceneModelStore = sceneModelStore,
                sceneExplainer = sceneExplainer,
                faceEmbedder = faceEmbedder,
                ocrEngineProvider = ocrEngineProviderForSelfTest,
                onProgress = { items ->
                    _uiState.update { state -> state.copy(selfTestChecks = items) }
                }
            )
            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        selfTestRunning = false,
                        selfTestChecks = report.checks,
                        selfTestReport = report
                    )
                }
                speak(
                    PhraseBook.selfTestSpokenSummary(
                        passed = report.passedCount,
                        failed = report.failedCount,
                        firstFix = report.firstFailureFix
                    ),
                    flush = true,
                    repeatable = false
                )
            }
        }
    }

    fun openBenchmark() {
        tracker.clear()
        _uiState.update { it.copy(screen = Screen.BENCHMARK, cameraReady = false) }
    }

    fun closeBenchmark() {
        if (_uiState.value.benchmarkRunning) {
            cancelBenchmark()
        }
        _uiState.update { it.copy(screen = Screen.SETTINGS, cameraReady = false) }
    }

    fun cancelBenchmark() {
        benchmarkStopRequested = true
        cameraAnalyzer.rawFrameInterceptor = null
        cameraAnalyzer.isPaused = false
    }

    fun run300FrameBenchmark(framesPerModel: Int = BenchmarkRunner.DEFAULT_DETECTOR_FRAMES) {
        if (_uiState.value.benchmarkRunning) return
        benchmarkStopRequested = false
        val app = getApplication<Application>()
        _uiState.update {
            it.copy(
                benchmarkRunning = true,
                benchmarkProgressText = "Preparing $framesPerModel-frame benchmark...",
                benchmarkDetectorResults = emptyList(),
                benchmarkExportPath = ""
            )
        }

        benchmarkJob = viewModelScope.launch(Dispatchers.IO) {
            val activeChoice = _uiState.value.detectorModelChoice
            val activeEngine = detector
            val measuredResults = mutableListOf<DetectorBenchmarkMetrics>()
            val frameChannel = Channel<Bitmap>(capacity = 2)

            cameraAnalyzer.isPaused = true
            cameraAnalyzer.rawFrameInterceptor = { frame ->
                if (!frame.bitmap.isRecycled) {
                    val copy = frame.bitmap.copy(frame.bitmap.config ?: Bitmap.Config.ARGB_8888, false)
                    if (copy != null && !frameChannel.trySend(copy).isSuccess) {
                        if (!copy.isRecycled) copy.recycle()
                    }
                }
            }

            try {
                for (choice in listOf(DetectorModelChoice.EFFICIENTDET_LITE2, DetectorModelChoice.YOLO26N)) {
                    if (benchmarkStopRequested) break
                    val reuseActive = activeEngine != null && choice == activeChoice && activeEngine.modelId == choice.modelId
                    val engine = if (reuseActive) {
                        activeEngine!!
                    } else {
                        DetectorFactory.create(app, choice.toConfig())
                    }
                    try {
                        while (true) {
                            val stale = frameChannel.tryReceive().getOrNull() ?: break
                            if (!stale.isRecycled) stale.recycle()
                        }
                        val latencies = ArrayList<Long>(framesPerModel)
                        val startTel = BenchmarkRunner.captureTelemetry(app)
                        var peakHeap = startTel.usedHeapMb
                        var peakNative = startTel.nativeHeapMb
                        val wallStartNs = SystemClock.elapsedRealtimeNanos()

                        for (idx in 0 until framesPerModel) {
                            if (benchmarkStopRequested) break
                            val bmp = withTimeoutOrNull(8_000L) { frameChannel.receive() }
                            if (bmp == null) {
                                _uiState.update {
                                    it.copy(
                                        benchmarkProgressText = "${choice.displayLabelEn}: timed out waiting for frame (${latencies.size}/$framesPerModel)"
                                    )
                                }
                                break
                            }
                            try {
                                val t0 = SystemClock.elapsedRealtimeNanos()
                                engine.detect(bmp)
                                val elapsedMs = max(1L, (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000L)
                                latencies += elapsedMs
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                            if ((idx + 1) % 25 == 0 || idx + 1 == framesPerModel) {
                                val snap = BenchmarkRunner.captureTelemetry(app)
                                peakHeap = max(peakHeap, snap.usedHeapMb)
                                peakNative = max(peakNative, snap.nativeHeapMb)
                                _uiState.update {
                                    it.copy(benchmarkProgressText = "${choice.displayLabelEn}: ${idx + 1}/$framesPerModel frames")
                                }
                            }
                        }
                        val wallElapsedNs = SystemClock.elapsedRealtimeNanos() - wallStartNs
                        val endTel = BenchmarkRunner.captureTelemetry(app)
                        measuredResults += BenchmarkRunner.summarizeDetectorRun(
                            modelId = engine.modelId,
                            modelDescription = engine.modelDescription,
                            framesTarget = framesPerModel,
                            latenciesMs = latencies,
                            totalWallElapsedNs = wallElapsedNs,
                            startTelemetry = startTel,
                            endTelemetry = endTel,
                            peakHeapMb = peakHeap,
                            peakNativeMb = peakNative
                        )
                    } finally {
                        if (!reuseActive) {
                            runCatching { engine.close() }
                        }
                    }
                }
            } finally {
                cameraAnalyzer.rawFrameInterceptor = null
                cameraAnalyzer.isPaused = false
                while (true) {
                    val left = frameChannel.tryReceive().getOrNull() ?: break
                    if (!left.isRecycled) left.recycle()
                }
                frameChannel.close()
                withContext(Dispatchers.Main) {
                    _uiState.update {
                        it.copy(
                            benchmarkRunning = false,
                            benchmarkProgressText = if (benchmarkStopRequested) {
                                "Benchmark stopped (${measuredResults.sumOf { m -> m.framesMeasured }} total frames measured)."
                            } else {
                                "Completed ${measuredResults.size} model benchmark(s)."
                            },
                            benchmarkDetectorResults = measuredResults
                        )
                    }
                }
            }
        }
    }

    fun runSoakTest(targetSeconds: Long, runLabel: String) {
        if (_uiState.value.benchmarkRunning) return
        benchmarkStopRequested = false
        val app = getApplication<Application>()
        _uiState.update {
            it.copy(
                benchmarkRunning = true,
                benchmarkProgressText = "Starting $runLabel (${targetSeconds}s)..."
            )
        }

        benchmarkJob = viewModelScope.launch(Dispatchers.IO) {
            val startTel = BenchmarkRunner.captureTelemetry(app)
            var peakMemoryMb = startTel.usedHeapMb
            var framesProcessed = 0
            var errorCount = 0
            var mainStalls = 0

            val mainHandler = Handler(Looper.getMainLooper())
            var nextTickExpectedMs = SystemClock.elapsedRealtime() + 250L
            val watchdog = object : Runnable {
                override fun run() {
                    if (benchmarkStopRequested) return
                    val now = SystemClock.elapsedRealtime()
                    if (now - nextTickExpectedMs > 500L) {
                        mainStalls++
                    }
                    nextTickExpectedMs = now + 250L
                    mainHandler.postDelayed(this, 250L)
                }
            }
            mainHandler.postDelayed(watchdog, 250L)

            val frameChannel = Channel<Bitmap>(capacity = 1)
            cameraAnalyzer.isPaused = true
            cameraAnalyzer.rawFrameInterceptor = { frame ->
                if (!frame.bitmap.isRecycled) {
                    val copy = frame.bitmap.copy(frame.bitmap.config ?: Bitmap.Config.ARGB_8888, false)
                    if (copy != null && !frameChannel.trySend(copy).isSuccess) {
                        if (!copy.isRecycled) copy.recycle()
                    }
                }
            }

            val startedMs = SystemClock.elapsedRealtime()
            val deadlineMs = startedMs + targetSeconds * 1_000L
            var lastUiUpdateMs = startedMs
            try {
                while (!benchmarkStopRequested && SystemClock.elapsedRealtime() < deadlineMs) {
                    val bmp = withTimeoutOrNull(400L) { frameChannel.receive() }
                    if (bmp != null) {
                        try {
                            detector?.detect(bmp)
                            framesProcessed++
                        } catch (_: Throwable) {
                            errorCount++
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                    }
                    val nowMs = SystemClock.elapsedRealtime()
                    if (nowMs - lastUiUpdateMs >= 2_000L) {
                        lastUiUpdateMs = nowMs
                        val snap = BenchmarkRunner.captureTelemetry(app)
                        peakMemoryMb = max(peakMemoryMb, snap.usedHeapMb)
                        val elapsedSec = (nowMs - startedMs) / 1_000L
                        _uiState.update {
                            it.copy(
                                benchmarkProgressText = "$runLabel: ${elapsedSec}s/${targetSeconds}s · frames=$framesProcessed · mem=${snap.usedHeapMb}MB · stalls=$mainStalls"
                            )
                        }
                    }
                }
            } finally {
                benchmarkStopRequested = true
                mainHandler.removeCallbacks(watchdog)
                cameraAnalyzer.rawFrameInterceptor = null
                cameraAnalyzer.isPaused = false
                while (true) {
                    val left = frameChannel.tryReceive().getOrNull() ?: break
                    if (!left.isRecycled) left.recycle()
                }
                frameChannel.close()

                val elapsedSec = ((SystemClock.elapsedRealtime() - startedMs) / 1_000L).coerceAtLeast(1L)
                val endTel = BenchmarkRunner.captureTelemetry(app)
                peakMemoryMb = max(peakMemoryMb, endTel.usedHeapMb)
                val soakMetrics = SoakRunMetrics(
                    runLabel = runLabel,
                    targetDurationSec = targetSeconds,
                    elapsedDurationSec = elapsedSec,
                    framesProcessed = framesProcessed,
                    errorCount = errorCount,
                    startBatteryPct = startTel.batteryPct,
                    endBatteryPct = endTel.batteryPct,
                    startMemoryMb = startTel.usedHeapMb,
                    peakMemoryMb = peakMemoryMb,
                    endMemoryMb = endTel.usedHeapMb,
                    startThermalStatus = startTel.thermalStatus,
                    endThermalStatus = endTel.thermalStatus,
                    startBatteryTempC = startTel.batteryTempC,
                    endBatteryTempC = endTel.batteryTempC,
                    mainThreadStallsOver500Ms = mainStalls
                )
                withContext(Dispatchers.Main) {
                    _uiState.update {
                        it.copy(
                            benchmarkRunning = false,
                            benchmarkProgressText = "$runLabel complete (${elapsedSec}s, frames=$framesProcessed, err=$errorCount).",
                            benchmarkSoakResults = it.benchmarkSoakResults + soakMetrics
                        )
                    }
                }
            }
        }
    }

    fun exportBenchmarkResults() {
        val state = _uiState.value
        if (state.benchmarkDetectorResults.isEmpty() && state.benchmarkSoakResults.isEmpty()) return
        val bundle = DeviceBenchmarkBundle(
            detectorResults = state.benchmarkDetectorResults,
            soakResults = state.benchmarkSoakResults
        )
        viewModelScope.launch(Dispatchers.IO) {
            val (jsonFile, tableFile) = BenchmarkRunner.writeBundleFiles(getApplication(), bundle)
            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(benchmarkExportPath = "JSON: ${jsonFile.absolutePath}\nTable: ${tableFile.absolutePath}")
                }
            }
        }
    }

    fun startVideoReplay(uri: Uri) {
        val replay = videoReplaySource ?: VideoReplayFrameSource().also { videoReplaySource = it }
        cameraAnalyzer.bindFrameSource(replay)
        val result = replay.startReplayFromUri(
            context = getApplication(),
            uri = uri,
            loop = true,
            onProgress = { progress ->
                _uiState.update { it.copy(videoReplayProgress = progress) }
            }
        )
        if (result.isSuccess) {
            speak(PhraseBook.demoReplayStarted, flush = true, repeatable = false)
        } else {
            val msg = result.exceptionOrNull()?.message ?: "Video replay failed"
            cameraAnalyzer.bindFrameSource(cameraAnalyzer.phoneFrameSource)
            _uiState.update {
                it.copy(
                    videoReplayProgress = VideoReplayProgress(
                        isPlaying = false,
                        errorText = msg
                    )
                )
            }
        }
    }

    fun stopVideoReplay() {
        videoReplaySource?.stopReplay()
        cameraAnalyzer.bindFrameSource(cameraAnalyzer.phoneFrameSource)
        _uiState.update { it.copy(videoReplayProgress = VideoReplayProgress()) }
        speak(PhraseBook.demoReplayStopped, flush = true, repeatable = false)
    }

    fun replayOnboarding() {
        tracker.clear()
        _uiState.update {
            it.copy(
                screen = Screen.ONBOARDING,
                lastMessage = PhraseBook.onboarding.forLanguage(it.spokenLanguage)
            )
        }
        speak(PhraseBook.onboarding)
    }

    fun speakOnboarding() {
        speak(PhraseBook.onboarding)
    }

    private fun speak(text: SpokenText, flush: Boolean = true, repeatable: Boolean = true) {
        if (repeatable) {
            lastRepeatableSpokenText = text
        }
        _uiState.update { it.copy(lastMessage = text.forLanguage(it.spokenLanguage)) }
        speech.speak(text, _uiState.value.language, flush)
    }

    private fun defaultStatus(state: DrishtiUiState): SpokenText = when {
        state.screen == Screen.ONBOARDING -> PhraseBook.onboarding
        !state.modelReady -> PhraseBook.modelLoading
        else -> PhraseBook.ready
    }

    private fun vibrate(critical: Boolean) {
        if (!_uiState.value.vibration) return
        try {
            val vibrator = getApplication<Application>().getSystemService(Vibrator::class.java)
                ?: return
            if (!vibrator.hasVibrator()) return
            val pattern = if (critical) {
                longArrayOf(0L, 90L, 60L, 120L)
            } else {
                longArrayOf(0L, 55L)
            }
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } catch (_: Throwable) {
        }
    }

    override fun onCleared() {
        super.onCleared()
        cancelPendingContinuousRetry()
        try {
            benchmarkStopRequested = true
            selfTestJob?.cancel()
            benchmarkJob?.cancel()
            sceneExplainJob?.cancel()
            readTextJob?.cancel()
            facePipelineJob?.cancel()
            registrationTimeoutJob?.cancel()
            sceneExplainer.close()
        } catch (_: Throwable) {
        }
        try {
            videoReplaySource?.close()
            videoReplaySource = null
        } catch (_: Throwable) {
        }
        try {
            faceDetector?.close()
            faceEmbedder.close()
        } catch (_: Throwable) {
        }
        try {
            cameraAnalyzer.close()
        } catch (_: Throwable) {
        }
        try {
            detector?.close()
        } catch (_: Throwable) {
        }
        detector = null
        faceDetector = null
        tracker.clear()
        knownPersonTracker.clear()
        registrationStateMachine.cancelAndDiscard()
        speech.shutdown()
    }
}
