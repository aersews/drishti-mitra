package org.drishtimitra.app.domain

import kotlin.math.max

/**
 * Optional depth measurement sampled at a detected object's region from a
 * depth source (such as a future ARCore Depth image or stereo/ToF sensor).
 *
 * @property metersAtBoxCenter Estimated metric distance in metres, or null if unavailable.
 * @property confidence Confidence in [0, 1] for the depth reading.
 */
data class DepthSample(
    val metersAtBoxCenter: Float?,
    val confidence: Float = 0f
)

/**
 * Estimates a coarse [DistanceBand] for a detected object.
 *
 * Even when a depth-capable implementation is active, the output intentionally
 * remains a coarse [DistanceBand] ("very close / close / a little far / far")
 * rather than spoken metres.
 */
interface DistanceEstimator {
    val id: String
    val isAvailable: Boolean

    fun estimate(
        kind: ObjectKind,
        box: NormalizedBox,
        depthSample: DepthSample? = null
    ): DistanceBand
}

/**
 * Default monocular distance estimator using bounding-box height relative to a
 * class-specific 1 m size prior plus how low a floor object sits in the frame.
 */
object BoundingBoxDistanceEstimator : DistanceEstimator {

    override val id: String = "bounding_box_heuristic"
    override val isAvailable: Boolean = true

    override fun estimate(
        kind: ObjectKind,
        box: NormalizedBox,
        depthSample: DepthSample?
    ): DistanceBand {
        // Height relative to a rough 1 m size prior for this class.
        val sizeRatio = box.height / max(0.01f, kind.nominalHeightAt1m)

        // A floor object whose bottom edge is already very low in the frame is
        // close regardless of its class-specific size prior.
        val floorCloseness = when {
            box.bottom >= 0.93f && box.height >= 0.32f -> 4
            box.bottom >= 0.86f -> 3
            box.bottom >= 0.72f -> 2
            else -> 1
        }

        val sizeBand = when {
            sizeRatio >= 1.15f -> 4
            sizeRatio >= 0.70f -> 3
            sizeRatio >= 0.36f -> 2
            else -> 1
        }

        return when (max(sizeBand, floorCloseness)) {
            4 -> DistanceBand.VERY_CLOSE
            3 -> DistanceBand.CLOSE
            2 -> DistanceBand.NEARBY
            else -> DistanceBand.FAR
        }
    }
}

/**
 * Depth-first [DistanceEstimator] seam for devices that support ARCore Depth
 * (`Config.DepthMode.AUTOMATIC` / `Frame.acquireDepthImage16Bits()`).
 *
 * Phase 1 does not bundle `com.google.ar:core` so the default APK stays free of
 * Google Play Services for AR requirements. On devices where an ARCore Depth
 * session provides a valid [DepthSample], this estimator quantizes the reading
 * into the standard coarse [DistanceBand]s and falls back to [fallback]
 * ([BoundingBoxDistanceEstimator]) whenever depth is unsupported or low-confidence.
 */
class ArCoreDepthDistanceEstimator(
    private val fallback: DistanceEstimator = BoundingBoxDistanceEstimator,
    private val isDeviceDepthSupported: Boolean = false
) : DistanceEstimator {

    companion object {
        const val MIN_DEPTH_CONFIDENCE = 0.55f
        const val VERY_CLOSE_MAX_METERS = 0.90f
        const val CLOSE_MAX_METERS = 1.60f
        const val NEARBY_MAX_METERS = 2.60f
    }

    override val id: String = "arcore_depth"
    override val isAvailable: Boolean
        get() = isDeviceDepthSupported

    override fun estimate(
        kind: ObjectKind,
        box: NormalizedBox,
        depthSample: DepthSample?
    ): DistanceBand {
        val meters = depthSample?.metersAtBoxCenter
        if (
            isDeviceDepthSupported &&
            meters != null &&
            meters.isFinite() &&
            meters > 0f &&
            depthSample.confidence >= MIN_DEPTH_CONFIDENCE
        ) {
            return when {
                meters <= VERY_CLOSE_MAX_METERS -> DistanceBand.VERY_CLOSE
                meters <= CLOSE_MAX_METERS -> DistanceBand.CLOSE
                meters <= NEARBY_MAX_METERS -> DistanceBand.NEARBY
                else -> DistanceBand.FAR
            }
        }
        return fallback.estimate(kind, box, null)
    }
}
