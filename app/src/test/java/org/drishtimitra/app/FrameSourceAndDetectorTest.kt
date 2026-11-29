package org.drishtimitra.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import org.drishtimitra.app.domain.DetectedObject
import org.drishtimitra.app.domain.Direction
import org.drishtimitra.app.domain.DistanceBand
import org.drishtimitra.app.domain.FrameResult
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.domain.ObjectKind
import org.drishtimitra.app.vision.CameraAnalyzer
import org.drishtimitra.app.vision.Detector
import org.drishtimitra.app.vision.DetectorConfig
import org.drishtimitra.app.vision.DetectorFactory
import org.drishtimitra.app.vision.PhoneCameraFrameSource
import org.drishtimitra.app.vision.RemoteCameraFrameSource
import org.drishtimitra.app.vision.StationaryFrameMonitor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FrameSourceAndDetectorTest {

    private class FakeDetector(
        override val modelId: String = "fake_detector",
        override val modelDescription: String = "Fake test detector",
        override val assetPath: String = "none"
    ) : Detector {
        var callCount = 0

        override fun detect(bitmap: Bitmap): List<DetectedObject> {
            callCount++
            return listOf(
                DetectedObject(
                    kind = ObjectKind.CHAIR,
                    confidence = 0.88f,
                    box = NormalizedBox(0.35f, 0.45f, 0.65f, 0.88f),
                    direction = Direction.AHEAD,
                    distance = DistanceBand.CLOSE,
                    isPathObstacle = true
                )
            )
        }

        override fun close() = Unit
    }

    private fun solidBitmap(color: Int, width: Int = 32, height: Int = 24): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(color)
        }

    @Test
    fun `stationary monitor lowers frame rate after stable frames and wakes on motion`() {
        val monitor = StationaryFrameMonitor(requiredStableFrames = 3)
        val darkFrame = solidBitmap(Color.rgb(20, 20, 20))
        val brightFrame = solidBitmap(Color.rgb(220, 220, 220))

        // First observation establishes baseline
        assertFalse(monitor.observe(darkFrame))
        // 3 consecutive identical frames mark the scene as stationary
        assertFalse(monitor.observe(darkFrame))
        assertFalse(monitor.observe(darkFrame))
        assertTrue(monitor.observe(darkFrame))

        // Motion immediately exits stationary state
        assertFalse(monitor.observe(brightFrame))
    }

    @Test
    fun `phone camera frame source relaxes throttle interval when stationary`() {
        var nowMs = 1_000L
        val source = PhoneCameraFrameSource(
            movingIntervalMs = 180L,
            stationaryIntervalMs = 450L,
            stationaryMonitor = StationaryFrameMonitor(requiredStableFrames = 2),
            clockMs = { nowMs },
            clockNs = { nowMs * 1_000_000L }
        )

        val receivedStationaryFlags = mutableListOf<Boolean>()
        source.setFrameConsumer { frame ->
            receivedStationaryFlags += frame.isStationary
        }

        val frame = solidBitmap(Color.rgb(40, 40, 40))

        // Frame 1 at t=1000ms (moving interval 180ms)
        assertTrue(source.deliverBitmap(frame, timestampMs = nowMs, timestampNs = nowMs * 1_000_000L))
        // Too early at t=1100ms (< 180ms)
        nowMs = 1_100L
        assertFalse(source.deliverBitmap(frame, timestampMs = nowMs, timestampNs = nowMs * 1_000_000L))

        // Frame 2 at t=1200ms (1 stable diff)
        nowMs = 1_200L
        assertTrue(source.deliverBitmap(frame, timestampMs = nowMs, timestampNs = nowMs * 1_000_000L))

        // Frame 3 at t=1400ms (2nd stable diff -> becomes stationary!)
        nowMs = 1_400L
        assertTrue(source.deliverBitmap(frame, timestampMs = nowMs, timestampNs = nowMs * 1_000_000L))
        assertTrue(receivedStationaryFlags.last())
        assertEquals(450L, source.currentMinIntervalMs())

        // While stationary, t=1650ms (+250ms < 450ms) is throttled to save battery/thermals
        nowMs = 1_650L
        assertFalse(source.deliverBitmap(frame, timestampMs = nowMs, timestampNs = nowMs * 1_000_000L))

        // At t=1860ms (+460ms >= 450ms), frame is accepted
        nowMs = 1_860L
        assertTrue(source.deliverBitmap(frame, timestampMs = nowMs, timestampNs = nowMs * 1_000_000L))
        source.close()
    }

    @Test
    fun `camera analyzer consumes frames through phone and remote frame sources and swappable detector`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        DetectorFactory.register("custom_test_model") { _, cfg ->
            FakeDetector(modelId = cfg.modelId, modelDescription = cfg.modelDescription)
        }
        val detector = DetectorFactory.create(
            context,
            DetectorConfig(modelId = "custom_test_model", modelDescription = "Custom Test Model")
        ) as FakeDetector

        val results = mutableListOf<FrameResult>()
        val phoneSource = PhoneCameraFrameSource()
        val analyzer = CameraAnalyzer(
            engineProvider = { detector },
            onResult = { results += it },
            onError = {},
            phoneFrameSource = phoneSource
        )

        val bitmap = solidBitmap(Color.BLUE)
        assertTrue(phoneSource.deliverBitmap(bitmap, timestampMs = 1_000L, timestampNs = 1_000_000_000L))
        assertEquals(1, results.size)
        assertEquals(ObjectKind.CHAIR, results.first().detections.first().kind)

        // Swap to RemoteCameraFrameSource stub
        val remoteSource = RemoteCameraFrameSource()
        analyzer.bindFrameSource(remoteSource)
        // Disconnected remote source does not emit frames
        assertFalse(remoteSource.pushRemoteFrame(bitmap, timestampMs = 2_000L, timestampNs = 2_000_000_000L))
        assertEquals(1, results.size)

        remoteSource.connectStub()
        assertTrue(remoteSource.pushRemoteFrame(bitmap, timestampMs = 2_500L, timestampNs = 2_500_000_000L))
        assertEquals(2, results.size)
        assertEquals(2, detector.callCount)

        analyzer.close()
        remoteSource.close()
        DetectorFactory.unregister("custom_test_model")
    }

    @Test
    fun `frame source snapshotLatestBitmap returns defensive copy without blocking camera pipeline`() {
        val phoneSource = PhoneCameraFrameSource(movingIntervalMs = 100L)
        assertEquals(null, phoneSource.snapshotLatestBitmap())

        val firstFrame = solidBitmap(Color.RED, width = 20, height = 16)
        assertTrue(phoneSource.deliverBitmap(firstFrame, timestampMs = 1_000L, timestampNs = 1_000_000_000L))

        val snap1 = phoneSource.snapshotLatestBitmap()
        org.junit.Assert.assertNotNull(snap1)
        requireNotNull(snap1)
        // Must be a defensive copy, not the same Bitmap instance
        org.junit.Assert.assertNotSame(firstFrame, snap1)
        assertEquals(20, snap1.width)
        assertEquals(16, snap1.height)
        assertEquals(Color.RED, snap1.getPixel(5, 5))

        // Recycling the original analysis bitmap must not invalidate the snapshot copy
        firstFrame.recycle()
        assertFalse(snap1.isRecycled)
        assertEquals(Color.RED, snap1.getPixel(5, 5))

        // Delivering a subsequent camera frame updates the latest snapshot while snap1 remains valid
        val secondFrame = solidBitmap(Color.GREEN, width = 24, height = 18)
        assertTrue(phoneSource.deliverBitmap(secondFrame, timestampMs = 1_200L, timestampNs = 1_200_000_000L))
        assertFalse(snap1.isRecycled)
        assertEquals(Color.RED, snap1.getPixel(5, 5))

        val snap2 = phoneSource.snapshotLatestBitmap()
        requireNotNull(snap2)
        assertEquals(24, snap2.width)
        assertEquals(18, snap2.height)
        assertEquals(Color.GREEN, snap2.getPixel(5, 5))

        snap1.recycle()
        snap2.recycle()
        phoneSource.close()
        assertEquals(null, phoneSource.snapshotLatestBitmap())
    }
}
