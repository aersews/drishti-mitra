package org.drishtimitra.app.vision

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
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
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.drishtimitra.app.domain.AppLanguage
import org.drishtimitra.app.domain.DetectionPolicy
import org.drishtimitra.app.domain.PhraseBook
import org.drishtimitra.app.domain.TrackedObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

const val SCENE_TAG = "DrishtiScene"
const val LITERT_LM_ANDROID_VERSION = "com.google.ai.edge.litertlm:litertlm-android:0.16.1"

/**
 * Explicit lifecycle stages for on-device scene explanation diagnostics.
 */
enum class SceneStage(val label: String) {
    IDLE("Idle"),
    MODEL_FILE_PRESENT("ModelFilePresent"),
    MODEL_MISSING("ModelMissing"),
    FRAME_CAPTURED("FrameCaptured"),
    MODEL_LOADING("ModelLoading"),
    MODEL_LOADED("ModelLoaded"),
    MODEL_LOAD_FAILED("ModelLoadFailed"),
    INFERENCE_STARTED("InferenceStarted"),
    FIRST_TOKEN("FirstToken"),
    FINISHED("Finished"),
    CANCELLED("Cancelled"),
    TIMEOUT("Timeout"),
    ERROR("Error")
}

/**
 * Snapshot of device memory and thermal status logged with tag [SCENE_TAG] (`"DrishtiScene"`)
 * and shown on the Scene Explanation Debug screen.
 */
data class SceneSystemDiagnostics(
    val freeHeapMb: Long,
    val usedHeapMb: Long,
    val maxHeapMb: Long,
    val availRamMb: Long,
    val totalRamMb: Long,
    val lowMemory: Boolean,
    val thermalStatusLabel: String
) {
    fun formatSummary(): String {
        val ramPart = if (totalRamMb > 0L) {
            "availRam=${availRamMb}MB/${totalRamMb}MB (lowMem=$lowMemory)"
        } else {
            "availRam=N/A"
        }
        return "freeHeap=${freeHeapMb}MB (used=${usedHeapMb}/${maxHeapMb}MB), $ramPart, thermal=$thermalStatusLabel"
    }

    fun toCompactSummary(): String = formatSummary()
}

object SceneDiagnosticsCollector {

    fun collect(context: Context?): SceneSystemDiagnostics {
        val rt = Runtime.getRuntime()
        val totalHeap = rt.totalMemory()
        val freeHeap = rt.freeMemory()
        val maxHeap = rt.maxMemory()
        val usedHeap = (totalHeap - freeHeap).coerceAtLeast(0L)
        val freeAllowance = (maxHeap - usedHeap).coerceAtLeast(freeHeap)

        var availRamMb = 0L
        var totalRamMb = 0L
        var lowMem = false
        var thermalLabel = "UNAVAILABLE"

        if (context != null) {
            try {
                val am = context.getSystemService(ActivityManager::class.java)
                if (am != null) {
                    val info = ActivityManager.MemoryInfo()
                    am.getMemoryInfo(info)
                    availRamMb = info.availMem / (1024L * 1024L)
                    totalRamMb = info.totalMem / (1024L * 1024L)
                    lowMem = info.lowMemory
                }
            } catch (_: Throwable) {
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    val pm = context.getSystemService(PowerManager::class.java)
                    if (pm != null) {
                        thermalLabel = thermalStatusToString(pm.currentThermalStatus)
                    }
                } catch (_: Throwable) {
                }
            } else {
                thermalLabel = "API_${Build.VERSION.SDK_INT}_NO_THERMAL_API"
            }
        }

        return SceneSystemDiagnostics(
            freeHeapMb = freeAllowance / (1024L * 1024L),
            usedHeapMb = usedHeap / (1024L * 1024L),
            maxHeapMb = maxHeap / (1024L * 1024L),
            availRamMb = availRamMb,
            totalRamMb = totalRamMb,
            lowMemory = lowMem,
            thermalStatusLabel = thermalLabel
        )
    }

    fun thermalStatusToString(status: Int): String = when (status) {
        PowerManager.THERMAL_STATUS_NONE -> "NONE (0)"
        PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT (1)"
        PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE (2)"
        PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE (3)"
        PowerManager.THERMAL_STATUS_CRITICAL -> "CRITICAL (4)"
        PowerManager.THERMAL_STATUS_EMERGENCY -> "EMERGENCY (5)"
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "SHUTDOWN (6)"
        else -> "UNKNOWN ($status)"
    }
}

/**
 * Thrown when the LiteRT-LM `.litertlm` model file exists on disk but fails to initialize.
 */
class SceneModelLoadException(
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause)

/**
 * Outcome of an on-demand scene explanation request.
 */
sealed class SceneExplainResult {
    data class Success(
        val sentences: List<String>,
        val modelLoadTimeMs: Long = 0L,
        val firstTokenTimeMs: Long = 0L,
        val totalDurationMs: Long = 0L
    ) : SceneExplainResult()

    data object ModelNotInstalled : SceneExplainResult()
    data class ModelLoadFailed(val reason: String) : SceneExplainResult()
    data object NoFrameAvailable : SceneExplainResult()
    data object LowMemory : SceneExplainResult()
    data object Cancelled : SceneExplainResult()
    data class TimedOut(val timeoutMs: Long) : SceneExplainResult()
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
 * on-device VLM without triggering an Android Low Memory Killer crash.
 */
interface MemoryGuard {
    fun hasEnoughMemory(engineAlreadyLoaded: Boolean): Boolean

    fun hasEnoughMemory(engineAlreadyLoaded: Boolean, modelSizeBytes: Long): Boolean =
        hasEnoughMemory(engineAlreadyLoaded)
}

class AndroidMemoryGuard(private val context: Context) : MemoryGuard {

    companion object {
        // 2.8 GB minimum total device RAM for compact (~363 MB) VLMs
        const val MIN_TOTAL_RAM_BYTES = 2_800L * 1024L * 1024L
        // 5.5 GB minimum total device RAM for heavy (~2.58 GB) 2B VLMs
        const val MIN_TOTAL_RAM_HEAVY_BYTES = 5_500L * 1024L * 1024L
        // Devices reporting < 9.6 GB totalMem (i.e. 6 GB / 8 GB phones like Samsung F15)
        // must unload the VLM Engine immediately after inference to avoid LMK crashes.
        const val HIGH_RAM_KEEP_RESIDENT_MB = 9_600L

        const val MIN_COLD_AVAIL_RAM_BYTES = 550L * 1024L * 1024L
        const val MIN_COLD_AVAIL_RAM_HEAVY_BYTES = 1_400L * 1024L * 1024L
        const val MIN_WARM_AVAIL_RAM_BYTES = 200L * 1024L * 1024L
        const val MIN_WARM_AVAIL_RAM_HEAVY_BYTES = 450L * 1024L * 1024L

        fun shouldAutoReleaseAfterUse(context: Context?, modelSizeBytes: Long): Boolean {
            if (modelSizeBytes > SceneModelStore.COMPACT_MODEL_THRESHOLD_BYTES) return true
            if (context == null) return false
            val diag = SceneDiagnosticsCollector.collect(context)
            return diag.totalRamMb in 1L until HIGH_RAM_KEEP_RESIDENT_MB
        }
    }

    override fun hasEnoughMemory(engineAlreadyLoaded: Boolean): Boolean =
        hasEnoughMemory(engineAlreadyLoaded, SceneModelStore.EXPECTED_SIZE_BYTES)

    override fun hasEnoughMemory(engineAlreadyLoaded: Boolean, modelSizeBytes: Long): Boolean {
        return try {
            val am = context.getSystemService(ActivityManager::class.java) ?: return true
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            if (info.lowMemory) return false
            val isHeavyModel = modelSizeBytes > SceneModelStore.COMPACT_MODEL_THRESHOLD_BYTES
            val minTotalRam = if (isHeavyModel) MIN_TOTAL_RAM_HEAVY_BYTES else MIN_TOTAL_RAM_BYTES
            if (info.totalMem in 1 until minTotalRam) return false
            val requiredAvail = when {
                engineAlreadyLoaded && isHeavyModel -> MIN_WARM_AVAIL_RAM_HEAVY_BYTES
                engineAlreadyLoaded -> MIN_WARM_AVAIL_RAM_BYTES
                isHeavyModel -> MIN_COLD_AVAIL_RAM_HEAVY_BYTES
                else -> MIN_COLD_AVAIL_RAM_BYTES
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
        onSentence: (sentence: String, isFirst: Boolean) -> Unit,
        onStage: (stage: SceneStage, detail: String, metricMs: Long) -> Unit = { _, _, _ -> }
    ): SceneExplainResult

    fun cancel()

    fun releaseMemory() = Unit
}

/**
 * Low-level runner interface wrapping Google's LiteRT-LM (`com.google.ai.edge.litertlm`)
 * `Engine` and `Conversation` APIs so unit tests can also inject deterministic
 * token streams without loading a `.litertlm` binary on the JVM.
 */
interface LiteRtLmRunner : AutoCloseable {
    val isInitialized: Boolean
    val lastModelLoadTimeMs: Long
        get() = 0L

    fun ensureModelLoaded(modelFile: File): Long = lastModelLoadTimeMs

    suspend fun streamMultimodalPrompt(
        modelFile: File,
        imagePngBytes: ByteArray,
        prompt: String,
        onTokenChunk: (String) -> Unit
    )

    fun cancelCurrent()

    fun releaseMemory() = Unit
}

/**
 * Production [LiteRtLmRunner] using Google AI Edge's official
 * `com.google.ai.edge.litertlm:litertlm-android:0.16.1` Kotlin API (`Engine`,
 * `EngineConfig`, `Conversation`, `Contents.of(Content.ImageBytes, Content.Text)`).
 * (Version 0.16.1+ is required for Gemma 4 E2B's multi-signature vision encoder.)
 *
 * Reliability notes for 8 GB Android phones (e.g. MediaTek Dimensity / ARM Mali-G57 GPUs):
 * - `MAX_NUM_TOKENS = 1024` satisfies LiteRT-LM prefill requirements while cutting
 *   KV-cache native RAM roughly in half compared to `2048`.
 * - Runs `Backend.CPU()` for both decoder and vision encoder by default to prevent
 *   ARM Mali OpenCL `CL_INVALID_COMMAND_QUEUE` / teardown `SIGSEGV` crashes and avoid
 *   GPU buffer contention with CameraX preview/analysis surfaces.
 * - Callers can invoke [releaseMemory] immediately after inference to unmap native
 *   weights before resuming continuous camera object detection.
 */
class OfficialLiteRtLmRunner(
    private val cacheDir: File,
    private val context: Context? = null
) : LiteRtLmRunner {

    companion object {
        const val LITERTLM_ARTIFACT_VERSION = "com.google.ai.edge.litertlm:litertlm-android:0.16.1"
        const val MAX_NUM_TOKENS = 1024
    }

    private val lock = Any()
    private var engine: Engine? = null
    private var loadedModelPath: String? = null

    @Volatile
    override var lastModelLoadTimeMs: Long = 0L
        private set

    @Volatile
    var activeBackendSummary: String = "uninitialized"
        private set

    @Volatile
    private var activeConversation: Conversation? = null

    override val isInitialized: Boolean
        get() = synchronized(lock) { engine?.isInitialized() == true }

    override fun ensureModelLoaded(modelFile: File): Long {
        ensureEngine(modelFile)
        return lastModelLoadTimeMs
    }

    private fun ensureEngine(modelFile: File): Engine = synchronized(lock) {
        val current = engine
        if (current != null && current.isInitialized() && loadedModelPath == modelFile.absolutePath) {
            return current
        }
        try {
            current?.close()
        } catch (_: Throwable) {
        }
        engine = null
        loadedModelPath = null

        val candidateConfigs = listOf(
            "backend=CPU, visionBackend=CPU" to EngineConfig(
                modelPath = modelFile.absolutePath,
                backend = Backend.CPU(),
                visionBackend = Backend.CPU(),
                audioBackend = null,
                maxNumTokens = MAX_NUM_TOKENS,
                maxNumImages = 1,
                cacheDir = cacheDir.absolutePath
            )
        )

        var lastError: Throwable? = null
        for ((desc, config) in candidateConfigs) {
            val startMs = SystemClock.elapsedRealtime()
            try {
                val mem = SceneDiagnosticsCollector.collect(context)
                Log.i(
                    SCENE_TAG,
                    "Initializing LiteRT-LM ($LITERTLM_ARTIFACT_VERSION) [$desc, maxNumTokens=$MAX_NUM_TOKENS] from ${modelFile.absolutePath} (${modelFile.length() / (1024 * 1024)} MB) | ${mem.formatSummary()}"
                )
                val created = Engine(config)
                created.initialize()
                val elapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
                engine = created
                loadedModelPath = modelFile.absolutePath
                lastModelLoadTimeMs = elapsedMs
                activeBackendSummary = desc
                val afterMem = SceneDiagnosticsCollector.collect(context)
                Log.i(
                    SCENE_TAG,
                    "LiteRT-LM Engine initialized in ${elapsedMs}ms [$desc] | ${afterMem.formatSummary()}"
                )
                return created
            } catch (t: Throwable) {
                lastError = t
                val failMem = SceneDiagnosticsCollector.collect(context)
                Log.w(
                    SCENE_TAG,
                    "LiteRT-LM Engine.initialize failed for [$desc]: ${t.message} | ${failMem.formatSummary()}",
                    t
                )
            }
        }

        val errMsg = lastError?.message ?: "Unknown LiteRT-LM Engine initialization error"
        throw SceneModelLoadException("LiteRT-LM Engine failed to load: $errMsg", lastError)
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
                Log.w(SCENE_TAG, "Failed to close LiteRT-LM conversation", t)
            }
        }
    }

    override fun cancelCurrent() {
        try {
            activeConversation?.cancelProcess()
        } catch (t: Throwable) {
            Log.w(SCENE_TAG, "Error cancelling LiteRT-LM conversation process", t)
        }
    }

    override fun releaseMemory() {
        cancelCurrent()
        synchronized(lock) {
            try {
                activeConversation?.close()
            } catch (_: Throwable) {
            }
            activeConversation = null
            try {
                engine?.close()
            } catch (t: Throwable) {
                Log.w(SCENE_TAG, "Error closing LiteRT-LM engine during releaseMemory", t)
            }
            engine = null
            loadedModelPath = null
            activeBackendSummary = "released"
        }
        Log.i(SCENE_TAG, "Released LiteRT-LM native Engine weights & KV cache")
    }

    override fun close() {
        releaseMemory()
    }

    private fun extractText(message: Message): String {
        val textParts = message.contents.contents.filterIsInstance<Content.Text>()
        return if (textParts.isNotEmpty()) {
            textParts.joinToString("") { it.text }
        } else {
            ""
        }
    }
}

/**
 * Diagnostic test runner that simulates all LiteRT-LM stages (`ModelLoaded`,
 * `InferenceStarted`, `FirstToken`, `Finished`) on-device when toggled in
 * `SceneDebugScreen` so the full diagnostic pipeline can be verified even before
 * the 2.58 GB `.litertlm` bundle is sideloaded.
 */
class SimulatedSceneLmRunner : LiteRtLmRunner {
    @Volatile
    override var isInitialized: Boolean = false
        private set

    @Volatile
    override var lastModelLoadTimeMs: Long = 0L
        private set

    override fun ensureModelLoaded(modelFile: File): Long {
        if (!isInitialized) {
            lastModelLoadTimeMs = 85L
            isInitialized = true
        }
        return lastModelLoadTimeMs
    }

    override suspend fun streamMultimodalPrompt(
        modelFile: File,
        imagePngBytes: ByteArray,
        prompt: String,
        onTokenChunk: (String) -> Unit
    ) {
        ensureModelLoaded(modelFile)
        delay(60L)
        val isHindi = prompt.contains("डिटेक्टर परिणाम")
        if (isHindi) {
            onTokenChunk("तस्वीर में सामने की वस्तुओं का ")
            delay(40L)
            onTokenChunk("अवलोकन किया गया है। ")
            delay(40L)
            onTokenChunk("सावधानी से आगे बढ़ें और अपनी छड़ी का उपयोग करें।")
        } else {
            onTokenChunk("The captured frame shows the indoor ")
            delay(40L)
            onTokenChunk("area ahead. ")
            delay(40L)
            onTokenChunk("Move carefully and use your cane.")
        }
    }

    override fun cancelCurrent() = Unit

    override fun close() {
        isInitialized = false
    }
}

/**
 * Default [SceneExplainer] implementation backed by [SceneModelStore],
 * [MemoryGuard], and [LiteRtLmRunner].
 */
class LiteRtSceneExplainer(
    private val modelStore: SceneModelStore,
    private val memoryGuard: MemoryGuard,
    private val runner: LiteRtLmRunner,
    private val context: Context? = null,
    private val timeoutMs: Long = DEFAULT_INFERENCE_TIMEOUT_MS,
    private val allowSimulatedWithoutModelFile: Boolean = false,
    private val autoReleaseAfterUseProvider: () -> Boolean = { false }
) : SceneExplainer {

    constructor(
        context: Context,
        modelStore: SceneModelStore = SceneModelStore(context),
        timeoutMs: Long = DEFAULT_INFERENCE_TIMEOUT_MS,
        autoReleaseAfterUseProvider: () -> Boolean = {
            AndroidMemoryGuard.shouldAutoReleaseAfterUse(
                context.applicationContext,
                modelStore.resolveInstalledModelFile()?.length() ?: 0L
            )
        }
    ) : this(
        modelStore = modelStore,
        memoryGuard = AndroidMemoryGuard(context.applicationContext),
        runner = OfficialLiteRtLmRunner(
            cacheDir = context.applicationContext.cacheDir,
            context = context.applicationContext
        ),
        context = context.applicationContext,
        timeoutMs = timeoutMs,
        autoReleaseAfterUseProvider = autoReleaseAfterUseProvider
    )

    companion object {
        const val DEFAULT_INFERENCE_TIMEOUT_MS = 45_000L
        private const val MAX_IMAGE_DIMENSION = 384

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
        get() = allowSimulatedWithoutModelFile || modelStore.isModelInstalled()

    private fun logStage(
        stage: SceneStage,
        detail: String,
        metricMs: Long = 0L,
        throwable: Throwable? = null
    ) {
        val sys = SceneDiagnosticsCollector.collect(context)
        val msg = "Stage=${stage.label} (${metricMs}ms): $detail | ${sys.formatSummary()}"
        if (throwable != null) {
            Log.e(SCENE_TAG, msg, throwable)
        } else if (
            stage == SceneStage.ERROR ||
            stage == SceneStage.MODEL_LOAD_FAILED ||
            stage == SceneStage.MODEL_MISSING ||
            stage == SceneStage.TIMEOUT
        ) {
            Log.w(SCENE_TAG, msg)
        } else {
            Log.i(SCENE_TAG, msg)
        }
    }

    override suspend fun explainScene(
        frameBitmap: Bitmap,
        currentDetections: List<TrackedObject>,
        language: AppLanguage,
        onSentence: (sentence: String, isFirst: Boolean) -> Unit,
        onStage: (stage: SceneStage, detail: String, metricMs: Long) -> Unit
    ): SceneExplainResult {
        val requestStartMs = SystemClock.elapsedRealtime()
        cancelled.set(false)

        fun reportStage(
            stage: SceneStage,
            detail: String,
            metricMs: Long = 0L,
            throwable: Throwable? = null
        ) {
            logStage(stage, detail, metricMs, throwable)
            onStage(stage, detail, metricMs)
        }

        if (frameBitmap.isRecycled || frameBitmap.width <= 0 || frameBitmap.height <= 0) {
            reportStage(SceneStage.ERROR, "No valid camera frame bitmap available")
            return SceneExplainResult.NoFrameAvailable
        }

        val resolvedModelFile = modelStore.resolveInstalledModelFile()
        val modelFile = when {
            resolvedModelFile != null -> resolvedModelFile
            allowSimulatedWithoutModelFile -> modelStore.primaryModelFile()
            else -> {
                val searched = modelStore.candidateDirectories().joinToString(", ") { it.absolutePath }
                reportStage(
                    SceneStage.MODEL_MISSING,
                    "Model file missing; searched dirs: [$searched]"
                )
                return SceneExplainResult.ModelNotInstalled
            }
        }

        val fileSizeBytes = if (modelFile.exists()) modelFile.length() else 0L
        val fileSizeMb = if (modelFile.exists()) {
            (fileSizeBytes / (1024L * 1024L)).coerceAtLeast(1L)
        } else {
            0L
        }
        reportStage(
            SceneStage.MODEL_FILE_PRESENT,
            "file=${modelFile.name} (${fileSizeMb} MB) at ${modelFile.absolutePath}",
            fileSizeMb
        )

        if (!memoryGuard.hasEnoughMemory(
                engineAlreadyLoaded = runner.isInitialized,
                modelSizeBytes = fileSizeBytes
            )
        ) {
            val sys = SceneDiagnosticsCollector.collect(context)
            reportStage(
                SceneStage.ERROR,
                "MemoryGuard rejected VLM load/run (${sys.formatSummary()})"
            )
            runner.releaseMemory()
            return SceneExplainResult.LowMemory
        }

        val resolvedChoice = SceneVlmChoice.fromFilename(modelFile.name)
        val effectivePromptLanguage = if (resolvedChoice == SceneVlmChoice.SMOLVLM2_500M) {
            AppLanguage.ENGLISH
        } else {
            language
        }
        val prompt = ScenePromptBuilder.buildPrompt(currentDetections, effectivePromptLanguage)
        val sentenceBuffer = SentenceStreamBuffer()
        val emittedSentences = mutableListOf<String>()
        var modelLoadMs = 0L
        var firstTokenMs = 0L
        var firstTokenSeen = false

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
            withTimeout(timeoutMs) {
                val encodeStartMs = SystemClock.elapsedRealtime()
                val imageBytes = encodeBitmapToPngBytes(frameBitmap)
                val encodeElapsedMs = (SystemClock.elapsedRealtime() - encodeStartMs).coerceAtLeast(1L)
                reportStage(
                    SceneStage.FRAME_CAPTURED,
                    "frame=${frameBitmap.width}x${frameBitmap.height}, png=${imageBytes.size} bytes (${encodeElapsedMs}ms)",
                    encodeElapsedMs
                )

                val loadStartMs = SystemClock.elapsedRealtime()
                reportStage(SceneStage.MODEL_LOADING, "Loading ${modelFile.name}")
                val reportedRunnerLoadMs = try {
                    runner.ensureModelLoaded(modelFile)
                } catch (loadErr: SceneModelLoadException) {
                    throw loadErr
                } catch (oom: OutOfMemoryError) {
                    throw oom
                } catch (t: Throwable) {
                    throw SceneModelLoadException(t.message ?: "Model initialization failed", t)
                }
                val measuredLoadMs = (SystemClock.elapsedRealtime() - loadStartMs).coerceAtLeast(0L)
                modelLoadMs = if (reportedRunnerLoadMs > 0L) reportedRunnerLoadMs else measuredLoadMs
                reportStage(
                    SceneStage.MODEL_LOADED,
                    "Model ready in ${modelLoadMs}ms (${modelFile.name})",
                    modelLoadMs
                )

                val inferenceStartMs = SystemClock.elapsedRealtime()
                reportStage(
                    SceneStage.INFERENCE_STARTED,
                    "Multimodal prefill + decode started (promptChars=${prompt.length}, imageBytes=${imageBytes.size})"
                )

                runner.streamMultimodalPrompt(
                    modelFile = modelFile,
                    imagePngBytes = imageBytes,
                    prompt = prompt
                ) { chunk ->
                    if (cancelled.get()) {
                        throw CancellationException("Scene explanation cancelled by user")
                    }
                    if (!firstTokenSeen && chunk.isNotBlank()) {
                        firstTokenSeen = true
                        firstTokenMs = (SystemClock.elapsedRealtime() - inferenceStartMs).coerceAtLeast(1L)
                        reportStage(
                            SceneStage.FIRST_TOKEN,
                            "First token received after ${firstTokenMs}ms",
                            firstTokenMs
                        )
                    }
                    val sentences = sentenceBuffer.append(chunk)
                    for (sentence in sentences) {
                        emitCleanSentence(sentence)
                    }
                }

                if (cancelled.get()) {
                    reportStage(SceneStage.CANCELLED, "Cancelled by user during streaming")
                    return@withTimeout SceneExplainResult.Cancelled
                }

                sentenceBuffer.flushRemaining()?.let { trailing ->
                    emitCleanSentence(trailing)
                }

                if (emittedSentences.isEmpty()) {
                    val unsure = PhraseBook.sceneUnsure.forLanguage(language)
                    emittedSentences += unsure
                    onSentence(unsure, true)
                }

                val totalElapsedMs = (SystemClock.elapsedRealtime() - requestStartMs).coerceAtLeast(1L)
                reportStage(
                    SceneStage.FINISHED,
                    "Completed in ${totalElapsedMs}ms (sentences=${emittedSentences.size}, load=${modelLoadMs}ms, ttft=${firstTokenMs}ms)",
                    totalElapsedMs
                )
                SceneExplainResult.Success(
                    sentences = emittedSentences,
                    modelLoadTimeMs = modelLoadMs,
                    firstTokenTimeMs = firstTokenMs,
                    totalDurationMs = totalElapsedMs
                )
            }
        } catch (timeout: TimeoutCancellationException) {
            runner.cancelCurrent()
            runner.releaseMemory()
            val elapsedMs = (SystemClock.elapsedRealtime() - requestStartMs).coerceAtLeast(timeoutMs)
            reportStage(
                SceneStage.TIMEOUT,
                "Scene explanation timed out after ${timeoutMs}ms",
                elapsedMs,
                timeout
            )
            SceneExplainResult.TimedOut(timeoutMs)
        } catch (cancelEx: CancellationException) {
            runner.cancelCurrent()
            if (autoReleaseAfterUseProvider()) {
                runner.releaseMemory()
            }
            reportStage(SceneStage.CANCELLED, "Scene explanation cancelled", 0L)
            SceneExplainResult.Cancelled
        } catch (loadEx: SceneModelLoadException) {
            runner.releaseMemory()
            val reason = loadEx.message ?: "Model failed to load"
            reportStage(
                SceneStage.MODEL_LOAD_FAILED,
                reason,
                0L,
                loadEx
            )
            SceneExplainResult.ModelLoadFailed(reason)
        } catch (oom: OutOfMemoryError) {
            reportStage(
                SceneStage.ERROR,
                "OutOfMemoryError during VLM scene explanation",
                0L,
                oom
            )
            try {
                runner.releaseMemory()
            } catch (_: Throwable) {
            }
            SceneExplainResult.LowMemory
        } catch (t: Throwable) {
            if (cancelled.get()) {
                if (autoReleaseAfterUseProvider()) {
                    runner.releaseMemory()
                }
                reportStage(SceneStage.CANCELLED, "Scene explanation cancelled")
                SceneExplainResult.Cancelled
            } else {
                runner.releaseMemory()
                val reason = t.message ?: "VLM error"
                reportStage(
                    SceneStage.ERROR,
                    "Scene explanation failed: $reason",
                    0L,
                    t
                )
                SceneExplainResult.Failure(reason)
            }
        } finally {
            val shouldRelease = autoReleaseAfterUseProvider() ||
                AndroidMemoryGuard.shouldAutoReleaseAfterUse(context, fileSizeBytes)
            if (shouldRelease && runner.isInitialized) {
                runner.releaseMemory()
            }
        }
    }

    override fun cancel() {
        cancelled.set(true)
        runner.cancelCurrent()
    }

    override fun releaseMemory() {
        runner.releaseMemory()
    }

    override fun close() {
        cancel()
        runner.close()
    }
}
