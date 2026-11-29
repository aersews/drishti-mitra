package org.drishtimitra.app.vision

import android.content.Context
import android.graphics.Bitmap
import org.drishtimitra.app.domain.BoundingBoxDistanceEstimator
import org.drishtimitra.app.domain.DetectedObject
import org.drishtimitra.app.domain.DistanceEstimator
import java.util.concurrent.ConcurrentHashMap

/**
 * Configuration for constructing or swapping an on-device object [Detector].
 *
 * EfficientDet-Lite2 (int8, COCO) is the default implementation.
 */
data class DetectorConfig(
    val modelId: String = ObjectDetectorEngine.MODEL_ID,
    val assetPath: String = ObjectDetectorEngine.MODEL_ASSET,
    val modelDescription: String = ObjectDetectorEngine.MODEL_DESCRIPTION,
    val scoreThreshold: Float = ObjectDetectorEngine.DEFAULT_SCORE_THRESHOLD,
    val maxResults: Int = ObjectDetectorEngine.DEFAULT_MAX_RESULTS,
    val distanceEstimator: DistanceEstimator = BoundingBoxDistanceEstimator
)

/**
 * Common contract for on-device object detectors so the underlying model can be
 * swapped by configuration without changing camera, UI, or policy code.
 */
interface Detector : AutoCloseable {
    val modelId: String
    val modelDescription: String
    val assetPath: String

    /**
     * Runs inference on an already-oriented RGB [Bitmap] on a background thread.
     */
    fun detect(bitmap: Bitmap): List<DetectedObject>

    /**
     * Runs inference on a [VisionFrame] emitted by a [FrameSource].
     */
    fun detect(frame: VisionFrame): List<DetectedObject> = detect(frame.bitmap)
}

/**
 * User-selectable real-time object detector models available via [DetectorFactory].
 */
enum class DetectorModelChoice(
    val modelId: String,
    val assetPath: String,
    val modelDescription: String,
    val displayLabelEn: String,
    val displayLabelHi: String
) {
    EFFICIENTDET_LITE2(
        modelId = ObjectDetectorEngine.MODEL_ID,
        assetPath = ObjectDetectorEngine.MODEL_ASSET,
        modelDescription = ObjectDetectorEngine.MODEL_DESCRIPTION,
        displayLabelEn = "EfficientDet-Lite2 (Apache-2.0)",
        displayLabelHi = "EfficientDet-Lite2 (Apache-2.0)"
    ),
    YOLO26N(
        modelId = Yolo26DetectorEngine.MODEL_ID,
        assetPath = Yolo26DetectorEngine.MODEL_ASSET,
        modelDescription = Yolo26DetectorEngine.MODEL_DESCRIPTION,
        displayLabelEn = "YOLO26n LiteRT (AGPL-3.0)",
        displayLabelHi = "YOLO26n LiteRT (AGPL-3.0)"
    );

    fun toConfig(
        distanceEstimator: DistanceEstimator = BoundingBoxDistanceEstimator
    ): DetectorConfig = DetectorConfig(
        modelId = modelId,
        assetPath = assetPath,
        modelDescription = modelDescription,
        distanceEstimator = distanceEstimator
    )

    fun next(): DetectorModelChoice = when (this) {
        EFFICIENTDET_LITE2 -> YOLO26N
        YOLO26N -> EFFICIENTDET_LITE2
    }

    companion object {
        fun fromModelId(modelId: String?): DetectorModelChoice =
            entries.firstOrNull { it.modelId.equals(modelId, ignoreCase = true) }
                ?: EFFICIENTDET_LITE2
    }
}

/**
 * Registry and factory for creating a [Detector] from a [DetectorConfig].
 * Keeps EfficientDet-Lite2 ([ObjectDetectorEngine]) as the default model and
 * registers YOLO26n ([Yolo26DetectorEngine]) as the second user-selectable detector.
 */
object DetectorFactory {

    private val builders = ConcurrentHashMap<String, (Context, DetectorConfig) -> Detector>()

    init {
        register(ObjectDetectorEngine.MODEL_ID) { context, config ->
            ObjectDetectorEngine(context, config)
        }
        register(Yolo26DetectorEngine.MODEL_ID) { context, config ->
            Yolo26DetectorEngine(context, config)
        }
    }

    fun register(modelId: String, builder: (Context, DetectorConfig) -> Detector) {
        builders[modelId] = builder
    }

    fun unregister(modelId: String) {
        if (modelId != ObjectDetectorEngine.MODEL_ID && modelId != Yolo26DetectorEngine.MODEL_ID) {
            builders.remove(modelId)
        }
    }

    fun create(context: Context, config: DetectorConfig = DetectorConfig()): Detector {
        val builder = builders[config.modelId] ?: { ctx, cfg ->
            ObjectDetectorEngine(ctx, cfg)
        }
        return builder(context, config)
    }
}
