package org.drishtimitra.app.vision

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.provider.OpenableColumns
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
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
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
 * Curated on-device LiteRT face-embedding models that users can download via system browser
 * (zero `INTERNET` permission in the APK) and import via Android's document picker.
 */
enum class FaceModelChoice(
    val id: String,
    val filename: String,
    val displayNameEn: String,
    val displayNameHi: String,
    val shortDescriptionEn: String,
    val shortDescriptionHi: String,
    val downloadUrl: String,
    val approximateSizeMb: Int,
    val expectedInputSizePx: Int,
    val expectedEmbeddingDim: Int
) {
    FACENET_512(
        id = "facenet_512",
        filename = "facenet.tflite",
        displayNameEn = "FaceNet (High Accuracy · ~94 MB)",
        displayNameHi = "FaceNet (उच्च सटीकता · ~94 MB)",
        shortDescriptionEn = "FaceNet · 160x160 RGB · High accuracy (~94 MB · Hugging Face)",
        shortDescriptionHi = "FaceNet · 160x160 RGB · उच्च सटीकता (~94 MB · Hugging Face)",
        downloadUrl = "https://huggingface.co/spaces/projectimx/Face_embedding/resolve/main/facenet.tflite",
        approximateSizeMb = 94,
        expectedInputSizePx = 160,
        expectedEmbeddingDim = 512
    ),
    MOBILEFACENET(
        id = "mobilefacenet",
        filename = "mobilefacenet.tflite",
        displayNameEn = "MobileFaceNet (Fast · ~5 MB)",
        displayNameHi = "MobileFaceNet (तेज़ · ~5 MB)",
        shortDescriptionEn = "MobileFaceNet · 112x112 RGB · Fast & compact (~5 MB)",
        shortDescriptionHi = "MobileFaceNet · 112x112 RGB · तेज़ व हल्का (~5 MB)",
        downloadUrl = "https://raw.githubusercontent.com/MCarlomagno/FaceRecognitionAuth/master/assets/mobilefacenet.tflite",
        approximateSizeMb = 5,
        expectedInputSizePx = 112,
        expectedEmbeddingDim = 192
    );

    fun next(): FaceModelChoice = if (this == FACENET_512) MOBILEFACENET else FACENET_512

    companion object {
        fun fromId(id: String?): FaceModelChoice? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }

        fun fromFilename(filename: String?): FaceModelChoice? {
            if (filename.isNullOrBlank()) return null
            val lower = filename.lowercase()
            return when {
                lower.contains("mobilefacenet") || lower.contains("mobile_face") -> MOBILEFACENET
                lower.contains("facenet_512") || lower.contains("facenet-512") || lower.contains("facenet") -> FACENET_512
                else -> null
            }
        }
    }
}

/**
 * Manages local storage, `TFL3` flatbuffer validation, and zero-permission
 * document-picker import for user-selected `.tflite` face-recognition models.
 */
class FaceModelStore(
    private val modelsDir: File,
    private val fallbackModelsDir: File? = null,
    private val legacyModelsDirs: List<File> = emptyList(),
    private val contentResolverProvider: (() -> ContentResolver)? = null
) {

    constructor(context: Context) : this(
        modelsDir = context.getExternalFilesDir(FACE_MODELS_DIR_NAME)
            ?: File(context.filesDir, FACE_MODELS_DIR_NAME),
        fallbackModelsDir = File(context.filesDir, FACE_MODELS_DIR_NAME),
        legacyModelsDirs = listOfNotNull(
            File(context.filesDir, LEGACY_MODELS_DIR_NAME),
            context.getExternalFilesDir(LEGACY_MODELS_DIR_NAME)
        ),
        contentResolverProvider = { context.applicationContext.contentResolver }
    )

    companion object {
        const val FACE_MODELS_DIR_NAME = "face_models"
        const val LEGACY_MODELS_DIR_NAME = "models"
        const val LEGACY_MODEL_FILENAME = "face_embedder.tflite"
        const val FACENET_512_ALIAS_FILENAME = "facenet_512.tflite"
        const val PART_SUFFIX = ".part"
        const val MIN_VALID_MODEL_BYTES = 100_000L

        fun isValidTfliteMagic(bytes: ByteArray, length: Int = bytes.size): Boolean =
            length >= 8 &&
                bytes[4] == 'T'.code.toByte() &&
                bytes[5] == 'F'.code.toByte() &&
                bytes[6] == 'L'.code.toByte() &&
                bytes[7] == '3'.code.toByte()

        fun isValidTfliteFile(file: File, minBytes: Long = MIN_VALID_MODEL_BYTES): Boolean {
            if (!file.isFile || file.length() < minBytes.coerceAtLeast(8L)) return false
            return try {
                val header = ByteArray(8)
                FileInputStream(file).use { input ->
                    var offset = 0
                    while (offset < 8) {
                        val read = input.read(header, offset, 8 - offset)
                        if (read <= 0) break
                        offset += read
                    }
                    offset == 8 && isValidTfliteMagic(header, 8)
                }
            } catch (_: Throwable) {
                false
            }
        }
    }

    @Volatile
    var preferredChoice: FaceModelChoice = FaceModelChoice.FACENET_512

    init {
        if (!modelsDir.exists()) {
            modelsDir.mkdirs()
        }
        if (fallbackModelsDir != null && !fallbackModelsDir.exists()) {
            fallbackModelsDir.mkdirs()
        }
    }

    fun candidateDirectories(): List<File> =
        listOfNotNull(modelsDir, fallbackModelsDir).distinctBy { it.absolutePath }

    fun modelFileFor(choice: FaceModelChoice): File = File(modelsDir, choice.filename)

    fun searchedPathsDescription(choice: FaceModelChoice = preferredChoice): String =
        candidateDirectories().joinToString(" | ") { File(it, choice.filename).absolutePath }

    fun resolveInstalledModelFile(
        choice: FaceModelChoice? = preferredChoice,
        minBytes: Long = MIN_VALID_MODEL_BYTES
    ): File? {
        val dirs = candidateDirectories()
        val orderedFilenames = buildList {
            if (choice != null) add(choice.filename)
            add(FACENET_512_ALIAS_FILENAME)
            add(FaceModelChoice.FACENET_512.filename)
            add(FaceModelChoice.MOBILEFACENET.filename)
            add(LEGACY_MODEL_FILENAME)
        }.distinct()

        for (name in orderedFilenames) {
            for (dir in dirs) {
                val candidate = File(dir, name)
                if (isValidTfliteFile(candidate, minBytes)) {
                    return candidate
                }
            }
        }
        for (dir in dirs) {
            val anyValid = dir.listFiles()?.firstOrNull { file ->
                file.name.endsWith(".tflite", ignoreCase = true) &&
                    !file.name.endsWith(PART_SUFFIX) &&
                    isValidTfliteFile(file, minBytes)
            }
            if (anyValid != null) return anyValid
        }
        for (legacyDir in legacyModelsDirs.distinctBy { it.absolutePath }) {
            for (name in orderedFilenames) {
                val candidate = File(legacyDir, name)
                if (isValidTfliteFile(candidate, minBytes)) {
                    return candidate
                }
            }
        }
        return null
    }

    fun isModelInstalled(minBytes: Long = MIN_VALID_MODEL_BYTES): Boolean =
        resolveInstalledModelFile(preferredChoice, minBytes) != null

    fun isSpecificModelInstalled(
        choice: FaceModelChoice,
        minBytes: Long = MIN_VALID_MODEL_BYTES
    ): Boolean =
        candidateDirectories().any { dir ->
            isValidTfliteFile(File(dir, choice.filename), minBytes)
        }

    fun importFromStream(
        input: InputStream,
        targetFilename: String = preferredChoice.filename,
        minValidBytes: Long = MIN_VALID_MODEL_BYTES,
        onProgress: (Long) -> Unit = {}
    ): Result<File> {
        val safeName = sanitizeFilename(targetFilename)
        val finalFile = File(modelsDir, safeName)
        val partFile = File(modelsDir, "$safeName$PART_SUFFIX")
        return try {
            if (!modelsDir.exists()) modelsDir.mkdirs()
            if (partFile.exists()) partFile.delete()
            var copied = 0L
            val header = ByteArray(8)
            var headerLen = 0
            val buffer = ByteArray(64 * 1024)
            FileOutputStream(partFile).use { out ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    if (headerLen < 8) {
                        val take = min(8 - headerLen, read)
                        System.arraycopy(buffer, 0, header, headerLen, take)
                        headerLen += take
                    }
                    out.write(buffer, 0, read)
                    copied += read
                    onProgress(copied)
                }
                out.fd.sync()
            }
            if (!isValidTfliteMagic(header, headerLen)) {
                partFile.delete()
                return Result.failure(
                    IllegalArgumentException("Not a valid TFLite file (missing TFL3 header; select .tflite binary)")
                )
            }
            if (copied < minValidBytes) {
                partFile.delete()
                return Result.failure(
                    IllegalStateException("Imported face model appears truncated ($copied bytes < $minValidBytes)")
                )
            }
            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            Result.success(finalFile)
        } catch (t: Throwable) {
            partFile.delete()
            Result.failure(t)
        }
    }

    fun importFromUri(
        uri: Uri,
        targetChoice: FaceModelChoice = preferredChoice,
        minValidBytes: Long = MIN_VALID_MODEL_BYTES,
        onProgress: (Long) -> Unit = {}
    ): Result<File> {
        val resolver = contentResolverProvider?.invoke()
            ?: return Result.failure(IllegalStateException("ContentResolver not available"))
        val pickedName = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()

        val matchedChoice = FaceModelChoice.fromFilename(pickedName)
        val resolvedFilename = when {
            matchedChoice != null -> matchedChoice.filename
            !pickedName.isNullOrBlank() && pickedName.lowercase().endsWith(".tflite") ->
                sanitizeFilename(pickedName)
            else -> targetChoice.filename
        }

        return try {
            val stream = resolver.openInputStream(uri)
                ?: return Result.failure(IllegalStateException("Unable to open selected document"))
            stream.use { input ->
                importFromStream(
                    input = input,
                    targetFilename = resolvedFilename,
                    minValidBytes = minValidBytes,
                    onProgress = onProgress
                )
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun deleteInstalledModels(choice: FaceModelChoice? = null): Int {
        var deleted = 0
        for (dir in candidateDirectories() + legacyModelsDirs.distinctBy { it.absolutePath }) {
            val targets = if (choice != null) {
                listOf(File(dir, choice.filename), File(dir, "${choice.filename}$PART_SUFFIX"))
            } else if (dir in legacyModelsDirs) {
                listOf(
                    File(dir, FaceModelChoice.FACENET_512.filename),
                    File(dir, FaceModelChoice.MOBILEFACENET.filename),
                    File(dir, LEGACY_MODEL_FILENAME)
                )
            } else {
                dir.listFiles()?.filter {
                    it.isFile && (it.name.endsWith(".tflite", ignoreCase = true) ||
                        it.name.endsWith(".tflite$PART_SUFFIX", ignoreCase = true))
                }.orEmpty()
            }
            for (file in targets) {
                if (file.exists() && file.delete()) {
                    deleted++
                }
            }
        }
        return deleted
    }

    private fun sanitizeFilename(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        val clean = base.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return when {
            clean.isBlank() -> preferredChoice.filename
            clean.lowercase().endsWith(".tflite") -> clean
            else -> "$clean.tflite"
        }
    }
}

/**
 * Abstraction for the face-embedding model (`112x112` or `160x160` aligned face -> L2-normalized vector).
 *
 * Privacy & license compliance:
 * - No unlicensed or non-commercial face-embedding weights are bundled inside the APK.
 * - Users can download curated `.tflite` models (`FaceNet-512` or `MobileFaceNet`) in the
 *   system browser after reading the consent notice and import them via Android's document picker.
 * - [LiteRtFaceEmbedder] runs standard `.tflite` models directly via LiteRT `Interpreter`;
 *   [MediaPipeFaceEmbedder] handles `.tflite` files bundled with MediaPipe Vision metadata;
 *   otherwise [UnconfiguredCommercialFaceEmbedder] (`isAvailable = false`) announces aloud that
 *   the face embedding model is missing rather than failing silently.
 */
interface FaceEmbedder : AutoCloseable {
    val isAvailable: Boolean
    val embeddingDimension: Int
    val modelDescription: String
    val inputImageSize: Int
        get() = FaceAligner.ALIGNED_SIZE_PX

    /**
     * Computes an L2-normalized face embedding from an aligned face [Bitmap],
     * or returns `null` if no embedding model is installed.
     */
    fun embed(alignedFace112: Bitmap): FloatArray?
}

/**
 * Standard Google AI Edge LiteRT (`org.tensorflow.lite.Interpreter`) face-embedding runner
 * supporting `facenet_512.tflite` (`[1, 160, 160, 3]` -> 512-dim),
 * `mobilefacenet.tflite` (`[1, 112, 112, 3]` -> 128/192-dim), NHWC or NCHW inputs,
 * and `FLOAT32` / `UINT8` / `INT8` tensors inspected dynamically at load time.
 */
class LiteRtFaceEmbedder(
    private val modelFile: File
) : FaceEmbedder {

    private val interpreter: Interpreter
    private val inputHeight: Int
    private val inputWidth: Int
    private val isNchwInput: Boolean
    private val inputDataType: DataType
    private val inputByteBuffer: ByteBuffer
    private val pixelBuffer: IntArray

    override val embeddingDimension: Int
    override val inputImageSize: Int
    override val isAvailable: Boolean = true
    override val modelDescription: String

    init {
        val modelBuffer = loadModelBuffer(modelFile)
        val options = Interpreter.Options().apply {
            setNumThreads(4)
        }
        val created = Interpreter(modelBuffer, options)
        try {
            val inTensor = created.getInputTensor(0)
            val inShape = inTensor.shape()
            require(inShape.size == 4) {
                "Expected 4D input tensor for face embedder, got ${inShape.contentToString()}"
            }
            isNchwInput = inShape[1] == 3 && inShape[3] != 3
            val channels: Int
            if (isNchwInput) {
                channels = inShape[1]
                inputHeight = inShape[2]
                inputWidth = inShape[3]
            } else {
                inputHeight = inShape[1]
                inputWidth = inShape[2]
                channels = inShape[3]
            }
            require(channels == 3 && inputHeight in 32..512 && inputWidth in 32..512) {
                "Unsupported face embedder input shape: ${inShape.contentToString()}"
            }
            inputDataType = inTensor.dataType()
            require(
                inputDataType == DataType.FLOAT32 ||
                    inputDataType == DataType.UINT8 ||
                    inputDataType == DataType.INT8
            ) {
                "Unsupported face embedder input dtype: $inputDataType"
            }

            val outTensor = created.getOutputTensor(0)
            val outShape = outTensor.shape()
            require(outShape.isNotEmpty() && outShape.last() >= 16) {
                "Unsupported face embedder output shape: ${outShape.contentToString()}"
            }
            embeddingDimension = outShape.last()
            inputImageSize = max(inputHeight, inputWidth).coerceAtLeast(FaceAligner.ALIGNED_SIZE_PX)

            val bytesPerChannel = if (inputDataType == DataType.FLOAT32) 4 else 1
            inputByteBuffer = ByteBuffer
                .allocateDirect(1 * inputHeight * inputWidth * 3 * bytesPerChannel)
                .order(ByteOrder.nativeOrder())
            pixelBuffer = IntArray(inputHeight * inputWidth)
            interpreter = created

            val friendlyName = FaceModelChoice.fromFilename(modelFile.name)?.filename ?: modelFile.name
            modelDescription = "LiteRT $friendlyName (${inputWidth}x${inputHeight}, dim=$embeddingDimension)"
            Log.i(FACE_TAG, "Initialized $modelDescription from ${modelFile.absolutePath}")
        } catch (t: Throwable) {
            try {
                created.close()
            } catch (_: Throwable) {
            }
            throw t
        }
    }

    private fun loadModelBuffer(file: File): ByteBuffer {
        try {
            FileInputStream(file).use { stream ->
                val channel = stream.channel
                val mapped: MappedByteBuffer = channel.map(FileChannel.MapMode.READ_ONLY, 0L, file.length())
                return mapped
            }
        } catch (_: Throwable) {
            val bytes = file.readBytes()
            return ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply {
                put(bytes)
                rewind()
            }
        }
    }

    @Synchronized
    override fun embed(alignedFace112: Bitmap): FloatArray? {
        if (alignedFace112.isRecycled || alignedFace112.width <= 0 || alignedFace112.height <= 0) {
            return null
        }
        val resized = if (alignedFace112.width != inputWidth || alignedFace112.height != inputHeight) {
            Bitmap.createScaledBitmap(alignedFace112, inputWidth, inputHeight, true)
        } else {
            alignedFace112
        }
        return try {
            resized.getPixels(pixelBuffer, 0, inputWidth, 0, 0, inputWidth, inputHeight)
            fillInputBuffer()
            val output = Array(1) { FloatArray(embeddingDimension) }
            interpreter.run(inputByteBuffer, output)
            val raw = output[0]
            if (raw.any { it.isNaN() || it.isInfinite() }) return null
            val normSq = raw.sumOf { (it * it).toDouble() }
            if (normSq <= 1e-12) return null
            FaceMatchingPolicy.l2Normalize(raw)
        } catch (t: Throwable) {
            Log.e(FACE_TAG, "LiteRT face embedding inference failed", t)
            null
        } finally {
            if (resized !== alignedFace112 && !resized.isRecycled) {
                resized.recycle()
            }
        }
    }

    private fun fillInputBuffer() {
        inputByteBuffer.rewind()
        val count = inputHeight * inputWidth
        if (isNchwInput) {
            when (inputDataType) {
                DataType.FLOAT32 -> {
                    for (c in 0 until 3) {
                        val shift = when (c) {
                            0 -> 16
                            1 -> 8
                            else -> 0
                        }
                        for (i in 0 until count) {
                            val ch = (pixelBuffer[i] shr shift) and 0xFF
                            inputByteBuffer.putFloat((ch - 127.5f) / 128.0f)
                        }
                    }
                }
                DataType.UINT8 -> {
                    for (c in 0 until 3) {
                        val shift = when (c) {
                            0 -> 16
                            1 -> 8
                            else -> 0
                        }
                        for (i in 0 until count) {
                            inputByteBuffer.put(((pixelBuffer[i] shr shift) and 0xFF).toByte())
                        }
                    }
                }
                else -> {
                    for (c in 0 until 3) {
                        val shift = when (c) {
                            0 -> 16
                            1 -> 8
                            else -> 0
                        }
                        for (i in 0 until count) {
                            inputByteBuffer.put((((pixelBuffer[i] shr shift) and 0xFF) - 128).toByte())
                        }
                    }
                }
            }
        } else {
            when (inputDataType) {
                DataType.FLOAT32 -> {
                    for (i in 0 until count) {
                        val p = pixelBuffer[i]
                        inputByteBuffer.putFloat((((p shr 16) and 0xFF) - 127.5f) / 128.0f)
                        inputByteBuffer.putFloat((((p shr 8) and 0xFF) - 127.5f) / 128.0f)
                        inputByteBuffer.putFloat(((p and 0xFF) - 127.5f) / 128.0f)
                    }
                }
                DataType.UINT8 -> {
                    for (i in 0 until count) {
                        val p = pixelBuffer[i]
                        inputByteBuffer.put(((p shr 16) and 0xFF).toByte())
                        inputByteBuffer.put(((p shr 8) and 0xFF).toByte())
                        inputByteBuffer.put((p and 0xFF).toByte())
                    }
                }
                else -> {
                    for (i in 0 until count) {
                        val p = pixelBuffer[i]
                        inputByteBuffer.put((((p shr 16) and 0xFF) - 128).toByte())
                        inputByteBuffer.put((((p shr 8) and 0xFF) - 128).toByte())
                        inputByteBuffer.put(((p and 0xFF) - 128).toByte())
                    }
                }
            }
        }
        inputByteBuffer.rewind()
    }

    @Synchronized
    override fun close() {
        try {
            interpreter.close()
        } catch (_: Throwable) {
        }
    }
}

/**
 * MediaPipe Tasks Vision [ImageEmbedder] wrapper (`com.google.mediapipe:tasks-vision:0.10.35`)
 * that loads a `.tflite` face-embedding model packaged with MediaPipe Vision metadata.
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

        fun createOrFallback(
            context: Context,
            preferredChoice: FaceModelChoice = FaceModelChoice.FACENET_512
        ): FaceEmbedder {
            val store = FaceModelStore(context).apply { this.preferredChoice = preferredChoice }
            val existing = store.resolveInstalledModelFile(preferredChoice)
                ?: candidateModelFiles(context).firstOrNull { FaceModelStore.isValidTfliteFile(it) }
            if (existing == null) {
                Log.i(
                    FACE_TAG,
                    "No face model found at ${store.searchedPathsDescription(preferredChoice)}; using UnconfiguredCommercialFaceEmbedder"
                )
                return UnconfiguredCommercialFaceEmbedder()
            }
            try {
                return LiteRtFaceEmbedder(existing)
            } catch (t: Throwable) {
                Log.w(FACE_TAG, "LiteRtFaceEmbedder failed for ${existing.name}; trying MediaPipe ImageEmbedder", t)
            }
            return try {
                MediaPipeFaceEmbedder(context, existing).also {
                    Log.i(FACE_TAG, "Loaded face embedding model via MediaPipe from ${existing.absolutePath}")
                }
            } catch (t: Throwable) {
                Log.e(FACE_TAG, "Failed to load face embedding model from ${existing.absolutePath}", t)
                UnconfiguredCommercialFaceEmbedder()
            }
        }
    }

    private val imageEmbedder: ImageEmbedder
    @Volatile
    private var detectedDim: Int = 128

    init {
        val bytes = modelFile.readBytes()
        val directBuffer = ByteBuffer.allocateDirect(bytes.size).apply {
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
 * Default production [FaceEmbedder] while no `.tflite` face recognition model has been
 * downloaded/imported yet. Never produces fake or placeholder matches in production.
 */
class UnconfiguredCommercialFaceEmbedder : FaceEmbedder {
    override val isAvailable: Boolean = false
    override val embeddingDimension: Int = 512
    override val modelDescription: String =
        "Missing face model (download FaceNet-512 / MobileFaceNet in Settings)"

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
            val aligned = FaceAligner.alignFace(
                frameBitmap = frameBitmap,
                face = face,
                outputSize = embedder.inputImageSize
            )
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
