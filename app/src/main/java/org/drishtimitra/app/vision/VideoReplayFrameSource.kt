package org.drishtimitra.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class VideoReplayProgress(
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val sourceLabel: String = "",
    val currentFrameIndex: Int = 0,
    val totalFrames: Int = 0,
    val elapsedMs: Long = 0L,
    val durationMs: Long = 0L,
    val errorText: String = ""
)

/**
 * Repeatable demo & QA [FrameSource] that feeds pre-recorded video frames (via
 * Android's [MediaMetadataRetriever] over a user-selected document [Uri]) or a
 * deterministic list of bitmaps into [CameraAnalyzer] using the exact same
 * [VisionFrame] & [FrameSource.snapshotLatestBitmap] contract as live camera.
 *
 * Uses zero storage permissions (`ActivityResultContracts.OpenDocument` provides
 * per-file read grant) and never saves extracted frames to disk.
 */
class VideoReplayFrameSource(
    override val sourceId: String = SOURCE_ID,
    private val frameIntervalMs: Long = DEFAULT_FRAME_INTERVAL_MS,
    private val stationaryMonitor: StationaryFrameMonitor = StationaryFrameMonitor(),
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val clockNs: () -> Long = { SystemClock.elapsedRealtimeNanos() }
) : FrameSource {

    companion object {
        const val SOURCE_ID = "video_replay"
        const val DEFAULT_FRAME_INTERVAL_MS = 220L
        private const val TAG = "DrishtiVideoReplay"
    }

    @Volatile
    private var consumer: ((VisionFrame) -> Unit)? = null

    @Volatile
    private var errorListener: ((Throwable) -> Unit)? = null

    private val snapshotLock = Any()
    private var latestSnapshot: Bitmap? = null

    private val closed = AtomicBoolean(false)
    private val playing = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)
    private val frameCounter = AtomicInteger(0)

    private var executor: ScheduledExecutorService? = null
    private var playbackTask: ScheduledFuture<*>? = null
    private var retriever: MediaMetadataRetriever? = null
    private var videoDurationMs: Long = 0L
    private var videoCursorMs: Long = 0L
    private var loopPlayback: Boolean = true
    private var sourceLabel: String = ""

    override val isActive: Boolean
        get() = !closed.get() && playing.get() && consumer != null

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

    /**
     * Starts streaming frames from a user-selected video [Uri] at [frameIntervalMs].
     */
    fun startReplayFromUri(
        context: Context,
        uri: Uri,
        label: String = uri.lastPathSegment ?: "demo_video",
        loop: Boolean = true,
        onProgress: ((VideoReplayProgress) -> Unit)? = null
    ): Result<Unit> = runCatching {
        stopReplay()
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(context.applicationContext, uri)
            val durationStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val durationMs = durationStr?.toLongOrNull()?.coerceAtLeast(frameIntervalMs) ?: 5_000L
            retriever = mmr
            videoDurationMs = durationMs
            videoCursorMs = 0L
            loopPlayback = loop
            sourceLabel = label
            frameCounter.set(0)
            paused.set(false)
            playing.set(true)

            val totalEstimated = (durationMs / frameIntervalMs).toInt().coerceAtLeast(1)
            val exec = Executors.newSingleThreadScheduledExecutor { r ->
                Thread(r, "DrishtiVideoReplay").apply { isDaemon = true }
            }
            executor = exec
            playbackTask = exec.scheduleAtFixedRate(
                {
                    if (closed.get() || !playing.get() || paused.get()) return@scheduleAtFixedRate
                    tickUriFrame(totalEstimated, onProgress)
                },
                0L,
                frameIntervalMs,
                TimeUnit.MILLISECONDS
            )
            onProgress?.invoke(
                VideoReplayProgress(
                    isPlaying = true,
                    isPaused = false,
                    sourceLabel = sourceLabel,
                    currentFrameIndex = 0,
                    totalFrames = totalEstimated,
                    elapsedMs = 0L,
                    durationMs = videoDurationMs
                )
            )
        } catch (t: Throwable) {
            runCatching { mmr.release() }
            retriever = null
            playing.set(false)
            throw t
        }
    }

    private fun tickUriFrame(
        totalEstimated: Int,
        onProgress: ((VideoReplayProgress) -> Unit)?
    ) {
        val mmr = retriever ?: return
        val cursorUs = videoCursorMs * 1_000L
        var frameBitmap: Bitmap? = null
        try {
            frameBitmap = mmr.getFrameAtTime(cursorUs, MediaMetadataRetriever.OPTION_CLOSEST)
            if (frameBitmap != null) {
                val frameNum = frameCounter.incrementAndGet()
                deliverSingleBitmap(frameBitmap)
                onProgress?.invoke(
                    VideoReplayProgress(
                        isPlaying = true,
                        isPaused = false,
                        sourceLabel = sourceLabel,
                        currentFrameIndex = frameNum,
                        totalFrames = totalEstimated,
                        elapsedMs = videoCursorMs,
                        durationMs = videoDurationMs
                    )
                )
            }
            val nextCursor = videoCursorMs + frameIntervalMs
            if (nextCursor > videoDurationMs) {
                if (loopPlayback) {
                    videoCursorMs = 0L
                } else {
                    stopReplay()
                    onProgress?.invoke(
                        VideoReplayProgress(
                            isPlaying = false,
                            isPaused = false,
                            sourceLabel = sourceLabel,
                            currentFrameIndex = frameCounter.get(),
                            totalFrames = totalEstimated,
                            elapsedMs = videoDurationMs,
                            durationMs = videoDurationMs
                        )
                    )
                }
            } else {
                videoCursorMs = nextCursor
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed extracting replay frame at ${videoCursorMs}ms", t)
            errorListener?.invoke(t)
        } finally {
            if (frameBitmap != null && !frameBitmap.isRecycled) {
                frameBitmap.recycle()
            }
        }
    }

    /**
     * Deterministically replays an in-memory sequence of frames synchronously.
     * Ideal for automated unit/Robolectric demo reproducibility tests.
     */
    fun replayFramesSynchronously(
        frames: List<Bitmap>,
        label: String = "deterministic_demo_sequence",
        stepMs: Long = frameIntervalMs,
        onProgress: ((VideoReplayProgress) -> Unit)? = null
    ): Int {
        if (closed.get() || frames.isEmpty()) return 0
        sourceLabel = label
        playing.set(true)
        paused.set(false)
        frameCounter.set(0)
        var delivered = 0
        val baseMs = clockMs()
        val baseNs = clockNs()
        try {
            for ((idx, bmp) in frames.withIndex()) {
                if (closed.get() || !playing.get()) break
                val tsMs = baseMs + idx * stepMs
                val tsNs = baseNs + idx * stepMs * 1_000_000L
                if (deliverSingleBitmap(bmp, timestampMs = tsMs, timestampNs = tsNs)) {
                    delivered++
                    frameCounter.set(delivered)
                    onProgress?.invoke(
                        VideoReplayProgress(
                            isPlaying = true,
                            isPaused = false,
                            sourceLabel = label,
                            currentFrameIndex = delivered,
                            totalFrames = frames.size,
                            elapsedMs = idx * stepMs,
                            durationMs = frames.size * stepMs
                        )
                    )
                }
            }
        } finally {
            playing.set(false)
            onProgress?.invoke(
                VideoReplayProgress(
                    isPlaying = false,
                    isPaused = false,
                    sourceLabel = label,
                    currentFrameIndex = delivered,
                    totalFrames = frames.size,
                    elapsedMs = delivered * stepMs,
                    durationMs = frames.size * stepMs
                )
            )
        }
        return delivered
    }

    private fun deliverSingleBitmap(
        bitmap: Bitmap,
        timestampMs: Long = clockMs(),
        timestampNs: Long = clockNs()
    ): Boolean {
        if (closed.get() || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return false
        }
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
                    isStationary = stationary
                )
            )
            true
        } catch (t: Throwable) {
            errorListener?.invoke(t)
            false
        }
    }

    fun setPaused(pause: Boolean) {
        paused.set(pause)
    }

    fun stopReplay() {
        playing.set(false)
        paused.set(false)
        playbackTask?.cancel(true)
        playbackTask = null
        executor?.shutdownNow()
        executor = null
        val oldRetriever = retriever
        retriever = null
        if (oldRetriever != null) {
            runCatching { oldRetriever.release() }
        }
        stationaryMonitor.reset()
        clearSnapshot()
    }

    override fun close() {
        closed.set(true)
        stopReplay()
        consumer = null
        errorListener = null
    }
}
