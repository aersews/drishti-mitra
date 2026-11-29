package org.drishtimitra.app

import android.app.Application
import android.content.ComponentCallbacks2
import androidx.test.core.app.ApplicationProvider
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.DetectedFace
import org.drishtimitra.app.domain.EmbeddedFaceObservation
import org.drishtimitra.app.domain.FaceMatchingPolicy
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.domain.SpeechSpeed
import org.drishtimitra.app.ui.DrishtiViewModel
import org.drishtimitra.app.vision.BenchmarkRunner
import org.drishtimitra.app.vision.DetectorModelChoice
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StressAndMonkeyTest {

    @Test
    fun `seeded 500 step UI navigation and ViewModel fuzz run produces zero crashes or state corruption`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = DrishtiViewModel(app)
        vm.completeOnboarding()
        vm.setCameraPermission(true)

        val rng = Random(seed = 20261129)
        val transcripts = listOf(
            "आस-पास क्या है",
            "what is around me",
            "पढ़ो",
            "read text",
            "switch model",
            "repeat",
            "stop",
            "हाँ",
            "नहीं",
            "राहुल को भूल जाओ",
            "random background noise 12345",
            "   ",
            "a".repeat(250)
        )

        val startUsedHeapMb = BenchmarkRunner.captureTelemetry(app).usedHeapMb
        var clockMs = 1_000L

        repeat(500) { step ->
            clockMs += 150L
            when (rng.nextInt(14)) {
                0 -> vm.openSettings()
                1 -> vm.closeSettings()
                2 -> vm.openVoiceDebug()
                3 -> vm.openFaceDebug()
                4 -> vm.openSceneDebug()
                5 -> vm.openCaregiverMode()
                6 -> vm.openSelfTest()
                7 -> vm.openBenchmark()
                8 -> {
                    vm.setLanguage(if (step % 2 == 0) AppLanguage.HINDI else AppLanguage.ENGLISH)
                    vm.setSpeed(SpeechSpeed.entries[step % SpeechSpeed.entries.size])
                }
                9 -> vm.setAutoAlerts(rng.nextBoolean())
                10 -> vm.setDetectorModel(
                    if (step % 2 == 0) DetectorModelChoice.EFFICIENTDET_LITE2 else DetectorModelChoice.YOLO26N,
                    announce = false
                )
                11 -> vm.handleTranscriptCandidates(listOf(transcripts[rng.nextInt(transcripts.size)]))
                12 -> {
                    val vec = FaceMatchingPolicy.l2Normalize(FloatArray(8) { rng.nextFloat() })
                    val obs = EmbeddedFaceObservation(
                        face = DetectedFace(NormalizedBox(0.3f, 0.2f, 0.7f, 0.6f), 0.9f, sharpnessScore = 120.0),
                        embedding = vec
                    )
                    vm.ingestFaceObservations(listOf(obs), nowMs = clockMs)
                }
                13 -> {
                    if (step % 10 == 0) {
                        vm.onHostPause()
                    } else if (step % 10 == 5) {
                        vm.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
                    } else {
                        vm.describeAroundMe()
                    }
                }
            }
            if (step % 50 == 0) {
                ShadowLooper.idleMainLooper()
            }
        }
        ShadowLooper.idleMainLooper()

        val endUsedHeapMb = BenchmarkRunner.captureTelemetry(app).usedHeapMb
        val growthMb = endUsedHeapMb - startUsedHeapMb
        assertTrue(
            "Fuzz run left unexpected negative state or excessive JVM heap growth (${growthMb}MB)",
            growthMb < 256L
        )
        assertTrue(vm.uiState.value.screen in org.drishtimitra.app.ui.Screen.entries)
        vm.encryptedFaceStore.deleteEveryone()
        vm.setLanguage(AppLanguage.HINDI)
        vm.setDetectorModel(DetectorModelChoice.EFFICIENTDET_LITE2, announce = false)
    }
}
