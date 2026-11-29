package org.drishtimitra.app.domain

import kotlin.math.max

/**
 * Converts raw detector boxes into the small, stable vocabulary the app speaks.
 *
 * Deliberate choices:
 * - Direction uses the box centre in the oriented camera frame.
 * - Distance is coarse and class-aware, but never reported as metres.
 * - "Path obstacle" means the object's foot point is in the central walking
 *   corridor and low in the frame. This is the only thing that triggers an
 *   automatic spoken warning, which keeps the app quiet.
 */
object DetectionPolicy {

    const val MIN_CONFIDENCE = 0.38f
    const val MIN_BOX_SIDE = 0.035f
    const val PATH_LEFT = 0.28f
    const val PATH_RIGHT = 0.72f
    const val PATH_BOTTOM = 0.56f

    fun directionFor(centerX: Float): Direction = when {
        centerX < 0.35f -> Direction.LEFT
        centerX <= 0.65f -> Direction.AHEAD
        else -> Direction.RIGHT
    }

    fun distanceFor(kind: ObjectKind, box: NormalizedBox): DistanceBand {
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

    fun isPathObstacle(kind: ObjectKind, box: NormalizedBox): Boolean {
        if (!kind.isFloorObstacle) return false
        return box.centerX in PATH_LEFT..PATH_RIGHT && box.bottom >= PATH_BOTTOM
    }

    fun fromPixels(
        kind: ObjectKind,
        confidence: Float,
        pixels: PixelBox,
        frameWidth: Int,
        frameHeight: Int
    ): DetectedObject? {
        if (frameWidth <= 0 || frameHeight <= 0) return null
        if (confidence < MIN_CONFIDENCE) return null

        val left = (pixels.left / frameWidth).coerceIn(0f, 1f)
        val top = (pixels.top / frameHeight).coerceIn(0f, 1f)
        val right = (pixels.right / frameWidth).coerceIn(0f, 1f)
        val bottom = (pixels.bottom / frameHeight).coerceIn(0f, 1f)

        if (right - left < MIN_BOX_SIDE || bottom - top < MIN_BOX_SIDE) return null

        val box = NormalizedBox(left, top, right, bottom)
        return DetectedObject(
            kind = kind,
            confidence = confidence,
            box = box,
            direction = directionFor(box.centerX),
            distance = distanceFor(kind, box),
            isPathObstacle = isPathObstacle(kind, box)
        )
    }
}
