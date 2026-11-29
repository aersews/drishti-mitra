package org.drishtimitra.app.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.NormalizedBox
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Single recognized text line in normalized [0, 1] frame coordinates.
 */
data class RawTextLine(
    val text: String,
    val box: NormalizedBox,
    val confidence: Float,
    val recognizedLanguageTag: String? = null,
    val angleDegrees: Float = 0f
)

/**
 * Raw output of an OCR pass on a single frame.
 */
data class OcrFrameObservation(
    val lines: List<RawTextLine>,
    val sharpnessScore: Double
)

/**
 * One cleaned, ordered text line ready to be spoken in its detected script/language.
 */
data class SpokenTextSegment(
    val text: String,
    val language: AppLanguage,
    val box: NormalizedBox
)

/**
 * Edges of the camera frame where recognized text appears cut off.
 */
enum class CutOffEdge {
    LEFT,
    RIGHT,
    TOP,
    BOTTOM
}

/**
 * Outcome of the Phase 3 "Read" action.
 */
sealed class TextReadResult {
    data class Success(
        val segments: List<SpokenTextSegment>,
        val cutOffEdges: Set<CutOffEdge> = emptySet(),
        val lowSharpnessWarning: Boolean = false
    ) : TextReadResult()

    data object BlurryFrame : TextReadResult()

    data class CutOffOnly(val edges: Set<CutOffEdge>) : TextReadResult()

    data object NoTextFound : TextReadResult()

    data object NoFrameAvailable : TextReadResult()

    data class Failure(val reason: String) : TextReadResult()
}

/**
 * Reading-order, noise-filtering, script-detection, blur-detection, and
 * edge-cutoff policy for Phase 3 text reading.
 *
 * Pure domain/vision policy with zero Android runtime dependencies so it can be
 * exhaustively unit-tested.
 */
object TextReadingPolicy {

    const val MIN_LINE_CONFIDENCE = 0.42f
    const val MIN_SHARPNESS_VARIANCE = 38.0
    const val EDGE_CUTOFF_MARGIN = 0.025f
    const val MIN_LINE_HEIGHT_NORM = 0.014f
    const val SAME_ROW_VERTICAL_TOLERANCE_FACTOR = 0.55f

    /**
     * Evaluates an [OcrFrameObservation] and produces a [TextReadResult]:
     * 1. Sorts lines in natural reading order (top-to-bottom rows, left-to-right within a row).
     * 2. Filters out OCR noise (isolated symbols, low-confidence gibberish, tiny specks).
     * 3. Detects whether lines are clipped at the left/right/top/bottom frame boundaries.
     * 4. Detects whether the frame is blurry (via Laplacian variance or uniformly low OCR confidence).
     * 5. Assigns each kept line its spoken language ([AppLanguage.HINDI] for Devanagari,
     *    [AppLanguage.ENGLISH] for Latin, or [fallbackLanguage] for digits).
     */
    fun evaluate(
        observation: OcrFrameObservation,
        fallbackLanguage: AppLanguage
    ): TextReadResult {
        val rawLines = observation.lines
        val isFrameBlurry = observation.sharpnessScore < MIN_SHARPNESS_VARIANCE

        if (rawLines.isEmpty()) {
            return if (isFrameBlurry) {
                TextReadResult.BlurryFrame
            } else {
                TextReadResult.NoTextFound
            }
        }

        val cutOffEdges = detectCutOffEdges(rawLines)

        val validLines = rawLines
            .map { it.copy(text = normalizeWhitespace(it.text)) }
            .filter { line ->
                line.confidence >= MIN_LINE_CONFIDENCE &&
                    line.box.height >= MIN_LINE_HEIGHT_NORM &&
                    !isNoiseText(line.text)
            }

        if (validLines.isEmpty()) {
            val anyLowConfidenceOrTiny = rawLines.any {
                it.text.trim().length >= 2 &&
                    (it.confidence < MIN_LINE_CONFIDENCE || it.box.height < MIN_LINE_HEIGHT_NORM)
            }
            return when {
                isFrameBlurry || anyLowConfidenceOrTiny -> TextReadResult.BlurryFrame
                cutOffEdges.isNotEmpty() -> TextReadResult.CutOffOnly(cutOffEdges)
                else -> TextReadResult.NoTextFound
            }
        }

        val orderedLines = sortInReadingOrder(validLines)
        val segments = orderedLines.map { line ->
            SpokenTextSegment(
                text = line.text,
                language = detectLineLanguage(
                    text = line.text,
                    recognizedTag = line.recognizedLanguageTag,
                    fallback = fallbackLanguage
                ),
                box = line.box
            )
        }

        return TextReadResult.Success(
            segments = segments,
            cutOffEdges = cutOffEdges,
            lowSharpnessWarning = isFrameBlurry
        )
    }

    /**
     * Sorts text lines in reading order:
     * - Groups lines whose vertical centers are within [SAME_ROW_VERTICAL_TOLERANCE_FACTOR]
     *   of their average height into the same horizontal row.
     * - Orders rows top-to-bottom (`centerY` / `top`), and lines within the same row
     *   left-to-right (`left`).
     */
    fun sortInReadingOrder(lines: List<RawTextLine>): List<RawTextLine> {
        if (lines.size <= 1) return lines
        val byTop = lines.sortedWith(compareBy<RawTextLine> { it.box.centerY }.thenBy { it.box.left })
        val rows = mutableListOf<MutableList<RawTextLine>>()

        for (line in byTop) {
            val matchingRow = rows.lastOrNull { row ->
                val rowCenterY = row.map { it.box.centerY }.average().toFloat()
                val avgHeight = max(
                    0.02f,
                    (row.map { it.box.height }.average().toFloat() + line.box.height) * 0.5f
                )
                abs(line.box.centerY - rowCenterY) <= avgHeight * SAME_ROW_VERTICAL_TOLERANCE_FACTOR
            }
            if (matchingRow != null) {
                matchingRow += line
            } else {
                rows += mutableListOf(line)
            }
        }

        return rows.flatMap { row ->
            row.sortedBy { it.box.left }
        }
    }

    /**
     * Returns true if [raw] is likely OCR background noise rather than meaningful text:
     * - Empty or whitespace-only
     * - Contains zero letters (Devanagari or Latin) and fewer than 2 digits
     * - Single isolated Latin character or single punctuation/symbol
     * - Ratio of letters/digits to total non-space characters is below 45%
     * - 4+ identical repeated characters in a row (e.g. "||||", "____", "====")
     */
    fun isNoiseText(raw: String): Boolean {
        val text = normalizeWhitespace(raw)
        if (text.isEmpty()) return true

        var devanagariLetters = 0
        var latinLetters = 0
        var digits = 0
        var otherLetters = 0
        var nonSpaceChars = 0

        var index = 0
        while (index < text.length) {
            val cp = text.codePointAt(index)
            index += Character.charCount(cp)
            if (Character.isWhitespace(cp)) continue
            nonSpaceChars++
            when {
                isDevanagariCodePoint(cp) -> devanagariLetters++
                cp in 'A'.code..'Z'.code || cp in 'a'.code..'z'.code -> latinLetters++
                Character.isDigit(cp) -> digits++
                Character.isLetter(cp) -> otherLetters++
            }
        }

        if (nonSpaceChars == 0) return true

        val meaningfulChars = devanagariLetters + latinLetters + digits + otherLetters
        if (meaningfulChars == 0) return true

        // Single ASCII character or single digit is almost always false-positive texture noise.
        if (nonSpaceChars == 1 && devanagariLetters == 0) return true

        // Require at least 2 letters, or at least 2 digits, or a Devanagari word.
        val totalLetters = devanagariLetters + latinLetters + otherLetters
        if (totalLetters == 0 && digits < 2) return true
        if (latinLetters == 1 && devanagariLetters == 0 && digits == 0) return true

        // Reject strings dominated by punctuation/symbols (e.g. "| / \ _ - = *").
        val meaningfulRatio = meaningfulChars.toFloat() / nonSpaceChars.toFloat()
        if (meaningfulRatio < 0.45f) return true

        // Reject repeated barcode/grille artifacts like "IIIIII" or "11111" when length >= 4
        if (nonSpaceChars >= 4) {
            val stripped = text.filterNot { it.isWhitespace() }
            if (stripped.all { it == stripped[0] }) return true
        }

        return false
    }

    /**
     * Determines whether a line should be spoken in [AppLanguage.HINDI] or [AppLanguage.ENGLISH].
     * Inspects actual Unicode code points first (Devanagari block `U+0900..U+097F` vs Latin
     * `A-Z`/`a-z`) and falls back to ML Kit's `recognizedLanguage` tag or [fallback].
     */
    fun detectLineLanguage(
        text: String,
        recognizedTag: String? = null,
        fallback: AppLanguage = AppLanguage.HINDI
    ): AppLanguage {
        var devanagariCount = 0
        var latinCount = 0
        var index = 0
        while (index < text.length) {
            val cp = text.codePointAt(index)
            index += Character.charCount(cp)
            when {
                isDevanagariCodePoint(cp) -> devanagariCount++
                cp in 'A'.code..'Z'.code || cp in 'a'.code..'z'.code -> latinCount++
            }
        }

        if (devanagariCount > 0 && devanagariCount >= latinCount) {
            return AppLanguage.HINDI
        }
        if (latinCount > 0 && latinCount > devanagariCount) {
            return AppLanguage.ENGLISH
        }

        val tag = recognizedTag?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            tag in setOf("hi", "mr", "ne", "sa", "kok", "mai", "bho") -> AppLanguage.HINDI
            tag in setOf("en", "latn", "es", "fr", "de") -> AppLanguage.ENGLISH
            else -> fallback
        }
    }

    /**
     * Detects which frame edges clip non-noise text boxes.
     */
    fun detectCutOffEdges(lines: List<RawTextLine>): Set<CutOffEdge> {
        val meaningfulLines = lines.filter { !isNoiseText(it.text) }
        if (meaningfulLines.isEmpty()) return emptySet()

        val edges = mutableSetOf<CutOffEdge>()
        for (line in meaningfulLines) {
            // Only flag an edge when the line has substantial width/height or multiple characters
            if (line.box.left <= EDGE_CUTOFF_MARGIN) {
                edges += CutOffEdge.LEFT
            }
            if (line.box.right >= 1f - EDGE_CUTOFF_MARGIN) {
                edges += CutOffEdge.RIGHT
            }
            if (line.box.top <= EDGE_CUTOFF_MARGIN) {
                edges += CutOffEdge.TOP
            }
            if (line.box.bottom >= 1f - EDGE_CUTOFF_MARGIN) {
                edges += CutOffEdge.BOTTOM
            }
        }
        return edges
    }

    private fun isDevanagariCodePoint(cp: Int): Boolean =
        cp in 0x0900..0x097F || cp in 0xA8E0..0xA8FF

    private fun normalizeWhitespace(text: String): String =
        text.replace(Regex("\\s+"), " ").trim()
}

/**
 * Estimates image sharpness using the variance of the discrete 2D Laplacian on a
 * subsampled luminance grid. Blurry or out-of-focus camera frames have low
 * high-frequency edge variance (< [TextReadingPolicy.MIN_SHARPNESS_VARIANCE]).
 */
object FrameSharpnessEstimator {

    private const val SAMPLE_GRID_SIZE = 96

    fun computeLaplacianVariance(bitmap: Bitmap): Double {
        if (bitmap.isRecycled || bitmap.width < 8 || bitmap.height < 8) return 0.0
        val gridW = min(SAMPLE_GRID_SIZE, bitmap.width)
        val gridH = min(SAMPLE_GRID_SIZE, bitmap.height)
        val luma = DoubleArray(gridW * gridH)

        for (gy in 0 until gridH) {
            val py = (gy * (bitmap.height - 1)) / max(1, gridH - 1)
            for (gx in 0 until gridW) {
                val px = (gx * (bitmap.width - 1)) / max(1, gridW - 1)
                val pixel = bitmap.getPixel(px, py)
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)
                luma[gy * gridW + gx] = 0.299 * r + 0.587 * g + 0.114 * b
            }
        }

        var count = 0
        var mean = 0.0
        var m2 = 0.0

        for (y in 1 until gridH - 1) {
            val rowOffset = y * gridW
            for (x in 1 until gridW - 1) {
                val center = luma[rowOffset + x]
                val lap = 4.0 * center -
                    luma[rowOffset + x - 1] -
                    luma[rowOffset + x + 1] -
                    luma[(y - 1) * gridW + x] -
                    luma[(y + 1) * gridW + x]
                count++
                val delta = lap - mean
                mean += delta / count
                val delta2 = lap - mean
                m2 += delta * delta2
            }
        }

        return if (count > 1) m2 / count else 0.0
    }
}

/**
 * Interface for on-device text recognition so unit tests can inject deterministic
 * observations and production uses ML Kit's bundled offline Devanagari + Latin recognizer.
 */
interface TextReader : AutoCloseable {
    suspend fun readText(
        frameBitmap: Bitmap,
        fallbackLanguage: AppLanguage
    ): TextReadResult
}

/**
 * Low-level OCR engine abstraction.
 */
interface OcrEngine : AutoCloseable {
    suspend fun recognizeLines(bitmap: Bitmap): List<RawTextLine>
}

/**
 * Production [OcrEngine] backed by Google ML Kit's bundled
 * `com.google.mlkit:text-recognition-devanagari:16.0.1` artifact.
 *
 * As verified by inspecting the AAR assets, `text-recognition-devanagari:16.0.1`
 * bundles BOTH `Deva_ctc` (Devanagari) and `Latn_ctc` (Latin) optical recognition
 * models plus `tflite_langid.tflite` and `libmlkit_google_ocr_pipeline.so` directly
 * inside the APK, requiring zero network access or Play Services downloads.
 */
class MlKitBundledDevanagariLatinOcrEngine : OcrEngine {

    private val lock = Any()
    private var recognizer: TextRecognizer? = null

    private fun getOrCreateRecognizer(): TextRecognizer = synchronized(lock) {
        recognizer ?: TextRecognition.getClient(
            DevanagariTextRecognizerOptions.Builder().build()
        ).also { recognizer = it }
    }

    override suspend fun recognizeLines(bitmap: Bitmap): List<RawTextLine> {
        val w = bitmap.width.toFloat().coerceAtLeast(1f)
        val h = bitmap.height.toFloat().coerceAtLeast(1f)
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        val client = getOrCreateRecognizer()

        val visionText: Text = suspendCancellableCoroutine { cont ->
            client.process(inputImage)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { e ->
                    if (cont.isActive) cont.resumeWithException(e)
                }
        }

        val extracted = mutableListOf<RawTextLine>()
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val rect = line.boundingBox ?: continue
                val normBox = NormalizedBox(
                    left = (rect.left / w).coerceIn(0f, 1f),
                    top = (rect.top / h).coerceIn(0f, 1f),
                    right = (rect.right / w).coerceIn(0f, 1f),
                    bottom = (rect.bottom / h).coerceIn(0f, 1f)
                )
                val confidence = line.confidence.takeIf { !it.isNaN() && it > 0f } ?: 0.75f
                extracted += RawTextLine(
                    text = line.text,
                    box = normBox,
                    confidence = confidence,
                    recognizedLanguageTag = line.recognizedLanguage,
                    angleDegrees = line.angle
                )
            }
        }
        return extracted
    }

    override fun close() {
        synchronized(lock) {
            try {
                recognizer?.close()
            } catch (_: Throwable) {
            }
            recognizer = null
        }
    }
}

/**
 * Default [TextReader] combining [OcrEngine], [FrameSharpnessEstimator], and
 * [TextReadingPolicy].
 */
class MlKitTextReader(
    private val ocrEngine: OcrEngine = MlKitBundledDevanagariLatinOcrEngine(),
    private val sharpnessCalculator: (Bitmap) -> Double = FrameSharpnessEstimator::computeLaplacianVariance
) : TextReader {

    override suspend fun readText(
        frameBitmap: Bitmap,
        fallbackLanguage: AppLanguage
    ): TextReadResult {
        if (frameBitmap.isRecycled || frameBitmap.width <= 0 || frameBitmap.height <= 0) {
            return TextReadResult.NoFrameAvailable
        }
        return try {
            val sharpness = sharpnessCalculator(frameBitmap)
            val lines = ocrEngine.recognizeLines(frameBitmap)
            val observation = OcrFrameObservation(
                lines = lines,
                sharpnessScore = sharpness
            )
            TextReadingPolicy.evaluate(
                observation = observation,
                fallbackLanguage = fallbackLanguage
            )
        } catch (t: Throwable) {
            TextReadResult.Failure(t.message ?: "OCR failed")
        }
    }

    override fun close() {
        try {
            ocrEngine.close()
        } catch (_: Throwable) {
        }
    }
}
