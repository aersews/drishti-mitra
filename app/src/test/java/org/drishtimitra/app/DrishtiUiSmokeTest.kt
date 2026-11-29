package org.drishtimitra.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.ObjectKind
import org.drishtimitra.app.domain.SpeechSpeed
import org.drishtimitra.app.ui.DebugEvaluationScreen
import org.drishtimitra.app.ui.DrishtiUiState
import org.drishtimitra.app.ui.MainScreen
import org.drishtimitra.app.ui.OnboardingScreen
import org.drishtimitra.app.ui.Screen
import org.drishtimitra.app.ui.SettingsScreen
import org.drishtimitra.app.ui.theme.DrishtiTheme
import org.drishtimitra.app.vision.CameraAnalyzer
import org.drishtimitra.app.vision.ClassEvaluationMetrics
import org.drishtimitra.app.vision.EvaluationReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class DrishtiUiSmokeTest {

    @get:Rule
    val compose = createComposeRule()

    private val analyzer = CameraAnalyzer(
        engineProvider = { null },
        onResult = {},
        onError = {}
    )

    @Test
    fun onboardingOffersStartAndListenAgain() {
        var started = false
        compose.setContent {
            DrishtiTheme {
                OnboardingScreen(
                    language = AppLanguage.HINDI,
                    onListenAgain = {},
                    onStart = { started = true },
                    onToggleLanguage = {}
                )
            }
        }
        compose.onNodeWithTag("onboarding_screen").assertIsDisplayed()
        compose.onNodeWithTag("onboarding_start_button").assertIsDisplayed()
        compose.onNodeWithTag("onboarding_start_button").performClick()
        assertTrue(started)
    }

    @Test
    fun mainScreenHasThreeLargeControls() {
        var described = false
        var readClicked = false
        val state = DrishtiUiState(
            screen = Screen.MAIN,
            language = AppLanguage.HINDI,
            spokenLanguage = AppLanguage.HINDI,
            modelReady = true,
            cameraReady = true,
            cameraPermission = false,
            lastMessage = "परीक्षण संदेश"
        )
        compose.setContent {
            DrishtiTheme {
                MainScreen(
                    state = state,
                    analyzer = analyzer,
                    onDescribe = { described = true },
                    onVoice = {},
                    onSettings = {},
                    onCameraReady = {},
                    onCameraError = {},
                    onRetryCamera = {},
                    onReadText = { readClicked = true }
                )
            }
        }
        compose.onNodeWithTag("main_screen").assertIsDisplayed()
        compose.onNodeWithTag("describe_button").assertIsDisplayed()
        compose.onNodeWithTag("read_text_button").assertIsDisplayed()
        compose.onNodeWithTag("voice_button").assertIsDisplayed()
        compose.onNodeWithTag("settings_button").assertIsDisplayed()
        compose.onNodeWithTag("describe_button").performClick()
        assertTrue(described)
        compose.onNodeWithTag("read_text_button").performClick()
        assertTrue(readClicked)
    }

    @Test
    fun settingsExposeLanguageSpeedAndDetectorSelection() {
        var language: AppLanguage? = null
        var speed: SpeechSpeed? = null
        var selectedDetector: org.drishtimitra.app.vision.DetectorModelChoice? = null
        val state = DrishtiUiState(
            screen = Screen.SETTINGS,
            language = AppLanguage.HINDI,
            spokenLanguage = AppLanguage.HINDI,
            hindiAvailable = true,
            ttsAvailable = true,
            modelReady = true
        )
        compose.setContent {
            DrishtiTheme {
                SettingsScreen(
                    state = state,
                    onBack = {},
                    onSetLanguage = { language = it },
                    onSetSpeed = { speed = it },
                    onAutoAlerts = {},
                    onVibration = {},
                    onSetDetectorModel = { selectedDetector = it },
                    onReplayTutorial = {},
                    onOpenPhoneSettings = {},
                    onOpenSpeechSettings = {}
                )
            }
        }
        compose.onNodeWithTag("settings_screen").assertIsDisplayed()
        compose.onNodeWithTag("settings_language_english").performScrollTo().performClick()
        assertEquals(AppLanguage.ENGLISH, language)
        compose.onNodeWithTag("settings_speed_slow").performScrollTo().performClick()
        assertEquals(SpeechSpeed.SLOW, speed)
        compose.onNodeWithTag("settings_detector_yolo26n").performScrollTo().performClick()
        assertEquals(org.drishtimitra.app.vision.DetectorModelChoice.YOLO26N, selectedDetector)
        compose.onNodeWithTag("settings_yolo26_license_warning").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun debugEvaluationScreenDisplaysMeasuredMetricsForBothDetectorsAndTriggerButton() {
        var runClicked = false
        val report1 = EvaluationReport(
            modelId = "efficientdet_lite2_int8",
            modelDescription = "EfficientDet-Lite2 int8 · COCO · 7.5 MB",
            datasetPath = "/data/user/0/org.drishtimitra.app/files/eval_dataset",
            evaluatedImages = 2,
            skippedImages = 0,
            averageLatencyMs = 34.5,
            minLatencyMs = 31L,
            maxLatencyMs = 38L,
            perClass = mapOf(
                ObjectKind.CHAIR to ClassEvaluationMetrics(
                    kind = ObjectKind.CHAIR,
                    truePositives = 2,
                    falsePositives = 0,
                    falseNegatives = 0
                )
            )
        )
        val report2 = EvaluationReport(
            modelId = "yolo26n_litert_fp16",
            modelDescription = "YOLO26n LiteRT FP16 · COCO · 10.4 MB (AGPL-3.0)",
            datasetPath = "/data/user/0/org.drishtimitra.app/files/eval_dataset",
            evaluatedImages = 2,
            skippedImages = 0,
            averageLatencyMs = 46.0,
            minLatencyMs = 42L,
            maxLatencyMs = 50L,
            perClass = mapOf(
                ObjectKind.CHAIR to ClassEvaluationMetrics(
                    kind = ObjectKind.CHAIR,
                    truePositives = 2,
                    falsePositives = 0,
                    falseNegatives = 0
                )
            )
        )
        compose.setContent {
            DrishtiTheme {
                DebugEvaluationScreen(
                    language = AppLanguage.ENGLISH,
                    folderPath = report1.datasetPath,
                    isRunning = false,
                    progressText = "",
                    report = report1,
                    secondaryReport = report2,
                    reports = listOf(report1, report2),
                    onRunEvaluation = { runClicked = true },
                    onBack = {}
                )
            }
        }
        compose.onNodeWithTag("debug_evaluation_screen").assertIsDisplayed()
        compose.onNodeWithTag("debug_eval_run_button").performClick()
        assertTrue(runClicked)
        compose.onNodeWithTag("debug_eval_comparison_efficientdet_lite2_int8").assertIsDisplayed()
        compose.onNodeWithTag("debug_eval_comparison_yolo26n_litert_fp16").assertIsDisplayed()
        compose.onNodeWithTag("debug_eval_latency_summary").assertIsDisplayed()
        compose.onNodeWithTag("debug_eval_latency_summary_yolo26n_litert_fp16").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("debug_eval_class_chair").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun voiceDebugScreenDisplaysLastRecognizedTextLanguageAndRecognizerState() {
        var pttClicked = false
        val state = DrishtiUiState(
            screen = Screen.VOICE_DEBUG,
            language = AppLanguage.HINDI,
            spokenLanguage = AppLanguage.HINDI,
            voiceRecognizerState = org.drishtimitra.app.domain.VoiceRecognizerState.COMPLETED,
            lastRecognizedText = "आस-पास क्या है",
            lastMatchedCommand = "DESCRIBE_SCENE",
            speechRecognitionAvailable = true,
            onDeviceRecognitionAvailable = true
        )
        compose.setContent {
            DrishtiTheme {
                org.drishtimitra.app.ui.VoiceDebugScreen(
                    state = state,
                    onPushToTalk = { pttClicked = true },
                    onBack = {}
                )
            }
        }
        compose.onNodeWithTag("voice_debug_screen").assertIsDisplayed()
        compose.onNodeWithTag("voice_debug_recognizer_state").assertIsDisplayed()
        compose.onNodeWithTag("voice_debug_language").assertIsDisplayed()
        compose.onNodeWithTag("voice_debug_last_recognized_text").assertIsDisplayed()
        compose.onNodeWithTag("voice_debug_last_matched_command").assertIsDisplayed()
        compose.onNodeWithTag("voice_debug_ptt_button").performClick()
        assertTrue(pttClicked)
    }

    @Test
    fun faceDebugScreenDisplaysStateAndLastEmbeddingSimilarity() {
        var pttClicked = false
        var toggleFakeClicked = false
        val state = DrishtiUiState(
            screen = Screen.FACE_DEBUG,
            language = AppLanguage.ENGLISH,
            spokenLanguage = AppLanguage.ENGLISH,
            knownPeopleEnabled = true,
            faceEmbedderAvailable = true,
            faceEmbedderDescription = "FakeFaceEmbedder (test-only · 128-D L2-normalized)",
            faceStateLabel = "AwaitYesNo",
            faceTransitionHistoryText = "Idle -> UnknownFaceStable -> AskRegister -> AwaitYesNo",
            lastFaceSimilarity = 0.842f,
            lastFaceSimilarityText = "0.842 (best: Priya, threshold=0.72)",
            lastDetectedFacesCount = 1
        )
        compose.setContent {
            DrishtiTheme {
                org.drishtimitra.app.ui.FaceDebugScreen(
                    state = state,
                    onPushToTalk = { pttClicked = true },
                    onToggleKnownPeople = {},
                    onToggleTestFakeEmbedder = { toggleFakeClicked = true },
                    onBack = {}
                )
            }
        }
        compose.onNodeWithTag("face_debug_screen").assertIsDisplayed()
        compose.onNodeWithTag("face_debug_state").assertIsDisplayed()
        compose.onNodeWithTag("face_debug_transition_history").assertIsDisplayed()
        compose.onNodeWithTag("face_debug_similarity").assertIsDisplayed()
        compose.onNodeWithTag("face_debug_detected_count").assertIsDisplayed()
        compose.onNodeWithTag("face_debug_embedder_status").assertIsDisplayed()
        compose.onNodeWithTag("face_debug_toggle_fake_embedder").performScrollTo().performClick()
        assertTrue(toggleFakeClicked)
        compose.onNodeWithTag("face_debug_ptt_button").performClick()
        assertTrue(pttClicked)
    }

    @Test
    fun sceneDebugScreenDisplaysStageTimingsMemoryThermalAndActions() {
        var runClicked = false
        var toggleSimulatedClicked = false
        val state = DrishtiUiState(
            screen = Screen.SCENE_DEBUG,
            language = AppLanguage.ENGLISH,
            spokenLanguage = AppLanguage.ENGLISH,
            sceneModelInstalled = true,
            sceneModelSideloadPath = "/storage/emulated/0/Android/data/org.drishtimitra.app/files/models/gemma-4-E2B-it.litertlm (2580 MB)",
            sceneStageLabel = "Finished: 1420 ms",
            sceneStageHistoryText = "ModelFilePresent -> FrameCaptured -> ModelLoaded -> InferenceStarted -> FirstToken -> Finished",
            sceneModelLoadTimeMs = 310L,
            sceneFirstTokenTimeMs = 640L,
            sceneTotalDurationMs = 1420L,
            sceneFrameInfoText = "640x480 (184 KB PNG)",
            sceneMemoryThermalText = "heapFree=42MB heapUsed=28MB/256MB | ramAvail=3120MB/7800MB lowMem=false | thermal=NONE (0)",
            lastMessage = "A wooden chair is ahead."
        )
        compose.setContent {
            DrishtiTheme {
                org.drishtimitra.app.ui.SceneDebugScreen(
                    uiState = state,
                    onRunSceneExplanation = { runClicked = true },
                    onCancelSceneExplanation = {},
                    onToggleSpokenDiagnostics = {},
                    onToggleSimulatedRunner = { toggleSimulatedClicked = true },
                    onOpenModelSetup = {},
                    onClose = {}
                )
            }
        }
        compose.onNodeWithTag("scene_debug_screen").assertIsDisplayed()
        compose.onNodeWithTag("scene_debug_litert_version").assertIsDisplayed()
        compose.onNodeWithTag("scene_debug_model_status").assertIsDisplayed()
        compose.onNodeWithTag("scene_debug_current_stage").assertIsDisplayed()
        compose.onNodeWithTag("scene_debug_timings").assertIsDisplayed()
        compose.onNodeWithTag("scene_debug_memory_thermal").assertIsDisplayed()
        compose.onNodeWithTag("scene_debug_run_button").performScrollTo().performClick()
        assertTrue(runClicked)
        compose.onNodeWithTag("scene_debug_toggle_simulated_runner").performScrollTo().performClick()
        assertTrue(toggleSimulatedClicked)
    }
}
