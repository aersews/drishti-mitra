package org.drishtimitra.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facedetector.FaceDetector
import com.google.mediapipe.tasks.vision.imageembedder.ImageEmbedder
import org.drishtimitra.app.domain.DetectedFace
import org.drishtimitra.app.domain.EmbeddedFaceObservation
import org.drishtimitra.app.domain.FaceKeypoint
import org.drishtimitra.app.domain.FaceMatchingPolicy
import org.drishtimitra.app.domain.NormalizedBox
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Shared Logcat tag for all face detection, alignment, embedding, matching,
 * and registration state machine diagnostics.
 */
const val FACE_TAG = "DrishtiFace"

/**
 * Abstraction over on-device face detection + keypoint localization.
 */
interface FaceDetectorEngine : AutoCloseable {
    val modelDescription: String
    fun detectFaces(frameBitmap: Bitmap): List<DetectedFace>
}

/**
 * MediaPipe Tasks Vision [FaceDetector] implementation backed by the bundled
 * Apache-2.0 `blaze_face_short_range.tflite` model (`com.google.mediapipe:tasks-vision:0.10.35`).
 *
 * Extracts normalized bounding boxes, 6 facial keypoints (left eye, right eye,
 * nose tip, mouth center, left/right tragion), and per-face Laplacian variance
 * sharpness on the face crop.
 */
class MediaPipeFaceDetectorEngine(
    context: Context,
    minConfidence: Float = FaceMatchingPolicy.MIN_FACE_CONFIDENCE
) : FaceDetectorEngine {

    companion object {
        const val MODEL_ASSET = "blaze_face_short_range.tflite"
        const val EXPECTED_SHA256 = "b4578f35940bf5a1a655214a1cce5cab13eba73c1297cd78e1a04c2380b0152f"
        const val EXPECTED_SIZE_BYTES = 229_746
    }

    override val modelDescription: String =
        "MediaPipe BlazeFace Short-Range (float16, Apache-2.0)"

    private val detector: FaceDetector

    init {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath(MODEL_ASSET)
            .build()
        val options = FaceDetector.FaceDetectorOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.IMAGE)
            .setMinDetectionConfidence(minConfidence)
            .build()
        detector = FaceDetector.createFromOptions(context.applicationContext, options)
        Log.i(FACE_TAG, "Initialized $modelDescription (asset=$MODEL_ASSET, minConf=$minConfidence)")
    }

    @Synchronized
    override fun detectFaces(frameBitmap: Bitmap): List<DetectedFace> {
        val w = frameBitmap.width.toFloat()
        val h = frameBitmap.height.toFloat()
        if (w <= 0f || h <= 0f) return emptyList()

        val mpImage = BitmapImageBuilder(frameBitmap).build()
        val result = detector.detect(mpImage)
        val detections = result.detections() ?: return emptyList()

        val faces = detections.mapNotNull { det ->
            val score = det.categories().firstOrNull()?.score() ?: 0f
            val rect = det.boundingBox()
            val normBox = NormalizedBox(
                left = (rect.left / w).coerceIn(0f, 1f),
                top = (rect.top / h).coerceIn(0f, 1f),
                right = (rect.right / w).coerceIn(0f, 1f),
                bottom = (rect.bottom / h).coerceIn(0f, 1f)
            )
            if (normBox.width <= 0.02f || normBox.height <= 0.02f) {
                return@mapNotNull null
            }

            val kps = det.keypoints().orElse(emptyList())
            val leftEye = kps.getOrNull(0)?.let { FaceKeypoint(it.x().coerceIn(0f, 1f), it.y().coerceIn(0f, 1f)) }
            val rightEye = kps.getOrNull(1)?.let { FaceKeypoint(it.x().coerceIn(0f, 1f), it.y().coerceIn(0f, 1f)) }
            val noseTip = kps.getOrNull(2)?.let { FaceKeypoint(it.x().coerceIn(0f, 1f), it.y().coerceIn(0f, 1f)) }
            val mouth = kps.getOrNull(3)?.let { FaceKeypoint(it.x().coerceIn(0f, 1f), it.y().coerceIn(0f, 1f)) }

            val sharpness = computeFaceCropSharpness(frameBitmap, normBox)

            DetectedFace(
                box = normBox,
                confidence = score,
                leftEye = leftEye,
                rightEye = rightEye,
                noseTip = noseTip,
                mouth = mouth,
                sharpnessScore = sharpness
            )
        }
        if (faces.isNotEmpty()) {
            Log.d(
                FACE_TAG,
                "MediaPipeFaceDetector detected ${faces.size} face(s): " +
                    faces.joinToString {
                        "conf=${"%.2f".format(it.confidence)} size=${"%.2f".format(it.box.width)}x${"%.2f".format(it.box.height)} sharp=${"%.1f".format(it.sharpnessScore)}"
                    }
            )
        }
        return faces
    }

    private fun computeFaceCropSharpness(frameBitmap: Bitmap, box: NormalizedBox): Double {
        return try {
            val leftPx = (box.left * frameBitmap.width).roundToInt().coerceIn(0, frameBitmap.width - 1)
            val topPx = (box.top * frameBitmap.height).roundToInt().coerceIn(0, frameBitmap.height - 1)
            val rightPx = (box.right * frameBitmap.width).roundToInt().coerceIn(leftPx + 1, frameBitmap.width)
            val bottomPx = (box.bottom * frameBitmap.height).roundToInt().coerceIn(topPx + 1, frameBitmap.height)
            val cropW = rightPx - leftPx
            val cropH = bottomPx - topPx
            if (cropW < 16 || cropH < 16) return 0.0
            val crop = Bitmap.createBitmap(frameBitmap, leftPx, topPx, cropW, cropH)
            try {
                FrameSharpnessEstimator.computeLaplacianVariance(crop)
            } finally {
                if (crop !== frameBitmap && !crop.isRecycled) {
                    crop.recycle()
                }
            }
        } catch (_: Throwable) {
            100.0
        }
    }

    @Synchronized
    override fun close() {
        try {
            detector.close()
        } catch (_: Throwable) {
        }
    }
}

/**
 * Pure landmark-based face aligner and cropper.
 *
 * Rotates the face around the eye midpoint so the inter-ocular line is horizontal
 * and produces a standard `112x112` aligned RGB face bitmap for [FaceEmbedder],
 * plus an optional `64x64` JPEG thumbnail when thumbnails are enabled.
 */
object FaceAligner {
    const val ALIGNED_SIZE_PX = 112
    const val THUMBNAIL_SIZE_PX = 64
    private const val THUMBNAIL_JPEG_QUALITY = 75

    fun alignFace(frameBitmap: Bitmap, face: DetectedFace, outputSize: Int = ALIGNED_SIZE_PX): Bitmap {
        val w = frameBitmap.width.toFloat()
        val h = frameBitmap.height.toFloat()
        val box = face.box

        val out = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        val leftEye = face.leftEye
        val rightEye = face.rightEye

        if (leftEye != null && rightEye != null) {
            val (e1, e2) = if (leftEye.x <= rightEye.x) {
                leftEye to rightEye
            } else {
                rightEye to leftEye
            }
            val dx = (e2.x - e1.x) * w
            val dy = (e2.y - e1.y) * h
            val eyeDistPx = hypot(dx.toDouble(), dy.toDouble()).toFloat()

            if (eyeDistPx >= 8f) {
                val angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                val eyeMidX = ((e1.x + e2.x) * 0.5f) * w
                val eyeMidY = ((e1.y + e2.y) * 0.5f) * h
                val desiredEyeDist = outputSize * 0.38f
                val scale = (desiredEyeDist / eyeDistPx).coerceIn(0.1f, 8.0f)

                val matrix = Matrix().apply {
                    postTranslate(-eyeMidX, -eyeMidY)
                    postRotate(-angleDeg)
                    postScale(scale, scale)
                    postTranslate(outputSize * 0.5f, outputSize * 0.38f)
                }
                canvas.drawBitmap(frameBitmap, matrix, paint)
                return out
            }
        }

        // Fallback: square padded bounding-box crop scaled to outputSize x outputSize
        val cx = box.centerX * w
        val cy = box.centerY * h
        val side = max(box.width * w, box.height * h).coerceAtLeast(16f) * 1.15f
        val scale = outputSize / side
        val matrix = Matrix().apply {
            postTranslate(-cx, -cy)
            postScale(scale, scale)
            postTranslate(outputSize * 0.5f, outputSize * 0.5f)
        }
        canvas.drawBitmap(frameBitmap, matrix, paint)
        return out
    }

    /**
     * Generates a compact 64x64 JPEG thumbnail from an aligned face bitmap.
     */
    fun encodeThumbnailJpeg(alignedFace: Bitmap): ByteArray? {
        return try {
            val thumb = Bitmap.createScaledBitmap(alignedFace, THUMBNAIL_SIZE_PX, THUMBNAIL_SIZE_PX, true)
            val baos = ByteArrayOutputStream()
            thumb.compress(Bitmap.CompressFormat.JPEG, THUMBNAIL_JPEG_QUALITY, baos)
            if (thumb !== alignedFace && !thumb.isRecycled) {
                thumb.recycle()
            }
            val bytes = baos.toByteArray()
            if (bytes.size <= EncryptedFaceStore.MAX_THUMBNAIL_BYTES) bytes else null
        } catch (_: Throwable) {
            null
        }
    }
}

/**
 * Abstraction for the face-embedding model (`112x112` aligned face -> L2-normalized vector).
 *
 * Step 0 License Gate compliance:
 * - No unlicensed or non-commercial face-embedding weights are bundled or silently downloaded.
 * - If a commercially licensed `.tflite` face embedding model is placed at
 *   `filesDir/models/face_embedder.tflite` (or `externalFilesDir/models/face_embedder.tflite`),
 *   [MediaPipeFaceEmbedder] loads it via MediaPipe Tasks Vision [ImageEmbedder].
 * - Otherwise production defaults to [UnconfiguredCommercialFaceEmbedder] (`isAvailable = false`),
 *   and the app announces aloud that the face embedding model is missing rather than failing silently.
 */
interface FaceEmbedder : AutoCloseable {
    val isAvailable: Boolean
    val embeddingDimension: Int
    val modelDescription: String

    /**
     * Computes an L2-normalized face embedding from a `112x112` aligned face [Bitmap],
     * or returns `null` if no licensed embedding model is installed.
     */
    fun embed(alignedFace112: Bitmap): FloatArray?
}

/**
 * MediaPipe Tasks Vision [ImageEmbedder] wrapper (`com.google.mediapipe:tasks-vision:0.10.35`)
 * that loads a commercially licensed `.tflite` face-embedding model from local storage
 * when present.
 */
class MediaPipeFaceEmbedder(
    context: Context,
    private val modelFile: File
) : FaceEmbedder {

    companion object {
        const val MODEL_DIR_NAME = "models"
        const val MODEL_FILE_NAME = "face_embedder.tflite"

        fun candidateModelFiles(context: Context): List<File> {
            val internalFile = File(File(context.filesDir, MODEL_DIR_NAME), MODEL_FILE_NAME)
            val externalDir = context.getExternalFilesDir(MODEL_DIR_NAME)
            val externalFile = externalDir?.let { File(it, MODEL_FILE_NAME) }
            return listOfNotNull(internalFile, externalFile)
        }

        fun primaryModelFile(context: Context): File =
            File(File(context.filesDir, MODEL_DIR_NAME), MODEL_FILE_NAME)

        fun createOrFallback(context: Context): FaceEmbedder {
            val existing = candidateModelFiles(context).firstOrNull { it.isFile && it.length() > 1024L }
            if (existing == null) {
                Log.i(
                    FACE_TAG,
                    "No face_embedder.tflite found at ${primaryModelFile(context).absolutePath}; using UnconfiguredCommercialFaceEmbedder"
                )
                return UnconfiguredCommercialFaceEmbedder()
            }
            return try {
                MediaPipeFaceEmbedder(context, existing).also {
                    Log.i(FACE_TAG, "Loaded face embedding model from ${existing.absolutePath}")
                }
            } catch (t: Throwable) {
                Log.e(FACE_TAG, "Failed to load face_embedder.tflite from ${existing.absolutePath}", t)
                UnconfiguredCommercialFaceEmbedder()
            }
        }
    }

    private val imageEmbedder: ImageEmbedder
    @Volatile
    private var detectedDim: Int = 128

    init {
        val bytes = modelFile.readBytes()
        val directBuffer = java.nio.ByteBuffer.allocateDirect(bytes.size).apply {
            put(bytes)
            rewind()
        }
        val baseOptions = BaseOptions.builder()
            .setModelAssetBuffer(directBuffer)
            .build()
        val options = ImageEmbedder.ImageEmbedderOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.IMAGE)
            .setL2Normalize(true)
            .build()
        imageEmbedder = ImageEmbedder.createFromOptions(context.applicationContext, options)
    }

    override val isAvailable: Boolean = true
    override val embeddingDimension: Int
        get() = detectedDim
    override val modelDescription: String
        get() = "MediaPipe ImageEmbedder (${modelFile.name}, dim=$detectedDim)"

    @Synchronized
    override fun embed(alignedFace112: Bitmap): FloatArray? {
        return try {
            val mpImage = BitmapImageBuilder(alignedFace112).build()
            val result = imageEmbedder.embed(mpImage)
            val first = result.embeddingResult().embeddings().firstOrNull() ?: return null
            val vec = first.floatEmbedding()
            if (vec == null || vec.isEmpty()) return null
            detectedDim = vec.size
            FaceMatchingPolicy.l2Normalize(vec)
        } catch (t: Throwable) {
            Log.e(FACE_TAG, "Face embedding inference failed", t)
            null
        }
    }

    @Synchronized
    override fun close() {
        try {
            imageEmbedder.close()
        } catch (_: Throwable) {
        }
    }
}

/**
 * Default production [FaceEmbedder] while the Step 0 License Gate awaits selection
 * of a commercially licensed face-embedding model. Never produces fake or placeholder
 * matches in production.
 */
class UnconfiguredCommercialFaceEmbedder : FaceEmbedder {
    override val isAvailable: Boolean = false
    override val embeddingDimension: Int = 128
    override val modelDescription: String =
        "Missing face_embedder.tflite (Step 0 License Gate pending commercial model selection)"

    override fun embed(alignedFace112: Bitmap): FloatArray? = null

    override fun close() = Unit
}

/**
 * Test-only and debug-evaluation fake [FaceEmbedder] that computes a deterministic
 * L2-normalized embedding from an image's spatial color/luminance grid or from an
 * explicitly registered test vector table.
 */
class FakeFaceEmbedder(
    override val embeddingDimension: Int = 64
) : FaceEmbedder {

    override val isAvailable: Boolean = true
    override val modelDescription: String =
        "FakeFaceEmbedder (test-only deterministic embedder, dim=$embeddingDimension)"

    private val customVectorsByTag = HashMap<Int, FloatArray>()

    /**
     * Registers an exact embedding vector for a synthetic test bitmap whose top-left
     * pixel RGB (`pixel and 0x00FFFFFF`) matches [rgbKey].
     */
    fun registerSyntheticBitmapKey(rgbKey: Int, embedding: FloatArray) {
        customVectorsByTag[rgbKey and 0x00FFFFFF] = FaceMatchingPolicy.l2Normalize(embedding)
    }

    override fun embed(alignedFace112: Bitmap): FloatArray? {
        if (alignedFace112.width <= 0 || alignedFace112.height <= 0) return null
        val topLeftRgb = alignedFace112.getPixel(0, 0) and 0x00FFFFFF
        customVectorsByTag[topLeftRgb]?.let { return it.copyOf() }

        val raw = FloatArray(embeddingDimension)
        val w = alignedFace112.width
        val h = alignedFace112.height
        for (i in 0 until embeddingDimension) {
            val gx = ((i * 7 + 3) % w).coerceIn(0, w - 1)
            val gy = ((i * 11 + 5) % h).coerceIn(0, h - 1)
            val pixel = alignedFace112.getPixel(gx, gy)
            val r = ((pixel shr 16) and 0xFF) / 255f
            val g = ((pixel shr 8) and 0xFF) / 255f
            val b = (pixel and 0xFF) / 255f
            raw[i] = (r * 0.5f + g * 0.35f + b * 0.15f) - 0.5f
        }
        return FaceMatchingPolicy.l2Normalize(raw)
    }

    override fun close() {
        customVectorsByTag.clear()
    }
}

/**
 * Detailed output of a single [FacePipelineRunner] frame pass.
 *
 * Distinguishes between:
 * - [detectedFaces]: all raw faces detected by [FaceDetectorEngine] (`MediaPipeFaceDetectorEngine`),
 * - [qualityFaces]: faces passing size/confidence/sharpness quality checks,
 * - [observations]: embedded faces ready for [KnownPersonTracker],
 * - [embedderMissing]: `true` when at least one face was detected by the face detector,
 *   but [FaceEmbedder.isAvailable] is `false` (so the caller can announce aloud that the
 *   face embedding model is missing rather than failing silently).
 */
data class FacePipelineFrameResult(
    val detectedFaces: List<DetectedFace>,
    val qualityFaces: List<DetectedFace>,
    val observations: List<EmbeddedFaceObservation>,
    val embedderMissing: Boolean
)

/**
 * Throttled coordinator that runs the separate MediaPipe Face Detector pipeline when:
 * 1. Known People is enabled by user consent;
 * 2. Either the primary object detector reports a `PERSON`, registration is actively
 *    capturing, or the periodic close-face check interval ([PERIODIC_FACE_CHECK_INTERVAL_MS])
 *    has elapsed (so close-up faces are detected even when the full-body COCO detector
 *    box is cut off);
 * 3. Runs [FaceDetectorEngine] even if [FaceEmbedder.isAvailable] is `false`, so a missing
 *    embedding model is detected and announced aloud rather than failing silently.
 */
class FacePipelineRunner(
    private val faceDetectorProvider: () -> FaceDetectorEngine?,
    private val faceEmbedderProvider: () -> FaceEmbedder,
    private val minIntervalMs: Long = MIN_FACE_PIPELINE_INTERVAL_MS
) {
    companion object {
        const val MIN_FACE_PIPELINE_INTERVAL_MS = 650L
        const val PERIODIC_FACE_CHECK_INTERVAL_MS = 1_300L
    }

    private var lastRunAtMs = 0L

    fun shouldRun(
        knownPeopleEnabled: Boolean,
        hasPersonDetection: Boolean,
        registrationCapturing: Boolean,
        nowMs: Long
    ): Boolean {
        if (!knownPeopleEnabled) return false
        val interval = when {
            registrationCapturing -> minIntervalMs / 2
            hasPersonDetection -> minIntervalMs
            else -> PERIODIC_FACE_CHECK_INTERVAL_MS
        }
        if (lastRunAtMs != 0L && nowMs - lastRunAtMs < interval) return false
        return true
    }

    /**
     * Runs face detection -> quality filtering -> landmark alignment -> embedding
     * on [frameBitmap] and returns a [FacePipelineFrameResult].
     * Always recycles temporary aligned face crops before returning.
     */
    fun processFrameDetailed(
        frameBitmap: Bitmap,
        includeThumbnails: Boolean,
        nowMs: Long
    ): FacePipelineFrameResult {
        lastRunAtMs = nowMs
        val detector = faceDetectorProvider()
        if (detector == null) {
            Log.w(FACE_TAG, "FaceDetectorEngine is not available")
            return FacePipelineFrameResult(emptyList(), emptyList(), emptyList(), embedderMissing = false)
        }
        val detectedFaces = detector.detectFaces(frameBitmap)
        if (detectedFaces.isEmpty()) {
            return FacePipelineFrameResult(emptyList(), emptyList(), emptyList(), embedderMissing = false)
        }

        val qualityFaces = detectedFaces.filter { FaceMatchingPolicy.isQualitySufficient(it) }
        val embedder = faceEmbedderProvider()
        if (!embedder.isAvailable) {
            Log.w(
                FACE_TAG,
                "Face(s) detected (raw=${detectedFaces.size}, quality=${qualityFaces.size}), " +
                    "but face embedding model is missing (${embedder.modelDescription})"
            )
            return FacePipelineFrameResult(
                detectedFaces = detectedFaces,
                qualityFaces = qualityFaces,
                observations = emptyList(),
                embedderMissing = true
            )
        }

        val observations = mutableListOf<EmbeddedFaceObservation>()
        for (face in qualityFaces) {
            val aligned = FaceAligner.alignFace(frameBitmap, face)
            try {
                val embedding = embedder.embed(aligned)
                if (embedding == null) {
                    Log.w(FACE_TAG, "Embedder returned null embedding for aligned face")
                    continue
                }
                val normalized = FaceMatchingPolicy.l2Normalize(embedding)
                val thumb = if (includeThumbnails) {
                    FaceAligner.encodeThumbnailJpeg(aligned)
                } else {
                    null
                }
                observations += EmbeddedFaceObservation(
                    face = face,
                    embedding = normalized,
                    thumbnailJpeg = thumb
                )
            } finally {
                if (!aligned.isRecycled) {
                    aligned.recycle()
                }
            }
        }
        return FacePipelineFrameResult(
            detectedFaces = detectedFaces,
            qualityFaces = qualityFaces,
            observations = observations,
            embedderMissing = false
        )
    }

    /**
     * Convenience wrapper returning just the embedded observations.
     */
    fun processFrame(
        frameBitmap: Bitmap,
        includeThumbnails: Boolean,
        nowMs: Long
    ): List<EmbeddedFaceObservation> =
        processFrameDetailed(frameBitmap, includeThumbnails, nowMs).observations
}
