package org.drishtimitra.app.domain

import java.util.Locale
import kotlin.math.max

/**
 * The two spoken languages. Hindi is the default because the primary users are
 * in Bihar; English is available for helpers and for phones without a Hindi
 * speech pack.
 */
enum class AppLanguage(
    val tag: String,
    val locale: Locale,
    val displayName: String,
    val otherDisplayName: String
) {
    HINDI("hi-IN", Locale.forLanguageTag("hi-IN"), "हिन्दी", "English"),
    ENGLISH("en-IN", Locale.forLanguageTag("en-IN"), "English", "हिन्दी");

    fun next(): AppLanguage = if (this == HINDI) ENGLISH else HINDI

    companion object {
        fun fromTag(tag: String?): AppLanguage =
            if (tag == ENGLISH.tag) ENGLISH else HINDI
    }
}

enum class SpeechSpeed(val rate: Float, val labelHi: String, val labelEn: String) {
    SLOW(0.85f, "धीमी", "Slow"),
    NORMAL(1.0f, "सामान्य", "Normal"),
    FAST(1.15f, "तेज़", "Fast");

    fun next(): SpeechSpeed {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    fun label(language: AppLanguage): String =
        if (language == AppLanguage.HINDI) labelHi else labelEn
}

/**
 * Object categories the app actually speaks. This is deliberately a small,
 * indoor-focused subset of the COCO detector output. Keeping the vocabulary
 * short is important: a blind user needs a few reliable words, not 80 labels.
 *
 * `nominalHeightAt1m` is a coarse size prior used only to turn a bounding-box
 * height into a distance band. It is not a metric depth measurement.
 */
enum class ObjectKind(
    val labelHi: String,
    val labelEn: String,
    val priority: Int,
    val nominalHeightAt1m: Float,
    val isFloorObstacle: Boolean
) {
    PERSON("व्यक्ति", "person", 100, 0.85f, true),
    CHAIR("कुर्सी", "chair", 92, 0.45f, true),
    SOFA("सोफ़ा", "sofa", 90, 0.50f, true),
    TABLE("मेज़", "table", 88, 0.40f, true),
    BED("बिस्तर", "bed", 86, 0.45f, true),
    BENCH("बेंच", "bench", 84, 0.45f, true),
    TOILET("शौचालय", "toilet", 78, 0.55f, true),
    FRIDGE("फ्रिज", "refrigerator", 76, 0.80f, true),
    OVEN("ओवन", "oven", 72, 0.45f, true),
    SINK("सिंक", "sink", 68, 0.25f, true),
    BAG("बैग", "bag", 60, 0.25f, true),
    PLANT("पौधा", "plant", 54, 0.45f, true),
    TV("टीवी", "television", 44, 0.45f, false),
    LAPTOP("लैपटॉप", "laptop", 40, 0.18f, false),
    BOTTLE("बोतल", "bottle", 36, 0.20f, false),
    CUP("कप", "cup", 34, 0.14f, false),
    BOWL("कटोरा", "bowl", 32, 0.12f, false),
    PHONE("फ़ोन", "phone", 30, 0.12f, false),
    BOOK("किताब", "book", 28, 0.16f, false),
    VASE("फूलदान", "vase", 26, 0.30f, false);

    fun label(language: AppLanguage): String =
        if (language == AppLanguage.HINDI) labelHi else labelEn

    companion object {
        /**
         * Maps the labels embedded in the COCO model metadata to the short
         * vocabulary above. Anything not in this list is ignored on purpose.
         */
        fun fromCocoLabel(raw: String): ObjectKind? = when (raw.trim().lowercase(Locale.ROOT)) {
            "person" -> PERSON
            "chair" -> CHAIR
            "couch" -> SOFA
            "dining table" -> TABLE
            "bed" -> BED
            "bench" -> BENCH
            "toilet" -> TOILET
            "refrigerator" -> FRIDGE
            "oven", "microwave" -> OVEN
            "sink" -> SINK
            "backpack", "handbag", "suitcase" -> BAG
            "potted plant" -> PLANT
            "tv" -> TV
            "laptop" -> LAPTOP
            "bottle" -> BOTTLE
            "cup", "wine glass" -> CUP
            "bowl" -> BOWL
            "cell phone" -> PHONE
            "book" -> BOOK
            "vase" -> VASE
            else -> null
        }

        /**
         * Maps standard 0-indexed 80-class COCO class IDs (as used by Ultralytics YOLO
         * models such as YOLO26n) to the curated indoor spoken vocabulary.
         *
         * Any COCO class ID outside this indoor list returns `null` so non-relevant
         * classes (e.g. traffic light, sports ball, giraffe) are ignored.
         */
        fun fromCocoClassId(classId: Int): ObjectKind? = when (classId) {
            0 -> PERSON
            13 -> BENCH
            24, 26, 28 -> BAG       // backpack (24), handbag (26), suitcase (28)
            39 -> BOTTLE
            40, 41 -> CUP           // wine glass (40), cup (41)
            45 -> BOWL
            56 -> CHAIR
            57 -> SOFA              // couch / sofa (57)
            58 -> PLANT             // potted plant (58)
            59 -> BED
            60 -> TABLE             // dining table (60)
            61 -> TOILET
            62 -> TV                // tv / tvmonitor (62)
            63 -> LAPTOP
            67 -> PHONE             // cell phone (67)
            68, 69 -> OVEN          // microwave (68), oven (69)
            71 -> SINK
            72 -> FRIDGE            // refrigerator (72)
            73 -> BOOK
            75 -> VASE
            else -> null
        }
    }
}

enum class Direction(val labelHi: String, val labelEn: String) {
    LEFT("बाएँ", "on the left"),
    AHEAD("सामने", "ahead"),
    RIGHT("दाएँ", "on the right");

    fun label(language: AppLanguage): String =
        if (language == AppLanguage.HINDI) labelHi else labelEn
}

/**
 * Coarse distance bands. Deliberately not metres: a monocular box-height
 * estimate cannot support a trustworthy "1 metre" claim for every object and
 * phone camera. "Very close / close / a little far / far" is actionable without
 * pretending to be a tape measure.
 */
enum class DistanceBand(val labelHi: String, val labelEn: String, val urgency: Int) {
    VERY_CLOSE("बहुत पास", "very close", 4),
    CLOSE("पास", "close", 3),
    NEARBY("थोड़ी दूर", "a little far", 2),
    FAR("दूर", "far", 1);

    fun label(language: AppLanguage): String =
        if (language == AppLanguage.HINDI) labelHi else labelEn
}

/** Normalized [0,1] bounding box in the oriented camera frame. */
data class NormalizedBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = max(0.001f, right - left)
    val height: Float get() = max(0.001f, bottom - top)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
    val area: Float get() = width * height
}

/** Raw detector output in pixels, before normalization. */
data class PixelBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class DetectedObject(
    val kind: ObjectKind,
    val confidence: Float,
    val box: NormalizedBox,
    val direction: Direction,
    val distance: DistanceBand,
    val isPathObstacle: Boolean
)

/** A stabilized object that survived the short temporal filter. */
data class TrackedObject(
    val key: String,
    val kind: ObjectKind,
    val confidence: Float,
    val box: NormalizedBox,
    val direction: Direction,
    val distance: DistanceBand,
    val isPathObstacle: Boolean,
    val hits: Int,
    val isConfirmed: Boolean
)

data class FrameResult(
    val detections: List<DetectedObject>,
    val latencyMs: Long,
    val fps: Float
)

data class FrameSnapshot(
    val objects: List<TrackedObject>,
    val alert: TrackedObject?
)

data class SpokenText(val hi: String, val en: String) {
    fun forLanguage(language: AppLanguage): String =
        if (language == AppLanguage.HINDI) hi else en
}
