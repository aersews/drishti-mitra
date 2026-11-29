package org.drishtimitra.app.vision

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import org.drishtimitra.app.domain.FrameResult
import kotlin.math.max

/**
 * Vision pipeline consumer that receives [VisionFrame]s exclusively from a
 * [FrameSource], runs the active [Detector], and emits normalized [FrameResult]s.
 *
 * By default it uses [PhoneCameraFrameSource] (which implements CameraX
 * [ImageAnalysis.Analyzer] with stationary-aware FPS throttling), and can also
 * be attached to any alternative [FrameSource] (such as [RemoteCameraFrameSource]).
 */
class CameraAnalyzer(
    private val engineProvider: () -> Detector?,
    private val onResult: (FrameResult) -> Unit,
    private val onError: (Throwable) -> Unit,
    val phoneFrameSource: PhoneCameraFrameSource = PhoneCameraFrameSource(),
    private val clockNs: () -> Long = { SystemClock.elapsedRealtimeNanos() }
) : ImageAnalysis.Analyzer, AutoCloseable {

    companion object {
        private const val TAG = "DrishtiCamera"
        private const val ERROR_REPORT_INTERVAL_MS = 5_000L
    }

    @Volatile
    var activeFrameSource: FrameSource = phoneFrameSource
        private set

    /**
     * When true (for example, while on-demand VLM scene explanation is running),
     * incoming frames still update the [FrameSource] snapshot cache, but object
     * detector inference is paused so CPU/RAM are dedicated to scene explanation
     * and automatic alerts do not talk over the streamed explanation.
     */
    @Volatile
    var isPaused: Boolean = false

    /**
     * Optional synchronous hook invoked for every incoming [VisionFrame] before
     * [isPaused] checks. Used by [BenchmarkRunner] / QA soak runs to inspect
     * real camera or replay frames while pausing normal alert announcements.
     */
    @Volatile
    var rawFrameInterceptor: ((VisionFrame) -> Unit)? = null

    private var lastFrameAtNs = 0L
    private var smoothedFps = 0f
    private var lastErrorAtMs = 0L

    init {
        bindFrameSource(phoneFrameSource)
    }

    /**
     * Switches the active [FrameSource] (for example, between [PhoneCameraFrameSource]
     * and [RemoteCameraFrameSource]) so all vision processing consumes frames
     * solely through the [FrameSource] contract.
     */
    @Synchronized
    fun bindFrameSource(source: FrameSource) {
        if (activeFrameSource !== source) {
            activeFrameSource.setFrameConsumer(null)
            activeFrameSource.setErrorListener(null)
        }
        activeFrameSource = source
        source.setFrameConsumer(::consumeVisionFrame)
        source.setErrorListener(::reportError)
    }

    /**
     * Returns an independent copied [Bitmap] snapshot of the latest analysis
     * frame from the active [FrameSource], or null if no frame has arrived yet.
     */
    fun snapshotLatestBitmap(): Bitmap? = activeFrameSource.snapshotLatestBitmap()

    override fun analyze(image: ImageProxy) {
        phoneFrameSource.analyze(image)
    }

    internal fun consumeVisionFrame(frame: VisionFrame) {
        val interceptor = rawFrameInterceptor
        if (interceptor != null) {
            try {
                interceptor(frame)
            } catch (t: Throwable) {
                reportError(t, frame.timestampMs)
            }
        }
        if (isPaused) return
        val engine = engineProvider() ?: return
        val startNs = frame.timestampNs
        try {
            val detections = engine.detect(frame)
            val endNs = clockNs()
            val latencyMs = max(1L, (endNs - startNs) / 1_000_000L)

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
            reportError(t, frame.timestampMs)
        }
    }

    private fun reportError(t: Throwable, nowMs: Long = SystemClock.elapsedRealtime()) {
        if (nowMs - lastErrorAtMs >= ERROR_REPORT_INTERVAL_MS) {
            lastErrorAtMs = nowMs
            Log.w(TAG, "Frame analysis failed", t)
            onError(t)
        }
    }

    override fun close() {
        activeFrameSource.setFrameConsumer(null)
        activeFrameSource.setErrorListener(null)
        phoneFrameSource.close()
    }
}
