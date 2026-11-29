package org.drishtimitra.app.vision

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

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
 * zero-permission document-picker import for the on-device LiteRT-LM
 * vision-language model (`gemma-4-E2B-it.litertlm`).
 *
 * Privacy design (Non-Negotiable Rule 4):
 * - The main app declares no `INTERNET` permission.
 * - The 2.58 GB `.litertlm` bundle can be sideloaded via `adb push` into the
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
        const val MODEL_FILENAME = "gemma-4-E2B-it.litertlm"
        const val PRIMARY_MODEL_FILENAME = MODEL_FILENAME
        const val FALLBACK_GEMMA3N_FILENAME = "gemma-3n-E2B-it-int4.litertlm"
        const val PART_SUFFIX = ".part"

        const val MODEL_DISPLAY_NAME = "Gemma 4 E2B-it (LiteRT-LM · Apache-2.0)"
        const val MODEL_LICENSE = "Apache-2.0"
        const val MODEL_SOURCE_URL =
            "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm"
        const val EXPECTED_SHA256 =
            "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c"
        const val EXPECTED_SIZE_BYTES = 2_588_147_712L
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

    init {
        if (!modelsDir.exists()) {
            modelsDir.mkdirs()
        }
        if (fallbackModelsDir != null && !fallbackModelsDir.exists()) {
            fallbackModelsDir.mkdirs()
        }
    }

    fun primaryModelFile(): File = File(modelsDir, MODEL_FILENAME)

    fun partModelFile(): File = File(modelsDir, "$MODEL_FILENAME$PART_SUFFIX")

    fun candidateDirectories(): List<File> =
        listOfNotNull(modelsDir, fallbackModelsDir).distinctBy { it.absolutePath }

    fun searchedPathsDescription(): String =
        candidateDirectories().joinToString(" | ") { File(it, MODEL_FILENAME).absolutePath }

    /**
     * Resolves the installed `.litertlm` model file if present and non-empty across
     * all candidate model directories (`externalFilesDir/models` and `filesDir/models`).
     * Prefers [MODEL_FILENAME] (`gemma-4-E2B-it.litertlm`, Apache-2.0) and also
     * recognizes [FALLBACK_GEMMA3N_FILENAME] or any non-partial `.litertlm` bundle.
     */
    fun resolveInstalledModelFile(): File? {
        val dirs = candidateDirectories()
        for (dir in dirs) {
            val primary = File(dir, MODEL_FILENAME)
            if (primary.isFile && primary.length() >= MIN_VALID_MODEL_BYTES) {
                return primary
            }
        }
        for (dir in dirs) {
            val alt = File(dir, FALLBACK_GEMMA3N_FILENAME)
            if (alt.isFile && alt.length() >= MIN_VALID_MODEL_BYTES) {
                return alt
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

    fun isModelInstalled(): Boolean = resolveInstalledModelFile() != null

    fun currentStatus(verifyChecksum: Boolean = false): SceneModelStatus {
        val installed = resolveInstalledModelFile() ?: return SceneModelStatus.NotInstalled
        val verified = if (verifyChecksum) {
            runCatching {
                computeSha256(installed).equals(EXPECTED_SHA256, ignoreCase = true)
            }.getOrDefault(false)
        } else {
            installed.name == MODEL_FILENAME && installed.length() == EXPECTED_SIZE_BYTES
        }
        return SceneModelStatus.Installed(
            file = installed,
            sizeBytes = installed.length(),
            sha256Verified = verified
        )
    }

    /**
     * Imports a `.litertlm` model from a user-selected document [Uri] (via
     * Android's zero-permission system file picker) into [primaryModelFile] using
     * an intermediate `.part` file and optional SHA-256 verification.
     */
    fun importFromUri(
        uri: Uri,
        expectedSha256: String? = null,
        onProgress: ((bytesCopied: Long) -> Unit)? = null
    ): Result<File> {
        val resolver = contentResolverProvider?.invoke()
            ?: return Result.failure(IllegalStateException("ContentResolver unavailable"))
        return runCatching {
            resolver.openInputStream(uri)?.use { input ->
                importFromStream(
                    input = input,
                    resumeFromPart = false,
                    expectedSha256 = expectedSha256,
                    onProgress = onProgress
                ).getOrThrow()
            } ?: throw IllegalStateException("Could not open selected model file")
        }
    }

    /**
     * Copies or resumes writing a model stream into [partModelFile], verifies
     * its SHA-256 checksum when [expectedSha256] is provided, and atomically
     * promotes it to [primaryModelFile].
     */
    fun importFromStream(
        input: InputStream,
        resumeFromPart: Boolean = false,
        expectedSha256: String? = null,
        onProgress: ((bytesCopied: Long) -> Unit)? = null
    ): Result<File> = runCatching {
        if (!modelsDir.exists()) modelsDir.mkdirs()
        val partFile = partModelFile()
        val targetFile = primaryModelFile()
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

        if (partFile.length() < MIN_VALID_MODEL_BYTES) {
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
     * promoting the `.part` file to [primaryModelFile].
     */
    fun downloadResumable(
        sourceUrl: String = MODEL_SOURCE_URL,
        expectedSha256: String? = EXPECTED_SHA256,
        connectionFactory: (String) -> HttpURLConnection = { urlStr ->
            URL(urlStr).openConnection() as HttpURLConnection
        },
        onProgress: ((bytesCompleted: Long, totalBytes: Long) -> Unit)? = null
    ): Result<File> = runCatching {
        if (!modelsDir.exists()) modelsDir.mkdirs()
        val partFile = partModelFile()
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
            val totalBytes = if (contentLength > 0L) startOffset + contentLength else EXPECTED_SIZE_BYTES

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

        val targetFile = primaryModelFile()
        if (targetFile.exists()) targetFile.delete()
        if (!partFile.renameTo(targetFile)) {
            partFile.copyTo(targetFile, overwrite = true)
            partFile.delete()
        }
        targetFile
    }
}
