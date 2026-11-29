package org.drishtimitra.app.vision

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import org.drishtimitra.app.domain.DistanceBand
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.domain.ObjectKind
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Ground-truth annotation for a single object in an evaluation image.
 * If [box] is null, evaluation falls back to image-level class presence for
 * that annotation. [expectedDistance] is optional; when provided, distance-band
 * accuracy is measured honestly over matched detections.
 */
data class GroundTruthObject(
    val kind: ObjectKind,
    val box: NormalizedBox? = null,
    val expectedDistance: DistanceBand? = null
)

/**
 * A single labelled image entry in an evaluation dataset.
 */
data class LabelledImageSample(
    val id: String,
    val groundTruth: List<GroundTruthObject>,
    val bitmapLoader: () -> Bitmap?
)

/**
 * Real measured precision and recall for one [ObjectKind].
 * [precision] is null when `truePositives + falsePositives == 0`.
 * [recall] is null when `truePositives + falseNegatives == 0`.
 */
data class ClassEvaluationMetrics(
    val kind: ObjectKind,
    val truePositives: Int,
    val falsePositives: Int,
    val falseNegatives: Int
) {
    val precision: Double?
        get() {
            val denom = truePositives + falsePositives
            return if (denom > 0) truePositives.toDouble() / denom else null
        }

    val recall: Double?
        get() {
            val denom = truePositives + falseNegatives
            return if (denom > 0) truePositives.toDouble() / denom else null
        }
}

/**
 * Aggregate report produced by running a [Detector] over a folder of labelled
 * images on the current device. Contains zero synthetic or hardcoded numbers.
 */
data class EvaluationReport(
    val modelId: String,
    val modelDescription: String,
    val datasetPath: String,
    val evaluatedImages: Int,
    val skippedImages: Int,
    val averageLatencyMs: Double,
    val minLatencyMs: Long,
    val maxLatencyMs: Long,
    val perClass: Map<ObjectKind, ClassEvaluationMetrics>,
    val distanceBandEvaluated: Int = 0,
    val distanceBandExactMatches: Int = 0,
    val distanceBandWithinOneMatches: Int = 0
) {
    val totalTruePositives: Int
        get() = perClass.values.sumOf { it.truePositives }

    val totalFalsePositives: Int
        get() = perClass.values.sumOf { it.falsePositives }

    val totalFalseNegatives: Int
        get() = perClass.values.sumOf { it.falseNegatives }

    val microPrecision: Double?
        get() {
            val denom = totalTruePositives + totalFalsePositives
            return if (denom > 0) totalTruePositives.toDouble() / denom else null
        }

    val microRecall: Double?
        get() {
            val denom = totalTruePositives + totalFalseNegatives
            return if (denom > 0) totalTruePositives.toDouble() / denom else null
        }

    val distanceBandExactAccuracy: Double?
        get() = if (distanceBandEvaluated > 0) {
            distanceBandExactMatches.toDouble() / distanceBandEvaluated
        } else {
            null
        }

    val distanceBandWithinOneAccuracy: Double?
        get() = if (distanceBandEvaluated > 0) {
            distanceBandWithinOneMatches.toDouble() / distanceBandEvaluated
        } else {
            null
        }
}

/**
 * Debug-only evaluation harness that runs a [Detector] over a folder of
 * labelled images and reports per-class precision/recall, distance-band accuracy,
 * and average inference latency on the current device.
 *
 * Supported folder layouts:
 * 1. `<folder>/annotations.csv` with rows:
 *    `relative_image_path,label[,left,top,right,bottom[,distance_band]]` (normalized [0,1] boxes)
 * 2. Subfolder per class: `<folder>/<label>/<image>.jpg|png|webp`, with optional
 *    sidecar `<image>.txt` lines (`[label] left top right bottom [distance_band]` in [0,1]).
 */
class DetectorEvaluator(
    private val iouThreshold: Float = DEFAULT_IOU_THRESHOLD,
    private val clockNs: () -> Long = { SystemClock.elapsedRealtimeNanos() },
    private val bitmapDecoder: (File) -> Bitmap? = { file -> BitmapFactory.decodeFile(file.absolutePath) }
) {

    companion object {
        const val DEFAULT_IOU_THRESHOLD = 0.50f
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp")

        fun iou(a: NormalizedBox, b: NormalizedBox): Float {
            val interLeft = max(a.left, b.left)
            val interTop = max(a.top, b.top)
            val interRight = min(a.right, b.right)
            val interBottom = min(a.bottom, b.bottom)
            val interWidth = (interRight - interLeft).coerceAtLeast(0f)
            val interHeight = (interBottom - interTop).coerceAtLeast(0f)
            val interArea = interWidth * interHeight
            if (interArea <= 0f) return 0f
            val unionArea = a.area + b.area - interArea
            return if (unionArea > 0f) (interArea / unionArea).coerceIn(0f, 1f) else 0f
        }

        fun parseLabel(raw: String): ObjectKind? {
            val cleaned = raw.trim()
            if (cleaned.isEmpty()) return null
            ObjectKind.fromCocoLabel(cleaned)?.let { return it }
            return ObjectKind.entries.firstOrNull { kind ->
                kind.name.equals(cleaned, ignoreCase = true) ||
                    kind.labelEn.equals(cleaned, ignoreCase = true) ||
                    kind.labelHi == cleaned
            }
        }

        fun parseDistanceBand(raw: String?): DistanceBand? {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isEmpty()) return null
            val norm = cleaned.lowercase(Locale.ROOT).replace('-', '_').replace(' ', '_')
            return when (norm) {
                "very_close", "veryclose", "1m", "बहुत_पास" -> DistanceBand.VERY_CLOSE
                "close", "2m", "पास" -> DistanceBand.CLOSE
                "nearby", "a_little_far", "little_far", "थोड़ी_दूर" -> DistanceBand.NEARBY
                "far", "3m", "दूर" -> DistanceBand.FAR
                else -> DistanceBand.entries.firstOrNull { band ->
                    band.name.equals(cleaned, ignoreCase = true) ||
                        band.labelEn.equals(cleaned, ignoreCase = true) ||
                        band.labelHi == cleaned
                }
            }
        }

        fun exportReportsToJson(
            reports: List<EvaluationReport>,
            deviceManufacturer: String = Build.MANUFACTURER.orEmpty(),
            deviceModel: String = Build.MODEL.orEmpty(),
            androidRelease: String = Build.VERSION.RELEASE.orEmpty(),
            sdkInt: Int = Build.VERSION.SDK_INT
        ): String {
            val root = JSONObject()
            root.put("deviceManufacturer", deviceManufacturer)
            root.put("deviceModel", deviceModel)
            root.put("androidRelease", androidRelease)
            root.put("sdkInt", sdkInt)
            root.put("generatedAtEpochMs", System.currentTimeMillis())

            val array = JSONArray()
            for (report in reports) {
                val obj = JSONObject()
                obj.put("modelId", report.modelId)
                obj.put("modelDescription", report.modelDescription)
                obj.put("datasetPath", report.datasetPath)
                obj.put("evaluatedImages", report.evaluatedImages)
                obj.put("skippedImages", report.skippedImages)
                obj.put("averageLatencyMs", report.averageLatencyMs)
                obj.put("minLatencyMs", report.minLatencyMs)
                obj.put("maxLatencyMs", report.maxLatencyMs)
                obj.put("totalTruePositives", report.totalTruePositives)
                obj.put("totalFalsePositives", report.totalFalsePositives)
                obj.put("totalFalseNegatives", report.totalFalseNegatives)
                obj.put("microPrecision", report.microPrecision ?: JSONObject.NULL)
                obj.put("microRecall", report.microRecall ?: JSONObject.NULL)
                obj.put("distanceBandEvaluated", report.distanceBandEvaluated)
                obj.put("distanceBandExactMatches", report.distanceBandExactMatches)
                obj.put("distanceBandWithinOneMatches", report.distanceBandWithinOneMatches)
                obj.put("distanceBandExactAccuracy", report.distanceBandExactAccuracy ?: JSONObject.NULL)
                obj.put("distanceBandWithinOneAccuracy", report.distanceBandWithinOneAccuracy ?: JSONObject.NULL)

                val perClassJson = JSONObject()
                for ((kind, metric) in report.perClass) {
                    val mObj = JSONObject()
                    mObj.put("labelEn", kind.labelEn)
                    mObj.put("labelHi", kind.labelHi)
                    mObj.put("truePositives", metric.truePositives)
                    mObj.put("falsePositives", metric.falsePositives)
                    mObj.put("falseNegatives", metric.falseNegatives)
                    mObj.put("precision", metric.precision ?: JSONObject.NULL)
                    mObj.put("recall", metric.recall ?: JSONObject.NULL)
                    perClassJson.put(kind.name, mObj)
                }
                obj.put("perClass", perClassJson)
                array.put(obj)
            }
            root.put("reports", array)
            return root.toString(2)
        }
    }

    private data class DistanceMatchCounter(
        var evaluated: Int = 0,
        var exactMatches: Int = 0,
        var withinOneMatches: Int = 0
    )

    /**
     * Discovers labelled images from [folder] and runs [detector] over every
     * decodable image.
     */
    fun evaluateFolder(
        folder: File,
        detector: Detector,
        onProgress: ((completed: Int, total: Int) -> Unit)? = null
    ): EvaluationReport {
        val samples = loadSamplesFromFolder(folder)
        return evaluateSamples(
            datasetPath = folder.absolutePath,
            samples = samples,
            detector = detector,
            onProgress = onProgress
        )
    }

    /**
     * Runs [detector] over an explicit list of [LabelledImageSample]s and
     * computes per-class precision, recall, distance-band accuracy, and latency.
     */
    fun evaluateSamples(
        datasetPath: String,
        samples: List<LabelledImageSample>,
        detector: Detector,
        onProgress: ((completed: Int, total: Int) -> Unit)? = null
    ): EvaluationReport {
        val tpByClass = IntArray(ObjectKind.entries.size)
        val fpByClass = IntArray(ObjectKind.entries.size)
        val fnByClass = IntArray(ObjectKind.entries.size)
        val distanceCounter = DistanceMatchCounter()

        var evaluated = 0
        var skipped = 0
        var totalLatencyNs = 0L
        var minLatencyMs = Long.MAX_VALUE
        var maxLatencyMs = 0L

        for ((index, sample) in samples.withIndex()) {
            val bitmap = try {
                sample.bitmapLoader()
            } catch (_: Throwable) {
                null
            }
            if (bitmap == null) {
                skipped++
                onProgress?.invoke(index + 1, samples.size)
                continue
            }

            try {
                val startNs = clockNs()
                val predictions = detector.detect(bitmap)
                val elapsedNs = max(1L, clockNs() - startNs)
                val latencyMs = max(1L, elapsedNs / 1_000_000L)

                evaluated++
                totalLatencyNs += elapsedNs
                minLatencyMs = min(minLatencyMs, latencyMs)
                maxLatencyMs = max(maxLatencyMs, latencyMs)

                scoreSingleImage(
                    predictions = predictions,
                    groundTruth = sample.groundTruth,
                    tpByClass = tpByClass,
                    fpByClass = fpByClass,
                    fnByClass = fnByClass,
                    distanceCounter = distanceCounter
                )
            } finally {
                bitmap.recycle()
            }
            onProgress?.invoke(index + 1, samples.size)
        }

        val perClass = LinkedHashMap<ObjectKind, ClassEvaluationMetrics>()
        for (kind in ObjectKind.entries) {
            val tp = tpByClass[kind.ordinal]
            val fp = fpByClass[kind.ordinal]
            val fn = fnByClass[kind.ordinal]
            if (tp > 0 || fp > 0 || fn > 0) {
                perClass[kind] = ClassEvaluationMetrics(
                    kind = kind,
                    truePositives = tp,
                    falsePositives = fp,
                    falseNegatives = fn
                )
            }
        }

        val avgLatencyMs = if (evaluated > 0) {
            (totalLatencyNs.toDouble() / 1_000_000.0) / evaluated
        } else {
            0.0
        }

        return EvaluationReport(
            modelId = detector.modelId,
            modelDescription = detector.modelDescription,
            datasetPath = datasetPath,
            evaluatedImages = evaluated,
            skippedImages = skipped,
            averageLatencyMs = avgLatencyMs,
            minLatencyMs = if (evaluated > 0) minLatencyMs else 0L,
            maxLatencyMs = if (evaluated > 0) maxLatencyMs else 0L,
            perClass = perClass,
            distanceBandEvaluated = distanceCounter.evaluated,
            distanceBandExactMatches = distanceCounter.exactMatches,
            distanceBandWithinOneMatches = distanceCounter.withinOneMatches
        )
    }

    fun loadSamplesFromFolder(folder: File): List<LabelledImageSample> {
        if (!folder.exists() || !folder.isDirectory) return emptyList()

        val csvFile = File(folder, "annotations.csv")
        if (csvFile.isFile) {
            return parseAnnotationsCsv(folder, csvFile)
        }

        val samples = mutableListOf<LabelledImageSample>()
        val subDirs = folder.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }.orEmpty()
        for (subDir in subDirs) {
            val dirKind = parseLabel(subDir.name) ?: continue
            val images = subDir.listFiles()
                ?.filter { it.isFile && it.extension.lowercase(Locale.ROOT) in IMAGE_EXTENSIONS }
                ?.sortedBy { it.name }
                .orEmpty()

            for (imageFile in images) {
                val sidecar = File(subDir, "${imageFile.nameWithoutExtension}.txt")
                val gtObjects = if (sidecar.isFile) {
                    parseSidecarFile(sidecar, defaultKind = dirKind)
                } else {
                    listOf(GroundTruthObject(kind = dirKind, box = null))
                }
                samples += LabelledImageSample(
                    id = "${subDir.name}/${imageFile.name}",
                    groundTruth = gtObjects,
                    bitmapLoader = { bitmapDecoder(imageFile) }
                )
            }
        }
        return samples
    }

    private fun parseAnnotationsCsv(rootFolder: File, csvFile: File): List<LabelledImageSample> {
        val grouped = LinkedHashMap<String, MutableList<GroundTruthObject>>()
        csvFile.forEachLine { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachLine
            val parts = line.split(",").map { it.trim() }
            if (parts.size < 2) return@forEachLine
            if (parts[0].equals("filename", ignoreCase = true) ||
                parts[0].equals("image", ignoreCase = true)
            ) {
                return@forEachLine
            }

            val relPath = parts[0]
            val kind = parseLabel(parts[1]) ?: return@forEachLine
            val box = if (parts.size >= 6) {
                parseNormalizedBox(parts[2], parts[3], parts[4], parts[5])
            } else {
                null
            }
            val expectedDistance = when {
                parts.size >= 7 -> parseDistanceBand(parts[6])
                parts.size == 3 -> parseDistanceBand(parts[2])
                else -> null
            }
            grouped.getOrPut(relPath) { mutableListOf() }
                .add(GroundTruthObject(kind, box, expectedDistance))
        }

        return grouped.mapNotNull { (relPath, gtList) ->
            val imageFile = File(rootFolder, relPath)
            if (!imageFile.isFile) return@mapNotNull null
            LabelledImageSample(
                id = relPath,
                groundTruth = gtList,
                bitmapLoader = { bitmapDecoder(imageFile) }
            )
        }
    }

    private fun parseSidecarFile(sidecar: File, defaultKind: ObjectKind): List<GroundTruthObject> {
        val list = mutableListOf<GroundTruthObject>()
        sidecar.forEachLine { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachLine
            val tokens = line.split(Regex("\\s+"))
            when {
                tokens.size >= 6 -> {
                    val kind = parseLabel(tokens[0]) ?: defaultKind
                    val box = parseNormalizedBox(tokens[1], tokens[2], tokens[3], tokens[4])
                    val dist = parseDistanceBand(tokens[5])
                    list += GroundTruthObject(kind, box, dist)
                }
                tokens.size == 5 -> {
                    val kind = parseLabel(tokens[0])
                    if (kind != null) {
                        val box = parseNormalizedBox(tokens[1], tokens[2], tokens[3], tokens[4])
                        list += GroundTruthObject(kind, box)
                    } else {
                        val box = parseNormalizedBox(tokens[0], tokens[1], tokens[2], tokens[3])
                        val dist = parseDistanceBand(tokens[4])
                        list += GroundTruthObject(defaultKind, box, dist)
                    }
                }
                tokens.size == 4 -> {
                    val box = parseNormalizedBox(tokens[0], tokens[1], tokens[2], tokens[3])
                    list += GroundTruthObject(defaultKind, box)
                }
                tokens.size == 2 -> {
                    val kind = parseLabel(tokens[0]) ?: defaultKind
                    val dist = parseDistanceBand(tokens[1])
                    list += GroundTruthObject(kind, null, dist)
                }
                tokens.size == 1 -> {
                    val kind = parseLabel(tokens[0])
                    if (kind != null) {
                        list += GroundTruthObject(kind, null)
                    } else {
                        parseDistanceBand(tokens[0])?.let { dist ->
                            list += GroundTruthObject(defaultKind, null, dist)
                        }
                    }
                }
            }
        }
        return if (list.isEmpty()) listOf(GroundTruthObject(defaultKind, null)) else list
    }

    private fun parseNormalizedBox(
        leftStr: String,
        topStr: String,
        rightStr: String,
        bottomStr: String
    ): NormalizedBox? {
        val l = leftStr.toFloatOrNull() ?: return null
        val t = topStr.toFloatOrNull() ?: return null
        val r = rightStr.toFloatOrNull() ?: return null
        val b = bottomStr.toFloatOrNull() ?: return null
        if (r <= l || b <= t) return null
        return NormalizedBox(
            left = l.coerceIn(0f, 1f),
            top = t.coerceIn(0f, 1f),
            right = r.coerceIn(0f, 1f),
            bottom = b.coerceIn(0f, 1f)
        )
    }

    private fun scoreSingleImage(
        predictions: List<org.drishtimitra.app.domain.DetectedObject>,
        groundTruth: List<GroundTruthObject>,
        tpByClass: IntArray,
        fpByClass: IntArray,
        fnByClass: IntArray,
        distanceCounter: DistanceMatchCounter
    ) {
        for (kind in ObjectKind.entries) {
            val predsForKind = predictions
                .filter { it.kind == kind }
                .sortedByDescending { it.confidence }
            val gtForKind = groundTruth.filter { it.kind == kind }

            if (predsForKind.isEmpty() && gtForKind.isEmpty()) continue

            val gtWithBoxes = gtForKind.filter { it.box != null }
            if (gtWithBoxes.isNotEmpty() && gtWithBoxes.size == gtForKind.size) {
                val matchedGt = BooleanArray(gtWithBoxes.size)
                var tp = 0
                var fp = 0
                for (pred in predsForKind) {
                    var bestIdx = -1
                    var bestIou = 0f
                    for (gtIdx in gtWithBoxes.indices) {
                        if (matchedGt[gtIdx]) continue
                        val candidateIou = iou(pred.box, gtWithBoxes[gtIdx].box!!)
                        if (candidateIou >= iouThreshold && candidateIou > bestIou) {
                            bestIou = candidateIou
                            bestIdx = gtIdx
                        }
                    }
                    if (bestIdx >= 0) {
                        matchedGt[bestIdx] = true
                        tp++
                        val expectedDist = gtWithBoxes[bestIdx].expectedDistance
                        if (expectedDist != null) {
                            distanceCounter.evaluated++
                            if (pred.distance == expectedDist) {
                                distanceCounter.exactMatches++
                                distanceCounter.withinOneMatches++
                            } else if (abs(pred.distance.urgency - expectedDist.urgency) <= 1) {
                                distanceCounter.withinOneMatches++
                            }
                        }
                    } else {
                        fp++
                    }
                }
                val fn = matchedGt.count { !it }
                tpByClass[kind.ordinal] += tp
                fpByClass[kind.ordinal] += fp
                fnByClass[kind.ordinal] += fn
            } else {
                // Class-level presence matching when bounding boxes are not supplied
                val predCount = predsForKind.size
                val gtCount = gtForKind.size
                val tp = min(predCount, gtCount)
                val fp = max(0, predCount - gtCount)
                val fn = max(0, gtCount - predCount)
                tpByClass[kind.ordinal] += tp
                fpByClass[kind.ordinal] += fp
                fnByClass[kind.ordinal] += fn

                if (predCount == 1 && gtCount == 1) {
                    val expectedDist = gtForKind.first().expectedDistance
                    if (expectedDist != null) {
                        val pred = predsForKind.first()
                        distanceCounter.evaluated++
                        if (pred.distance == expectedDist) {
                            distanceCounter.exactMatches++
                            distanceCounter.withinOneMatches++
                        } else if (abs(pred.distance.urgency - expectedDist.urgency) <= 1) {
                            distanceCounter.withinOneMatches++
                        }
                    }
                }
            }
        }
    }
}

