package org.drishtimitra.app.domain

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure Kotlin matching policy and multi-frame tracker for Phase 4: Known People.
 *
 * Non-negotiable policy rules enforced here:
 * 1. Quality gate: skip faces that are too small (< 12% of frame width or height),
 *    low confidence (< 0.60), or blurry (Laplacian variance < 35.0).
 * 2. Conservative cosine similarity threshold ([MIN_COSINE_SIMILARITY] = 0.72f)
 *    PLUS a required margin ([MIN_SECOND_BEST_MARGIN] = 0.08f) between the best
 *    person and the second-best person. If unsure, return `null` (say nothing).
 * 3. Multi-frame agreement: require [REQUIRED_CONSECUTIVE_FRAMES] (3) consecutive
 *    frames of the same tracked face agreeing on the same `personId` before
 *    announcing.
 * 4. Per-person cooldown ([PER_PERSON_COOLDOWN_MS] = 60,000 ms) so the same person
 *    is not announced repeatedly.
 * 5. Multi-face cap: announce at most [MAX_ANNOUNCED_FACES] (3) recognized people
 *    in a single frame, prioritized by closeness and central position, with
 *    direction (left, ahead, right) and the existing [DistanceBand]s.
 */
object FaceMatchingPolicy {

    const val MIN_FACE_SIZE_NORM = 0.12f
    const val MIN_FACE_CONFIDENCE = 0.60f
    const val MIN_FACE_SHARPNESS = 35.0

    const val MIN_COSINE_SIMILARITY = 0.72f
    const val MIN_SECOND_BEST_MARGIN = 0.08f

    const val REQUIRED_CONSECUTIVE_FRAMES = 3
    const val REQUIRED_UNKNOWN_STABLE_FRAMES = 4
    const val PER_PERSON_COOLDOWN_MS = 60_000L
    const val MAX_ANNOUNCED_FACES = 3

    const val TRACK_EXPIRY_MS = 2_500L
    const val MAX_TRACK_MATCH_DISTANCE = 0.20f
    const val MAX_STABLE_UNKNOWN_JITTER = 0.08f

    /**
     * Returns a new L2-normalized copy of [vector], or a zero array if the norm is near zero.
     */
    fun l2Normalize(vector: FloatArray): FloatArray {
        if (vector.isEmpty()) return FloatArray(0)
        var sumSq = 0.0
        for (v in vector) {
            sumSq += (v * v).toDouble()
        }
        val norm = sqrt(sumSq).toFloat()
        if (norm < 1e-6f) {
            return FloatArray(vector.size)
        }
        val out = FloatArray(vector.size)
        for (i in vector.indices) {
            out[i] = vector[i] / norm
        }
        return out
    }

    /**
     * Computes cosine similarity in `[-1.0, 1.0]` between two vectors of equal length.
     * Normalizes both inputs defensively so unnormalized callers still get exact cosine similarity.
     */
    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || a.size != b.size) return -1f
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            val av = a[i].toDouble()
            val bv = b[i].toDouble()
            dot += av * bv
            normA += av * av
            normB += bv * bv
        }
        val denom = sqrt(normA) * sqrt(normB)
        if (denom < 1e-8) return -1f
        return (dot / denom).toFloat().coerceIn(-1f, 1f)
    }

    /**
     * Checks whether a detected face meets the minimum bounding-box size, detector
     * confidence, and sharpness requirements for recognition or registration.
     */
    fun isQualitySufficient(
        face: DetectedFace,
        minSizeNorm: Float = MIN_FACE_SIZE_NORM,
        minConfidence: Float = MIN_FACE_CONFIDENCE,
        minSharpness: Double = MIN_FACE_SHARPNESS
    ): Boolean {
        if (face.confidence < minConfidence) return false
        if (face.box.width < minSizeNorm || face.box.height < minSizeNorm) return false
        if (face.sharpnessScore < minSharpness) return false
        return true
    }

    /**
     * Estimates coarse [DistanceBand] from a normalized face bounding box.
     * A human head is roughly 1/7 of full body height; a face box height >= 0.34
     * corresponds to VERY_CLOSE, >= 0.22 to CLOSE, >= 0.14 to NEARBY, otherwise FAR.
     */
    fun estimateFaceDistance(box: NormalizedBox): DistanceBand {
        val h = max(box.height, box.width)
        return when {
            h >= 0.34f -> DistanceBand.VERY_CLOSE
            h >= 0.20f -> DistanceBand.CLOSE
            h >= 0.14f -> DistanceBand.NEARBY
            else -> DistanceBand.FAR
        }
    }

    /**
     * Estimates horizontal [Direction] (`LEFT`, `AHEAD`, `RIGHT`) of a face in the frame.
     */
    fun estimateFaceDirection(box: NormalizedBox): Direction =
        DetectionPolicy.directionFor(box.centerX)

    /**
     * Matches a probe [embedding] against all [registeredPeople].
     *
     * For each person, their score is the maximum cosine similarity across their stored
     * enrollment embeddings. To be accepted:
     * 1. The best person's similarity must be `>= minSimilarity` ([MIN_COSINE_SIMILARITY]).
     * 2. When 2 or more people are registered, `bestSimilarity - secondBestSimilarity`
     *    must be `>= minMargin` ([MIN_SECOND_BEST_MARGIN]). When only 1 person is
     *    registered, `secondBestSimilarity` is `0f` and `margin = bestSimilarity`.
     *
     * Returns `null` whenever uncertain.
     */
    fun matchEmbedding(
        embedding: FloatArray,
        registeredPeople: List<RegisteredPerson>,
        minSimilarity: Float = MIN_COSINE_SIMILARITY,
        minMargin: Float = MIN_SECOND_BEST_MARGIN
    ): FaceMatchCandidate? {
        if (embedding.isEmpty() || registeredPeople.isEmpty()) return null

        var bestPerson: RegisteredPerson? = null
        var bestSim = -1f
        var secondBestSim = 0f

        for (person in registeredPeople) {
            if (person.embeddings.isEmpty()) continue
            var personMaxSim = -1f
            for (stored in person.embeddings) {
                if (stored.size != embedding.size) continue
                val sim = cosineSimilarity(embedding, stored)
                if (sim > personMaxSim) {
                    personMaxSim = sim
                }
            }
            if (personMaxSim < 0f) continue

            if (personMaxSim > bestSim) {
                if (bestPerson != null) {
                    secondBestSim = max(secondBestSim, bestSim)
                }
                bestSim = personMaxSim
                bestPerson = person
            } else if (personMaxSim > secondBestSim) {
                secondBestSim = personMaxSim
            }
        }

        val winner = bestPerson ?: return null
        if (bestSim < minSimilarity) return null

        val margin = bestSim - secondBestSim
        if (registeredPeople.size >= 2 && margin < minMargin) {
            return null
        }

        return FaceMatchCandidate(
            personId = winner.id,
            name = winner.name,
            similarity = bestSim,
            secondBestSimilarity = secondBestSim,
            margin = margin
        )
    }
}

/**
 * Stateful multi-frame face tracker enforcing:
 * - [FaceMatchingPolicy.REQUIRED_CONSECUTIVE_FRAMES] consecutive frame agreement
 *   on the same `personId` before announcing;
 * - [FaceMatchingPolicy.PER_PERSON_COOLDOWN_MS] cooldown per recognized person;
 * - at most [FaceMatchingPolicy.MAX_ANNOUNCED_FACES] people announced at once;
 * - stable unknown face detection for one-time registration prompts.
 */
class KnownPersonTracker(
    private val requiredConsecutiveFrames: Int = FaceMatchingPolicy.REQUIRED_CONSECUTIVE_FRAMES,
    private val requiredUnknownStableFrames: Int = FaceMatchingPolicy.REQUIRED_UNKNOWN_STABLE_FRAMES,
    private val perPersonCooldownMs: Long = FaceMatchingPolicy.PER_PERSON_COOLDOWN_MS,
    private val maxAnnouncedFaces: Int = FaceMatchingPolicy.MAX_ANNOUNCED_FACES,
    private val minSimilarity: Float = FaceMatchingPolicy.MIN_COSINE_SIMILARITY,
    private val minMargin: Float = FaceMatchingPolicy.MIN_SECOND_BEST_MARGIN
) {
    private data class FaceTrack(
        val trackKey: String,
        var lastBox: NormalizedBox,
        var lastSeenAtMs: Long,
        var matchedPersonId: String? = null,
        var matchedPersonName: String? = null,
        var lastSimilarity: Float = 0f,
        var consecutiveMatchFrames: Int = 0,
        var consecutiveUnknownFrames: Int = 0,
        var maxCenterJitter: Float = 0f,
        var latestEmbedding: FloatArray = FloatArray(0),
        val recentEmbeddings: MutableList<FloatArray> = mutableListOf(),
        var latestThumbnailJpeg: ByteArray? = null,
        var latestFace: DetectedFace
    )

    private val tracks = LinkedHashMap<String, FaceTrack>()
    private val lastAnnouncedPersonAtMs = HashMap<String, Long>()
    private var nextTrackSeq = 0

    @Volatile
    var lastSimilarityScore: Float? = null
        private set

    @Volatile
    var lastMatchedName: String? = null
        private set

    @Synchronized
    fun clear() {
        tracks.clear()
        lastAnnouncedPersonAtMs.clear()
        lastSimilarityScore = null
        lastMatchedName = null
    }

    @Synchronized
    fun forgetPersonCooldown(personId: String) {
        lastAnnouncedPersonAtMs.remove(personId)
    }

    @Synchronized
    fun ingest(
        observations: List<EmbeddedFaceObservation>,
        registeredPeople: List<RegisteredPerson>,
        nowMs: Long
    ): FaceTrackingSnapshot {
        tracks.entries.removeIf { nowMs - it.value.lastSeenAtMs > FaceMatchingPolicy.TRACK_EXPIRY_MS }

        val qualityObservations = observations.filter { obs ->
            FaceMatchingPolicy.isQualitySufficient(obs.face) && obs.embedding.isNotEmpty()
        }

        val usedTrackKeys = HashSet<String>()
        val candidateAnnouncements = mutableListOf<RecognizedPersonAnnouncement>()
        val unknownCandidates = mutableListOf<StableUnknownFace>()
        var frameBestSimilarity: Float? = null
        var frameMatchedName: String? = null
        var stabilizingUnknown = false

        for (obs in qualityObservations) {
            val box = obs.face.box
            val matchedTrack = findClosestTrack(box, usedTrackKeys)
            val track = if (matchedTrack != null) {
                val jitter = hypot(
                    (box.centerX - matchedTrack.lastBox.centerX).toDouble(),
                    (box.centerY - matchedTrack.lastBox.centerY).toDouble()
                ).toFloat()
                matchedTrack.maxCenterJitter = if (matchedTrack.consecutiveUnknownFrames == 0) {
                    0f
                } else {
                    max(matchedTrack.maxCenterJitter, jitter)
                }
                matchedTrack.lastBox = box
                matchedTrack.lastSeenAtMs = nowMs
                matchedTrack.latestEmbedding = obs.embedding
                matchedTrack.recentEmbeddings.add(obs.embedding.copyOf())
                while (matchedTrack.recentEmbeddings.size > 4) {
                    matchedTrack.recentEmbeddings.removeAt(0)
                }
                if (obs.thumbnailJpeg != null) {
                    matchedTrack.latestThumbnailJpeg = obs.thumbnailJpeg
                }
                matchedTrack.latestFace = obs.face
                matchedTrack
            } else {
                val key = "face-track-${++nextTrackSeq}"
                FaceTrack(
                    trackKey = key,
                    lastBox = box,
                    lastSeenAtMs = nowMs,
                    latestEmbedding = obs.embedding,
                    recentEmbeddings = mutableListOf(obs.embedding.copyOf()),
                    latestThumbnailJpeg = obs.thumbnailJpeg,
                    latestFace = obs.face
                ).also { tracks[key] = it }
            }
            usedTrackKeys.add(track.trackKey)

            val rawSim = highestRawSimilarity(obs.embedding, registeredPeople)
            if (rawSim >= -1f && registeredPeople.isNotEmpty()) {
                if (frameBestSimilarity == null || rawSim > frameBestSimilarity!!) {
                    frameBestSimilarity = rawSim
                }
            }

            val match = FaceMatchingPolicy.matchEmbedding(
                embedding = obs.embedding,
                registeredPeople = registeredPeople,
                minSimilarity = minSimilarity,
                minMargin = minMargin
            )

            val direction = FaceMatchingPolicy.estimateFaceDirection(box)
            val distance = FaceMatchingPolicy.estimateFaceDistance(box)

            if (match != null) {
                frameBestSimilarity = match.similarity
                frameMatchedName = match.name
                track.consecutiveUnknownFrames = 0
                track.maxCenterJitter = 0f
                if (track.matchedPersonId == match.personId) {
                    track.consecutiveMatchFrames += 1
                } else {
                    track.matchedPersonId = match.personId
                    track.matchedPersonName = match.name
                    track.consecutiveMatchFrames = 1
                }
                track.lastSimilarity = match.similarity

                if (track.consecutiveMatchFrames >= requiredConsecutiveFrames) {
                    val lastAnnouncedAt = lastAnnouncedPersonAtMs[match.personId]
                    val cooldownElapsed = lastAnnouncedAt == null ||
                        (nowMs - lastAnnouncedAt) >= perPersonCooldownMs
                    if (cooldownElapsed) {
                        candidateAnnouncements += RecognizedPersonAnnouncement(
                            personId = match.personId,
                            name = match.name,
                            direction = direction,
                            distance = distance,
                            similarity = match.similarity
                        )
                    }
                }
            } else {
                // Checks if it's even loosely close to any known person (between 0.55 and threshold);
                // only treat as clearly unknown if best similarity to any registered person is < 0.58f.
                val highestRawSim = rawSim
                track.matchedPersonId = null
                track.matchedPersonName = null
                track.consecutiveMatchFrames = 0
                track.lastSimilarity = if (highestRawSim >= 0f) highestRawSim else 0f

                if (highestRawSim < 0.58f) {
                    track.consecutiveUnknownFrames += 1
                    val isClose = distance == DistanceBand.VERY_CLOSE || distance == DistanceBand.CLOSE
                    val isStable = track.consecutiveUnknownFrames >= requiredUnknownStableFrames &&
                        track.maxCenterJitter <= FaceMatchingPolicy.MAX_STABLE_UNKNOWN_JITTER
                    if (isClose && !isStable && track.consecutiveUnknownFrames >= 2) {
                        stabilizingUnknown = true
                    }
                    if (isClose && isStable) {
                        unknownCandidates += StableUnknownFace(
                            trackKey = track.trackKey,
                            face = obs.face,
                            embedding = obs.embedding,
                            direction = direction,
                            distance = distance,
                            consecutiveFrames = track.consecutiveUnknownFrames,
                            thumbnailJpeg = track.latestThumbnailJpeg,
                            collectedEmbeddings = track.recentEmbeddings.map { it.copyOf() }
                        )
                    }
                } else {
                    // Ambiguous region [0.58, threshold) — neither announce nor offer registration.
                    track.consecutiveUnknownFrames = 0
                }
            }
        }

        if (frameBestSimilarity != null) {
            lastSimilarityScore = frameBestSimilarity
            lastMatchedName = frameMatchedName
        }

        val sortedAnnouncements = candidateAnnouncements
            .distinctBy { it.personId }
            .sortedWith(
                compareByDescending<RecognizedPersonAnnouncement> { it.distance.urgency }
                    .thenBy { if (it.direction == Direction.AHEAD) 0 else 1 }
                    .thenByDescending { it.similarity }
            )
            .take(maxAnnouncedFaces)

        for (announced in sortedAnnouncements) {
            lastAnnouncedPersonAtMs[announced.personId] = nowMs
        }

        val bestUnknown = unknownCandidates
            .sortedWith(
                compareByDescending<StableUnknownFace> { it.distance.urgency }
                    .thenBy { if (it.direction == Direction.AHEAD) 0 else 1 }
                    .thenByDescending { it.face.box.area }
            )
            .firstOrNull()

        return FaceTrackingSnapshot(
            announcements = sortedAnnouncements,
            stableUnknownCandidate = bestUnknown,
            lastEvaluatedSimilarity = frameBestSimilarity ?: lastSimilarityScore,
            lastMatchedPersonName = frameMatchedName ?: lastMatchedName,
            activeTracksCount = tracks.size,
            hasStabilizingUnknownFace = stabilizingUnknown || bestUnknown != null
        )
    }

    private fun highestRawSimilarity(
        embedding: FloatArray,
        registeredPeople: List<RegisteredPerson>
    ): Float {
        var maxSim = -1f
        for (person in registeredPeople) {
            for (stored in person.embeddings) {
                if (stored.size == embedding.size) {
                    val sim = FaceMatchingPolicy.cosineSimilarity(embedding, stored)
                    if (sim > maxSim) maxSim = sim
                }
            }
        }
        return maxSim
    }

    private fun findClosestTrack(
        box: NormalizedBox,
        excludeKeys: Set<String>
    ): FaceTrack? {
        var best: FaceTrack? = null
        var bestDist = FaceMatchingPolicy.MAX_TRACK_MATCH_DISTANCE
        for (track in tracks.values) {
            if (track.trackKey in excludeKeys) continue
            val dx = box.centerX - track.lastBox.centerX
            val dy = box.centerY - track.lastBox.centerY
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (dist <= bestDist) {
                bestDist = dist
                best = track
            }
        }
        return best
    }
}
