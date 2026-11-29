package org.drishtimitra.app.vision

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.drishtimitra.app.domain.DetectedFace
import org.drishtimitra.app.domain.FaceMatchingPolicy
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.domain.RegisteredPerson
import java.io.File
import java.util.Locale

/**
 * Report produced by [FaceEvaluator] when evaluating False Accept Rate (FAR) and
 * False Reject Rate (FRR) on a local folder of consented test photos.
 *
 * No synthetic or placeholder numbers are ever emitted when the folder is empty.
 */
data class FaceEvaluationReport(
    val embedderDescription: String,
    val similarityThreshold: Float,
    val marginThreshold: Float,
    val enrolledPeopleCount: Int,
    val enrolledImagesCount: Int,
    val genuineProbesCount: Int,
    val impostorProbesCount: Int,
    val falseRejects: Int,
    val falseAccepts: Int,
    val falseIdentifications: Int,
    val falseRejectRate: Double?,
    val falseAcceptRate: Double?
) {
    val totalProbesEvaluated: Int
        get() = genuineProbesCount + impostorProbesCount
}

/**
 * Debug-only evaluation harness for Phase 4 Known People.
 *
 * Evaluates a [FaceEmbedder] (and optional [FaceDetectorEngine]) over a local directory
 * structured as:
 * ```
 * <root>/
 *   enrolled/
 *     <person_name>/
 *       img1.jpg
 *       img2.jpg
 *   probes/
 *     <person_name>/       # genuine probes for <person_name>
 *       probe1.jpg
 *     unknown/             # impostor probes (people not in enrolled/)
 *       impostor1.jpg
 * ```
 * Computes:
 * - **FRR (False Reject Rate)** = `falseRejects / genuineProbesCount` (where a genuine
 *   probe for an enrolled person is either rejected or matched to the wrong person).
 * - **FAR (False Accept Rate)** = `falseAccepts / impostorProbesCount` (where an impostor
 *   probe from a person not in `enrolled/` is falsely accepted as an enrolled person).
 */
class FaceEvaluator(
    private val bitmapLoader: (File) -> Bitmap? = { file -> BitmapFactory.decodeFile(file.absolutePath) },
    private val fileEmbedderOverride: ((File) -> FloatArray?)? = null
) {
    companion object {
        const val DIR_ENROLLED = "enrolled"
        const val DIR_PROBES = "probes"
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp")
        private val UNKNOWN_FOLDER_NAMES = setOf("unknown", "impostor", "impostors", "unregistered")
    }

    fun evaluateFolder(
        folder: File,
        embedder: FaceEmbedder,
        detector: FaceDetectorEngine? = null,
        minSimilarity: Float = FaceMatchingPolicy.MIN_COSINE_SIMILARITY,
        minMargin: Float = FaceMatchingPolicy.MIN_SECOND_BEST_MARGIN
    ): FaceEvaluationReport {
        val enrolledRoot = File(folder, DIR_ENROLLED)
        val probesRoot = File(folder, DIR_PROBES)

        if (!folder.exists() || !enrolledRoot.isDirectory || !probesRoot.isDirectory) {
            return emptyReport(embedder.modelDescription, minSimilarity, minMargin)
        }

        val enrolledPeople = mutableListOf<RegisteredPerson>()
        var enrolledImagesCount = 0

        val personDirs = enrolledRoot.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }.orEmpty()
        for (personDir in personDirs) {
            val personName = personDir.name.trim()
            if (personName.isEmpty()) continue
            val embeddings = mutableListOf<FloatArray>()
            val imageFiles = listImages(personDir)
            for (imgFile in imageFiles) {
                val vec = extractEmbeddingFromFile(imgFile, embedder, detector)
                if (vec != null) {
                    embeddings += vec
                    enrolledImagesCount += 1
                }
            }
            if (embeddings.isNotEmpty()) {
                enrolledPeople += RegisteredPerson(
                    id = "eval-${personName.lowercase(Locale.ROOT)}",
                    name = personName,
                    embeddings = embeddings,
                    createdAtMs = 0L
                )
            }
        }

        if (enrolledPeople.isEmpty()) {
            return emptyReport(embedder.modelDescription, minSimilarity, minMargin)
        }

        val enrolledByLowerName = enrolledPeople.associateBy { it.name.lowercase(Locale.ROOT) }
        var genuineProbes = 0
        var impostorProbes = 0
        var falseRejects = 0
        var falseAccepts = 0
        var falseIdentifications = 0

        val probeSubdirs = probesRoot.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }.orEmpty()
        for (probeDir in probeSubdirs) {
            val labelLower = probeDir.name.trim().lowercase(Locale.ROOT)
            val expectedPerson = if (labelLower in UNKNOWN_FOLDER_NAMES) {
                null
            } else {
                enrolledByLowerName[labelLower]
            }

            for (imgFile in listImages(probeDir)) {
                val probeVec = extractEmbeddingFromFile(imgFile, embedder, detector) ?: continue
                val match = FaceMatchingPolicy.matchEmbedding(
                    embedding = probeVec,
                    registeredPeople = enrolledPeople,
                    minSimilarity = minSimilarity,
                    minMargin = minMargin
                )

                if (expectedPerson != null) {
                    genuineProbes += 1
                    if (match == null) {
                        falseRejects += 1
                    } else if (match.personId != expectedPerson.id) {
                        falseRejects += 1
                        falseIdentifications += 1
                    }
                } else {
                    impostorProbes += 1
                    if (match != null) {
                        falseAccepts += 1
                    }
                }
            }
        }

        val frr = if (genuineProbes > 0) falseRejects.toDouble() / genuineProbes.toDouble() else null
        val far = if (impostorProbes > 0) falseAccepts.toDouble() / impostorProbes.toDouble() else null

        return FaceEvaluationReport(
            embedderDescription = embedder.modelDescription,
            similarityThreshold = minSimilarity,
            marginThreshold = minMargin,
            enrolledPeopleCount = enrolledPeople.size,
            enrolledImagesCount = enrolledImagesCount,
            genuineProbesCount = genuineProbes,
            impostorProbesCount = impostorProbes,
            falseRejects = falseRejects,
            falseAccepts = falseAccepts,
            falseIdentifications = falseIdentifications,
            falseRejectRate = frr,
            falseAcceptRate = far
        )
    }

    private fun extractEmbeddingFromFile(
        file: File,
        embedder: FaceEmbedder,
        detector: FaceDetectorEngine?
    ): FloatArray? {
        fileEmbedderOverride?.let { overrideFn ->
            return overrideFn(file)?.let { FaceMatchingPolicy.l2Normalize(it) }
        }
        val bmp = bitmapLoader(file) ?: return null
        try {
            val face = if (detector != null) {
                detector.detectFaces(bmp).maxByOrNull { it.box.area }
            } else {
                DetectedFace(
                    box = NormalizedBox(0.1f, 0.1f, 0.9f, 0.9f),
                    confidence = 0.99f,
                    sharpnessScore = 100.0
                )
            } ?: return null

            val aligned = FaceAligner.alignFace(bmp, face)
            return try {
                embedder.embed(aligned)?.let { FaceMatchingPolicy.l2Normalize(it) }
            } finally {
                if (aligned !== bmp && !aligned.isRecycled) {
                    aligned.recycle()
                }
            }
        } finally {
            if (!bmp.isRecycled) {
                bmp.recycle()
            }
        }
    }

    private fun listImages(dir: File): List<File> =
        dir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase(Locale.ROOT) in IMAGE_EXTENSIONS }
            ?.sortedBy { it.name }
            .orEmpty()

    private fun emptyReport(
        description: String,
        minSimilarity: Float,
        minMargin: Float
    ) = FaceEvaluationReport(
        embedderDescription = description,
        similarityThreshold = minSimilarity,
        marginThreshold = minMargin,
        enrolledPeopleCount = 0,
        enrolledImagesCount = 0,
        genuineProbesCount = 0,
        impostorProbesCount = 0,
        falseRejects = 0,
        falseAccepts = 0,
        falseIdentifications = 0,
        falseRejectRate = null,
        falseAcceptRate = null
    )
}
