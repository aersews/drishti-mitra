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

    @Test
    fun `very close path obstacle ahead takes priority over further and side objects`() {
        val tracker = AlertTracker()
        val sideFarTable = detection(
            kind = ObjectKind.TABLE,
            centerX = 0.85f,
            bottom = 0.72f,
            distance = DistanceBand.NEARBY,
            path = true
        )
        val aheadVeryCloseChair = detection(
            kind = ObjectKind.CHAIR,
            centerX = 0.50f,
            bottom = 0.94f,
            distance = DistanceBand.VERY_CLOSE,
            path = true
        )
        val nonPathBottle = detection(
            kind = ObjectKind.BOTTLE,
            centerX = 0.50f,
            bottom = 0.65f,
            distance = DistanceBand.FAR,
            path = false
        )

        val candidates = listOf(nonPathBottle, sideFarTable, aheadVeryCloseChair)
        assertNull(tracker.ingest(candidates, 1_000L).alert)
        val second = tracker.ingest(candidates, 1_200L)
        assertNotNull(second.alert)
        assertEquals(ObjectKind.CHAIR, second.alert?.kind)
        assertEquals(Direction.AHEAD, second.alert?.direction)
        assertEquals(DistanceBand.VERY_CLOSE, second.alert?.distance)
    }

    @Test
    fun `alerts produce quiet hindi and english phrases per distance band`() {
        val tracker = AlertTracker()
        val closePerson = org.drishtimitra.app.domain.TrackedObject(
            key = "PERSON:AHEAD",
            kind = ObjectKind.PERSON,
            confidence = 0.9f,
            box = NormalizedBox(0.35f, 0.25f, 0.65f, 0.88f),
            direction = Direction.AHEAD,
            distance = DistanceBand.CLOSE,
            isPathObstacle = true,
            hits = 3,
            isConfirmed = true
        )
        val spokenClose = org.drishtimitra.app.domain.PhraseBook.alert(closePerson)
        org.junit.Assert.assertTrue(spokenClose.hi.contains("व्यक्ति"))
        org.junit.Assert.assertTrue(spokenClose.hi.contains("पास"))
        org.junit.Assert.assertTrue(spokenClose.en.contains("Person", ignoreCase = true))
        org.junit.Assert.assertTrue(spokenClose.en.contains("close", ignoreCase = true))

        val stopPerson = closePerson.copy(distance = DistanceBand.VERY_CLOSE)
        val spokenStop = org.drishtimitra.app.domain.PhraseBook.alert(stopPerson)
        org.junit.Assert.assertTrue(spokenStop.hi.contains("रुकें"))
        org.junit.Assert.assertTrue(spokenStop.en.contains("Stop"))
        assertEquals(0, tracker.current(0L).size)
    }
}
