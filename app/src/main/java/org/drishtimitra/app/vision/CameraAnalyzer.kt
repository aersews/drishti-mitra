package org.drishtimitra.app.vision

import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import org.drishtimitra.app.domain.FrameResult
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/**
 * CameraX analyzer. It keeps only the newest frame, rotates it to the display
 * orientation, runs the detector, and hands normalized results to the app.
 *
 * The analyzer is intentionally throttled. For a walking aid, 4-6 fresh
 * results per second with low latency is more useful than a 20 FPS queue that
 * lags behind the user.
 */
class CameraAnalyzer(
    private val engineProvider: () -> ObjectDetectorEngine?,
    private val onResult: (FrameResult) -> Unit,
    private val onError: (Throwable) -> Unit
) : ImageAnalysis.Analyzer {

    companion object {
        private const val TAG = "DrishtiCamera"
        private const val MIN_INTERVAL_MS = 180L
        private const val ERROR_REPORT_INTERVAL_MS = 5_000L
    }

    private val busy = AtomicBoolean(false)
    private var lastDispatchMs = 0L
    private var lastFrameAtNs = 0L
    private var smoothedFps = 0f
    private var lastErrorAtMs = 0L

    override fun analyze(image: ImageProxy) {
        val nowMs = SystemClock.elapsedRealtime()
        if (nowMs - lastDispatchMs < MIN_INTERVAL_MS) {
            image.close()
            return
        }
        if (!busy.compareAndSet(false, true)) {
            image.close()
            return
        }
        lastDispatchMs = nowMs
        val startNs = SystemClock.elapsedRealtimeNanos()
        var source: Bitmap? = null
        var oriented: Bitmap? = null

        try {
            val engine = engineProvider() ?: return
            source = image.toBitmap()
            oriented = rotateToDisplay(source, image.imageInfo.rotationDegrees)

            val detections = engine.detect(oriented)
            val latencyMs = max(1L, (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L)

            if (lastFrameAtNs != 0L) {
                val deltaSec = (startNs - lastFrameAtNs) / 1_000_000_000f
                if (deltaSec > 0.005f) {
                    val instant = 1f / deltaSec
                    smoothedFps = if (smoothedFps == 0f) instant else smoothedFps * 0.8f + instant * 0.2f
                }
            }
            lastFrameAtNs = startNs

            onResult(FrameResult(detections, latencyMs, smoothedFps))
        } catch (t: Throwable) {
            if (nowMs - lastErrorAtMs >= ERROR_REPORT_INTERVAL_MS) {
                lastErrorAtMs = nowMs
                Log.w(TAG, "Frame analysis failed", t)
                onError(t)
            }
        } finally {
            if (oriented != null && oriented !== source) oriented.recycle()
            source?.recycle()
            image.close()
            busy.set(false)
        }
    }

    private fun rotateToDisplay(source: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return source
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }
}
