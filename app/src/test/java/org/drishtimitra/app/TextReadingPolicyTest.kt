package org.drishtimitra.app

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.runBlocking
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.vision.CutOffEdge
import org.drishtimitra.app.vision.FrameSharpnessEstimator
import org.drishtimitra.app.vision.MlKitTextReader
import org.drishtimitra.app.vision.OcrEngine
import org.drishtimitra.app.vision.OcrFrameObservation
import org.drishtimitra.app.vision.RawTextLine
import org.drishtimitra.app.vision.TextReadResult
import org.drishtimitra.app.vision.TextReadingPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TextReadingPolicyTest {

    private fun line(
        text: String,
        left: Float = 0.15f,
        top: Float = 0.20f,
        right: Float = 0.85f,
        bottom: Float = 0.28f,
        confidence: Float = 0.88f,
        langTag: String? = null
    ) = RawTextLine(
        text = text,
        box = NormalizedBox(left = left, top = top, right = right, bottom = bottom),
        confidence = confidence,
        recognizedLanguageTag = langTag
    )

    @Test
    fun sortsLinesInTopToBottomAndLeftToRightReadingOrder() {
        val bottomLine = line("तीसरी पंक्ति", left = 0.15f, top = 0.65f, right = 0.80f, bottom = 0.73f)
        val topRight = line("Room 102", left = 0.55f, top = 0.20f, right = 0.88f, bottom = 0.27f)
        val topLeft = line("कक्ष १०२", left = 0.10f, top = 0.19f, right = 0.45f, bottom = 0.27f)
        val middleLine = line("ओपीडी विभाग", left = 0.12f, top = 0.42f, right = 0.78f, bottom = 0.50f)

        val ordered = TextReadingPolicy.sortInReadingOrder(
            listOf(bottomLine, topRight, middleLine, topLeft)
        )
        assertEquals(
            listOf("कक्ष १०२", "Room 102", "ओपीडी विभाग", "तीसरी पंक्ति"),
            ordered.map { it.text }
        )
    }

    @Test
    fun filtersNoiseAndDetectsDevanagariAndLatinLanguages() {
        assertTrue(TextReadingPolicy.isNoiseText("   "))
        assertTrue(TextReadingPolicy.isNoiseText("|"))
        assertTrue(TextReadingPolicy.isNoiseText("A"))
        assertTrue(TextReadingPolicy.isNoiseText("7"))
        assertTrue(TextReadingPolicy.isNoiseText("||||||"))
        assertTrue(TextReadingPolicy.isNoiseText("--- === ***"))

        assertFalse(TextReadingPolicy.isNoiseText("दवाखाना"))
        assertFalse(TextReadingPolicy.isNoiseText("Pharmacy"))
        assertFalse(TextReadingPolicy.isNoiseText("108"))

        assertEquals(
            AppLanguage.HINDI,
            TextReadingPolicy.detectLineLanguage("दृष्टि मित्र", fallback = AppLanguage.ENGLISH)
        )
        assertEquals(
            AppLanguage.ENGLISH,
            TextReadingPolicy.detectLineLanguage("Emergency Exit", fallback = AppLanguage.HINDI)
        )
        assertEquals(
            AppLanguage.HINDI,
            TextReadingPolicy.detectLineLanguage("108", recognizedTag = null, fallback = AppLanguage.HINDI)
        )
    }

    @Test
    fun detectsCutOffEdgesAndBlurryFramesAndRequestsPhoneMovement() {
        // 1. Blurry frame with no confident lines -> BlurryFrame
        val blurryEmpty = TextReadingPolicy.evaluate(
            observation = OcrFrameObservation(lines = emptyList(), sharpnessScore = 10.0),
            fallbackLanguage = AppLanguage.HINDI
        )
        assertTrue(blurryEmpty is TextReadResult.BlurryFrame)

        // 2. Sharp frame with low-confidence unreadable lines -> BlurryFrame
        val lowConfLine = line("अस्पताल", confidence = 0.25f)
        val blurryLowConf = TextReadingPolicy.evaluate(
            observation = OcrFrameObservation(lines = listOf(lowConfLine), sharpnessScore = 120.0),
            fallbackLanguage = AppLanguage.HINDI
        )
        assertTrue(blurryLowConf is TextReadResult.BlurryFrame)

        // 3. Text cut off on the right edge -> Success with RIGHT cutoff warning
        val clippedRight = line("प्रवेश द्वार", left = 0.25f, top = 0.30f, right = 0.99f, bottom = 0.38f)
        val evalClipped = TextReadingPolicy.evaluate(
            observation = OcrFrameObservation(lines = listOf(clippedRight), sharpnessScore = 150.0),
            fallbackLanguage = AppLanguage.HINDI
        )
        assertTrue(evalClipped is TextReadResult.Success)
        val successClipped = evalClipped as TextReadResult.Success
        assertEquals(1, successClipped.segments.size)
        assertEquals("प्रवेश द्वार", successClipped.segments.first().text)
        assertEquals(AppLanguage.HINDI, successClipped.segments.first().language)
        assertEquals(setOf(CutOffEdge.RIGHT), successClipped.cutOffEdges)
    }

    @Test
    fun frameSharpnessEstimatorDistinguishesFlatBlurryBitmapFromHighContrastCheckerboard() {
        val flat = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(120, 120, 120))
        }
        val sharp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until 48) {
                for (x in 0 until 48) {
                    val c = if (((x / 2) + (y / 2)) % 2 == 0) Color.WHITE else Color.BLACK
                    setPixel(x, y, c)
                }
            }
        }

        val flatScore = FrameSharpnessEstimator.computeLaplacianVariance(flat)
        val sharpScore = FrameSharpnessEstimator.computeLaplacianVariance(sharp)
        assertEquals(0.0, flatScore, 0.01)
        assertTrue(sharpScore > TextReadingPolicy.MIN_SHARPNESS_VARIANCE)

        var closed = false
        val fakeEngine = object : OcrEngine {
            override suspend fun recognizeLines(bitmap: Bitmap): List<RawTextLine> = listOf(
                line("निकास", left = 0.20f, top = 0.20f, right = 0.70f, bottom = 0.30f),
                line("EXIT", left = 0.20f, top = 0.40f, right = 0.70f, bottom = 0.50f),
                line("***", left = 0.20f, top = 0.60f, right = 0.70f, bottom = 0.68f)
            )

            override fun close() {
                closed = true
            }
        }

        runBlocking {
            val reader = MlKitTextReader(ocrEngine = fakeEngine)
            val result = reader.readText(sharp, fallbackLanguage = AppLanguage.HINDI)
            assertTrue(result is TextReadResult.Success)
            val segments = (result as TextReadResult.Success).segments
            assertEquals(2, segments.size)
            assertEquals("निकास" to AppLanguage.HINDI, segments[0].text to segments[0].language)
            assertEquals("EXIT" to AppLanguage.ENGLISH, segments[1].text to segments[1].language)
            reader.close()
            assertTrue(closed)
        }

        flat.recycle()
        sharp.recycle()
    }

    @Test
    fun sharpEmptyImageReturnsNoTextFoundAndOcrThrowReturnsFailure() {
        val sharp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until 48) {
                for (x in 0 until 48) {
                    setPixel(x, y, if (((x / 2) + (y / 2)) % 2 == 0) Color.WHITE else Color.BLACK)
                }
            }
        }
        val emptyOcr = object : OcrEngine {
            override suspend fun recognizeLines(bitmap: Bitmap): List<RawTextLine> = emptyList()
            override fun close() = Unit
        }
        val failingOcr = object : OcrEngine {
            override suspend fun recognizeLines(bitmap: Bitmap): List<RawTextLine> {
                throw IllegalStateException("Simulated OCR backend failure")
            }
            override fun close() = Unit
        }

        runBlocking {
            val emptyRes = MlKitTextReader(emptyOcr).readText(sharp, AppLanguage.HINDI)
            assertTrue(emptyRes is TextReadResult.NoTextFound)

            val failRes = MlKitTextReader(failingOcr).readText(sharp, AppLanguage.ENGLISH)
            assertTrue(failRes is TextReadResult.Failure)
        }
        sharp.recycle()
    }
}
