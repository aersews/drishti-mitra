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

    @Test
    fun `ObjectKind fromCocoClassId maps all 20 indoor classes and ignores non-indoor classes`() {
        assertEquals(ObjectKind.PERSON, ObjectKind.fromCocoClassId(0))
        assertEquals(ObjectKind.BENCH, ObjectKind.fromCocoClassId(13))
        assertEquals(ObjectKind.BAG, ObjectKind.fromCocoClassId(24))
        assertEquals(ObjectKind.BAG, ObjectKind.fromCocoClassId(26))
        assertEquals(ObjectKind.BAG, ObjectKind.fromCocoClassId(28))
        assertEquals(ObjectKind.BOTTLE, ObjectKind.fromCocoClassId(39))
        assertEquals(ObjectKind.CUP, ObjectKind.fromCocoClassId(40))
        assertEquals(ObjectKind.CUP, ObjectKind.fromCocoClassId(41))
        assertEquals(ObjectKind.BOWL, ObjectKind.fromCocoClassId(45))
        assertEquals(ObjectKind.CHAIR, ObjectKind.fromCocoClassId(56))
        assertEquals(ObjectKind.SOFA, ObjectKind.fromCocoClassId(57))
        assertEquals(ObjectKind.PLANT, ObjectKind.fromCocoClassId(58))
        assertEquals(ObjectKind.BED, ObjectKind.fromCocoClassId(59))
        assertEquals(ObjectKind.TABLE, ObjectKind.fromCocoClassId(60))
        assertEquals(ObjectKind.TOILET, ObjectKind.fromCocoClassId(61))
        assertEquals(ObjectKind.TV, ObjectKind.fromCocoClassId(62))
        assertEquals(ObjectKind.LAPTOP, ObjectKind.fromCocoClassId(63))
        assertEquals(ObjectKind.PHONE, ObjectKind.fromCocoClassId(67))
        assertEquals(ObjectKind.OVEN, ObjectKind.fromCocoClassId(68))
        assertEquals(ObjectKind.OVEN, ObjectKind.fromCocoClassId(69))
        assertEquals(ObjectKind.SINK, ObjectKind.fromCocoClassId(71))
        assertEquals(ObjectKind.FRIDGE, ObjectKind.fromCocoClassId(72))
        assertEquals(ObjectKind.BOOK, ObjectKind.fromCocoClassId(73))
        assertEquals(ObjectKind.VASE, ObjectKind.fromCocoClassId(75))

        // Non-indoor COCO classes (bicycle=1, car=2, traffic light=9, dog=16, toothbrush=79) must be ignored
        assertEquals(null, ObjectKind.fromCocoClassId(1))
        assertEquals(null, ObjectKind.fromCocoClassId(2))
        assertEquals(null, ObjectKind.fromCocoClassId(9))
        assertEquals(null, ObjectKind.fromCocoClassId(16))
        assertEquals(null, ObjectKind.fromCocoClassId(79))
        assertEquals(null, ObjectKind.fromCocoClassId(-1))
        assertEquals(null, ObjectKind.fromCocoClassId(99))
    }

    @Test
    fun `YoloTensorLayout inspects NCHW end-to-end vs dense anchor shapes and sets requiresNms only when needed`() {
        val e2eLayout = org.drishtimitra.app.vision.YoloTensorLayout.inspect(
            inputShape = intArrayOf(1, 3, 640, 640),
            outputShape = intArrayOf(1, 300, 6)
        )
        assertTrue(e2eLayout.isNchwInput)
        assertEquals(3, e2eLayout.channels)
        assertEquals(640, e2eLayout.inputHeight)
        assertEquals(640, e2eLayout.inputWidth)
        assertEquals(
            org.drishtimitra.app.vision.YoloTensorLayout.OutputFormat.END_TO_END_N_6,
            e2eLayout.outputFormat
        )
        assertFalse(e2eLayout.requiresNms)

        val denseChannelsFirst = org.drishtimitra.app.vision.YoloTensorLayout.inspect(
            inputShape = intArrayOf(1, 640, 640, 3),
            outputShape = intArrayOf(1, 84, 8400)
        )
        assertFalse(denseChannelsFirst.isNchwInput)
        assertEquals(3, denseChannelsFirst.channels)
        assertEquals(640, denseChannelsFirst.inputHeight)
        assertEquals(640, denseChannelsFirst.inputWidth)
        assertEquals(
            org.drishtimitra.app.vision.YoloTensorLayout.OutputFormat.DENSE_CHANNELS_FIRST,
            denseChannelsFirst.outputFormat
        )
        assertTrue(denseChannelsFirst.requiresNms)

        val denseAnchorsFirst = org.drishtimitra.app.vision.YoloTensorLayout.inspect(
            inputShape = intArrayOf(1, 3, 640, 640),
            outputShape = intArrayOf(1, 8400, 84)
        )
        assertTrue(denseAnchorsFirst.isNchwInput)
        assertEquals(
            org.drishtimitra.app.vision.YoloTensorLayout.OutputFormat.DENSE_ANCHORS_FIRST,
            denseAnchorsFirst.outputFormat
        )
        assertTrue(denseAnchorsFirst.requiresNms)
    }

    @Test
    fun `YoloPostProcessor letterbox NCHW preprocessing and end-to-end vs NMS decoding map back to source pixels`() {
        val layoutE2E = org.drishtimitra.app.vision.YoloTensorLayout.inspect(
            inputShape = intArrayOf(1, 3, 640, 640),
            outputShape = intArrayOf(1, 300, 6)
        )
        // 4:3 source frame 640x480 -> scale=1.0, scaled=640x480, padLeft=0, padTop=80
        val source = solidBitmap(Color.rgb(255, 0, 0), width = 640, height = 480)
        val nchwBuffer = java.nio.ByteBuffer
            .allocateDirect(3 * 640 * 640 * 4)
            .order(java.nio.ByteOrder.nativeOrder())

        val transform = org.drishtimitra.app.vision.YoloPostProcessor.preprocessLetterboxToFloatBuffer(
            source = source,
            layout = layoutE2E,
            outBuffer = nchwBuffer
        )
        assertEquals(1.0f, transform.scale, 0.001f)
        assertEquals(0.0f, transform.padLeft, 0.001f)
        assertEquals(80.0f, transform.padTop, 0.001f)

        val floatView = nchwBuffer.asFloatBuffer()
        // Top padding row (y=10, x=10) should be grey 114/255 across R, G, B planes
        val padIndex = 10 * 640 + 10
        assertEquals(114f / 255f, floatView.get(padIndex), 0.01f)
        // Active content row (y=200, x=320) should be pure red (R=1.0, G=0.0, B=0.0) in planar NCHW
        val activeIndex = 200 * 640 + 320
        val planeSize = 640 * 640
        assertEquals(1.0f, floatView.get(activeIndex), 0.01f)
        assertEquals(0.0f, floatView.get(planeSize + activeIndex), 0.01f)
        assertEquals(0.0f, floatView.get(2 * planeSize + activeIndex), 0.01f)
        source.recycle()

        // End-to-end [1, 300, 6] output with a chair (classId=56) at letterboxed [200, 200, 440, 520]
        // and an outdoor car (classId=2) that must be filtered out.
        val e2eFloats = FloatArray(300 * 6)
        // Row 0: Chair (class 56), conf 0.86
        e2eFloats[0] = 200f
        e2eFloats[1] = 200f
        e2eFloats[2] = 440f
        e2eFloats[3] = 520f
        e2eFloats[4] = 0.86f
        e2eFloats[5] = 56f
        // Row 1: Car (class 2), conf 0.95 -> ignored because not in indoor vocabulary
        e2eFloats[6] = 100f
        e2eFloats[7] = 100f
        e2eFloats[8] = 300f
        e2eFloats[9] = 300f
        e2eFloats[10] = 0.95f
        e2eFloats[11] = 2f

        val decodedE2E = org.drishtimitra.app.vision.YoloPostProcessor.decodeOutput(
            outputFloats = e2eFloats,
            layout = layoutE2E,
            transform = transform,
            scoreThreshold = 0.35f,
            maxResults = 20
        )
        assertEquals(1, decodedE2E.size)
        val (chairCandidate, chairPixelBox) = decodedE2E.first()
        assertEquals(ObjectKind.CHAIR, chairCandidate.kind)
        assertEquals(200f, chairPixelBox.left, 0.5f)
        // Un-letterboxed y: 200 - padTop(80) = 120; 520 - padTop(80) = 440
        assertEquals(120f, chairPixelBox.top, 0.5f)
        assertEquals(440f, chairPixelBox.right, 0.5f)
        assertEquals(440f, chairPixelBox.bottom, 0.5f)

        // Verify conditional NMS when output format is DENSE_ANCHORS_FIRST [1, 10, 84]
        val denseLayout = org.drishtimitra.app.vision.YoloTensorLayout.inspect(
            inputShape = intArrayOf(1, 3, 640, 640),
            outputShape = intArrayOf(1, 10, 84)
        )
        assertTrue(denseLayout.requiresNms)
        val denseFloats = FloatArray(10 * 84)
        // Anchor 0: Person (class 0) at cx=320, cy=320, w=200, h=300, score=0.91
        denseFloats[0 * 84 + 0] = 320f
        denseFloats[0 * 84 + 1] = 320f
        denseFloats[0 * 84 + 2] = 200f
        denseFloats[0 * 84 + 3] = 300f
        denseFloats[0 * 84 + 4 + 0] = 0.91f
        // Anchor 1: Overlapping duplicate Person (class 0) at cx=322, cy=322, w=200, h=300, score=0.75 -> suppressed by NMS
        denseFloats[1 * 84 + 0] = 322f
        denseFloats[1 * 84 + 1] = 322f
        denseFloats[1 * 84 + 2] = 200f
        denseFloats[1 * 84 + 3] = 300f
        denseFloats[1 * 84 + 4 + 0] = 0.75f

        val decodedDense = org.drishtimitra.app.vision.YoloPostProcessor.decodeOutput(
            outputFloats = denseFloats,
            layout = denseLayout,
            transform = transform,
            scoreThreshold = 0.35f,
            maxResults = 20
        )
        assertEquals(1, decodedDense.size)
        assertEquals(ObjectKind.PERSON, decodedDense.first().first.kind)
        assertEquals(0.91f, decodedDense.first().first.confidence, 0.001f)
    }

    @Test
    fun `ViewModel switches between EfficientDet-Lite2 and YOLO26n via settings and voice command and persists choice`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        app.getSharedPreferences("drishti_mitra_v2", Context.MODE_PRIVATE).edit().clear().commit()

        val vm1 = org.drishtimitra.app.ui.DrishtiViewModel(app)
        assertEquals(
            org.drishtimitra.app.vision.DetectorModelChoice.EFFICIENTDET_LITE2,
            vm1.uiState.value.detectorModelChoice
        )

        // Voice command "switch model" / "मॉडल बदलो" switches to YOLO26n and persists
        vm1.handleTranscript("switch model")
        assertEquals(
            org.drishtimitra.app.vision.DetectorModelChoice.YOLO26N,
            vm1.uiState.value.detectorModelChoice
        )

        // Creating a fresh ViewModel instance remembers the persisted YOLO26n choice
        val vm2 = org.drishtimitra.app.ui.DrishtiViewModel(app)
        assertEquals(
            org.drishtimitra.app.vision.DetectorModelChoice.YOLO26N,
            vm2.uiState.value.detectorModelChoice
        )

        // Hindi voice command "मॉडल बदलो" toggles back to EfficientDet-Lite2
        vm2.handleTranscript("मॉडल बदलो")
        assertEquals(
            org.drishtimitra.app.vision.DetectorModelChoice.EFFICIENTDET_LITE2,
            vm2.uiState.value.detectorModelChoice
        )
    }
}
