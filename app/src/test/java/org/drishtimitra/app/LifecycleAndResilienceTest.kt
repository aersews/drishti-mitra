package org.drishtimitra.app

import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.delay
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.TrackedObject
import org.drishtimitra.app.ui.DrishtiViewModel
import org.drishtimitra.app.vision.SceneExplainResult
import org.drishtimitra.app.vision.SceneExplainer
import org.drishtimitra.app.vision.SceneStage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class LifecycleAndResilienceTest {

    @Test
    fun `activity survives create start resume pause stop recreate rotation and trimMemory without crash`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java)
            .create()
            .start()
            .resume()

        val activity = controller.get()
        assertNotNull(activity)

        // Simulate background / screen off -> resume
        controller.pause()
        controller.stop()
        controller.restart()
        controller.resume()

        // Simulate device rotation / configuration change recreation
        val recreated = controller.recreate().resume().get()
        assertNotNull(recreated)

        // Simulate severe system low-memory trim callback
        recreated.application.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        ShadowLooper.idleMainLooper()

        controller.pause().stop().destroy()
    }

    @Test
    fun `revoking camera permission mid action camera error and trimMemory reset ViewModel cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = DrishtiViewModel(app)
        var explainerCancelled = false
        val slowExplainer = object : SceneExplainer {
            override val isModelInstalled = true
            override suspend fun explainScene(
                frameBitmap: Bitmap,
                currentDetections: List<TrackedObject>,
                language: AppLanguage,
                onSentence: (String, Boolean) -> Unit,
                onStage: (SceneStage, String, Long) -> Unit
            ): SceneExplainResult {
                delay(5_000L)
                return SceneExplainResult.Cancelled
            }
            override fun cancel() {
                explainerCancelled = true
            }
            override fun close() = Unit
        }

        vm.setSceneExplainerForTesting(slowExplainer)
        vm.completeOnboarding()
        vm.setCameraPermission(true)
        vm.openSceneDebug()
        vm.explainScene()
        ShadowLooper.idleMainLooper()
        assertTrue(vm.uiState.value.isExplainingScene)

        // 1. Permission revoked mid-use must cancel active explanation and unpause analyzer
        vm.setCameraPermission(false, announceIfDenied = true)
        ShadowLooper.idleMainLooper()
        assertTrue(explainerCancelled)
        assertFalse(vm.uiState.value.cameraPermission)
        assertFalse(vm.uiState.value.cameraReady)
        assertFalse(vm.uiState.value.isExplainingScene)
        assertFalse(vm.cameraAnalyzer.isPaused)

        // 2. Camera error interruption + retry recovers cleanly
        vm.setCameraPermission(true)
        vm.onCameraReady()
        assertTrue(vm.uiState.value.cameraReady)
        vm.onCameraError()
        assertFalse(vm.uiState.value.cameraReady)
        assertNotNull(vm.uiState.value.cameraError)
        vm.retryCamera()
        assertTrue(vm.uiState.value.cameraError == null)

        // 3. Backgrounding (onHostPause/onHostStop) & critical trimMemory cause zero crashes
        vm.onHostPause()
        vm.onHostStop()
        vm.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        ShadowLooper.idleMainLooper()
    }
}
