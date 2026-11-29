package org.drishtimitra.app.vision

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetectorResult
import org.drishtimitra.app.domain.DepthSample
import org.drishtimitra.app.domain.DetectedObject
import org.drishtimitra.app.domain.DetectionPolicy
import org.drishtimitra.app.domain.ObjectKind
import org.drishtimitra.app.domain.PixelBox

/**
 * Default [Detector] implementation wrapping the official MediaPipe Object
 * Detector task.
 *
 * Model: EfficientDet-Lite2 (int8, COCO), 7.5 MB.
 * It runs fully on the phone and needs no network, Play Services, or accounts.
 */
class ObjectDetectorEngine(
    context: Context,
    private val config: DetectorConfig = DetectorConfig()
) : Detector {

    companion object {
        const val MODEL_ID = "efficientdet_lite2_int8"
        const val MODEL_ASSET = "efficientdet_lite2_int8.tflite"
        const val MODEL_DESCRIPTION = "EfficientDet-Lite2 int8 · COCO · 7.5 MB"
        const val DEFAULT_SCORE_THRESHOLD = 0.35f
        const val DEFAULT_MAX_RESULTS = 20
    }

    override val modelId: String = config.modelId
    override val modelDescription: String = config.modelDescription
    override val assetPath: String = config.assetPath

    private val detector: ObjectDetector

    init {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath(config.assetPath)
            .build()

        val options = ObjectDetector.ObjectDetectorOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.IMAGE)
            .setScoreThreshold(config.scoreThreshold)
            .setMaxResults(config.maxResults)
            .build()

        detector = try {
            ObjectDetector.createFromOptions(context.applicationContext, options)
        } catch (t: Throwable) {
            throw IllegalStateException("Could not load ${config.assetPath}", t)
        }
    }

    /**
     * Runs detection on an already-oriented RGB bitmap. Call on a background
     * thread. Returns only the small indoor vocabulary the app speaks.
     */
    @Synchronized
    override fun detect(bitmap: Bitmap): List<DetectedObject> =
        detectInternal(bitmap, depthSample = null)

    @Synchronized
    override fun detect(frame: VisionFrame): List<DetectedObject> =
        detectInternal(frame.bitmap, depthSample = frame.depthSample)

    private fun detectInternal(bitmap: Bitmap, depthSample: DepthSample?): List<DetectedObject> {
        if (bitmap.width <= 0 || bitmap.height <= 0) return emptyList()
        val image = BitmapImageBuilder(bitmap).build()
        return try {
            val result: ObjectDetectorResult = detector.detect(image) ?: return emptyList()
            result.detections().mapNotNull { detection ->
                val category = detection.categories().maxByOrNull { it.score() }
                    ?: return@mapNotNull null
                val label = category.categoryName() ?: return@mapNotNull null
                val kind: ObjectKind = ObjectKind.fromCocoLabel(label)
                    ?: return@mapNotNull null
                val box = detection.boundingBox()
                DetectionPolicy.fromPixels(
                    kind = kind,
                    confidence = category.score(),
                    pixels = PixelBox(box.left, box.top, box.right, box.bottom),
                    frameWidth = bitmap.width,
                    frameHeight = bitmap.height,
                    distanceEstimator = config.distanceEstimator,
                    depthSample = depthSample
                )
            }
        } finally {
            image.close()
        }
    }

    @Synchronized
    override fun close() {
        detector.close()
    }
}
