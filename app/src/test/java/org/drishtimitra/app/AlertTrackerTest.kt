package org.drishtimitra.app

import org.drishtimitra.app.domain.AlertTracker
import org.drishtimitra.app.domain.DetectedObject
import org.drishtimitra.app.domain.Direction
import org.drishtimitra.app.domain.DistanceBand
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.domain.ObjectKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AlertTrackerTest {

    private fun detection(
        kind: ObjectKind = ObjectKind.CHAIR,
        centerX: Float = 0.5f,
        bottom: Float = 0.82f,
        height: Float = 0.3f,
        confidence: Float = 0.6f,
        distance: DistanceBand = DistanceBand.CLOSE,
        path: Boolean = true
    ) = DetectedObject(
        kind = kind,
        confidence = confidence,
        box = NormalizedBox(centerX - 0.1f, bottom - height, centerX + 0.1f, bottom),
        direction = if (centerX < 0.35f) Direction.LEFT else if (centerX > 0.65f) Direction.RIGHT else Direction.AHEAD,
        distance = distance,
        isPathObstacle = path
    )

    @Test
    fun `static object is announced once and then stays quiet`() {
        val tracker = AlertTracker()
        val chair = detection()

        assertNull(tracker.ingest(listOf(chair), 1_000L).alert)
        assertNotNull(tracker.ingest(listOf(chair), 1_200L).alert)
        assertNull(tracker.ingest(listOf(chair), 1_400L).alert)
        assertNull(tracker.ingest(listOf(chair), 9_000L).alert)
    }

    @Test
    fun `moving closer can be announced again`() {
        val tracker = AlertTracker()
        val farChair = detection(distance = DistanceBand.CLOSE, bottom = 0.78f)
        assertNull(tracker.ingest(listOf(farChair), 1_000L).alert)
        assertNotNull(tracker.ingest(listOf(farChair), 1_200L).alert)

        val closeChair = detection(
            distance = DistanceBand.VERY_CLOSE,
            bottom = 0.94f,
            height = 0.55f
        )
        assertEquals(DistanceBand.VERY_CLOSE, tracker.ingest(listOf(closeChair), 5_000L).alert?.distance)
    }

    @Test
    fun `same class in another direction is a different track`() {
        val tracker = AlertTracker()
        val ahead = detection(centerX = 0.5f)
        assertNull(tracker.ingest(listOf(ahead), 1_000L).alert)
        assertNotNull(tracker.ingest(listOf(ahead), 1_200L).alert)

        val left = detection(centerX = 0.15f)
        assertNull(tracker.ingest(listOf(left), 5_000L).alert)
        val result = tracker.ingest(listOf(left), 5_200L)
        assertNotNull(result.alert)
        assertEquals(Direction.LEFT, result.alert?.direction)
    }

    @Test
    fun `non-path objects do not trigger automatic speech`() {
        val tracker = AlertTracker()
        val bottle = detection(
            kind = ObjectKind.BOTTLE,
            bottom = 0.7f,
            height = 0.2f,
            path = false,
            distance = DistanceBand.NEARBY
        )
        assertNull(tracker.ingest(listOf(bottle), 1_000L).alert)
        assertNull(tracker.ingest(listOf(bottle), 1_200L).alert)
    }

    @Test
    fun `single low-confidence frame is not confirmed`() {
        val tracker = AlertTracker()
        val chair = detection(confidence = 0.4f)
        val snapshot = tracker.ingest(listOf(chair), 1_000L)
        assertNull(snapshot.alert)
        assertEquals(1, snapshot.objects.size)
        assertEquals(false, snapshot.objects.first().isConfirmed)
    }

    @Test
    fun `clear removes history`() {
        val tracker = AlertTracker()
        val chair = detection()
        tracker.ingest(listOf(chair), 1_000L)
        assertNotNull(tracker.ingest(listOf(chair), 1_200L).alert)
        tracker.clear()
        assertNull(tracker.ingest(listOf(chair), 1_400L).alert)
        assertNotNull(tracker.ingest(listOf(chair), 1_600L).alert)
    }
}
