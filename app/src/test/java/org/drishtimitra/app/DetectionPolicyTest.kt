package org.drishtimitra.app

import org.drishtimitra.app.domain.DetectionPolicy
import org.drishtimitra.app.domain.Direction
import org.drishtimitra.app.domain.DistanceBand
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.domain.ObjectKind
import org.drishtimitra.app.domain.PixelBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectionPolicyTest {

    private fun box(
        centerX: Float = 0.5f,
        bottom: Float = 0.8f,
        height: Float = 0.3f,
        width: Float = 0.2f
    ) = NormalizedBox(
        left = centerX - width / 2f,
        top = bottom - height,
        right = centerX + width / 2f,
        bottom = bottom
    )

    @Test
    fun `direction boundaries are stable`() {
        assertEquals(Direction.LEFT, DetectionPolicy.directionFor(0.1f))
        assertEquals(Direction.LEFT, DetectionPolicy.directionFor(0.349f))
        assertEquals(Direction.AHEAD, DetectionPolicy.directionFor(0.35f))
        assertEquals(Direction.AHEAD, DetectionPolicy.directionFor(0.65f))
        assertEquals(Direction.RIGHT, DetectionPolicy.directionFor(0.651f))
    }

    @Test
    fun `distance bands are coarse and class aware`() {
        assertEquals(
            DistanceBand.VERY_CLOSE,
            DetectionPolicy.distanceFor(ObjectKind.CHAIR, box(bottom = 0.96f, height = 0.6f))
        )
        assertEquals(
            DistanceBand.CLOSE,
            DetectionPolicy.distanceFor(ObjectKind.CHAIR, box(bottom = 0.82f, height = 0.34f))
        )
        assertEquals(
            DistanceBand.NEARBY,
            DetectionPolicy.distanceFor(ObjectKind.CHAIR, box(bottom = 0.70f, height = 0.20f))
        )
        assertEquals(
            DistanceBand.FAR,
            DetectionPolicy.distanceFor(ObjectKind.CHAIR, box(bottom = 0.60f, height = 0.10f))
        )
    }

    @Test
    fun `path obstacle is central and low`() {
        assertTrue(DetectionPolicy.isPathObstacle(ObjectKind.CHAIR, box(centerX = 0.5f, bottom = 0.7f)))
        assertFalse(DetectionPolicy.isPathObstacle(ObjectKind.CHAIR, box(centerX = 0.15f, bottom = 0.7f)))
        assertFalse(DetectionPolicy.isPathObstacle(ObjectKind.TV, box(centerX = 0.5f, bottom = 0.7f)))
        assertFalse(DetectionPolicy.isPathObstacle(ObjectKind.CHAIR, box(centerX = 0.5f, bottom = 0.4f)))
    }

    @Test
    fun `pixel mapping rejects tiny and unknown detections`() {
        val detected = DetectionPolicy.fromPixels(
            kind = ObjectKind.CHAIR,
            confidence = 0.8f,
            pixels = PixelBox(400f, 500f, 600f, 800f),
            frameWidth = 1000,
            frameHeight = 1000
        )
        assertNotNull(detected)
        assertEquals(0.5f, detected!!.box.centerX, 0.001f)
        assertTrue(detected.isPathObstacle)

        assertNull(
            DetectionPolicy.fromPixels(
                kind = ObjectKind.CHAIR,
                confidence = 0.8f,
                pixels = PixelBox(10f, 10f, 20f, 20f),
                frameWidth = 1000,
                frameHeight = 1000
            )
        )
        assertNull(
            DetectionPolicy.fromPixels(
                kind = ObjectKind.CHAIR,
                confidence = 0.1f,
                pixels = PixelBox(400f, 500f, 600f, 800f),
                frameWidth = 1000,
                frameHeight = 1000
            )
        )
    }

    @Test
    fun `coco labels map to the short vocabulary`() {
        assertEquals(ObjectKind.CHAIR, ObjectKind.fromCocoLabel("chair"))
        assertEquals(ObjectKind.TABLE, ObjectKind.fromCocoLabel("dining table"))
        assertEquals(ObjectKind.BAG, ObjectKind.fromCocoLabel("backpack"))
        assertEquals(ObjectKind.BAG, ObjectKind.fromCocoLabel("handbag"))
        assertEquals(ObjectKind.SOFA, ObjectKind.fromCocoLabel("couch"))
        assertEquals(ObjectKind.PHONE, ObjectKind.fromCocoLabel("cell phone"))
        assertEquals(ObjectKind.PLANT, ObjectKind.fromCocoLabel("potted plant"))
        assertNull(ObjectKind.fromCocoLabel("traffic light"))
        assertNull(ObjectKind.fromCocoLabel("???"))
    }
}
