package org.drishtimitra.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facedetector.FaceDetector
import org.drishtimitra.app.domain.DetectedFace
import org.drishtimitra.app.domain.EmbeddedFaceObservation
import org.drishtimitra.app.domain.FaceKeypoint
import org.drishtimitra.app.domain.FaceMatchingPolicy
import org.drishtimitra.app.domain.NormalizedBox
import java.io.ByteArrayOutputStream
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Abstraction over on-device face detection + keypoint localization.
 */
interface FaceDetectorEngine : AutoCloseable {
    val modelDescription: String
    fun detectFaces(frameBitmap: Bitmap): List<DetectedFace>
}

/**
 * MediaPipe Tasks Vision [FaceDetector] implementation backed by the bundled
 * Apache-2.0 `blaze_face_short_range.tflite` model.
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
    }

    @Synchronized
    override fun detectFaces(frameBitmap: Bitmap): List<DetectedFace> {
        val w = frameBitmap.width.toFloat()
        val h = frameBitmap.height.toFloat()
        if (w <= 0f || h <= 0f) return emptyList()

        val mpImage = BitmapImageBuilder(frameBitmap).build()
        val result = detector.detect(mpImage)
        val detections = result.detections() ?: return emptyList()

        return detections.mapNotNull { det ->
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
            // Ensure eye1 is visually on the left (smaller X) and eye2 on the right (larger X)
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
                // Standard 112x112 ArcFace/MobileFaceNet canonical eye distance is ~38% of crop width,
                // positioned at ~38% from the top of the 112x112 crop.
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
 * Many popular open pretrained face-embedding weights (e.g. InsightFace / ArcFace /
 * MobileFaceNet / GhostFaceNets / SFace / EdgeFace) are trained on datasets with
 * non-commercial academic restrictions (`MS-Celeb-1M`, `MS1MV2`, `Glint360K`,
 * `WebFace260M`, `CASIA-WebFace`, `VGGFace2`) or carry non-commercial code/weight
 * licenses. Per Step 0 rules:
 * - No unlicensed or non-commercial face-embedding weights are bundled or silently downloaded.
 * - Production defaults to [UnconfiguredCommercialFaceEmbedder] (`isAvailable = false`)
 *   until a commercially licensed `.tflite` model is explicitly selected/approved.
 * - All matching, tracking, registration, encryption, and FAR/FRR evaluation code runs
 *   against this [FaceEmbedder] interface and is tested with [FakeFaceEmbedder].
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
 * Default production [FaceEmbedder] while the Step 0 License Gate awaits selection
 * of a commercially licensed face-embedding model. Never produces fake or placeholder
 * matches in production.
 */
class UnconfiguredCommercialFaceEmbedder : FaceEmbedder {
    override val isAvailable: Boolean = false
    override val embeddingDimension: Int = 128
    override val modelDescription: String =
        "No face-embedding weights bundled (Step 0 License Gate pending commercial model selection)"

    override fun embed(alignedFace112: Bitmap): FloatArray? = null

    override fun close() = Unit
}

/**
 * Test-only and debug-evaluation fake [FaceEmbedder] that computes a deterministic
 * L2-normalized embedding from an image's spatial color/luminance grid or from an
 * explicitly registered test vector table.
 *
 * Never enabled in normal user-facing camera operation unless injected in tests or
 * run inside the debug-only FAR/FRR evaluation harness.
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
 * Throttled coordinator that runs the face pipeline ONLY when:
 * 1. Known People is explicitly enabled by user consent;
 * 2. The primary object detector reports at least one `PERSON` in the current frame;
 * 3. At least [MIN_FACE_PIPELINE_INTERVAL_MS] (650 ms, ~1.5 FPS) has elapsed since
 *    the previous face pipeline run;
 * 4. The face embedder is available.
 */
class FacePipelineRunner(
    private val faceDetectorProvider: () -> FaceDetectorEngine?,
    private val faceEmbedderProvider: () -> FaceEmbedder,
    private val minIntervalMs: Long = MIN_FACE_PIPELINE_INTERVAL_MS
) {
    companion object {
        const val MIN_FACE_PIPELINE_INTERVAL_MS = 650L
    }

    private var lastRunAtMs = 0L

    fun shouldRun(
        knownPeopleEnabled: Boolean,
        hasPersonDetection: Boolean,
        registrationCapturing: Boolean,
        nowMs: Long
    ): Boolean {
        if (!knownPeopleEnabled) return false
        if (!hasPersonDetection && !registrationCapturing) return false
        val embedder = faceEmbedderProvider()
        if (!embedder.isAvailable) return false
        val interval = if (registrationCapturing) minIntervalMs / 2 else minIntervalMs
        if (lastRunAtMs != 0L && nowMs - lastRunAtMs < interval) return false
        return true
    }

    /**
     * Runs face detection -> quality filtering -> landmark alignment -> embedding
     * on [frameBitmap]. Always recycles temporary aligned face crops before returning.
     */
    fun processFrame(
        frameBitmap: Bitmap,
        includeThumbnails: Boolean,
        nowMs: Long
    ): List<EmbeddedFaceObservation> {
        lastRunAtMs = nowMs
        val detector = faceDetectorProvider() ?: return emptyList()
        val embedder = faceEmbedderProvider()
        if (!embedder.isAvailable) return emptyList()

        val detectedFaces = detector.detectFaces(frameBitmap)
        if (detectedFaces.isEmpty()) return emptyList()

        val observations = mutableListOf<EmbeddedFaceObservation>()
        for (face in detectedFaces) {
            if (!FaceMatchingPolicy.isQualitySufficient(face)) continue
            val aligned = FaceAligner.alignFace(frameBitmap, face)
            try {
                val embedding = embedder.embed(aligned) ?: continue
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
        return observations
    }
}
