package org.drishtimitra.app.vision

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.DetectionPolicy
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.domain.TrackedObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

/**
 * Outcome of an on-demand scene explanation request.
 */
sealed class SceneExplainResult {
    data class Success(val sentences: List<String>) : SceneExplainResult()
    data object ModelNotInstalled : SceneExplainResult()
    data object NoFrameAvailable : SceneExplainResult()
    data object LowMemory : SceneExplainResult()
    data object Cancelled : SceneExplainResult()
    data class Failure(val reason: String) : SceneExplainResult()
}

/**
 * Builds the grounded multimodal prompt for the on-device vision-language model.
 */
object ScenePromptBuilder {

    fun buildPrompt(
        detections: List<TrackedObject>,
        language: AppLanguage
    ): String {
        val relevant = detections
            .filter { it.confidence >= DetectionPolicy.MIN_CONFIDENCE }
            .sortedWith(
                compareByDescending<TrackedObject> { it.isPathObstacle }
                    .thenByDescending { it.distance.urgency }
                    .thenByDescending { it.kind.priority }
                    .thenByDescending { it.confidence }
            )
            .take(5)

        return if (language == AppLanguage.HINDI) {
            val grounding = if (relevant.isEmpty()) {
                "डिटेक्टर परिणाम: कोई निश्चित वस्तु नहीं।"
            } else {
                val items = relevant.joinToString("; ") { obj ->
                    "${obj.kind.labelHi} (${obj.direction.labelHi}, ${obj.distance.labelHi})"
                }
                "डिटेक्टर परिणाम: $items।"
            }
            """
            $grounding
            आप एक नेत्रहीन व्यक्ति की सहायता कर रहे हैं।
            केवल वही बताएँ जो इस तस्वीर में साफ़ दिख रहा है।
            वस्तुओं की मोटी दिशा (बाएँ, सामने, दाएँ) और दूरी बताएँ।
            यदि कुछ धुँधला या अनिश्चित हो तो "मुझे पक्का नहीं पता" कहें।
            कभी यह न कहें कि रास्ता साफ़ है या सुरक्षित है।
            सरल हिन्दी में केवल 2 छोटे वाक्यों में उत्तर दें।
            """.trimIndent()
        } else {
            val grounding = if (relevant.isEmpty()) {
                "Detector findings: none confirmed."
            } else {
                val items = relevant.joinToString("; ") { obj ->
                    "${obj.kind.labelEn} (${obj.direction.labelEn}, ${obj.distance.labelEn})"
                }
                "Detector findings: $items."
            }
            """
            $grounding
            You are assisting a blind user.
            Describe only what is visible in the image.
            Mention rough positions (on the left, ahead, on the right; close or far).
            Say "I'm not sure" when unsure or if the view is unclear.
            Never state that a path is safe, clear, or free of obstacles.
            Reply in plain English in at most 2 short sentences.
            """.trimIndent()
        }
    }
}

/**
 * Enforces Non-Negotiable Rule 2 on generated VLM sentences so the model can
 * never claim a path is clear, safe, or free of obstacles.
 */
object SceneSafetySanitizer {

    private val forbiddenSubstrings = listOf(
        "clear",
        "safe",
        "free of obstacle",
        "no obstacle",
        "रास्ता साफ",
        "रास्ता साफ़",
        "सुरक्षित"
    )

    fun sanitizeSentence(raw: String, language: AppLanguage): String {
        val cleaned = raw
            .replace("*", "")
            .replace("#", "")
            .replace("`", "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return ""

        val lower = cleaned.lowercase(Locale.ROOT)
        val hasForbidden = forbiddenSubstrings.any { word -> lower.contains(word) }
        return if (hasForbidden) {
            PhraseBook.safetyShort.forLanguage(language)
        } else {
            cleaned
        }
    }
}

/**
 * Incrementally splits streamed VLM token chunks into complete sentences so TTS
 * can speak sentence-by-sentence while inference is still running.
 */
class SentenceStreamBuffer {

    private val buffer = StringBuilder()

    fun append(chunk: String): List<String> {
        if (chunk.isEmpty()) return emptyList()
        buffer.append(chunk)
        val extracted = mutableListOf<String>()
        while (true) {
            val idx = findFirstSentenceBoundary(buffer)
            if (idx < 0) break
            val sentence = buffer.substring(0, idx + 1).trim()
            buffer.delete(0, idx + 1)
            if (sentence.isNotEmpty()) {
                extracted += sentence
            }
        }
        return extracted
    }

    fun flushRemaining(): String? {
        val remaining = buffer.toString().trim()
        buffer.setLength(0)
        return remaining.ifEmpty { null }
    }

    fun clear() {
        buffer.setLength(0)
    }

    private fun findFirstSentenceBoundary(sb: CharSequence): Int {
        for (i in 0 until sb.length) {
            val ch = sb[i]
            if (ch == '।' || ch == '!' || ch == '?' || ch == '\n') {
                return i
            }
            if (ch == '.') {
                // Avoid splitting inside decimal numbers like "1.5"
                val prevIsDigit = i > 0 && sb[i - 1].isDigit()
                val nextIsDigit = i + 1 < sb.length && sb[i + 1].isDigit()
                if (!prevIsDigit || !nextIsDigit) {
                    return i
                }
            }
        }
        return -1
    }
}

/**
 * Checks whether the device has enough memory headroom to load and run the
 * multi-gigabyte on-device VLM without triggering an Android Low Memory Killer
 * crash.
 */
interface MemoryGuard {
    fun hasEnoughMemory(engineAlreadyLoaded: Boolean): Boolean
}

class AndroidMemoryGuard(private val context: Context) : MemoryGuard {

    companion object {
        // 3.5 GB minimum total device RAM for loading a 2B VLM on-device
        const val MIN_TOTAL_RAM_BYTES = 3_500L * 1024L * 1024L
        // 550 MB minimum available RAM before cold-loading the VLM engine
        const val MIN_COLD_AVAIL_RAM_BYTES = 550L * 1024L * 1024L
        // 200 MB minimum available RAM when the engine is already memory-mapped
        const val MIN_WARM_AVAIL_RAM_BYTES = 200L * 1024L * 1024L
    }

    override fun hasEnoughMemory(engineAlreadyLoaded: Boolean): Boolean {
        return try {
            val am = context.getSystemService(ActivityManager::class.java) ?: return true
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            if (info.lowMemory) return false
            if (info.totalMem in 1 until MIN_TOTAL_RAM_BYTES) return false
            val requiredAvail = if (engineAlreadyLoaded) {
                MIN_WARM_AVAIL_RAM_BYTES
            } else {
                MIN_COLD_AVAIL_RAM_BYTES
            }
            info.availMem >= requiredAvail
        } catch (_: Throwable) {
            true
        }
    }
}

/**
 * Contract for on-device scene explanation.
 */
interface SceneExplainer : AutoCloseable {
    val isModelInstalled: Boolean

    suspend fun explainScene(
        frameBitmap: Bitmap,
        currentDetections: List<TrackedObject>,
        language: AppLanguage,
        onSentence: (sentence: String, isFirst: Boolean) -> Unit
    ): SceneExplainResult

    fun cancel()
}

/**
 * Low-level runner interface wrapping Google's LiteRT-LM (`com.google.ai.edge.litertlm`)
 * `Engine` and `Conversation` APIs so unit tests can also inject deterministic
 * token streams without loading a 2.58 GB `.litertlm` binary on the JVM.
 */
interface LiteRtLmRunner : AutoCloseable {
    val isInitialized: Boolean
    suspend fun streamMultimodalPrompt(
        modelFile: File,
        imagePngBytes: ByteArray,
        prompt: String,
        onTokenChunk: (String) -> Unit
    )
    fun cancelCurrent()
}

/**
 * Production [LiteRtLmRunner] using Google AI Edge's official
 * `com.google.ai.edge.litertlm:litertlm-android` Kotlin API (`Engine`,
 * `EngineConfig`, `Conversation`, `Contents.of(Content.ImageBytes, Content.Text)`).
 */
class OfficialLiteRtLmRunner(
    private val cacheDir: File
) : LiteRtLmRunner {

    companion object {
        private const val TAG = "DrishtiLiteRtLm"
        private const val MAX_NUM_TOKENS = 512
    }

    private val lock = Any()
    private var engine: Engine? = null
    private var loadedModelPath: String? = null

    @Volatile
    private var activeConversation: Conversation? = null

    override val isInitialized: Boolean
        get() = synchronized(lock) { engine?.isInitialized() == true }

    private fun ensureEngine(modelFile: File): Engine = synchronized(lock) {
        val current = engine
        if (current != null && current.isInitialized() && loadedModelPath == modelFile.absolutePath) {
            return current
        }
        try {
            current?.close()
        } catch (_: Throwable) {
        }
        val config = EngineConfig(
            modelPath = modelFile.absolutePath,
            backend = Backend.CPU(),
            visionBackend = Backend.CPU(),
            audioBackend = null,
            maxNumTokens = MAX_NUM_TOKENS,
            maxNumImages = 1,
            cacheDir = cacheDir.absolutePath
        )
        val created = Engine(config)
        created.initialize()
        engine = created
        loadedModelPath = modelFile.absolutePath
        created
    }

    override suspend fun streamMultimodalPrompt(
        modelFile: File,
        imagePngBytes: ByteArray,
        prompt: String,
        onTokenChunk: (String) -> Unit
    ) {
        val activeEngine = ensureEngine(modelFile)
        val conversationConfig = ConversationConfig(
            samplerConfig = SamplerConfig(
                topK = 20,
                topP = 0.9,
                temperature = 0.2
            )
        )
        val conversation = activeEngine.createConversation(conversationConfig)
        activeConversation = conversation
        try {
            val contents = Contents.of(
                Content.ImageBytes(imagePngBytes),
                Content.Text(prompt)
            )
            conversation.sendMessageAsync(contents).collect { message ->
                currentCoroutineContext().ensureActive()
                val chunk = extractText(message)
                if (chunk.isNotEmpty()) {
                    onTokenChunk(chunk)
                }
            }
        } finally {
            activeConversation = null
            try {
                conversation.close()
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to close LiteRT-LM conversation", t)
            }
        }
    }

    override fun cancelCurrent() {
        try {
            activeConversation?.cancelProcess()
        } catch (_: Throwable) {
        }
    }

    override fun close() {
        cancelCurrent()
        synchronized(lock) {
            try {
                engine?.close()
            } catch (_: Throwable) {
            }
            engine = null
            loadedModelPath = null
        }
    }

    private fun extractText(message: Message): String {
        val textParts = message.contents.contents.filterIsInstance<Content.Text>()
        return if (textParts.isNotEmpty()) {
            textParts.joinToString("") { it.text }
        } else {
            message.toString()
        }
    }
}

/**
 * Default [SceneExplainer] implementation backed by [SceneModelStore],
 * [MemoryGuard], and [LiteRtLmRunner].
 */
class LiteRtSceneExplainer(
    private val modelStore: SceneModelStore,
    private val memoryGuard: MemoryGuard,
    private val runner: LiteRtLmRunner
) : SceneExplainer {

    constructor(context: Context, modelStore: SceneModelStore = SceneModelStore(context)) : this(
        modelStore = modelStore,
        memoryGuard = AndroidMemoryGuard(context.applicationContext),
        runner = OfficialLiteRtLmRunner(cacheDir = context.applicationContext.cacheDir)
    )

    companion object {
        private const val TAG = "DrishtiSceneExplainer"
        private const val MAX_IMAGE_DIMENSION = 512

        fun encodeBitmapToPngBytes(bitmap: Bitmap): ByteArray {
            val w = bitmap.width
            val h = bitmap.height
            val scale = if (w > MAX_IMAGE_DIMENSION || h > MAX_IMAGE_DIMENSION) {
                min(MAX_IMAGE_DIMENSION.toFloat() / w, MAX_IMAGE_DIMENSION.toFloat() / h)
            } else {
                1f
            }
            val target = if (scale < 1f) {
                val sw = (w * scale).toInt().coerceAtLeast(1)
                val sh = (h * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bitmap, sw, sh, true)
            } else {
                bitmap
            }
            return try {
                val out = ByteArrayOutputStream()
                target.compress(Bitmap.CompressFormat.PNG, 90, out)
                out.toByteArray()
            } finally {
                if (target !== bitmap && !target.isRecycled) {
                    target.recycle()
                }
            }
        }
    }

    private val cancelled = AtomicBoolean(false)

    override val isModelInstalled: Boolean
        get() = modelStore.isModelInstalled()

    override suspend fun explainScene(
        frameBitmap: Bitmap,
        currentDetections: List<TrackedObject>,
        language: AppLanguage,
        onSentence: (sentence: String, isFirst: Boolean) -> Unit
    ): SceneExplainResult {
        if (frameBitmap.isRecycled || frameBitmap.width <= 0 || frameBitmap.height <= 0) {
            return SceneExplainResult.NoFrameAvailable
        }
        val modelFile = modelStore.resolveInstalledModelFile()
            ?: return SceneExplainResult.ModelNotInstalled

        if (!memoryGuard.hasEnoughMemory(engineAlreadyLoaded = runner.isInitialized)) {
            runner.close()
            return SceneExplainResult.LowMemory
        }

        cancelled.set(false)
        val prompt = ScenePromptBuilder.buildPrompt(currentDetections, language)
        val sentenceBuffer = SentenceStreamBuffer()
        val emittedSentences = mutableListOf<String>()

        fun emitCleanSentence(rawSentence: String) {
            if (cancelled.get()) return
            val sanitized = SceneSafetySanitizer.sanitizeSentence(rawSentence, language)
            if (sanitized.isNotEmpty()) {
                val isFirst = emittedSentences.isEmpty()
                emittedSentences += sanitized
                onSentence(sanitized, isFirst)
            }
        }

        return try {
            val imageBytes = encodeBitmapToPngBytes(frameBitmap)
            runner.streamMultimodalPrompt(
                modelFile = modelFile,
                imagePngBytes = imageBytes,
                prompt = prompt
            ) { chunk ->
                if (cancelled.get()) {
                    throw CancellationException("Scene explanation cancelled by user")
                }
                val sentences = sentenceBuffer.append(chunk)
                for (sentence in sentences) {
                    emitCleanSentence(sentence)
                }
            }

            if (cancelled.get()) {
                return SceneExplainResult.Cancelled
            }

            sentenceBuffer.flushRemaining()?.let { trailing ->
                emitCleanSentence(trailing)
            }

            if (emittedSentences.isEmpty()) {
                val unsure = PhraseBook.sceneUnsure.forLanguage(language)
                emittedSentences += unsure
                onSentence(unsure, true)
            }
            SceneExplainResult.Success(emittedSentences)
        } catch (_: CancellationException) {
            SceneExplainResult.Cancelled
        } catch (oom: OutOfMemoryError) {
            Log.e(TAG, "Low memory during VLM scene explanation", oom)
            try {
                runner.close()
            } catch (_: Throwable) {
            }
            SceneExplainResult.LowMemory
        } catch (t: Throwable) {
            if (cancelled.get()) {
                SceneExplainResult.Cancelled
            } else {
                Log.w(TAG, "Scene explanation failed", t)
                SceneExplainResult.Failure(t.message ?: "VLM error")
            }
        }
    }

    override fun cancel() {
        cancelled.set(true)
        runner.cancelCurrent()
    }

    override fun close() {
        cancel()
        runner.close()
    }
}
