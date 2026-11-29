package org.drishtimitra.app.vision

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * User-selectable on-device LiteRT-LM vision-language model variants.
 * Both curated options are Apache-2.0 licensed for commercial/closed-source safety.
 */
enum class SceneVlmChoice(
    val id: String,
    val filename: String,
    val displayNameEn: String,
    val displayNameHi: String,
    val shortDescriptionEn: String,
    val shortDescriptionHi: String,
    val downloadUrl: String,
    val approximateSizeMb: Int,
    val expectedSizeBytes: Long?,
    val expectedSha256: String?,
    val isCompactLowRam: Boolean
) {
    SMOLVLM2_500M(
        id = "smolvlm2_500m",
        filename = "SmolVLM2-500M.litertlm",
        displayNameEn = "SmolVLM2-500M (~363 MB · Recommended for 6-8 GB RAM)",
        displayNameHi = "SmolVLM2-500M (~363 MB · 6-8 GB RAM के लिए)",
        shortDescriptionEn = "SmolVLM2-500M · ~363 MB · Apache-2.0 · Best for 8 GB RAM phones (English primary)",
        shortDescriptionHi = "SmolVLM2-500M · ~363 MB · Apache-2.0 · 8 GB RAM फ़ोन के लिए उपयुक्त (मुख्यतः अंग्रेज़ी)",
        downloadUrl = "https://huggingface.co/litert-community/SmolVLM2-500M/resolve/main/SmolVLM2-500M.litertlm",
        approximateSizeMb = 363,
        expectedSizeBytes = null,
        expectedSha256 = null,
        isCompactLowRam = true
    ),
    GEMMA4_E2B(
        id = "gemma4_e2b",
        filename = "gemma-4-E2B-it.litertlm",
        displayNameEn = "Gemma 4 E2B (~2.58 GB · High-RAM 12 GB+)",
        displayNameHi = "Gemma 4 E2B (~2.58 GB · 12 GB+ RAM)",
        shortDescriptionEn = "Gemma 4 E2B-it · 2.58 GB · Apache-2.0 · Hindi & English (needs >1.4 GB free RAM)",
        shortDescriptionHi = "Gemma 4 E2B-it · 2.58 GB · Apache-2.0 · हिन्दी व अंग्रेज़ी (अधिक RAM आवश्यक)",
        downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
        approximateSizeMb = 2588,
        expectedSizeBytes = 2_588_147_712L,
        expectedSha256 = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c",
        isCompactLowRam = false
    );

    fun next(): SceneVlmChoice = if (this == SMOLVLM2_500M) GEMMA4_E2B else SMOLVLM2_500M

    companion object {
        fun fromId(id: String?): SceneVlmChoice? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }

        fun fromFilename(filename: String?): SceneVlmChoice? {
            if (filename.isNullOrBlank()) return null
            val lower = filename.lowercase()
            return when {
                lower.contains("smolvlm") || lower.contains("smol") -> SMOLVLM2_500M
                lower.contains("gemma-4") || lower.contains("gemma4") -> GEMMA4_E2B
                else -> null
            }
        }
    }
}

/**
 * Installation state of the on-device LiteRT-LM vision-language model.
 */
sealed class SceneModelStatus {
    data object NotInstalled : SceneModelStatus()
    data class DownloadingOrImporting(val bytesCompleted: Long, val totalBytes: Long) : SceneModelStatus()
    data class Installed(
        val file: File,
        val sizeBytes: Long,
        val sha256Verified: Boolean
    ) : SceneModelStatus()
    data class Error(val reason: String) : SceneModelStatus()
}

/**
 * Manages local storage, SHA-256 verification, resumable `.part` transfers, and
 * zero-permission document-picker import for on-device LiteRT-LM
 * vision-language models (`SmolVLM2-500M.litertlm` and `gemma-4-E2B-it.litertlm`).
 *
 * Privacy design (Non-Negotiable Rule 4):
 * - The main app declares no `INTERNET` permission.
 * - A `.litertlm` bundle can be sideloaded via `adb push` into the
 *   app's `files/models/` directory, or downloaded once via the phone's system
 *   browser after explicit user consent and imported via the system document
 *   picker (`OpenDocument`), or fetched via [downloadResumable] in a separate
 *   build flavor/tool.
 */
class SceneModelStore(
    private val modelsDir: File,
    private val fallbackModelsDir: File? = null,
    private val contentResolverProvider: (() -> android.content.ContentResolver)? = null
) {

    constructor(context: Context) : this(
        modelsDir = context.getExternalFilesDir(MODELS_DIR_NAME)
            ?: File(context.filesDir, MODELS_DIR_NAME),
        fallbackModelsDir = File(context.filesDir, MODELS_DIR_NAME),
        contentResolverProvider = { context.applicationContext.contentResolver }
    )

    companion object {
        const val MODELS_DIR_NAME = "models"
        const val COMPACT_MODEL_FILENAME = "SmolVLM2-500M.litertlm"
        const val MODEL_FILENAME = "gemma-4-E2B-it.litertlm"
        const val PRIMARY_MODEL_FILENAME = MODEL_FILENAME
        const val FALLBACK_GEMMA3N_FILENAME = "gemma-3n-E2B-it-int4.litertlm"
        const val PART_SUFFIX = ".part"

        const val MODEL_DISPLAY_NAME = "Gemma 4 E2B-it / SmolVLM2-500M (LiteRT-LM · Apache-2.0)"
        const val MODEL_LICENSE = "Apache-2.0"
        const val MODEL_SOURCE_URL =
            "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm"
        const val COMPACT_MODEL_SOURCE_URL =
            "https://huggingface.co/litert-community/SmolVLM2-500M/resolve/main/SmolVLM2-500M.litertlm"
        const val EXPECTED_SHA256 =
            "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c"
        const val EXPECTED_SIZE_BYTES = 2_588_147_712L
        const val COMPACT_MODEL_THRESHOLD_BYTES = 1_000_000_000L
        const val MIN_VALID_MODEL_BYTES = 1_024L

        fun computeSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }

    @Volatile
    var preferredChoice: SceneVlmChoice? = null

    init {
        if (!modelsDir.exists()) {
            modelsDir.mkdirs()
        }
        if (fallbackModelsDir != null && !fallbackModelsDir.exists()) {
            fallbackModelsDir.mkdirs()
        }
    }

    fun modelFileFor(choice: SceneVlmChoice): File = File(modelsDir, choice.filename)

    fun primaryModelFile(): File = File(modelsDir, preferredChoice?.filename ?: MODEL_FILENAME)

    fun partModelFile(targetChoice: SceneVlmChoice? = null): File {
        val filename = targetChoice?.filename ?: preferredChoice?.filename ?: MODEL_FILENAME
        return File(modelsDir, "$filename$PART_SUFFIX")
    }

    fun candidateDirectories(): List<File> =
        listOfNotNull(modelsDir, fallbackModelsDir).distinctBy { it.absolutePath }

    fun searchedPathsDescription(choice: SceneVlmChoice? = preferredChoice): String {
        val filename = choice?.filename ?: MODEL_FILENAME
        return candidateDirectories().joinToString(" | ") { File(it, filename).absolutePath }
    }

    fun resolveInstalledModelFile(choice: SceneVlmChoice?): File? {
        val dirs = candidateDirectories()
        val orderedFilenames = buildList {
            if (choice != null) add(choice.filename)
            add(COMPACT_MODEL_FILENAME)
            add(MODEL_FILENAME)
            add(FALLBACK_GEMMA3N_FILENAME)
        }.distinct()

        for (name in orderedFilenames) {
            for (dir in dirs) {
                val candidate = File(dir, name)
                if (candidate.isFile && candidate.length() >= MIN_VALID_MODEL_BYTES) {
                    return candidate
                }
            }
        }
        for (dir in dirs) {
            val anyLitertLm = dir.listFiles()
                ?.firstOrNull {
                    it.isFile &&
                        it.name.endsWith(".litertlm") &&
                        !it.name.endsWith(PART_SUFFIX) &&
                        it.length() >= MIN_VALID_MODEL_BYTES
                }
            if (anyLitertLm != null) {
                return anyLitertLm
            }
        }
        return null
    }

    /**
     * Resolves the installed `.litertlm` model file if present and non-empty across
     * all candidate model directories (`externalFilesDir/models` and `filesDir/models`).
     */
    fun resolveInstalledModelFile(): File? = resolveInstalledModelFile(preferredChoice)

    fun isModelInstalled(): Boolean = resolveInstalledModelFile() != null

    fun isSpecificModelInstalled(choice: SceneVlmChoice): Boolean =
        candidateDirectories().any { dir ->
            val f = File(dir, choice.filename)
            f.isFile && f.length() >= MIN_VALID_MODEL_BYTES
        }

    fun installedChoices(): List<SceneVlmChoice> =
        SceneVlmChoice.entries.filter { isSpecificModelInstalled(it) }

    fun deleteInstalledModels(choice: SceneVlmChoice? = null): Int {
        var deleted = 0
        for (dir in candidateDirectories()) {
            val targets = if (choice != null) {
                listOf(File(dir, choice.filename), File(dir, "${choice.filename}$PART_SUFFIX"))
            } else {
                dir.listFiles()?.filter {
                    it.isFile && (it.name.endsWith(".litertlm") || it.name.endsWith(".litertlm$PART_SUFFIX"))
                }.orEmpty()
            }
            for (file in targets) {
                if (file.exists() && file.delete()) {
                    deleted++
                }
            }
        }
        return deleted
    }

    fun currentStatus(verifyChecksum: Boolean = false): SceneModelStatus {
        val installed = resolveInstalledModelFile() ?: return SceneModelStatus.NotInstalled
        val choice = SceneVlmChoice.fromFilename(installed.name)
        val expectedSha = choice?.expectedSha256
        val expectedBytes = choice?.expectedSizeBytes
        val verified = if (verifyChecksum && !expectedSha.isNullOrBlank()) {
            runCatching {
                computeSha256(installed).equals(expectedSha, ignoreCase = true)
            }.getOrDefault(false)
        } else {
            expectedBytes != null && installed.length() == expectedBytes
        }
        return SceneModelStatus.Installed(
            file = installed,
            sizeBytes = installed.length(),
            sha256Verified = verified
        )
    }

    private fun queryDisplayName(resolver: android.content.ContentResolver, uri: Uri): String? {
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    /**
     * Imports a `.litertlm` model from a user-selected document [Uri] (via
     * Android's zero-permission system file picker) into the model directory using
     * an intermediate `.part` file and optional SHA-256 verification.
     */
    fun importFromUri(
        uri: Uri,
        targetChoice: SceneVlmChoice? = preferredChoice,
        expectedSha256: String? = null,
        onProgress: ((bytesCopied: Long) -> Unit)? = null
    ): Result<File> {
        val resolver = contentResolverProvider?.invoke()
            ?: return Result.failure(IllegalStateException("ContentResolver unavailable"))
        val detectedByName = SceneVlmChoice.fromFilename(queryDisplayName(resolver, uri))
        val effectiveChoice = detectedByName ?: targetChoice
        return runCatching {
            resolver.openInputStream(uri)?.use { input ->
                importFromStream(
                    input = input,
                    resumeFromPart = false,
                    expectedSha256 = expectedSha256,
                    targetChoice = effectiveChoice,
                    onProgress = onProgress
                ).getOrThrow()
            } ?: throw IllegalStateException("Could not open selected model file")
        }
    }

    /**
     * Copies or resumes writing a model stream into a `.part` file, verifies
     * its SHA-256 checksum when [expectedSha256] is provided, and atomically
     * promotes it to the target `.litertlm` file.
     */
    fun importFromStream(
        input: InputStream,
        resumeFromPart: Boolean = false,
        expectedSha256: String? = null,
        targetChoice: SceneVlmChoice? = null,
        onProgress: ((bytesCopied: Long) -> Unit)? = null
    ): Result<File> = runCatching {
        if (!modelsDir.exists()) modelsDir.mkdirs()
        val provisionalChoice = targetChoice ?: preferredChoice ?: SceneVlmChoice.GEMMA4_E2B
        val partFile = partModelFile(provisionalChoice)
        val startingBytes = if (resumeFromPart && partFile.isFile) partFile.length() else 0L

        FileOutputStream(partFile, resumeFromPart && startingBytes > 0L).use { output ->
            val buffer = ByteArray(64 * 1024)
            var total = startingBytes
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) {
                    output.write(buffer, 0, read)
                    total += read
                    onProgress?.invoke(total)
                }
            }
            output.fd.sync()
        }

        val copiedSize = partFile.length()
        if (copiedSize < MIN_VALID_MODEL_BYTES) {
            partFile.delete()
            throw IllegalStateException("Model file is incomplete or empty")
        }

        if (!expectedSha256.isNullOrBlank()) {
            val actualSha = computeSha256(partFile)
            if (!actualSha.equals(expectedSha256, ignoreCase = true)) {
                partFile.delete()
                throw IllegalStateException(
                    "SHA-256 mismatch: expected $expectedSha256 but got $actualSha"
                )
            }
        }

        val finalChoice = targetChoice
            ?: if (copiedSize < COMPACT_MODEL_THRESHOLD_BYTES && copiedSize > 100_000_000L) {
                SceneVlmChoice.SMOLVLM2_500M
            } else {
                provisionalChoice
            }
        val targetFile = modelFileFor(finalChoice)
        if (targetFile.exists()) {
            targetFile.delete()
        }
        if (!partFile.renameTo(targetFile)) {
            partFile.copyTo(targetFile, overwrite = true)
            partFile.delete()
        }
        targetFile
    }

    /**
     * Resumable HTTP Range downloader for use in a dedicated model-download step
     * or build flavor where network access is explicitly consented and enabled.
     * Supports `Range: bytes=<offset>-` and verifies [expectedSha256] before
     * promoting the `.part` file to [targetChoice]'s file.
     */
    fun downloadResumable(
        sourceUrl: String = MODEL_SOURCE_URL,
        expectedSha256: String? = EXPECTED_SHA256,
        targetChoice: SceneVlmChoice = SceneVlmChoice.GEMMA4_E2B,
        connectionFactory: (String) -> HttpURLConnection = { urlStr ->
            URL(urlStr).openConnection() as HttpURLConnection
        },
        onProgress: ((bytesCompleted: Long, totalBytes: Long) -> Unit)? = null
    ): Result<File> = runCatching {
        if (!modelsDir.exists()) modelsDir.mkdirs()
        val partFile = partModelFile(targetChoice)
        val existingBytes = if (partFile.isFile) partFile.length() else 0L

        val conn = connectionFactory(sourceUrl).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            if (existingBytes > 0L) {
                setRequestProperty("Range", "bytes=$existingBytes-")
            }
        }

        try {
            val code = conn.responseCode
            val isPartial = code == HttpURLConnection.HTTP_PARTIAL
            if (code != HttpURLConnection.HTTP_OK && !isPartial) {
                throw IllegalStateException("HTTP $code while downloading model")
            }

            val append = isPartial && existingBytes > 0L
            val startOffset = if (append) existingBytes else 0L
            val contentLength = conn.contentLengthLong
            val fallbackSize = targetChoice.expectedSizeBytes
                ?: (targetChoice.approximateSizeMb.toLong() * 1024L * 1024L)
            val totalBytes = if (contentLength > 0L) startOffset + contentLength else fallbackSize

            conn.inputStream.use { input ->
                FileOutputStream(partFile, append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var completed = startOffset
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            output.write(buffer, 0, read)
                            completed += read
                            onProgress?.invoke(completed, totalBytes)
                        }
                    }
                    output.fd.sync()
                }
            }
        } finally {
            conn.disconnect()
        }

        if (!expectedSha256.isNullOrBlank()) {
            val actualSha = computeSha256(partFile)
            if (!actualSha.equals(expectedSha256, ignoreCase = true)) {
                partFile.delete()
                throw IllegalStateException(
                    "SHA-256 mismatch: expected $expectedSha256 but got $actualSha"
                )
            }
        }

        val targetFile = modelFileFor(targetChoice)
        if (targetFile.exists()) targetFile.delete()
        if (!partFile.renameTo(targetFile)) {
            partFile.copyTo(targetFile, overwrite = true)
            partFile.delete()
        }
        targetFile
    }
}
