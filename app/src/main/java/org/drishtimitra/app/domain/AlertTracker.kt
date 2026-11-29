package org.drishtimitra.app.domain

import kotlin.math.abs

/**
 * Short temporal filter + anti-chatter policy.
 *
 * Design goals:
 * - A single flickering detection does not become a spoken warning.
 * - A static object is announced once, not every few seconds. The user can
 *   always ask for a fresh description with the big button.
 * - A new, closer, or moved object can be announced again.
 * - Objects are tracked per class *and* direction, so a second person on the
 *   other side is not silently suppressed by one cooldown entry.
 */
class AlertTracker(
    private val confirmHits: Int = 2,
    private val trackTtlMs: Long = 1_800L,
    private val visibleWindowMs: Long = 700L,
    private val autoAlertCooldownMs: Long = 3_000L,
    private val criticalCooldownMs: Long = 1_200L,
    private val movementThreshold: Float = 0.14f,
    private val spokenMemoryMs: Long = 90_000L
) {

    private data class Track(
        val kind: ObjectKind,
        val direction: Direction,
        var box: NormalizedBox,
        var confidence: Float,
        var distance: DistanceBand,
        var isPath: Boolean,
        var hits: Int,
        var confirmed: Boolean,
        var firstSeenAt: Long,
        var lastSeenAt: Long
    ) {
        fun toTracked(): TrackedObject = TrackedObject(
            key = trackKey(kind, direction),
            kind = kind,
            confidence = confidence,
            box = box,
            direction = direction,
            distance = distance,
            isPathObstacle = isPath,
            hits = hits,
            isConfirmed = confirmed
        )
    }

    private data class Spoken(
        val distance: DistanceBand,
        val centerX: Float,
        val bottom: Float,
        val at: Long
    )

    private val tracks = LinkedHashMap<String, Track>()
    private val spoken = HashMap<String, Spoken>()
    private var lastAlertAt = 0L

    @Synchronized
    fun ingest(detections: List<DetectedObject>, nowMs: Long): FrameSnapshot {
        val grouped = detections
            .groupBy { trackKey(it.kind, it.direction) }
            .mapValues { (_, values) -> values.maxByOrNull { it.confidence }!! }

        for ((k, det) in grouped) {
            val existing = tracks[k]
            if (existing == null) {
                tracks[k] = Track(
                    kind = det.kind,
                    direction = det.direction,
                    box = det.box,
                    confidence = det.confidence,
                    distance = det.distance,
                    isPath = det.isPathObstacle,
                    hits = 1,
                    confirmed = det.confidence >= 0.72f,
                    firstSeenAt = nowMs,
                    lastSeenAt = nowMs
                )
            } else {
                existing.box = det.box
                existing.confidence = det.confidence
                existing.distance = det.distance
                existing.isPath = det.isPathObstacle
                existing.hits = (existing.hits + 1).coerceAtMost(99)
                existing.confirmed = existing.confirmed ||
                    existing.hits >= confirmHits ||
                    det.confidence >= 0.72f
                existing.lastSeenAt = nowMs
            }
        }

        tracks.entries.removeAll { nowMs - it.value.lastSeenAt > trackTtlMs }
        spoken.entries.removeAll { nowMs - it.value.at > spokenMemoryMs }

        val visible = tracks.values
            .filter { nowMs - it.lastSeenAt <= visibleWindowMs }
            .map { it.toTracked() }

        val candidate = tracks.values
            .asSequence()
            .filter {
                it.confirmed && it.distance != DistanceBand.FAR &&
                    (it.isPath || it.kind == ObjectKind.PERSON || it.distance == DistanceBand.VERY_CLOSE)
            }
            .filter { nowMs - it.lastSeenAt <= visibleWindowMs }
            .filter { shouldSpeak(it) }
            .maxWithOrNull(
                compareBy<Track> { it.distance.urgency }
                    .thenBy { it.kind.priority }
                    .thenBy { it.confidence }
            )

        var alert: TrackedObject? = null
        if (candidate != null) {
            val elapsed = nowMs - lastAlertAt
            val isCritical = candidate.distance == DistanceBand.VERY_CLOSE
            val allowed = lastAlertAt == 0L ||
                elapsed >= autoAlertCooldownMs ||
                (isCritical && elapsed >= criticalCooldownMs)

            if (allowed) {
                lastAlertAt = nowMs
                val tracked = candidate.toTracked()
                rememberSpoken(tracked, nowMs)
                alert = tracked
            }
        }

        return FrameSnapshot(objects = visible, alert = alert)
    }

    /** Call after a deliberate "Describe" request so it is not immediately repeated. */
    @Synchronized
    fun markDescribed(objects: List<TrackedObject>, nowMs: Long) {
        objects.forEach { rememberSpoken(it, nowMs) }
        lastAlertAt = nowMs
    }

    @Synchronized
    fun current(nowMs: Long): List<TrackedObject> =
        tracks.values
            .filter { nowMs - it.lastSeenAt <= visibleWindowMs }
            .map { it.toTracked() }

    @Synchronized
    fun clear() {
        tracks.clear()
        spoken.clear()
        lastAlertAt = 0L
    }

    private fun shouldSpeak(track: Track): Boolean {
        val previous = spoken[trackKey(track.kind, track.direction)] ?: return true
        if (track.distance.urgency > previous.distance.urgency) return true
        val moved = abs(track.box.centerX - previous.centerX) >= movementThreshold ||
            abs(track.box.bottom - previous.bottom) >= movementThreshold
        return moved
    }

    private fun rememberSpoken(objects: TrackedObject, nowMs: Long) {
        spoken[objects.key] = Spoken(
            distance = objects.distance,
            centerX = objects.box.centerX,
            bottom = objects.box.bottom,
            at = nowMs
        )
    }

}

private fun trackKey(kind: ObjectKind, direction: Direction): String =
    "${kind.name}:${direction.name}"


