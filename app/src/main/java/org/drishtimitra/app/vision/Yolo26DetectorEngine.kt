package org.drishtimitra.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import org.drishtimitra.app.domain.DepthSample
import org.drishtimitra.app.domain.DetectedObject
import org.drishtimitra.app.domain.DetectionPolicy
import org.drishtimitra.app.domain.ObjectKind
import org.drishtimitra.app.domain.PixelBox
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Runtime tensor layout inspected from the loaded YOLO26n `.tflite` LiteRT model.
 *
 * Rather than hardcoding input/output shapes, [Yolo26DetectorEngine] queries
 * `interpreter.getInputTensor(0).shape()` and `interpreter.getOutputTensor(0).shape()`
 * at runtime.
 */
data class YoloTensorLayout(
    val inputShape: IntArray,
    val outputShape: IntArray,
    val isNchwInput: Boolean,
    val inputHeight: Int,
    val inputWidth: Int,
    val channels: Int,
    val outputFormat: OutputFormat
) {
    enum class OutputFormat {
        /**
         * YOLO26 end-to-end (one-to-one head) format: `[1, N, 6]` where each row is
         * `[x1, y1, x2, y2, confidence, class_id]`. Does not require external NMS.
         */
        END_TO_END_N_6,

        /**
         * Dense anchor/grid format `[1, 4 + numClasses, numAnchors]` (e.g. `[1, 84, 8400]`)
         * where rows 0..3 are `[cx, cy, w, h]` and rows 4..(4+nc-1) are class scores.
         * Requires class-aware Non-Maximum Suppression (NMS).
         */
        DENSE_CHANNELS_FIRST,

        /**
         * Transposed dense anchor/grid format `[1, numAnchors, 4 + numClasses]`
         * (e.g. `[1, 8400, 84]`). Requires class-aware Non-Maximum Suppression (NMS).
         */
        DENSE_ANCHORS_FIRST
    }

    val requiresNms: Boolean
        get() = outputFormat != OutputFormat.END_TO_END_N_6

    companion object {
        /**
         * Inspects actual runtime input and output tensor shapes from the `.tflite` model.
         */
        fun inspect(inputShape: IntArray, outputShape: IntArray): YoloTensorLayout {
            require(inputShape.size == 4) {
                "Expected 4D input tensor for YOLO26n, got shape=${inputShape.contentToString()}"
            }
            // Detect NCHW [1, 3, H, W] vs NHWC [1, H, W, 3]
            val isNchw = inputShape[1] == 3 && inputShape[3] != 3
            val channels: Int
            val height: Int
            val width: Int
            if (isNchw) {
                channels = inputShape[1]
                height = inputShape[2]
                width = inputShape[3]
            } else {
                height = inputShape[1]
                width = inputShape[2]
                channels = inputShape[3]
            }

            require(outputShape.size == 3) {
                "Expected 3D output tensor for YOLO26n, got shape=${outputShape.contentToString()}"
            }
            val dim1 = outputShape[1]
            val dim2 = outputShape[2]
            val isStandardCocoChannels1 = (dim1 == 84 || dim1 == 85) && dim2 != 84 && dim2 != 85
            val isStandardCocoChannels2 = (dim2 == 84 || dim2 == 85) && dim1 != 84 && dim1 != 85
            val outputFormat = when {
                dim2 == 6 -> OutputFormat.END_TO_END_N_6
                isStandardCocoChannels1 -> OutputFormat.DENSE_CHANNELS_FIRST
                isStandardCocoChannels2 -> OutputFormat.DENSE_ANCHORS_FIRST
                dim1 in 5..256 && dim2 > dim1 -> OutputFormat.DENSE_CHANNELS_FIRST
                dim2 in 5..256 && dim1 > dim2 -> OutputFormat.DENSE_ANCHORS_FIRST
                else -> throw IllegalArgumentException(
                    "Unsupported YOLO output tensor shape: ${outputShape.contentToString()}"
                )
            }

            return YoloTensorLayout(
                inputShape = inputShape.clone(),
                outputShape = outputShape.clone(),
                isNchwInput = isNchw,
                inputHeight = height,
                inputWidth = width,
                channels = channels,
                outputFormat = outputFormat
            )
        }
    }
}

/**
 * Parameters of letterbox preprocessing applied to preserve aspect ratio when
 * fitting a source frame (`srcWidth x srcHeight`) into the model's `targetWidth x targetHeight`.
 */
data class LetterboxTransform(
    val srcWidth: Int,
    val srcHeight: Int,
    val targetWidth: Int,
    val targetHeight: Int,
    val scale: Float,
    val padLeft: Float,
    val padTop: Float,
    val scaledWidth: Int,
    val scaledHeight: Int
) {
    /**
     * Maps a bounding box from model input space (`[0, targetWidth] x [0, targetHeight]`,
     * or normalized `[0, 1]`) back to original source frame pixel coordinates.
     */
    fun mapToSourcePixels(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        coordinatesAreNormalized: Boolean
    ): PixelBox {
        val inX1 = if (coordinatesAreNormalized) x1 * targetWidth else x1
        val inY1 = if (coordinatesAreNormalized) y1 * targetHeight else y1
        val inX2 = if (coordinatesAreNormalized) x2 * targetWidth else x2
        val inY2 = if (coordinatesAreNormalized) y2 * targetHeight else y2

        val invScale = if (scale > 0f) 1f / scale else 1f
        val left = ((inX1 - padLeft) * invScale).coerceIn(0f, srcWidth.toFloat())
        val top = ((inY1 - padTop) * invScale).coerceIn(0f, srcHeight.toFloat())
        val right = ((inX2 - padLeft) * invScale).coerceIn(0f, srcWidth.toFloat())
        val bottom = ((inY2 - padTop) * invScale).coerceIn(0f, srcHeight.toFloat())
        return PixelBox(left, top, right, bottom)
    }

    companion object {
        fun compute(
            srcWidth: Int,
            srcHeight: Int,
            targetWidth: Int,
            targetHeight: Int
        ): LetterboxTransform {
            val scale = min(
                targetWidth.toFloat() / max(1, srcWidth).toFloat(),
                targetHeight.toFloat() / max(1, srcHeight).toFloat()
            )
            val scaledW = max(1, (srcWidth * scale).roundToInt())
            val scaledH = max(1, (srcHeight * scale).roundToInt())
            val padLeft = (targetWidth - scaledW) * 0.5f
            val padTop = (targetHeight - scaledH) * 0.5f
            return LetterboxTransform(
                srcWidth = srcWidth,
                srcHeight = srcHeight,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
                scale = scale,
                padLeft = padLeft,
                padTop = padTop,
                scaledWidth = scaledW,
                scaledHeight = scaledH
            )
        }
    }
}

/**
 * Intermediate raw YOLO candidate in letterboxed input tensor coordinates before
 * un-letterboxing and [DetectionPolicy] spatial mapping.
 */
data class RawYoloCandidate(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val confidence: Float,
    val classId: Int,
    val kind: ObjectKind
)

/**
 * Pure Kotlin post-processor for YOLO26n output buffers.
 *
 * - Inspects whether coordinates are normalized `[0, 1]` or in pixel space `[0, inputWidth]`.
 * - For end-to-end `[1, N, 6]` output (`[x1, y1, x2, y2, conf, class_id]`), decodes
 *   detections directly without redundant NMS.
 * - For dense anchor output (`[1, 4+C, A]` or `[1, A, 4+C]`), decodes `[cx, cy, w, h]`
 *   and applies class-aware Non-Maximum Suppression (NMS).
 */
object YoloPostProcessor {

    const val DEFAULT_NMS_IOU_THRESHOLD = 0.45f
    private const val LETTERBOX_PAD_VALUE = 114

    /**
     * Renders [source] into a letterboxed [Bitmap] of size `transform.targetWidth x transform.targetHeight`
     * padded with Ultralytics' standard grey `rgb(114, 114, 114)`, and writes normalized `[0, 1]`
     * RGB floats into [outBuffer] in either NCHW (`[1, 3, H, W]`) or NHWC (`[1, H, W, 3]`) order
     * according to [layout].
     */
    fun preprocessLetterboxToFloatBuffer(
        source: Bitmap,
        layout: YoloTensorLayout,
        outBuffer: ByteBuffer,
        pixelScratch: IntArray? = null
    ): LetterboxTransform {
        val targetW = layout.inputWidth
        val targetH = layout.inputHeight
        val transform = LetterboxTransform.compute(
            srcWidth = source.width,
            srcHeight = source.height,
            targetWidth = targetW,
            targetHeight = targetH
        )

        val numPixels = targetW * targetH
        val pixels = if (pixelScratch != null && pixelScratch.size >= numPixels) {
            pixelScratch
        } else {
            IntArray(numPixels)
        }
        val padColor = Color.rgb(LETTERBOX_PAD_VALUE, LETTERBOX_PAD_VALUE, LETTERBOX_PAD_VALUE)
        pixels.fill(padColor)

        val scaledW = transform.scaledWidth.coerceIn(1, targetW)
        val scaledH = transform.scaledHeight.coerceIn(1, targetH)
        val scaledBitmap = if (source.width == scaledW && source.height == scaledH) {
            source
        } else {
            Bitmap.createScaledBitmap(source, scaledW, scaledH, true)
        }
        try {
            val scaledPixels = IntArray(scaledW * scaledH)
            scaledBitmap.getPixels(scaledPixels, 0, scaledW, 0, 0, scaledW, scaledH)
            val padLeftInt = transform.padLeft.roundToInt().coerceIn(0, targetW - scaledW)
            val padTopInt = transform.padTop.roundToInt().coerceIn(0, targetH - scaledH)
            for (row in 0 until scaledH) {
                val srcRowOffset = row * scaledW
                val dstRowOffset = (padTopInt + row) * targetW + padLeftInt
                System.arraycopy(scaledPixels, srcRowOffset, pixels, dstRowOffset, scaledW)
            }
        } finally {
            if (scaledBitmap !== source && !scaledBitmap.isRecycled) {
                scaledBitmap.recycle()
            }
        }

        outBuffer.clear()
        val floatBuf = outBuffer.asFloatBuffer()
        val inv255 = 1.0f / 255.0f

        if (layout.isNchwInput) {
            // Planar NCHW: all R, then all G, then all B
            for (i in 0 until numPixels) {
                val c = pixels[i]
                floatBuf.put(((c shr 16) and 0xFF) * inv255)
            }
            for (i in 0 until numPixels) {
                val c = pixels[i]
                floatBuf.put(((c shr 8) and 0xFF) * inv255)
            }
            for (i in 0 until numPixels) {
                val c = pixels[i]
                floatBuf.put((c and 0xFF) * inv255)
            }
        } else {
            // Interleaved NHWC: R, G, B per pixel
            for (i in 0 until numPixels) {
                val c = pixels[i]
                floatBuf.put(((c shr 16) and 0xFF) * inv255)
                floatBuf.put(((c shr 8) and 0xFF) * inv255)
                floatBuf.put((c and 0xFF) * inv255)
            }
        }
        outBuffer.rewind()
        return transform
    }

    /**
     * Parses the raw float output tensor according to the runtime-inspected [layout],
     * applies NMS only if [YoloTensorLayout.requiresNms] is true, and un-letterboxes
     * surviving indoor detections into the original camera frame coordinates.
     */
    fun decodeOutput(
        outputFloats: FloatArray,
        layout: YoloTensorLayout,
        transform: LetterboxTransform,
        scoreThreshold: Float,
        maxResults: Int,
        nmsIouThreshold: Float = DEFAULT_NMS_IOU_THRESHOLD
    ): List<Pair<RawYoloCandidate, PixelBox>> {
        val rawCandidates: List<RawYoloCandidate> = when (layout.outputFormat) {
            YoloTensorLayout.OutputFormat.END_TO_END_N_6 -> {
                decodeEndToEndN6(
                    outputFloats = outputFloats,
                    numDetections = layout.outputShape[1],
                    scoreThreshold = scoreThreshold
                )
            }
            YoloTensorLayout.OutputFormat.DENSE_CHANNELS_FIRST -> {
                val candidates = decodeDenseChannelsFirst(
                    outputFloats = outputFloats,
                    numChannels = layout.outputShape[1],
                    numAnchors = layout.outputShape[2],
                    scoreThreshold = scoreThreshold
                )
                applyClassAwareNms(candidates, nmsIouThreshold)
            }
            YoloTensorLayout.OutputFormat.DENSE_ANCHORS_FIRST -> {
                val candidates = decodeDenseAnchorsFirst(
                    outputFloats = outputFloats,
                    numAnchors = layout.outputShape[1],
                    numChannels = layout.outputShape[2],
                    scoreThreshold = scoreThreshold
                )
                applyClassAwareNms(candidates, nmsIouThreshold)
            }
        }

        if (rawCandidates.isEmpty()) return emptyList()

        // Detect whether the model output coordinates are normalized [0, 1] or in input pixel space [0, W/H].
        val maxCoord = rawCandidates.maxOf { max(max(it.x1, it.x2), max(it.y1, it.y2)) }
        val coordinatesAreNormalized = maxCoord <= 1.5f

        return rawCandidates
            .sortedByDescending { it.confidence }
            .take(maxResults)
            .map { candidate ->
                val pixelBox = transform.mapToSourcePixels(
                    x1 = candidate.x1,
                    y1 = candidate.y1,
                    x2 = candidate.x2,
                    y2 = candidate.y2,
                    coordinatesAreNormalized = coordinatesAreNormalized
                )
                candidate to pixelBox
            }
    }

    private fun decodeEndToEndN6(
        outputFloats: FloatArray,
        numDetections: Int,
        scoreThreshold: Float
    ): List<RawYoloCandidate> {
        val results = mutableListOf<RawYoloCandidate>()
        val limit = min(numDetections, outputFloats.size / 6)
        for (i in 0 until limit) {
            val base = i * 6
            val conf = outputFloats[base + 4]
            if (conf < scoreThreshold || !conf.isFinite()) continue
            val classIdFloat = outputFloats[base + 5]
            if (!classIdFloat.isFinite()) continue
            val classId = classIdFloat.roundToInt()
            val kind = ObjectKind.fromCocoClassId(classId) ?: continue

            val x1 = outputFloats[base]
            val y1 = outputFloats[base + 1]
            val x2 = outputFloats[base + 2]
            val y2 = outputFloats[base + 3]
            if (!x1.isFinite() || !y1.isFinite() || !x2.isFinite() || !y2.isFinite()) continue
            if (x2 <= x1 || y2 <= y1) continue

            results += RawYoloCandidate(
                x1 = x1,
                y1 = y1,
                x2 = x2,
                y2 = y2,
                confidence = conf,
                classId = classId,
                kind = kind
            )
        }
        return results
    }

    private fun decodeDenseChannelsFirst(
        outputFloats: FloatArray,
        numChannels: Int,
        numAnchors: Int,
        scoreThreshold: Float
    ): List<RawYoloCandidate> {
        val numClasses = numChannels - 4
        if (numClasses <= 0 || outputFloats.size < numChannels * numAnchors) return emptyList()
        val results = mutableListOf<RawYoloCandidate>()

        for (a in 0 until numAnchors) {
            var bestClass = -1
            var bestScore = scoreThreshold
            for (c in 0 until numClasses) {
                // Only consider COCO class IDs in our spoken indoor vocabulary
                if (ObjectKind.fromCocoClassId(c) == null) continue
                val score = outputFloats[(4 + c) * numAnchors + a]
                if (score >= bestScore && score.isFinite()) {
                    bestScore = score
                    bestClass = c
                }
            }
            if (bestClass < 0) continue
            val kind = ObjectKind.fromCocoClassId(bestClass) ?: continue

            val cx = outputFloats[0 * numAnchors + a]
            val cy = outputFloats[1 * numAnchors + a]
            val w = outputFloats[2 * numAnchors + a]
            val h = outputFloats[3 * numAnchors + a]
            if (w <= 0f || h <= 0f) continue

            results += RawYoloCandidate(
                x1 = cx - w * 0.5f,
                y1 = cy - h * 0.5f,
                x2 = cx + w * 0.5f,
                y2 = cy + h * 0.5f,
                confidence = bestScore,
                classId = bestClass,
                kind = kind
            )
        }
        return results
    }

    private fun decodeDenseAnchorsFirst(
        outputFloats: FloatArray,
        numAnchors: Int,
        numChannels: Int,
        scoreThreshold: Float
    ): List<RawYoloCandidate> {
        val numClasses = numChannels - 4
        if (numClasses <= 0 || outputFloats.size < numAnchors * numChannels) return emptyList()
        val results = mutableListOf<RawYoloCandidate>()

        for (a in 0 until numAnchors) {
            val base = a * numChannels
            var bestClass = -1
            var bestScore = scoreThreshold
            for (c in 0 until numClasses) {
                if (ObjectKind.fromCocoClassId(c) == null) continue
                val score = outputFloats[base + 4 + c]
                if (score >= bestScore && score.isFinite()) {
                    bestScore = score
                    bestClass = c
                }
            }
            if (bestClass < 0) continue
            val kind = ObjectKind.fromCocoClassId(bestClass) ?: continue

            val cx = outputFloats[base]
            val cy = outputFloats[base + 1]
            val w = outputFloats[base + 2]
            val h = outputFloats[base + 3]
            if (w <= 0f || h <= 0f) continue

            results += RawYoloCandidate(
                x1 = cx - w * 0.5f,
                y1 = cy - h * 0.5f,
                x2 = cx + w * 0.5f,
                y2 = cy + h * 0.5f,
                confidence = bestScore,
                classId = bestClass,
                kind = kind
            )
        }
        return results
    }

    /**
     * Class-aware Non-Maximum Suppression (NMS), used only when the runtime-inspected
     * YOLO output tensor is a dense grid rather than an end-to-end `[1, N, 6]` tensor.
     */
    fun applyClassAwareNms(
        candidates: List<RawYoloCandidate>,
        iouThreshold: Float = DEFAULT_NMS_IOU_THRESHOLD
    ): List<RawYoloCandidate> {
        if (candidates.size <= 1) return candidates
        val sorted = candidates.sortedByDescending { it.confidence }
        val kept = mutableListOf<RawYoloCandidate>()

        for (cand in sorted) {
            val suppressed = kept.any { existing ->
                existing.kind == cand.kind && boxIou(existing, cand) > iouThreshold
            }
            if (!suppressed) {
                kept += cand
            }
        }
        return kept
    }

    private fun boxIou(a: RawYoloCandidate, b: RawYoloCandidate): Float {
        val interLeft = max(a.x1, b.x1)
        val interTop = max(a.y1, b.y1)
        val interRight = min(a.x2, b.x2)
        val interBottom = min(a.y2, b.y2)
        val interW = (interRight - interLeft).coerceAtLeast(0f)
        val interH = (interBottom - interTop).coerceAtLeast(0f)
        val interArea = interW * interH
        if (interArea <= 0f) return 0f
        val areaA = (a.x2 - a.x1).coerceAtLeast(0f) * (a.y2 - a.y1).coerceAtLeast(0f)
        val areaB = (b.x2 - b.x1).coerceAtLeast(0f) * (b.y2 - b.y1).coerceAtLeast(0f)
        val union = areaA + areaB - interArea
        return if (union > 0f) interArea / union else 0f
    }
}

/**
 * Second user-selectable [Detector] implementation running Ultralytics **YOLO26n**
 * (`yolo26n.tflite`) on-device via Google's LiteRT (`com.google.ai.edge.litert:litert:1.4.2`).
 *
 * Key behavior:
 * - Inspects the actual input and output tensor shapes at runtime (`[1, 3, 640, 640]`
 *   NCHW float32 and `[1, 300, 6]` end-to-end detections) instead of assuming them.
 * - Uses letterbox preprocessing (aspect-ratio-preserving scale + `114` grey padding)
 *   into a reusable direct [ByteBuffer].
 * - Handles YOLO26n's end-to-end `[1, 300, 6]` output directly (`requiresNms == false`),
 *   and applies class-aware NMS only if a dense anchor tensor is encountered.
 * - Maps COCO class IDs into the existing spoken indoor vocabulary ([ObjectKind.fromCocoClassId])
 *   and [DetectionPolicy].
 *
 * LICENSE WARNING: Ultralytics YOLO26n is licensed under **AGPL-3.0** unless an
 * Ultralytics Enterprise commercial license is obtained. It must be removed before
 * any commercial or closed-source release.
 */
class Yolo26DetectorEngine(
    context: Context,
    private val config: DetectorConfig = defaultConfig()
) : Detector {

    companion object {
        const val TAG = "DrishtiYolo26"
        const val MODEL_ID = "yolo26n_litert_fp16"
        const val MODEL_ASSET = "yolo26n.tflite"
        const val MODEL_DESCRIPTION = "YOLO26n LiteRT FP16 · COCO · 10.4 MB (AGPL-3.0)"
        const val DEFAULT_SCORE_THRESHOLD = 0.35f
        const val DEFAULT_MAX_RESULTS = 20
        const val DEFAULT_NUM_THREADS = 4

        fun defaultConfig(): DetectorConfig = DetectorConfig(
            modelId = MODEL_ID,
            assetPath = MODEL_ASSET,
            modelDescription = MODEL_DESCRIPTION,
            scoreThreshold = DEFAULT_SCORE_THRESHOLD,
            maxResults = DEFAULT_MAX_RESULTS
        )
    }

    override val modelId: String = config.modelId
    override val modelDescription: String = config.modelDescription
    override val assetPath: String = config.assetPath

    private val interpreter: Interpreter
    val tensorLayout: YoloTensorLayout

    private val inputBuffer: ByteBuffer
    private val outputBuffer: ByteBuffer
    private val outputFloats: FloatArray
    private val pixelScratch: IntArray

    init {
        val modelBuffer = loadModelFile(context.applicationContext, config.assetPath)
        val options = Interpreter.Options().apply {
            setNumThreads(DEFAULT_NUM_THREADS)
            setUseXNNPACK(true)
        }
        interpreter = try {
            Interpreter(modelBuffer, options)
        } catch (t: Throwable) {
            throw IllegalStateException("Could not initialize LiteRT Interpreter for ${config.assetPath}", t)
        }

        val inTensor = interpreter.getInputTensor(0)
        val outTensor = interpreter.getOutputTensor(0)
        require(inTensor.dataType() == DataType.FLOAT32) {
            "Expected FLOAT32 input tensor for ${config.assetPath}, got ${inTensor.dataType()}"
        }
        require(outTensor.dataType() == DataType.FLOAT32) {
            "Expected FLOAT32 output tensor for ${config.assetPath}, got ${outTensor.dataType()}"
        }

        tensorLayout = YoloTensorLayout.inspect(
            inputShape = inTensor.shape(),
            outputShape = outTensor.shape()
        )
        Log.i(
            TAG,
            "Loaded ${config.assetPath}: inputShape=${tensorLayout.inputShape.contentToString()} " +
                "(isNchw=${tensorLayout.isNchwInput}), outputShape=${tensorLayout.outputShape.contentToString()} " +
                "(format=${tensorLayout.outputFormat}, requiresNms=${tensorLayout.requiresNms})"
        )

        inputBuffer = ByteBuffer.allocateDirect(inTensor.numBytes()).order(ByteOrder.nativeOrder())
        outputBuffer = ByteBuffer.allocateDirect(outTensor.numBytes()).order(ByteOrder.nativeOrder())
        outputFloats = FloatArray(outTensor.numElements())
        pixelScratch = IntArray(tensorLayout.inputWidth * tensorLayout.inputHeight)
    }

    @Synchronized
    override fun detect(bitmap: Bitmap): List<DetectedObject> =
        detectInternal(bitmap, depthSample = null)

    @Synchronized
    override fun detect(frame: VisionFrame): List<DetectedObject> =
        detectInternal(frame.bitmap, depthSample = frame.depthSample)

    private fun detectInternal(bitmap: Bitmap, depthSample: DepthSample?): List<DetectedObject> {
        if (bitmap.width <= 0 || bitmap.height <= 0) return emptyList()

        val letterbox = YoloPostProcessor.preprocessLetterboxToFloatBuffer(
            source = bitmap,
            layout = tensorLayout,
            outBuffer = inputBuffer,
            pixelScratch = pixelScratch
        )

        outputBuffer.clear()
        interpreter.run(inputBuffer, outputBuffer)
        outputBuffer.rewind()
        outputBuffer.asFloatBuffer().get(outputFloats)

        val decoded = YoloPostProcessor.decodeOutput(
            outputFloats = outputFloats,
            layout = tensorLayout,
            transform = letterbox,
            scoreThreshold = config.scoreThreshold,
            maxResults = config.maxResults
        )

        return decoded.mapNotNull { (candidate, pixelBox) ->
            DetectionPolicy.fromPixels(
                kind = candidate.kind,
                confidence = candidate.confidence,
                pixels = pixelBox,
                frameWidth = bitmap.width,
                frameHeight = bitmap.height,
                distanceEstimator = config.distanceEstimator,
                depthSample = depthSample
            )
        }
    }

    @Synchronized
    override fun close() {
        interpreter.close()
    }

    private fun loadModelFile(context: Context, assetPath: String): MappedByteBuffer {
        context.assets.openFd(assetPath).use { afd ->
            FileInputStream(afd.fileDescriptor).channel.use { channel ->
                return channel.map(
                    FileChannel.MapMode.READ_ONLY,
                    afd.startOffset,
                    afd.declaredLength
                )
            }
        }
    }
}
