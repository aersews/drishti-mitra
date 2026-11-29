package org.drishtimitra.app.vision

import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import org.drishtimitra.app.domain.DepthSample
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * A single display-oriented RGB frame emitted by a [FrameSource].
 * All vision and detection code consumes frames exclusively through this
 * abstraction rather than coupling directly to CameraX [ImageProxy].
 */
data class VisionFrame(
    val bitmap: Bitmap,
    val timestampMs: Long,
    val timestampNs: Long,
    val sourceId: String,
    val isStationary: Boolean = false,
    val depthSample: DepthSample? = null
)

/**
 * Abstraction for any camera or video stream feeding the vision pipeline.
 */
interface FrameSource : AutoCloseable {
    val sourceId: String
    val isActive: Boolean

    fun setFrameConsumer(consumer: ((VisionFrame) -> Unit)?)
    fun setErrorListener(listener: ((Throwable) -> Unit)?)

    /**
     * Returns an independent copied [Bitmap] snapshot of the latest oriented
     * analysis frame, or null if no frame has arrived yet.
     *
     * Because the returned [Bitmap] is a copy, callers (such as on-demand scene
     * explanation) can read, compress, and recycle it on a background thread
     * without blocking the live camera pipeline or opening a second camera
     * capture session.
     */
    fun snapshotLatestBitmap(): Bitmap?
}

/**
 * Lightweight 8x6 sparse luma sampler that detects when the camera view is
 * stationary so the frame source can lower its inference rate and save battery
 * and thermal budget.
 */
class StationaryFrameMonitor(
    private val gridCols: Int = 8,
    private val gridRows: Int = 6,
    private val lumaDiffThreshold: Int = 5,
    private val requiredStableFrames: Int = 3
) {
    private var previousLuma: IntArray? = null
    private var stableFrameCount: Int = 0

    var isStationary: Boolean = false
        private set

    @Synchronized
    fun observe(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w < gridCols || h < gridRows) {
            isStationary = false
            return false
        }

        val total = gridCols * gridRows
        val current = IntArray(total)
        var idx = 0
        for (r in 0 until gridRows) {
            val y = ((r + 0.5f) * h / gridRows).toInt().coerceIn(0, h - 1)
            for (c in 0 until gridCols) {
                val x = ((c + 0.5f) * w / gridCols).toInt().coerceIn(0, w - 1)
                val pixel = bitmap.getPixel(x, y)
                val red = (pixel shr 16) and 0xFF
                val green = (pixel shr 8) and 0xFF
                val blue = pixel and 0xFF
                // Fast integer BT.601 luma approximation
                current[idx++] = (red * 77 + green * 150 + blue * 29) shr 8
            }
        }

        val prev = previousLuma
        previousLuma = current
        if (prev == null || prev.size != total) {
            stableFrameCount = 0
            isStationary = false
            return false
        }

        var diffSum = 0
        for (i in 0 until total) {
            diffSum += abs(current[i] - prev[i])
        }
        val meanDiff = diffSum / total

        if (meanDiff <= lumaDiffThreshold) {
            stableFrameCount = (stableFrameCount + 1).coerceAtMost(100)
        } else {
            stableFrameCount = 0
        }

        isStationary = stableFrameCount >= requiredStableFrames
        return isStationary
    }

    @Synchronized
    fun reset() {
        previousLuma = null
        stableFrameCount = 0
        isStationary = false
    }
}

/**
 * Default [FrameSource] backed by the phone's CameraX [ImageAnalysis] pipeline
 * with `STRATEGY_KEEP_ONLY_LATEST`.
 *
 * When the phone is moving, frames are dispatched every [movingIntervalMs]
 * (~5.5 FPS). When [stationaryMonitor] detects that the scene is stationary,
 * the dispatch interval relaxes to [stationaryIntervalMs] (~2.2 FPS) to reduce
 * CPU, battery, and thermal load.
 */
class PhoneCameraFrameSource(
    private val movingIntervalMs: Long = DEFAULT_MOVING_INTERVAL_MS,
    private val stationaryIntervalMs: Long = DEFAULT_STATIONARY_INTERVAL_MS,
    private val stationaryMonitor: StationaryFrameMonitor = StationaryFrameMonitor(),
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val clockNs: () -> Long = { SystemClock.elapsedRealtimeNanos() }
) : FrameSource, ImageAnalysis.Analyzer {

    companion object {
        const val SOURCE_ID = "phone_camera"
        const val DEFAULT_MOVING_INTERVAL_MS = 180L
        const val DEFAULT_STATIONARY_INTERVAL_MS = 450L
        private const val TAG = "DrishtiPhoneCamera"
        private const val ERROR_REPORT_INTERVAL_MS = 5_000L
    }

    override val sourceId: String = SOURCE_ID

    @Volatile
    private var consumer: ((VisionFrame) -> Unit)? = null

    @Volatile
    private var errorListener: ((Throwable) -> Unit)? = null

    private val busy = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    private val snapshotLock = Any()
    private var latestSnapshot: Bitmap? = null
    private var lastDispatchMs = 0L
    private var lastErrorAtMs = 0L

    override val isActive: Boolean
        get() = !closed.get() && consumer != null

    override fun setFrameConsumer(consumer: ((VisionFrame) -> Unit)?) {
        this.consumer = consumer
    }

    override fun setErrorListener(listener: ((Throwable) -> Unit)?) {
        this.errorListener = listener
    }

    fun currentMinIntervalMs(): Long =
        if (stationaryMonitor.isStationary) stationaryIntervalMs else movingIntervalMs

    override fun snapshotLatestBitmap(): Bitmap? = synchronized(snapshotLock) {
        val current = latestSnapshot
        if (current == null || current.isRecycled) {
            null
        } else {
            current.copy(current.config ?: Bitmap.Config.ARGB_8888, false)
        }
    }

    private fun recordSnapshot(oriented: Bitmap) {
        if (oriented.isRecycled || oriented.width <= 0 || oriented.height <= 0) return
        val copy = oriented.copy(oriented.config ?: Bitmap.Config.ARGB_8888, false) ?: return
        synchronized(snapshotLock) {
            val previous = latestSnapshot
            latestSnapshot = copy
            if (previous != null && previous !== copy && !previous.isRecycled) {
                previous.recycle()
            }
        }
    }

    private fun clearSnapshot() {
        synchronized(snapshotLock) {
            val previous = latestSnapshot
            latestSnapshot = null
            if (previous != null && !previous.isRecycled) {
                previous.recycle()
            }
        }
    }

    override fun analyze(image: ImageProxy) {
        if (closed.get()) {
            image.close()
            return
        }
        val activeConsumer = consumer
        if (activeConsumer == null) {
            image.close()
            return
        }

        val nowMs = clockMs()
        val requiredInterval = currentMinIntervalMs()
        if (lastDispatchMs != 0L && nowMs - lastDispatchMs < requiredInterval) {
            image.close()
            return
        }
        if (!busy.compareAndSet(false, true)) {
            image.close()
            return
        }
        lastDispatchMs = nowMs
        val startNs = clockNs()
        var source: Bitmap? = null
        var oriented: Bitmap? = null

        try {
            source = image.toBitmap()
            oriented = rotateToDisplay(source, image.imageInfo.rotationDegrees)
            recordSnapshot(oriented)
            val stationary = stationaryMonitor.observe(oriented)
            activeConsumer(
                VisionFrame(
                    bitmap = oriented,
                    timestampMs = nowMs,
                    timestampNs = startNs,
                    sourceId = sourceId,
                    isStationary = stationary
                )
            )
        } catch (t: Throwable) {
            if (nowMs - lastErrorAtMs >= ERROR_REPORT_INTERVAL_MS) {
                lastErrorAtMs = nowMs
                Log.w(TAG, "Frame capture/analysis failed", t)
                errorListener?.invoke(t)
            }
        } finally {
            if (oriented != null && oriented !== source) oriented.recycle()
            source?.recycle()
            image.close()
            busy.set(false)
        }
    }

    /**
     * Allows unit tests or direct bitmap injectors to feed an already-decoded
     * [Bitmap] through the same stationary monitor, snapshot cache, and consumer
     * pipeline.
     */
    fun deliverBitmap(
        bitmap: Bitmap,
        rotationDegrees: Int = 0,
        timestampMs: Long = clockMs(),
        timestampNs: Long = clockNs(),
        depthSample: DepthSample? = null
    ): Boolean {
        if (closed.get()) return false
        val activeConsumer = consumer
        val requiredInterval = currentMinIntervalMs()
        if (lastDispatchMs != 0L && timestampMs - lastDispatchMs < requiredInterval) {
            return false
        }
        if (!busy.compareAndSet(false, true)) return false
        lastDispatchMs = timestampMs
        var oriented: Bitmap? = null
        return try {
            oriented = rotateToDisplay(bitmap, rotationDegrees)
            recordSnapshot(oriented)
            val stationary = stationaryMonitor.observe(oriented)
            activeConsumer?.invoke(
                VisionFrame(
                    bitmap = oriented,
                    timestampMs = timestampMs,
                    timestampNs = timestampNs,
                    sourceId = sourceId,
                    isStationary = stationary,
                    depthSample = depthSample
                )
            )
            true
        } catch (t: Throwable) {
            errorListener?.invoke(t)
            false
        } finally {
            if (oriented != null && oriented !== bitmap) oriented.recycle()
            busy.set(false)
        }
    }

    override fun close() {
        closed.set(true)
        consumer = null
        errorListener = null
        stationaryMonitor.reset()
        clearSnapshot()
    }

    private fun rotateToDisplay(source: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return source
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }
}

/**
 * Stub [FrameSource] for a future external spectacle camera (e.g., Wi-Fi or BLE
 * wearable camera).
 *
 * Phase 1/2 intentionally declares no network or Bluetooth permissions so the
 * main app remains strictly offline. Transport drivers in a future build or
 * flavor can push decoded frames via [pushRemoteFrame] without changing any
 * downstream vision or policy code.
 */
class RemoteCameraFrameSource(
    override val sourceId: String = SOURCE_ID,
    private val stationaryMonitor: StationaryFrameMonitor = StationaryFrameMonitor()
) : FrameSource {

    companion object {
        const val SOURCE_ID = "remote_spectacle_camera"
    }

    enum class ConnectionState {
        DISCONNECTED,
        CONNECTING,
        CONNECTED
    }

    @Volatile
    var connectionState: ConnectionState = ConnectionState.DISCONNECTED
        private set

    @Volatile
    private var consumer: ((VisionFrame) -> Unit)? = null

    @Volatile
    private var errorListener: ((Throwable) -> Unit)? = null

    private val snapshotLock = Any()
    private var latestSnapshot: Bitmap? = null

    override val isActive: Boolean
        get() = connectionState == ConnectionState.CONNECTED && consumer != null

    override fun setFrameConsumer(consumer: ((VisionFrame) -> Unit)?) {
        this.consumer = consumer
    }

    override fun setErrorListener(listener: ((Throwable) -> Unit)?) {
        this.errorListener = listener
    }

    override fun snapshotLatestBitmap(): Bitmap? = synchronized(snapshotLock) {
        val current = latestSnapshot
        if (current == null || current.isRecycled) {
            null
        } else {
            current.copy(current.config ?: Bitmap.Config.ARGB_8888, false)
        }
    }

    private fun recordSnapshot(bitmap: Bitmap) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
        val copy = bitmap.copy(bitmap.config ?: Bitmap.Config.ARGB_8888, false) ?: return
        synchronized(snapshotLock) {
            val previous = latestSnapshot
            latestSnapshot = copy
            if (previous != null && previous !== copy && !previous.isRecycled) {
                previous.recycle()
            }
        }
    }

    private fun clearSnapshot() {
        synchronized(snapshotLock) {
            val previous = latestSnapshot
            latestSnapshot = null
            if (previous != null && !previous.isRecycled) {
                previous.recycle()
            }
        }
    }

    fun connectStub() {
        // Stub only: no Wi-Fi/BLE transport is opened in Phase 1/2.
        connectionState = ConnectionState.CONNECTED
    }

    fun disconnectStub() {
        connectionState = ConnectionState.DISCONNECTED
        stationaryMonitor.reset()
        clearSnapshot()
    }

    fun pushRemoteFrame(
        bitmap: Bitmap,
        timestampMs: Long = SystemClock.elapsedRealtime(),
        timestampNs: Long = SystemClock.elapsedRealtimeNanos(),
        depthSample: DepthSample? = null
    ): Boolean {
        if (connectionState != ConnectionState.CONNECTED) return false
        val activeConsumer = consumer ?: return false
        return try {
            recordSnapshot(bitmap)
            val stationary = stationaryMonitor.observe(bitmap)
            activeConsumer(
                VisionFrame(
                    bitmap = bitmap,
                    timestampMs = timestampMs,
                    timestampNs = timestampNs,
                    sourceId = sourceId,
                    isStationary = stationary,
                    depthSample = depthSample
                )
            )
            true
        } catch (t: Throwable) {
            errorListener?.invoke(t)
            false
        }
    }

    override fun close() {
        disconnectStub()
        consumer = null
        errorListener = null
    }
}
