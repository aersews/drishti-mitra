package org.drishtimitra.app

import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.Direction
import org.drishtimitra.app.domain.DistanceBand
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.domain.ObjectKind
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.domain.TrackedObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhraseBookTest {

    private val forbidden = listOf(
        "clear", "safe", "free of obstacle", "no obstacle",
        "रास्ता साफ", "रास्ता साफ़", "सुरक्षित"
    )

    private fun tracked(
        kind: ObjectKind = ObjectKind.CHAIR,
        direction: Direction = Direction.AHEAD,
        distance: DistanceBand = DistanceBand.CLOSE,
        confidence: Float = 0.9f,
        path: Boolean = true
    ) = TrackedObject(
        key = "${kind.name}:${direction.name}",
        kind = kind,
        confidence = confidence,
        box = NormalizedBox(0.4f, 0.4f, 0.6f, 0.8f),
        direction = direction,
        distance = distance,
        isPathObstacle = path,
        hits = 3,
        isConfirmed = true
    )

    @Test
    fun `all spoken outputs avoid dangerous safety claims`() {
        val outputs = mutableListOf(
            PhraseBook.empty.hi,
            PhraseBook.empty.en,
            PhraseBook.privacy.hi,
            PhraseBook.privacy.en,
            PhraseBook.safety.hi,
            PhraseBook.safety.en,
            PhraseBook.howTo.hi,
            PhraseBook.howTo.en,
            PhraseBook.debugEvalTitle.hi,
            PhraseBook.debugEvalTitle.en,
            PhraseBook.debugEvalRun.hi,
            PhraseBook.debugEvalRun.en,
            PhraseBook.debugEvalRunning.hi,
            PhraseBook.debugEvalRunning.en,
            PhraseBook.debugEvalNoImages.hi,
            PhraseBook.debugEvalNoImages.en,
            PhraseBook.debugEvalSummary(0, 0L).hi,
            PhraseBook.debugEvalSummary(0, 0L).en,
            PhraseBook.debugEvalSummary(12, 38L).hi,
            PhraseBook.debugEvalSummary(12, 38L).en,
            PhraseBook.sceneExplainingPausedAlerts.hi,
            PhraseBook.sceneExplainingPausedAlerts.en,
            PhraseBook.sceneModelNotInstalled.hi,
            PhraseBook.sceneModelNotInstalled.en,
            PhraseBook.sceneLowMemoryFallback.hi,
            PhraseBook.sceneLowMemoryFallback.en,
            PhraseBook.sceneErrorFallback.hi,
            PhraseBook.sceneErrorFallback.en,
            PhraseBook.sceneNoFrame.hi,
            PhraseBook.sceneNoFrame.en,
            PhraseBook.sceneCancelled.hi,
            PhraseBook.sceneCancelled.en,
            PhraseBook.sceneUnsure.hi,
            PhraseBook.sceneUnsure.en,
            PhraseBook.sceneStopButton.hi,
            PhraseBook.sceneStopButton.en,
            PhraseBook.sceneStopSubtitle.hi,
            PhraseBook.sceneStopSubtitle.en,
            PhraseBook.sceneLongPressHint.hi,
            PhraseBook.sceneLongPressHint.en,
            PhraseBook.sceneModelSectionTitle.hi,
            PhraseBook.sceneModelSectionTitle.en,
            PhraseBook.sceneModelConsentNotice.hi,
            PhraseBook.sceneModelConsentNotice.en,
            PhraseBook.sceneModelConsentButton.hi,
            PhraseBook.sceneModelConsentButton.en,
            PhraseBook.sceneModelDownloadBrowserButton.hi,
            PhraseBook.sceneModelDownloadBrowserButton.en,
            PhraseBook.sceneModelImportFileButton.hi,
            PhraseBook.sceneModelImportFileButton.en,
            PhraseBook.sceneModelImporting.hi,
            PhraseBook.sceneModelImporting.en,
            PhraseBook.sceneModelInstalledReady.hi,
            PhraseBook.sceneModelInstalledReady.en,
            PhraseBook.sceneModelNotInstalledLabel.hi,
            PhraseBook.sceneModelNotInstalledLabel.en,
            PhraseBook.sceneModelImportFailed.hi,
            PhraseBook.sceneModelImportFailed.en,
            PhraseBook.readTextButton.hi,
            PhraseBook.readTextButton.en,
            PhraseBook.readTextNoText.hi,
            PhraseBook.readTextNoText.en,
            PhraseBook.readTextBlurry.hi,
            PhraseBook.readTextBlurry.en,
            PhraseBook.readTextCutOffLeft.hi,
            PhraseBook.readTextCutOffLeft.en,
            PhraseBook.readTextCutOffRight.hi,
            PhraseBook.readTextCutOffRight.en,
            PhraseBook.readTextCutOffTop.hi,
            PhraseBook.readTextCutOffTop.en,
            PhraseBook.readTextCutOffBottom.hi,
            PhraseBook.readTextCutOffBottom.en,
            PhraseBook.readTextCutOffMultiple.hi,
            PhraseBook.readTextCutOffMultiple.en,
            PhraseBook.readTextError.hi,
            PhraseBook.readTextError.en
        )
        for (kind in ObjectKind.entries) {
            for (direction in Direction.entries) {
                for (distance in DistanceBand.entries) {
                    val obj = tracked(kind, direction, distance)
                    outputs += PhraseBook.describe(listOf(obj)).hi
                    outputs += PhraseBook.describe(listOf(obj)).en
                    outputs += PhraseBook.alert(obj).hi
                    outputs += PhraseBook.alert(obj).en
                }
            }
        }
        outputs.forEach { text ->
            val lower = text.lowercase()
            forbidden.forEach { word ->
                assertFalse("Unexpected '$word' in: $text", lower.contains(word))
            }
        }
    }

    @Test
    fun `empty description is honest and points to the cane`() {
        val hi = PhraseBook.describe(emptyList()).hi
        val en = PhraseBook.describe(emptyList()).en
        assertTrue(hi.contains("छड़ी"))
        assertTrue(hi.contains("सीढ़ियाँ"))
        assertTrue(en.contains("cane"))
        assertTrue(en.contains("steps"))
    }

    @Test
    fun `very close path hazard is actionable`() {
        val obj = tracked(distance = DistanceBand.VERY_CLOSE)
        assertTrue(PhraseBook.alert(obj).hi.contains("रुकें"))
        assertTrue(PhraseBook.alert(obj).en.contains("Stop"))
    }

    @Test
    fun `summary is limited to three distinct kinds`() {
        val objects = listOf(
            tracked(ObjectKind.CHAIR),
            tracked(ObjectKind.TABLE, Direction.LEFT),
            tracked(ObjectKind.PERSON, Direction.RIGHT),
            tracked(ObjectKind.BED, Direction.LEFT)
        )
        val en = PhraseBook.describe(objects).en
        assertTrue(en.contains("chair", ignoreCase = true))
        assertTrue(en.contains("table", ignoreCase = true))
        assertTrue(en.contains("person", ignoreCase = true))
        assertFalse(en.contains("bed", ignoreCase = true))
        assertTrue(en.contains("Move carefully"))
    }

    @Test
    fun `voice trigger accepts hindi and english variants`() {
        assertTrue(PhraseBook.isDescribeCommand("आस-पास क्या है"))
        assertTrue(PhraseBook.isDescribeCommand("what is around me"))
        assertTrue(PhraseBook.isDescribeCommand("aas paas kya hai"))
        assertFalse(PhraseBook.isDescribeCommand("hello"))

        assertTrue(PhraseBook.isReadTextCommand("पढ़ो"))
        assertTrue(PhraseBook.isReadTextCommand("सामने क्या लिखा है पढ़िए"))
        assertTrue(PhraseBook.isReadTextCommand("padho"))
        assertTrue(PhraseBook.isReadTextCommand("read text"))
        assertTrue(PhraseBook.isReadTextCommand("what does it say"))
        assertFalse(PhraseBook.isReadTextCommand("hello"))
    }
}
