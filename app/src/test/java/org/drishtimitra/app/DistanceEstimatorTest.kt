package org.drishtimitra.app

import org.drishtimitra.app.domain.ArCoreDepthDistanceEstimator
import org.drishtimitra.app.domain.BoundingBoxDistanceEstimator
import org.drishtimitra.app.domain.DepthSample
import org.drishtimitra.app.domain.DetectionPolicy
import org.drishtimitra.app.domain.DistanceBand
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.domain.ObjectKind
import org.drishtimitra.app.domain.PixelBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DistanceEstimatorTest {

    private val farBox = NormalizedBox(left = 0.45f, top = 0.50f, right = 0.55f, bottom = 0.60f)
    private val veryCloseBox = NormalizedBox(left = 0.25f, top = 0.36f, right = 0.75f, bottom = 0.96f)

    @Test
    fun `bounding box estimator preserves coarse class-aware bands`() {
        assertTrue(BoundingBoxDistanceEstimator.isAvailable)
        assertEquals(
            DistanceBand.VERY_CLOSE,
            BoundingBoxDistanceEstimator.estimate(ObjectKind.CHAIR, veryCloseBox)
        )
        assertEquals(
            DistanceBand.FAR,
            BoundingBoxDistanceEstimator.estimate(ObjectKind.CHAIR, farBox)
        )
    }

    @Test
    fun `arcore depth estimator quantizes valid depth into coarse bands when supported`() {
        val estimator = ArCoreDepthDistanceEstimator(
            fallback = BoundingBoxDistanceEstimator,
            isDeviceDepthSupported = true
        )
        assertTrue(estimator.isAvailable)

        // Even though farBox looks FAR by 2D bounding box, valid depth overrides it into coarse bands
        assertEquals(
            DistanceBand.VERY_CLOSE,
            estimator.estimate(ObjectKind.CHAIR, farBox, DepthSample(metersAtBoxCenter = 0.75f, confidence = 0.90f))
        )
        assertEquals(
            DistanceBand.CLOSE,
            estimator.estimate(ObjectKind.CHAIR, farBox, DepthSample(metersAtBoxCenter = 1.35f, confidence = 0.85f))
        )
        assertEquals(
            DistanceBand.NEARBY,
            estimator.estimate(ObjectKind.CHAIR, farBox, DepthSample(metersAtBoxCenter = 2.20f, confidence = 0.80f))
        )
        assertEquals(
            DistanceBand.FAR,
            estimator.estimate(ObjectKind.CHAIR, veryCloseBox, DepthSample(metersAtBoxCenter = 3.40f, confidence = 0.95f))
        )
    }

    @Test
    fun `arcore depth estimator falls back to bounding box when unsupported or low confidence`() {
        val unsupported = ArCoreDepthDistanceEstimator(isDeviceDepthSupported = false)
        assertFalse(unsupported.isAvailable)
        assertEquals(
            DistanceBand.FAR,
            unsupported.estimate(ObjectKind.CHAIR, farBox, DepthSample(metersAtBoxCenter = 0.60f, confidence = 0.95f))
        )

        val supported = ArCoreDepthDistanceEstimator(isDeviceDepthSupported = true)
        // Low confidence depth reading falls back to bounding-box heuristic
        assertEquals(
            DistanceBand.VERY_CLOSE,
            supported.estimate(ObjectKind.CHAIR, veryCloseBox, DepthSample(metersAtBoxCenter = 4.0f, confidence = 0.20f))
        )
        // Null depth sample falls back to bounding-box heuristic
        assertEquals(
            DistanceBand.VERY_CLOSE,
            supported.estimate(ObjectKind.CHAIR, veryCloseBox, depthSample = null)
        )
    }

    @Test
    fun `detection policy delegates to injected distance estimator`() {
        val depthEstimator = ArCoreDepthDistanceEstimator(isDeviceDepthSupported = true)
        val detected = DetectionPolicy.fromPixels(
            kind = ObjectKind.CHAIR,
            confidence = 0.85f,
            pixels = PixelBox(450f, 500f, 550f, 600f),
            frameWidth = 1000,
            frameHeight = 1000,
            distanceEstimator = depthEstimator,
            depthSample = DepthSample(metersAtBoxCenter = 0.70f, confidence = 0.92f)
        )
        assertNotNull(detected)
        assertEquals(DistanceBand.VERY_CLOSE, detected!!.distance)
    }
}
