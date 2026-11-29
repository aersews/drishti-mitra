package org.drishtimitra.app

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.ResultReceiver
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.DetectedObject
import org.drishtimitra.app.domain.Direction
import org.drishtimitra.app.domain.DistanceBand
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.domain.ObjectKind
import org.drishtimitra.app.domain.SpeechSpeed
import org.drishtimitra.app.speech.SpeechController
import org.drishtimitra.app.ui.DrishtiViewModel
import org.drishtimitra.app.vision.AndroidMemoryGuard
import org.drishtimitra.app.vision.BenchmarkRunner
import org.drishtimitra.app.vision.CameraAnalyzer
import org.drishtimitra.app.vision.Detector
import org.drishtimitra.app.vision.DetectorBenchmarkMetrics
import org.drishtimitra.app.vision.DetectorModelChoice
import org.drishtimitra.app.vision.DeviceBenchmarkBundle
import org.drishtimitra.app.vision.DeviceTelemetrySnapshot
import org.drishtimitra.app.vision.OcrEngine
import org.drishtimitra.app.vision.RawTextLine
import org.drishtimitra.app.vision.SceneModelStore
import org.drishtimitra.app.vision.SelfTestRunner
import org.drishtimitra.app.vision.SelfTestStatus
import org.drishtimitra.app.vision.SimulatedSceneLmRunner
import org.drishtimitra.app.vision.LiteRtSceneExplainer
import org.drishtimitra.app.vision.SoakRunMetrics
import org.drishtimitra.app.vision.UnconfiguredCommercialFaceEmbedder
import org.drishtimitra.app.vision.VideoReplayFrameSource
import org.drishtimitra.app.vision.VideoReplayProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsPersistenceAndVideoReplayTest {

    @Test
    fun `settings and detector model selection persist across ViewModel recreations`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val firstVm = DrishtiViewModel(app)
        firstVm.completeOnboarding()
        firstVm.setLanguage(AppLanguage.ENGLISH)
        firstVm.setSpeed(SpeechSpeed.FAST)
        firstVm.setAutoAlerts(false)
        firstVm.setVibration(false)
        firstVm.setKnownPeopleEnabled(true, announce = false)
        firstVm.setKnownPeopleSaveThumbnails(false)
        firstVm.setDetectorModel(DetectorModelChoice.YOLO26N, announce = false)

        val secondVm = DrishtiViewModel(app)
        val restored = secondVm.uiState.value
        assertEquals(AppLanguage.ENGLISH, restored.language)
        assertEquals(SpeechSpeed.FAST, restored.speed)
        assertFalse(restored.autoAlerts)
        assertFalse(restored.vibration)
        assertTrue(restored.knownPeopleEnabled)
        assertFalse(restored.knownPeopleSaveThumbnails)
        assertEquals(DetectorModelChoice.YOLO26N, restored.detectorModelChoice)

        // Reset defaults cleanly so shared prefs don't pollute sibling tests
        secondVm.setLanguage(AppLanguage.HINDI)
        secondVm.setSpeed(SpeechSpeed.NORMAL)
        secondVm.setAutoAlerts(true)
        secondVm.setVibration(true)
        secondVm.setKnownPeopleEnabled(false, announce = false)
        secondVm.setKnownPeopleSaveThumbnails(true)
        secondVm.setDetectorModel(DetectorModelChoice.EFFICIENTDET_LITE2, announce = false)
    }

    @Test
    fun `video replay frame source reproduces repeatable detection stream without live camera`() {
        val results = mutableListOf<Int>()
        val progressEvents = mutableListOf<VideoReplayProgress>()
        val fakeDetector = object : Detector {
            override val modelId = "replay_detector"
            override val modelDescription = "Replay Detector"
            override val assetPath = "none"
            override fun detect(bitmap: Bitmap): List<DetectedObject> = listOf(
                DetectedObject(
                    kind = ObjectKind.CHAIR,
                    confidence = 0.88f,
                    box = NormalizedBox(0.35f, 0.30f, 0.65f, 0.85f),
                    direction = Direction.AHEAD,
                    distance = DistanceBand.CLOSE,
                    isPathObstacle = true
                )
            )
            override fun close() = Unit
        }

        val analyzer = CameraAnalyzer(
            engineProvider = { fakeDetector },
            onResult = { res -> results += res.detections.size },
            onError = { error -> throw AssertionError("Unexpected analyzer error: $error") }
        )

        var clockMs = 1_000L
        val replaySource = VideoReplayFrameSource(
            frameIntervalMs = 250L,
            clockMs = { clockMs.also { clockMs += 250L } },
            clockNs = { clockMs * 1_000_000L }
        )
        analyzer.bindFrameSource(replaySource)

        val frames = List(4) { idx ->
            Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
                eraseColor(if (idx % 2 == 0) Color.BLUE else Color.GREEN)
            }
        }
        val delivered = replaySource.replayFramesSynchronously(frames) { p -> progressEvents += p }
        assertEquals(4, delivered)
        assertEquals(listOf(1, 1, 1, 1), results)
        assertNotNull(analyzer.snapshotLatestBitmap())
        assertTrue(progressEvents.last().currentFrameIndex == 4)
        assertFalse(progressEvents.last().isPlaying)

        frames.forEach { if (!it.isRecycled) it.recycle() }
        analyzer.bindFrameSource(analyzer.phoneFrameSource)
        assertEquals("phone_camera", analyzer.activeFrameSource.sourceId)
        analyzer.close()
        replaySource.close()
    }

    @Test
    fun `self test runner checks all 12 items verifies real SHA256 and returns actionable fixes`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempModels = File(context.cacheDir, "self_test_models_${System.nanoTime()}").apply { mkdirs() }
        val store = SceneModelStore(modelsDir = tempModels)
        val explainer = LiteRtSceneExplainer(
            modelStore = store,
            memoryGuard = AndroidMemoryGuard(context),
            runner = SimulatedSceneLmRunner(),
            allowSimulatedWithoutModelFile = true
        )
        val fakeOcr = object : OcrEngine {
            override suspend fun recognizeLines(bitmap: Bitmap): List<RawTextLine> = emptyList()
            override fun close() = Unit
        }

        val report = SelfTestRunner.runAll(
            context = context,
            speechDiagnosticsProvider = {
                SpeechController.TtsDiagnostics(ttsReady = true, hindiAvailable = false, englishAvailable = true)
            },
            speechAvailabilityProvider = {
                SpeechController.AvailabilityStatus(recognitionAvailable = true, onDeviceRecognitionAvailable = false)
            },
            sceneModelStore = store,
            sceneExplainer = explainer,
            faceEmbedder = UnconfiguredCommercialFaceEmbedder(),
            ocrEngineProvider = { fakeOcr },
            detectorWarmupRunner = { 12L },
            faceDetectorWarmupRunner = { "BlazeFace OK" },
            storageProbeRunner = { Result.success("AES-GCM OK") }
        )

        assertEquals(12, report.checks.size)
        val map = report.checks.associateBy { it.id }

        // Real bundled assets SHA-256 must pass against MODEL_CARD.md constants
        assertEquals(SelfTestStatus.PASS, map["models_sha256"]?.status)
        assertEquals(SelfTestStatus.PASS, map["detector_efficientdet"]?.status)
        assertEquals(SelfTestStatus.PASS, map["detector_yolo26n"]?.status)
        assertEquals(SelfTestStatus.PASS, map["ocr_mlkit"]?.status)
        assertEquals(SelfTestStatus.PASS, map["encrypted_storage"]?.status)

        // Simulated missing Hindi voice pack must fail with exact fix name
        assertEquals(SelfTestStatus.FAIL, map["tts_voices"]?.status)
        assertTrue(map["tts_voices"]?.fixAction?.contains("Hindi", ignoreCase = true) == true)

        // Missing unbundled face embedder & scene model must fail with exact remediation
        assertEquals(SelfTestStatus.FAIL, map["face_pipeline"]?.status)
        assertNotNull(map["face_pipeline"]?.fixAction)
        assertEquals(SelfTestStatus.FAIL, map["scene_vlm"]?.status)
        assertNotNull(map["scene_vlm"]?.fixAction)

        explainer.close()
        tempModels.deleteRecursively()
    }

    @Test
    fun `benchmark runner computes p95 fps temp delta battery drop and exports json and table`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val startTel = DeviceTelemetrySnapshot(
            batteryPct = 82,
            batteryTempC = 31.0f,
            thermalStatus = "NONE",
            usedHeapMb = 24,
            nativeHeapMb = 18
        )
        val endTel = DeviceTelemetrySnapshot(
            batteryPct = 79,
            batteryTempC = 34.5f,
            thermalStatus = "LIGHT",
            usedHeapMb = 29,
            nativeHeapMb = 22
        )
        // 20 frames with known sorted distribution -> 95th percentile is index 18 (value = 95ms)
        val latencies = (1..20).map { (it * 5).toLong() }
        val metrics = BenchmarkRunner.summarizeDetectorRun(
            modelId = "efficientdet_lite2_int8",
            modelDescription = "EfficientDet-Lite2 int8",
            framesTarget = 20,
            latenciesMs = latencies,
            totalWallElapsedNs = 2_000_000_000L, // 2 seconds -> 10.0 FPS
            startTelemetry = startTel,
            endTelemetry = endTel,
            peakHeapMb = 31L,
            peakNativeMb = 24L
        )
        assertEquals(20, metrics.framesMeasured)
        assertEquals(52.5, metrics.averageLatencyMs, 0.01)
        assertEquals(95.0, metrics.p95LatencyMs, 0.01)
        assertEquals(10.0, metrics.effectiveFps, 0.01)
        assertEquals(3.5f, metrics.temperatureDeltaC!!, 0.01f)

        val soak = SoakRunMetrics(
            runLabel = "10-Min Soak",
            targetDurationSec = 600L,
            elapsedDurationSec = 600L,
            framesProcessed = 4500,
            errorCount = 0,
            startBatteryPct = 82,
            endBatteryPct = 78,
            startMemoryMb = 24,
            peakMemoryMb = 36,
            endMemoryMb = 28,
            startThermalStatus = "NONE",
            endThermalStatus = "LIGHT",
            startBatteryTempC = 31.0f,
            endBatteryTempC = 34.5f,
            mainThreadStallsOver500Ms = 0
        )
        assertEquals(4, soak.batteryDropPct)
        assertEquals(4L, soak.memoryGrowthMb)

        val bundle = DeviceBenchmarkBundle(
            deviceManufacturer = "TestOEM",
            deviceModel = "ModelZ",
            androidVersion = "15",
            sdkInt = 35,
            detectorResults = listOf(metrics),
            soakResults = listOf(soak)
        )
        val json = BenchmarkRunner.exportToJson(bundle)
        val table = BenchmarkRunner.formatReadableTable(bundle)
        assertTrue(json.contains("\"deviceModel\": \"ModelZ\""))
        assertTrue(json.contains("\"p95LatencyMs\": 95"))
        assertTrue(json.contains("\"batteryDropPct\": 4"))
        assertTrue(table.contains("ModelZ"))
        assertTrue(table.contains("efficientdet_lite2_int8"))
        assertTrue(table.contains("10-Min Soak"))

        val (jsonFile, tableFile) = BenchmarkRunner.writeBundleFiles(context, bundle)
        assertTrue(jsonFile.isFile && tableFile.isFile)
        jsonFile.delete()
        tableFile.delete()
    }
}
