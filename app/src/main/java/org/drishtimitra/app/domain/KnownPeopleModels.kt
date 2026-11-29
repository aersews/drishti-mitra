package org.drishtimitra.app.domain

/**
 * Domain models for Phase 4: Known People (voice-first, privacy-first face recognition).
 *
 * All models in this file are pure Kotlin and free of Android framework types so
 * matching, tracking, cooldowns, and registration state machines can be tested
 * deterministically on the JVM.
 */
data class FaceKeypoint(
    val x: Float,
    val y: Float
)

/**
 * A detected face in normalized `[0, 1]` frame coordinates together with optional
 * facial landmarks (left eye, right eye, nose tip, mouth center) and a Laplacian
 * variance sharpness score computed on the face crop.
 */
data class DetectedFace(
    val box: NormalizedBox,
    val confidence: Float,
    val leftEye: FaceKeypoint? = null,
    val rightEye: FaceKeypoint? = null,
    val noseTip: FaceKeypoint? = null,
    val mouth: FaceKeypoint? = null,
    val sharpnessScore: Double = 100.0
)

/**
 * A detected face paired with its L2-normalized embedding vector and optional
 * 64x64 JPEG thumbnail bytes (only populated when registration or thumbnail storage
 * is active).
 */
data class EmbeddedFaceObservation(
    val face: DetectedFace,
    val embedding: FloatArray,
    val thumbnailJpeg: ByteArray? = null
)

/**
 * A locally registered person stored in the encrypted on-device store.
 *
 * Full camera frames are never stored. Only L2-normalized embedding vectors,
 * the user-chosen display name, and an optional small (64x64) JPEG thumbnail
 * are kept.
 */
data class RegisteredPerson(
    val id: String,
    val name: String,
    val embeddings: List<FloatArray>,
    val createdAtMs: Long,
    val thumbnailJpeg: ByteArray? = null
)

/**
 * Result of comparing a probe face embedding against all [RegisteredPerson] records
 * when the best similarity meets both the conservative threshold and the required
 * margin over the second-best person.
 */
data class FaceMatchCandidate(
    val personId: String,
    val name: String,
    val similarity: Float,
    val secondBestSimilarity: Float,
    val margin: Float
)

/**
 * Confirmed recognition announcement ready to be spoken via [PhraseBook.looksLikePerson].
 * Always phrased tentatively ("शायद <name>" / "Looks like <name>").
 */
data class RecognizedPersonAnnouncement(
    val personId: String,
    val name: String,
    val direction: Direction,
    val distance: DistanceBand,
    val similarity: Float
)

/**
 * A stable, close, clearly visible unknown face track that is eligible for a
 * one-time registration prompt if the user is not busy.
 */
data class StableUnknownFace(
    val trackKey: String,
    val face: DetectedFace,
    val embedding: FloatArray,
    val direction: Direction,
    val distance: DistanceBand,
    val consecutiveFrames: Int,
    val thumbnailJpeg: ByteArray? = null,
    val collectedEmbeddings: List<FloatArray> = listOf(embedding)
)

/**
 * Output of [KnownPersonTracker.ingest] for a single face-pipeline frame.
 */
data class FaceTrackingSnapshot(
    val announcements: List<RecognizedPersonAnnouncement>,
    val stableUnknownCandidate: StableUnknownFace?,
    val lastEvaluatedSimilarity: Float? = null,
    val lastMatchedPersonName: String? = null,
    val activeTracksCount: Int = 0,
    val hasStabilizingUnknownFace: Boolean = false
)
