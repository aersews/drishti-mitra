package org.drishtimitra.app.domain

import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * High-level state of the push-to-talk speech recognizer, exposed in UI state
 * and displayed on the Voice Debug screen.
 */
enum class VoiceRecognizerState(val labelHi: String, val labelEn: String) {
    IDLE("निष्क्रिय (Idle)", "Idle"),
    CHECKING_AVAILABILITY("उपलब्धता जाँच रहे हैं", "Checking availability"),
    STOPPING_TTS("बोलना रोक रहे हैं", "Stopping TTS before listening"),
    READY_FOR_SPEECH("सुनने के लिए तैयार", "Ready for speech"),
    LISTENING("सुन रहा है", "Listening"),
    PROCESSING("आवाज़ समझ रहे हैं", "Processing speech"),
    COMPLETED("पहचान पूरी हुई", "Completed"),
    PERMISSION_DENIED("माइक्रोफ़ोन अनुमति नहीं मिली", "Microphone permission denied"),
    UNAVAILABLE("आवाज़ पहचान सेवा अनुपलब्ध", "Recognition service unavailable"),
    LANGUAGE_PACK_MISSING("भाषा पैक अनुपलब्ध", "Language pack missing"),
    ERROR("त्रुटि", "Error")
}

/**
 * Canonical voice commands supported in Hindi (Devanagari & Romanized) and English.
 */
sealed interface VoiceCommand {
    val debugLabel: String

    data object DescribeScene : VoiceCommand {
        override val debugLabel: String = "DESCRIBE_SCENE"
    }

    data object ReadText : VoiceCommand {
        override val debugLabel: String = "READ_TEXT"
    }

    data object SwitchModel : VoiceCommand {
        override val debugLabel: String = "SWITCH_MODEL"
    }

    data object Repeat : VoiceCommand {
        override val debugLabel: String = "REPEAT"
    }

    data object Stop : VoiceCommand {
        override val debugLabel: String = "STOP"
    }

    data object Yes : VoiceCommand {
        override val debugLabel: String = "YES"
    }

    data object No : VoiceCommand {
        override val debugLabel: String = "NO"
    }

    data object DontAskToday : VoiceCommand {
        override val debugLabel: String = "DONT_ASK_TODAY"
    }

    data object TurnOffFaceRecognition : VoiceCommand {
        override val debugLabel: String = "TURN_OFF_FACE_RECOGNITION"
    }

    data object DeleteEveryone : VoiceCommand {
        override val debugLabel: String = "DELETE_EVERYONE"
    }

    data class ForgetPerson(val targetName: String) : VoiceCommand {
        override val debugLabel: String = "FORGET_PERSON($targetName)"
    }

    data class Unrecognized(val rawText: String) : VoiceCommand {
        override val debugLabel: String = "UNRECOGNIZED"
    }
}

/**
 * Pure Kotlin voice command matcher for Hindi (`hi-IN`, Devanagari + Romanized)
 * and English (`en-IN`), with simple Levenshtein edit-distance fuzzy matching
 * for common speech-to-text recognition variations.
 */
object VoiceCommandMatcher {

    private const val FUZZY_SIMILARITY_THRESHOLD = 0.74f

    private val DESCRIBE_PHRASES = listOf(
        "describe scene", "describe around me", "describe", "explain scene",
        "what is ahead", "whats ahead", "what is around me", "around me", "look ahead",
        "what is in front", "whats in front", "in front of me",
        "aas paas", "aas-paas", "aaspas", "samne kya hai", "mere aas paas",
        "drishya batao", "drishya samjhao", "scene batao",
        "आस-पास", "आस पास", "आसपास", "मेरे आस", "सामने क्या", "आस पास बताओ",
        "दृश्य बताओ", "दृश्य समझाओ", "सीन बताओ", "बताओ", "बताएं", "बताइए"
    )

    private val READ_TEXT_PHRASES = listOf(
        "read text", "read this", "read", "what does it say", "what is written",
        "padho", "padhen", "padhiye", "padh kar", "padh ke", "kya likha", "likha hai",
        "likhawat padho", "text padho",
        "पढ़ो", "पढो", "पढ़ें", "पढ़िए", "पढ़कर", "पढ़ के", "क्या लिखा", "लिखा है",
        "लिखावट", "लिखावट पढ़ो", "टेक्स्ट पढ़ो", "रीड टेक्स्ट", "रीड"
    )

    private val SWITCH_MODEL_PHRASES = listOf(
        "switch model", "change model", "next model", "toggle model", "change detector",
        "switch detector", "model badlo", "model change karo", "doosra model", "dusra model",
        "मॉडल बदलो", "मोडल बदलो", "मॉडल बदलें", "दूसरा मॉडल", "मॉडल चेंज करो",
        "स्विच मॉडल", "डिटेक्टर बदलो"
    )

    private val REPEAT_PHRASES = listOf(
        "repeat", "say again", "speak again", "listen again", "hear again", "what did you say",
        "phir se bolo", "fir se bolo", "phir se sunao", "fir se sunao", "dohrao", "repeat karo",
        "फिर से बोलो", "फिर से सुनें", "फिर से सुनाओ", "दोहराओ", "दोहराएं", "दोबारा बोलो", "रिपीट"
    )

    private val STOP_PHRASES = listOf(
        "stop", "cancel", "quiet", "silence", "shut up", "abort", "halt",
        "ruko", "band karo", "chup", "radd karo", "stop karo",
        "रुको", "रुकिए", "बंद करो", "चुप", "रद्द करो", "रद्द करें", "रोको", "स्टॉप"
    )

    private val YES_PHRASES = listOf(
        "yes", "yeah", "yep", "yup", "yes please", "sure", "ok", "okay", "correct", "right", "affirmative",
        "save", "save it", "save data", "save person", "register", "add",
        "haan", "han", "ha", "haan ji", "hanji", "haan bhai", "bilkul", "sahi", "sahi hai", "theek hai",
        "हाँ", "हा", "हां", "हाँ जी", "हां जी", "जी हाँ", "जी", "बिल्कुल", "सही", "सही है",
        "ठीक", "ठीक है", "अच्छा", "जरूर", "ज़रूर", "या", "यस सर",
        "यस", "येस", "यास", "सेव", "सेव करो", "सेव कर दो", "नाम जोड़ो", "जोड़ो", "जोड़ दो", "रजिस्टर"
    )

    private val NO_PHRASES = listOf(
        "no", "nope", "nah", "not now", "wrong", "incorrect", "negative", "skip", "dont save", "don't save",
        "nahi", "nahin", "naheen", "nahee", "na", "nahi ji", "galat", "abhi nahi",
        "नहीं", "नही", "ना", "नहीं जी", "गलत", "अभी नहीं", "नो", "मत जोड़ो", "मत सेव करो", "रहने दो", "छोड़ो"
    )

    private val DONT_ASK_TODAY_PHRASES = listOf(
        "don't ask again today", "do not ask again today", "don't ask today",
        "do not ask today", "stop asking today", "never ask today",
        "aaj phir mat poocho", "aaj fir mat pucho", "aaj mat pucho",
        "आज फिर मत पूछो", "आज मत पूछो", "आज फिर मत पूछना", "आज दोबारा मत पूछो"
    )

    private val TURN_OFF_FACE_PHRASES = listOf(
        "turn off face recognition", "disable face recognition", "stop face recognition",
        "turn off known people", "disable known people",
        "chehra pehchan band", "chehra pahchan band",
        "चेहरा पहचान बंद", "चेहरे की पहचान बंद", "परिचित लोग बंद"
    )

    private val DELETE_EVERYONE_PHRASES = listOf(
        "delete everyone", "forget everyone", "remove everyone", "clear all faces",
        "delete all faces", "sabko hatao", "sab ko hatao", "sabko bhool jao",
        "सबको हटाओ", "सब को हटाओ", "सबको हटा दो", "सभी को हटाओ", "सबको भूल जाओ"
    )

    /**
     * Classifies a spoken [transcript] (or list of N-best alternatives) into a [VoiceCommand].
     */
    fun match(transcript: String): VoiceCommand {
        val normalized = normalize(transcript)
        if (normalized.isEmpty()) return VoiceCommand.Unrecognized(transcript)

        // 1. Check specific privacy/face commands first so they are not shadowed by shorter words.
        // Destructive "delete everyone" MUST match explicitly (allowFuzzy = false) so phrases like
        // "राहुल को भूल जाओ" cannot fuzzy-match "सबको भूल जाओ".
        if (matchesPhraseList(normalized, TURN_OFF_FACE_PHRASES, allowFuzzy = true)) {
            return VoiceCommand.TurnOffFaceRecognition
        }
        if (matchesPhraseList(normalized, DELETE_EVERYONE_PHRASES, allowFuzzy = false)) {
            return VoiceCommand.DeleteEveryone
        }
        PhraseBook.parseForgetPersonCommand(transcript)?.let { name ->
            return VoiceCommand.ForgetPerson(name)
        }
        if (matchesPhraseList(normalized, DONT_ASK_TODAY_PHRASES, allowFuzzy = true)) {
            return VoiceCommand.DontAskToday
        }

        // 2. Core required voice commands (Hindi + English + fuzzy matching):
        //    describe scene, read text, switch model, repeat, stop, yes, no.
        if (matchesPhraseList(normalized, SWITCH_MODEL_PHRASES, allowFuzzy = true)) {
            return VoiceCommand.SwitchModel
        }
        if (matchesPhraseList(normalized, READ_TEXT_PHRASES, allowFuzzy = true)) {
            return VoiceCommand.ReadText
        }
        if (matchesPhraseList(normalized, REPEAT_PHRASES, allowFuzzy = true)) {
            return VoiceCommand.Repeat
        }
        if (matchesStopCommand(normalized)) {
            return VoiceCommand.Stop
        }
        if (matchesPhraseList(normalized, DESCRIBE_PHRASES, allowFuzzy = true)) {
            return VoiceCommand.DescribeScene
        }
        if (matchesExactOrFuzzyShort(normalized, YES_PHRASES)) {
            return VoiceCommand.Yes
        }
        if (matchesExactOrFuzzyShort(normalized, NO_PHRASES)) {
            return VoiceCommand.No
        }

        return VoiceCommand.Unrecognized(transcript)
    }

    /**
     * Evaluates a list of N-best speech recognition hypotheses in order and returns
     * the first recognized [VoiceCommand], or [VoiceCommand.Unrecognized] with the top
     * transcript if none matched.
     */
    fun matchBest(candidates: List<String>): VoiceCommand {
        val nonBlank = candidates.map { it.trim() }.filter { it.isNotEmpty() }
        if (nonBlank.isEmpty()) return VoiceCommand.Unrecognized("")
        for (candidate in nonBlank) {
            val matched = match(candidate)
            if (matched !is VoiceCommand.Unrecognized) {
                return matched
            }
        }
        return VoiceCommand.Unrecognized(nonBlank.first())
    }

    fun normalize(raw: String): String =
        raw.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("[.,!?।\"'`\\-_]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun matchesStopCommand(normalized: String): Boolean {
        for (phrase in STOP_PHRASES) {
            val p = normalize(phrase)
            if (normalized == p || normalized.startsWith("$p ") || normalized.endsWith(" $p")) {
                return true
            }
            if (p.length >= 4 && similarity(normalized, p) >= 0.75f) {
                return true
            }
        }
        return false
    }

    private fun matchesExactOrFuzzyShort(normalized: String, phrases: List<String>): Boolean {
        val tokens = normalized.split(' ').filter { it.isNotEmpty() }
        val checkingYes = phrases === YES_PHRASES
        val hasNegation = checkingYes && (
            tokens.any {
                it in setOf("no", "not", "nope", "nah", "nahi", "nahin", "nahee", "naheen", "dont", "mat", "नहीं", "नही", "ना", "मत")
            } || normalized.contains("don t")
        )
        if (hasNegation) return false
        for (phrase in phrases) {
            val p = normalize(phrase)
            if (p.isEmpty()) continue
            if (normalized == p || normalized.startsWith("$p ") || normalized.endsWith(" $p")) {
                return true
            }
            val pTokens = p.split(' ').filter { it.isNotEmpty() }
            if (pTokens.size == 1 && tokens.contains(p)) {
                return true
            }
            if (pTokens.size > 1 && normalized.contains(p)) {
                return true
            }
            if (tokens.size == 1 && p.length >= 3 && normalized.length >= 3) {
                val dist = levenshteinDistance(normalized, p)
                if (dist <= 1) return true
            }
        }
        return false
    }

    internal fun matchesPhraseList(
        normalizedInput: String,
        phrases: List<String>,
        allowFuzzy: Boolean
    ): Boolean {
        if (normalizedInput.isEmpty()) return false
        val inputTokens = normalizedInput.split(' ').filter { it.isNotEmpty() }

        for (rawPhrase in phrases) {
            val phrase = normalize(rawPhrase)
            if (phrase.isEmpty()) continue
            val phraseTokens = phrase.split(' ').filter { it.isNotEmpty() }

            // 1. Exact match or token-aligned phrase containment
            if (normalizedInput == phrase) {
                return true
            }
            if (phraseTokens.size == 1) {
                if (inputTokens.contains(phrase)) {
                    return true
                }
            } else if (normalizedInput.contains(phrase)) {
                return true
            }

            if (!allowFuzzy) continue

            // 2. Whole-string fuzzy similarity
            if (phrase.length >= 4 && similarity(normalizedInput, phrase) >= FUZZY_SIMILARITY_THRESHOLD) {
                return true
            }

            // 3. Sliding token window fuzzy similarity (e.g. "please discribe scene now" vs "describe scene")
            if (phraseTokens.isNotEmpty() && inputTokens.size >= phraseTokens.size) {
                val windowSize = phraseTokens.size
                for (start in 0..(inputTokens.size - windowSize)) {
                    val window = inputTokens.subList(start, start + windowSize).joinToString(" ")
                    if (window.length >= 4 && similarity(window, phrase) >= FUZZY_SIMILARITY_THRESHOLD) {
                        return true
                    }
                }
            }
        }
        return false
    }

    /**
     * Normalized Levenshtein similarity in `[0.0, 1.0]`.
     */
    fun similarity(a: String, b: String): Float {
        if (a == b) return 1f
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1f
        val dist = levenshteinDistance(a, b)
        return (1f - dist.toFloat() / maxLen.toFloat()).coerceIn(0f, 1f)
    }

    /**
     * Classic Levenshtein edit distance between [a] and [b].
     */
    fun levenshteinDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)

        for (i in 1..a.length) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }
}
