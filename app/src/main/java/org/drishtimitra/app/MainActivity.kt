package org.drishtimitra.app

import android.Manifest
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.drishtimitra.app.speech.SpeechController
import org.drishtimitra.app.ui.BenchmarkScreen
import org.drishtimitra.app.ui.CaregiverScreen
import org.drishtimitra.app.ui.DebugEvaluationScreen
import org.drishtimitra.app.ui.DrishtiViewModel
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
import org.drishtimitra.app.vision.BenchmarkRunner

class MainActivity : ComponentActivity() {

    private var volumeUpPushToTalkHandler: (() -> Boolean)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        val launchDebugEval = BuildConfig.DEBUG &&
            intent?.getBooleanExtra("debug_eval", false) == true
        val launchDebugVoice = intent?.getBooleanExtra("debug_voice", false) == true
        val launchDebugFace = intent?.getBooleanExtra("debug_face", false) == true
        val launchDebugScene = intent?.getBooleanExtra("debug_scene", false) == true
        val launchSelfTest = intent?.getBooleanExtra("debug_self_test", false) == true
        val launchBenchmark = intent?.getBooleanExtra("debug_benchmark", false) == true
        val evalDirExtra = if (BuildConfig.DEBUG) intent?.getStringExtra("eval_dir") else null
        setContent {
            DrishtiTheme {
                DrishtiApp(
                    launchDebugEval = launchDebugEval,
                    launchDebugVoice = launchDebugVoice,
                    launchDebugFace = launchDebugFace,
                    launchDebugScene = launchDebugScene,
                    launchSelfTest = launchSelfTest,
                    launchBenchmark = launchBenchmark,
                    debugEvalDir = evalDirExtra,
                    registerVolumeUpPushToTalk = { handler ->
                        volumeUpPushToTalkHandler = handler
                    }
                )
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            if ((event?.repeatCount ?: 0) == 0) {
                val handled = volumeUpPushToTalkHandler?.invoke() == true
                if (handled) {
                    Log.d(SpeechController.VOICE_TAG, "Hardware VOLUME_UP key pressed -> push-to-talk")
                    return true
                }
            } else if (volumeUpPushToTalkHandler != null) {
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}

@Composable
fun DrishtiApp(
    viewModel: DrishtiViewModel = viewModel(),
    launchDebugEval: Boolean = false,
    launchDebugVoice: Boolean = false,
    launchDebugFace: Boolean = false,
    launchDebugScene: Boolean = false,
    launchSelfTest: Boolean = false,
    launchBenchmark: Boolean = false,
    debugEvalDir: String? = null,
    registerVolumeUpPushToTalk: (((() -> Boolean)?) -> Unit)? = null
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCamera by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasMic by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var requestedCamera by remember { mutableStateOf(false) }
    var requestedMic by remember { mutableStateOf(false) }
    var pendingVoice by remember { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCamera = granted ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        viewModel.setCameraPermission(hasCamera, announceIfDenied = !hasCamera)
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMic = granted ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        viewModel.setMicPermission(hasMic, announceIfDenied = !hasMic)
        if (hasMic) {
            if (pendingVoice) {
                viewModel.startVoiceCommand()
            } else if (viewModel.registrationStateMachine.isActive) {
                viewModel.resumeRegistrationListeningAfterPermission()
            }
        }
        pendingVoice = false
    }

    val modelFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importSceneModelFromUri(uri)
        }
    }

    val faceModelFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importFaceModelFromUri(uri)
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.startVideoReplay(uri)
        }
    }

    fun requestCamera() {
        requestedCamera = true
        cameraLauncher.launch(Manifest.permission.CAMERA)
    }

    val triggerPushToTalk: () -> Unit = {
        val micGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        hasMic = micGranted
        if (micGranted) {
            viewModel.setMicPermission(true)
            viewModel.startVoiceCommand()
        } else {
            pendingVoice = true
            viewModel.speakMicPrompt()
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val currentTriggerPushToTalk by rememberUpdatedState(triggerPushToTalk)
    val currentScreen by rememberUpdatedState(state.screen)

    DisposableEffect(registerVolumeUpPushToTalk) {
        registerVolumeUpPushToTalk?.invoke {
            if (
                currentScreen == Screen.MAIN ||
                currentScreen == Screen.VOICE_DEBUG ||
                currentScreen == Screen.FACE_DEBUG ||
                currentScreen == Screen.SCENE_DEBUG
            ) {
                currentTriggerPushToTalk()
                true
            } else {
                false
            }
        }
        onDispose {
            registerVolumeUpPushToTalk?.invoke(null)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    val camera = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
                    val mic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    hasCamera = camera
                    hasMic = mic
                    viewModel.setCameraPermission(camera)
                    viewModel.setMicPermission(mic)
                    viewModel.refreshSceneModelStatus()
                    viewModel.refreshFaceModelStatus()
                    viewModel.onHostResume()
                }
                Lifecycle.Event.ON_PAUSE -> viewModel.onHostPause()
                Lifecycle.Event.ON_STOP -> viewModel.onHostStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(context) {
        val appContext = context.applicationContext
        val memCallback = object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                viewModel.onTrimMemory(level)
            }
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() {
                viewModel.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
            }
        }
        appContext.registerComponentCallbacks(memCallback)
        onDispose { appContext.unregisterComponentCallbacks(memCallback) }
    }

    LaunchedEffect(Unit) {
        viewModel.setCameraPermission(hasCamera)
        viewModel.setMicPermission(hasMic)
        if (launchSelfTest) {
            viewModel.openSelfTest()
        } else if (launchBenchmark) {
            viewModel.openBenchmark()
        } else if (launchDebugScene) {
            viewModel.openSceneDebug()
        } else if (launchDebugFace) {
            viewModel.openFaceDebug()
        } else if (launchDebugVoice) {
            viewModel.openVoiceDebug()
        } else if (launchDebugEval && BuildConfig.DEBUG) {
            viewModel.openDebugEvaluation(debugEvalDir)
        }
    }

    LaunchedEffect(state.screen) {
        if (state.screen == Screen.MAIN && !hasCamera && !requestedCamera) {
            requestCamera()
        }
    }

    LaunchedEffect(state.screen, hasCamera, hasMic, state.continuousVoiceListening) {
        if (
            state.screen == Screen.MAIN &&
            hasCamera &&
            !hasMic &&
            !requestedMic &&
            state.continuousVoiceListening
        ) {
            requestedMic = true
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(state.micPermissionRequestTrigger) {
        if (state.micPermissionRequestTrigger > 0) {
            val micGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            hasMic = micGranted
            if (micGranted) {
                viewModel.setMicPermission(true)
                if (viewModel.registrationStateMachine.isActive) {
                    viewModel.resumeRegistrationListeningAfterPermission()
                }
            } else {
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    when (state.screen) {
        Screen.ONBOARDING -> OnboardingScreen(
            language = state.spokenLanguage,
            knownPeopleEnabled = state.knownPeopleEnabled,
            onListenAgain = viewModel::speakOnboarding,
            onStart = {
                viewModel.completeOnboarding()
                if (!hasCamera) requestCamera()
            },
            onToggleLanguage = viewModel::toggleLanguage,
            onListenKnownPeopleConsent = viewModel::speakKnownPeopleConsent,
            onSetKnownPeopleConsent = { enabled ->
                viewModel.setKnownPeopleEnabled(enabled, announce = true)
            }
        )

        Screen.MAIN -> {
            if (!hasCamera) {
                PermissionScreen(
                    language = state.spokenLanguage,
                    onRequest = { requestCamera() },
                    onOpenSettings = { openAppSettings(context, context.packageName) },
                    onListen = viewModel::speakCameraPermission
                )
            } else {
                MainScreen(
                    state = state,
                    analyzer = viewModel.cameraAnalyzer,
                    onDescribe = viewModel::describeAroundMe,
                    onVoice = triggerPushToTalk,
                    onSettings = viewModel::openSettings,
                    onCameraReady = viewModel::onCameraReady,
                    onCameraError = viewModel::onCameraError,
                    onRetryCamera = viewModel::retryCamera,
                    onExplainScene = viewModel::explainScene,
                    onCancelSceneExplanation = viewModel::cancelSceneExplanation,
                    onReadText = viewModel::readText
                )
            }
        }

        Screen.SETTINGS -> SettingsScreen(
            state = state,
            onBack = viewModel::closeSettings,
            onSetLanguage = viewModel::setLanguage,
            onSetSpeed = viewModel::setSpeed,
            onAutoAlerts = viewModel::setAutoAlerts,
            onVibration = viewModel::setVibration,
            onContinuousVoiceListening = { enabled ->
                viewModel.setContinuousVoiceListening(enabled, announce = true)
            },
            onSetDetectorModel = { choice ->
                viewModel.setDetectorModel(choice, announce = true)
            },
            onReplayTutorial = viewModel::replayOnboarding,
            onOpenPhoneSettings = { openAppSettings(context, context.packageName) },
            onOpenSpeechSettings = { openSpeechSettings(context) },
            onGrantSceneModelConsent = viewModel::grantSceneModelDownloadConsent,
            onSetSceneVlmChoice = viewModel::setSceneVlmChoice,
            onSetAutoReleaseSceneModel = viewModel::setAutoReleaseSceneModelAfterUse,
            onDeleteSceneModel = viewModel::deleteInstalledSceneModel,
            onOpenSceneModelBrowserDownload = {
                openModelDownloadInBrowser(context, state.sceneVlmChoice.downloadUrl)
            },
            onSelectSceneModelFile = {
                try {
                    modelFilePickerLauncher.launch(arrayOf("*/*"))
                } catch (_: Throwable) {
                }
            },
            onSetKnownPeopleEnabled = { enabled ->
                viewModel.setKnownPeopleEnabled(enabled, announce = true)
            },
            onSetKnownPeopleThumbnails = viewModel::setKnownPeopleSaveThumbnails,
            onGrantFaceModelConsent = viewModel::grantFaceModelDownloadConsent,
            onSetFaceModelChoice = viewModel::setFaceModelChoice,
            onDeleteFaceModel = viewModel::deleteInstalledFaceModel,
            onOpenFaceModelBrowserDownload = {
                openModelDownloadInBrowser(context, state.faceModelChoice.downloadUrl)
            },
            onSelectFaceModelFile = {
                try {
                    faceModelFilePickerLauncher.launch(arrayOf("*/*"))
                } catch (_: Throwable) {
                }
            },
            onOpenCaregiverMode = viewModel::openCaregiverMode,
            onOpenVoiceDebug = viewModel::openVoiceDebug,
            onOpenFaceDebug = viewModel::openFaceDebug,
            onOpenSceneDebug = viewModel::openSceneDebug,
            onOpenDebugEvaluation = { viewModel.openDebugEvaluation() },
            onOpenSelfTest = viewModel::openSelfTest,
            onOpenBenchmark = viewModel::openBenchmark,
            onPickDemoVideo = {
                try {
                    videoPickerLauncher.launch(arrayOf("video/*"))
                } catch (_: Throwable) {
                }
            },
            onStopDemoVideo = viewModel::stopVideoReplay
        )

        Screen.CAREGIVER -> CaregiverScreen(
            language = state.spokenLanguage,
            pinConfigured = state.caregiverPinConfigured,
            unlocked = state.caregiverUnlocked,
            lockoutRemainingSeconds = state.caregiverLockoutSeconds,
            pinErrorText = state.caregiverPinError,
            people = state.registeredPeople,
            showThumbnails = state.knownPeopleSaveThumbnails,
            hasPendingRegistration = state.hasPendingFaceRegistration,
            onCreatePin = viewModel::createCaregiverPin,
            onUnlockPin = viewModel::unlockCaregiverMode,
            onSubmitPendingTypedName = viewModel::submitCaregiverTypedRegistrationName,
            onRenamePerson = viewModel::renamePersonInCaregiverMode,
            onDeletePerson = viewModel::deletePersonInCaregiverMode,
            onDeleteEveryone = viewModel::deleteEveryoneInCaregiverMode,
            onBack = viewModel::closeCaregiverMode
        )

        Screen.VOICE_DEBUG -> VoiceDebugScreen(
            state = state,
            onPushToTalk = triggerPushToTalk,
            onBack = viewModel::closeVoiceDebug
        )

        Screen.FACE_DEBUG -> FaceDebugScreen(
            state = state,
            onPushToTalk = triggerPushToTalk,
            onToggleKnownPeople = {
                viewModel.setKnownPeopleEnabled(!state.knownPeopleEnabled, announce = true)
            },
            onToggleTestFakeEmbedder = viewModel::toggleTestFakeEmbedder,
            onOpenFaceModelSetup = viewModel::openSettings,
            onBack = viewModel::closeFaceDebug
        )

        Screen.SCENE_DEBUG -> SceneDebugScreen(
            uiState = state,
            onRunSceneExplanation = viewModel::explainScene,
            onCancelSceneExplanation = viewModel::cancelSceneExplanation,
            onToggleSpokenDiagnostics = viewModel::toggleSceneSpokenDiagnostics,
            onToggleSimulatedRunner = viewModel::toggleSimulatedSceneRunner,
            onOpenModelSetup = viewModel::openSettings,
            onClose = viewModel::closeSceneDebug
        )

        Screen.DEBUG_EVAL -> DebugEvaluationScreen(
            language = state.spokenLanguage,
            folderPath = state.debugEvalFolderPath,
            isRunning = state.debugEvalRunning,
            progressText = state.debugEvalProgress,
            report = state.debugEvalReport,
            secondaryReport = state.debugEvalSecondaryReport,
            reports = state.debugEvalReports,
            faceEvalFolderPath = state.debugFaceEvalFolderPath,
            faceEvalReport = state.debugFaceEvalReport,
            exportPathText = state.debugEvalExportPath,
            onRunEvaluation = { viewModel.runDebugEvaluation() },
            onRunFaceEvaluation = { viewModel.runDebugFaceEvaluation() },
            onExportReports = viewModel::exportDebugEvalReports,
            onBack = viewModel::closeDebugEvaluation
        )

        Screen.SELF_TEST -> SelfTestScreen(
            language = state.spokenLanguage,
            isRunning = state.selfTestRunning,
            checks = state.selfTestChecks,
            report = state.selfTestReport,
            onRunSelfTest = viewModel::runSelfTest,
            onBack = viewModel::closeSelfTest
        )

        Screen.BENCHMARK -> BenchmarkScreen(
            language = state.spokenLanguage,
            cameraPermission = hasCamera,
            analyzer = viewModel.cameraAnalyzer,
            isRunning = state.benchmarkRunning,
            progressText = state.benchmarkProgressText,
            detectorResults = state.benchmarkDetectorResults,
            soakResults = state.benchmarkSoakResults,
            exportPathText = state.benchmarkExportPath,
            onRun300FrameBenchmark = { viewModel.run300FrameBenchmark() },
            onRun10MinSoak = {
                viewModel.runSoakTest(BenchmarkRunner.SOAK_10_MIN_SECONDS, "10-Min Soak")
            },
            onRun30MinSoak = {
                viewModel.runSoakTest(BenchmarkRunner.SOAK_30_MIN_SECONDS, "30-Min Stress Soak")
            },
            onCancelRun = viewModel::cancelBenchmark,
            onExportResults = viewModel::exportBenchmarkResults,
            onBack = viewModel::closeBenchmark
        )
    }
}

private fun openModelDownloadInBrowser(context: android.content.Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (_: Throwable) {
    }
}

private fun openAppSettings(context: android.content.Context, packageName: String) {
    try {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (_: Throwable) {
    }
}

private fun openSpeechSettings(context: android.content.Context) {
    val candidates = listOf(
        Intent("com.android.settings.TTS_SETTINGS"),
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    )
    for (intent in candidates) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: Throwable) {
        }
    }
}
