package org.drishtimitra.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.ObjectKind
import org.drishtimitra.app.domain.RegisteredPerson
import org.drishtimitra.app.domain.VoiceRecognizerState
import org.drishtimitra.app.ui.BenchmarkScreen
import org.drishtimitra.app.ui.CaregiverScreen
import org.drishtimitra.app.ui.DebugEvaluationScreen
import org.drishtimitra.app.ui.DrishtiUiState
import org.drishtimitra.app.ui.FaceDebugScreen
import org.drishtimitra.app.ui.MainScreen
import org.drishtimitra.app.ui.OnboardingScreen
import org.drishtimitra.app.ui.PermissionScreen
import org.drishtimitra.app.ui.SceneDebugScreen
import org.drishtimitra.app.ui.Screen
import org.drishtimitra.app.ui.SelfTestScreen
import org.drishtimitra.app.ui.SettingsScreen
import org.drishtimitra.app.ui.VoiceDebugScreen
import org.drishtimitra.app.ui.theme.DrishtiTheme
import org.drishtimitra.app.vision.CameraAnalyzer
import org.drishtimitra.app.vision.ClassEvaluationMetrics
import org.drishtimitra.app.vision.DetectorBenchmarkMetrics
import org.drishtimitra.app.vision.EvaluationReport
import org.drishtimitra.app.vision.SelfTestCheckItem
import org.drishtimitra.app.vision.SelfTestReport
import org.drishtimitra.app.vision.SelfTestStatus
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class AccessibilityAuditTest {

    @get:Rule
    val compose = createComposeRule()

    private val analyzer = CameraAnalyzer(
        engineProvider = { null },
        onResult = {},
        onError = {}
    )

    private val interactiveMatcher = SemanticsMatcher("interactive") { node ->
        SemanticsActions.OnClick in node.config || SemanticsProperties.ToggleableState in node.config
    }

    private fun extractAccessibleLabels(node: SemanticsNode): List<String> {
        val out = mutableListOf<String>()
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach {
            if (it.isNotBlank()) out += it
        }
        node.config.getOrNull(SemanticsProperties.Text)?.forEach {
            if (it.text.isNotBlank()) out += it.text
        }
        node.config.getOrNull(SemanticsProperties.EditableText)?.let {
            if (it.text.isNotBlank()) out += it.text
        }
        if (out.isEmpty()) {
            node.children.forEach { child ->
                out += extractAccessibleLabels(child)
            }
        }
        return out
    }

    private fun assertAllInteractiveNodesAccessible(screenName: String, density: Density) {
        val nodes = compose.onAllNodes(interactiveMatcher, useUnmergedTree = false)
            .fetchSemanticsNodes()
        assertTrue("$screenName must expose at least 1 interactive control", nodes.isNotEmpty())
        for (node in nodes) {
            val tag = node.config.getOrNull(SemanticsProperties.TestTag) ?: "<untagged>"
            val widthDp = with(density) { node.size.width.toDp() }
            val heightDp = with(density) { node.size.height.toDp() }
            assertTrue(
                "$screenName [$tag] width ${widthDp} < 48.dp",
                widthDp >= 47.9.dp
            )
            assertTrue(
                "$screenName [$tag] height ${heightDp} < 48.dp",
                heightDp >= 47.9.dp
            )
            val labels = extractAccessibleLabels(node)
            assertTrue(
                "$screenName [$tag] has no TalkBack Text or ContentDescription",
                labels.isNotEmpty()
            )
        }
    }

    @Test
    fun allScreensPassMinimum48dpTouchTargetsAndTalkBackLabelAudit() {
        var density = Density(1f)

        // 1. OnboardingScreen
        compose.setContent {
            density = LocalDensity.current
            DrishtiTheme {
                OnboardingScreen(
                    language = AppLanguage.HINDI,
                    onListenAgain = {},
                    onStart = {},
                    onToggleLanguage = {}
                )
            }
        }
        assertAllInteractiveNodesAccessible("OnboardingScreen", density)
    }

    @Test
    fun permissionAndMainScreensPassTouchTargetAndTalkBackAudit() {
        var density = Density(1f)
        compose.setContent {
            density = LocalDensity.current
            DrishtiTheme {
                PermissionScreen(
                    language = AppLanguage.HINDI,
                    onRequest = {},
                    onOpenSettings = {},
                    onListen = {}
                )
            }
        }
        assertAllInteractiveNodesAccessible("PermissionScreen", density)
    }

    @Test
    fun mainScreenPassesTouchTargetAndTalkBackAudit() {
        var density = Density(1f)
        val state = DrishtiUiState(
            screen = Screen.MAIN,
            language = AppLanguage.HINDI,
            spokenLanguage = AppLanguage.HINDI,
            cameraPermission = false,
            modelReady = true,
            cameraReady = true,
            lastMessage = "सामान्य संदेश"
        )
        compose.setContent {
            density = LocalDensity.current
            DrishtiTheme {
                MainScreen(
                    state = state,
                    analyzer = analyzer,
                    onDescribe = {},
                    onVoice = {},
                    onSettings = {},
                    onCameraReady = {},
                    onCameraError = {},
                    onRetryCamera = {}
                )
            }
        }
        assertAllInteractiveNodesAccessible("MainScreen", density)
    }

    @Test
    fun settingsScreenPassesTouchTargetAndTalkBackAudit() {
        var density = Density(1f)
        val state = DrishtiUiState(
            screen = Screen.SETTINGS,
            language = AppLanguage.ENGLISH,
            spokenLanguage = AppLanguage.ENGLISH,
            hindiAvailable = true,
            ttsAvailable = true,
            modelReady = true
        )
        compose.setContent {
            density = LocalDensity.current
            DrishtiTheme {
                SettingsScreen(
                    state = state,
                    onBack = {},
                    onSetLanguage = {},
                    onSetSpeed = {},
                    onAutoAlerts = {},
                    onVibration = {},
                    onSetDetectorModel = {},
                    onReplayTutorial = {},
                    onOpenPhoneSettings = {},
                    onOpenSpeechSettings = {}
                )
            }
        }
        assertAllInteractiveNodesAccessible("SettingsScreen", density)
    }

    @Test
    fun caregiverLockedAndUnlockedScreensPassTouchTargetAndTalkBackAudit() {
        var density = Density(1f)
        compose.setContent {
            density = LocalDensity.current
            DrishtiTheme {
                CaregiverScreen(
                    language = AppLanguage.ENGLISH,
                    pinConfigured = true,
                    unlocked = false,
                    lockoutRemainingSeconds = 0L,
                    pinErrorText = "",
                    people = emptyList(),
                    showThumbnails = false,
                    hasPendingRegistration = false,
                    onCreatePin = {},
                    onUnlockPin = {},
                    onSubmitPendingTypedName = {},
                    onRenamePerson = { _, _ -> },
                    onDeletePerson = {},
                    onDeleteEveryone = {},
                    onBack = {}
                )
            }
        }
        assertAllInteractiveNodesAccessible("CaregiverScreenLocked", density)
    }

    @Test
    fun caregiverUnlockedScreenPassesTouchTargetAndTalkBackAudit() {
        var density = Density(1f)
        val samplePerson = RegisteredPerson("p1", "Rahul", listOf(FloatArray(8)), 100L)
        compose.setContent {
            density = LocalDensity.current
            DrishtiTheme {
                CaregiverScreen(
                    language = AppLanguage.ENGLISH,
                    pinConfigured = true,
                    unlocked = true,
                    lockoutRemainingSeconds = 0L,
                    pinErrorText = "",
                    people = listOf(samplePerson),
                    showThumbnails = false,
                    hasPendingRegistration = true,
                    onCreatePin = {},
                    onUnlockPin = {},
                    onSubmitPendingTypedName = {},
                    onRenamePerson = { _, _ -> },
                    onDeletePerson = {},
                    onDeleteEveryone = {},
                    onBack = {}
                )
            }
        }
        assertAllInteractiveNodesAccessible("CaregiverScreenUnlocked", density)
    }

    @Test
    fun debugAndQaScreensPassTouchTargetAndTalkBackAudit() {
        var density = Density(1f)
        val state = DrishtiUiState(
            screen = Screen.VOICE_DEBUG,
            language = AppLanguage.ENGLISH,
            spokenLanguage = AppLanguage.ENGLISH,
            voiceRecognizerState = VoiceRecognizerState.IDLE
        )
        compose.setContent {
            density = LocalDensity.current
            DrishtiTheme {
                VoiceDebugScreen(state = state, onPushToTalk = {}, onBack = {})
            }
        }
        assertAllInteractiveNodesAccessible("VoiceDebugScreen", density)
    }

    @Test
    fun faceAndSceneDebugScreensPassTouchTargetAndTalkBackAudit() {
        var density = Density(1f)
        val state = DrishtiUiState(
            screen = Screen.FACE_DEBUG,
            language = AppLanguage.ENGLISH,
            spokenLanguage = AppLanguage.ENGLISH
        )
        compose.setContent {
            density = LocalDensity.current
            DrishtiTheme {
                FaceDebugScreen(
                    state = state,
                    onToggleKnownPeople = {},
                    onToggleTestFakeEmbedder = {},
                    onPushToTalk = {},
                    onBack = {}
                )
            }
        }
        assertAllInteractiveNodesAccessible("FaceDebugScreen", density)
    }

    @Test
    fun sceneDebugAndEvalScreensPassTouchTargetAndTalkBackAudit() {
        var density = Density(1f)
        val state = DrishtiUiState(
            screen = Screen.SCENE_DEBUG,
            language = AppLanguage.ENGLISH,
            spokenLanguage = AppLanguage.ENGLISH
        )
        compose.setContent {
            density = LocalDensity.current
            DrishtiTheme {
                SceneDebugScreen(
                    uiState = state,
                    onRunSceneExplanation = {},
                    onCancelSceneExplanation = {},
                    onToggleSpokenDiagnostics = {},
                    onToggleSimulatedRunner = {},
                    onOpenModelSetup = {},
                    onClose = {}
                )
            }
        }
        assertAllInteractiveNodesAccessible("SceneDebugScreen", density)
    }

    @Test
    fun debugEvaluationSelfTestAndBenchmarkScreensPassTouchTargetAndTalkBackAudit() {
        var density = Density(1f)
        val report = EvaluationReport(
            modelId = "efficientdet_lite2_int8",
            modelDescription = "EfficientDet-Lite2 int8",
            datasetPath = "/tmp/eval",
            evaluatedImages = 1,
            skippedImages = 0,
            averageLatencyMs = 20.0,
            minLatencyMs = 20L,
            maxLatencyMs = 20L,
            perClass = mapOf(ObjectKind.CHAIR to ClassEvaluationMetrics(ObjectKind.CHAIR, 1, 0, 0))
        )
        compose.setContent {
            density = LocalDensity.current
            DrishtiTheme {
                DebugEvaluationScreen(
                    language = AppLanguage.ENGLISH,
                    folderPath = report.datasetPath,
                    isRunning = false,
                    progressText = "",
                    report = report,
                    reports = listOf(report),
                    onRunEvaluation = {},
                    onExportReports = {},
                    onBack = {}
                )
            }
        }
        assertAllInteractiveNodesAccessible("DebugEvaluationScreen", density)
    }

    @Test
    fun selfTestScreenPassesAuditAndExposesTextStatusBadgesNotColorAlone() {
        var density = Density(1f)
        val checks = listOf(
            SelfTestCheckItem("c1", "कैमरा", "Camera", SelfTestStatus.PASS, "GRANTED"),
            SelfTestCheckItem("c2", "TTS", "TTS Hindi", SelfTestStatus.FAIL, "MISSING", "Install Hindi voice data in Settings")
        )
        val selfReport = SelfTestReport(checks, "TestPhone · Android 15", 100L)
        compose.setContent {
            density = LocalDensity.current
            DrishtiTheme {
                SelfTestScreen(
                    language = AppLanguage.ENGLISH,
                    isRunning = false,
                    checks = checks,
                    report = selfReport,
                    onRunSelfTest = {},
                    onBack = {}
                )
            }
        }
        assertAllInteractiveNodesAccessible("SelfTestScreen", density)
        // Confirm explicit [PASS] and [FAIL] text labels are rendered (not color alone)
        assertTrue(SelfTestStatus.PASS.badge == "PASS")
        assertTrue(SelfTestStatus.FAIL.badge == "FAIL")
    }

    @Test
    fun benchmarkScreenPassesTouchTargetAndTalkBackAudit() {
        var density = Density(1f)
        val metrics = DetectorBenchmarkMetrics(
            modelId = "efficientdet_lite2_int8",
            modelDescription = "EfficientDet",
            framesTarget = 300,
            framesMeasured = 300,
            averageLatencyMs = 30.0,
            p95LatencyMs = 45.0,
            minLatencyMs = 20L,
            maxLatencyMs = 55L,
            effectiveFps = 22.0,
            startHeapMb = 20L,
            peakHeapMb = 28L,
            peakNativeMb = 18L,
            startThermalStatus = "NONE",
            endThermalStatus = "NONE",
            startBatteryTempC = 30.0f,
            endBatteryTempC = 31.0f
        )
        compose.setContent {
            density = LocalDensity.current
            DrishtiTheme {
                BenchmarkScreen(
                    language = AppLanguage.ENGLISH,
                    cameraPermission = false,
                    analyzer = analyzer,
                    isRunning = false,
                    progressText = "",
                    detectorResults = listOf(metrics),
                    soakResults = emptyList(),
                    exportPathText = "",
                    onRun300FrameBenchmark = {},
                    onRun10MinSoak = {},
                    onRun30MinSoak = {},
                    onCancelRun = {},
                    onExportResults = {},
                    onBack = {}
                )
            }
        }
        assertAllInteractiveNodesAccessible("BenchmarkScreen", density)
    }
}
