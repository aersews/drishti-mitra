package org.drishtimitra.app.vision

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.drishtimitra.app.domain.FaceMatchingPolicy
import org.drishtimitra.app.domain.RegisteredPerson
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Abstraction for authenticated AES-256-GCM encryption at rest.
 */
interface FaceCipher {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(ciphertextWithIv: ByteArray): ByteArray
    fun destroyKey()
}

/**
 * Production [FaceCipher] backed by a 256-bit AES-GCM key inside the hardware-backed
 * Android Keystore (`AndroidKeyStore`).
 *
 * Why direct Android Keystore AES-GCM instead of `androidx.security:security-crypto`:
 * Google officially deprecated `androidx.security:security-crypto` (`EncryptedSharedPreferences`
 * and `EncryptedFile`) in version 1.1.0. Using standard `javax.crypto.Cipher` (`AES/GCM/NoPadding`)
 * with `KeyStore.getInstance("AndroidKeyStore")` and a 256-bit `KeyGenParameterSpec` avoids
 * deprecated wrappers while providing authenticated 128-bit GCM tags and key destruction on
 * `deleteEveryone()`.
 */
class AndroidKeystoreAesGcmCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) : FaceCipher {

    companion object {
        const val DEFAULT_KEY_ALIAS = "drishti_known_people_aes_gcm_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val IV_SIZE_BYTES = 12
        private val AAD = "drishti-mitra-face-store-v1".toByteArray(Charsets.UTF_8)
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry
        if (existing != null) {
            return existing.secretKey
        }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        cipher.updateAAD(AAD)
        val iv = cipher.iv
        require(iv.size == IV_SIZE_BYTES) { "Unexpected GCM IV length: ${iv.size}" }
        val encrypted = cipher.doFinal(plaintext)
        val out = ByteArray(1 + iv.size + encrypted.size)
        out[0] = iv.size.toByte()
        System.arraycopy(iv, 0, out, 1, iv.size)
        System.arraycopy(encrypted, 0, out, 1 + iv.size, encrypted.size)
        return out
    }

    override fun decrypt(ciphertextWithIv: ByteArray): ByteArray {
        require(ciphertextWithIv.size > 1 + IV_SIZE_BYTES) { "Ciphertext too short" }
        val ivLen = ciphertextWithIv[0].toInt() and 0xFF
        require(ivLen in 12..16 && ciphertextWithIv.size > 1 + ivLen) { "Invalid GCM IV length" }
        val iv = ciphertextWithIv.copyOfRange(1, 1 + ivLen)
        val encrypted = ciphertextWithIv.copyOfRange(1 + ivLen, ciphertextWithIv.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(AAD)
        return cipher.doFinal(encrypted)
    }

    override fun destroyKey() {
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(keyAlias)) {
                keyStore.deleteEntry(keyAlias)
            }
        } catch (_: Throwable) {
        }
    }
}

/**
 * Pure JVM AES-256-GCM cipher used in local JVM/Robolectric unit tests where the
 * hardware `AndroidKeyStore` provider is not mounted.
 */
class JvmAesGcmCipher : FaceCipher {
    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val IV_SIZE_BYTES = 12
        private val AAD = "drishti-mitra-face-store-v1".toByteArray(Charsets.UTF_8)
    }

    private val random = SecureRandom()
    private var keyBytes = ByteArray(32).also { random.nextBytes(it) }

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val iv = ByteArray(IV_SIZE_BYTES).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val keySpec = SecretKeySpec(keyBytes, "AES")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(AAD)
        val encrypted = cipher.doFinal(plaintext)
        val out = ByteArray(1 + iv.size + encrypted.size)
        out[0] = iv.size.toByte()
        System.arraycopy(iv, 0, out, 1, iv.size)
        System.arraycopy(encrypted, 0, out, 1 + iv.size, encrypted.size)
        return out
    }

    override fun decrypt(ciphertextWithIv: ByteArray): ByteArray {
        require(ciphertextWithIv.size > 1 + IV_SIZE_BYTES) { "Ciphertext too short" }
        val ivLen = ciphertextWithIv[0].toInt() and 0xFF
        val iv = ciphertextWithIv.copyOfRange(1, 1 + ivLen)
        val encrypted = ciphertextWithIv.copyOfRange(1 + ivLen, ciphertextWithIv.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val keySpec = SecretKeySpec(keyBytes, "AES")
        cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(AAD)
        return cipher.doFinal(encrypted)
    }

    override fun destroyKey() {
        keyBytes.fill(0)
        random.nextBytes(keyBytes)
    }
}

/**
 * Local encrypted store for Known People face embeddings, names, and optional
 * 64x64 thumbnails.
 *
 * Security & Privacy guarantees:
 * - Stored under `context.noBackupFilesDir/faces/faces_encrypted.bin`, which is
 *   never included in Android Auto Backup or device-to-device transfer.
 * - Encrypted at rest with 256-bit AES-GCM (`AndroidKeyStore` in production).
 * - Never stores full camera frames—only L2-normalized float vectors, the display
 *   name, and an optional 64x64 JPEG thumbnail (capped at [MAX_THUMBNAIL_BYTES]).
 * - Never logs names, person IDs, or embeddings.
 * - On [deleteEveryone], overwrites the file on disk with zeros, deletes the file,
 *   and destroys/rotates the encryption key.
 */
class EncryptedFaceStore(
    private val storeFile: File,
    private val cipher: FaceCipher = createDefaultCipher()
) {
    constructor(context: Context, cipher: FaceCipher = createDefaultCipher()) : this(
        storeFile = File(File(context.noBackupFilesDir, DIR_FACES), FILE_NAME),
        cipher = cipher
    )

    companion object {
        const val DIR_FACES = "faces"
        const val FILE_NAME = "faces_encrypted.bin"
        private const val FORMAT_MAGIC = 0x444D4653 // "DMFS"
        private const val FORMAT_VERSION = 1
        const val MAX_THUMBNAIL_BYTES = 16_384
        const val MAX_EMBEDDINGS_PER_PERSON = 8
        const val MAX_EMBEDDING_DIMENSION = 1024

        fun createDefaultCipher(): FaceCipher {
            return try {
                val ks = KeyStore.getInstance("AndroidKeyStore")
                ks.load(null)
                AndroidKeystoreAesGcmCipher()
            } catch (_: Throwable) {
                JvmAesGcmCipher()
            }
        }

        /**
         * Non-destructive AES-256-GCM read/write verification probe for the Self-Test screen.
         * Writes, reads, and cleans up a tiny temporary encrypted probe file in `noBackupFilesDir`
         * without touching the user's enrolled faces store (`faces_encrypted.bin`).
         */
        fun verifyEncryptedStorageRoundTrip(context: Context): Result<String> = runCatching {
            val dir = File(context.noBackupFilesDir, DIR_FACES).apply { mkdirs() }
            val probeFile = File(dir, "self_test_probe.bin")
            val cipher = createDefaultCipher()
            val payload = "drishti-selftest-${System.nanoTime()}".toByteArray(Charsets.UTF_8)
            try {
                val encrypted = cipher.encrypt(payload)
                probeFile.writeBytes(encrypted)
                val readBack = probeFile.readBytes()
                val decrypted = cipher.decrypt(readBack)
                check(decrypted.contentEquals(payload)) {
                    "Decrypted payload mismatch"
                }
                val backend = if (cipher is AndroidKeystoreAesGcmCipher) {
                    "AndroidKeyStore AES-256-GCM"
                } else {
                    "JVM AES-256-GCM fallback"
                }
                "$backend read/write OK"
            } finally {
                payload.fill(0)
                runCatching {
                    if (probeFile.exists()) {
                        probeFile.writeBytes(ByteArray(32))
                        probeFile.delete()
                    }
                }
            }
        }
    }

    private var cachedPeople: MutableList<RegisteredPerson>? = null

    @Synchronized
    fun listPeople(): List<RegisteredPerson> {
        cachedPeople?.let { return it.toList() }
        val loaded = loadFromDisk()
        cachedPeople = loaded.toMutableList()
        return loaded
    }

    @Synchronized
    fun registerPerson(
        name: String,
        embeddings: List<FloatArray>,
        thumbnailJpeg: ByteArray? = null,
        saveThumbnails: Boolean = true,
        nowMs: Long = System.currentTimeMillis()
    ): RegisteredPerson {
        val cleanedName = name.trim().replace(Regex("\\s+"), " ").take(40)
        require(cleanedName.isNotEmpty()) { "Name must not be empty" }
        val normalizedEmbeddings = embeddings
            .filter { it.isNotEmpty() && it.size <= MAX_EMBEDDING_DIMENSION }
            .take(MAX_EMBEDDINGS_PER_PERSON)
            .map { FaceMatchingPolicy.l2Normalize(it) }
        require(normalizedEmbeddings.isNotEmpty()) { "At least one embedding is required" }

        val validThumbnail = if (saveThumbnails && thumbnailJpeg != null && thumbnailJpeg.size <= MAX_THUMBNAIL_BYTES) {
            thumbnailJpeg.copyOf()
        } else {
            null
        }

        val current = listPeople().toMutableList()
        val existingIndex = current.indexOfFirst { it.name.equals(cleanedName, ignoreCase = true) }
        val person = if (existingIndex >= 0) {
            val existing = current[existingIndex]
            val mergedEmbeddings = (existing.embeddings + normalizedEmbeddings).takeLast(MAX_EMBEDDINGS_PER_PERSON)
            existing.copy(
                name = cleanedName,
                embeddings = mergedEmbeddings,
                thumbnailJpeg = validThumbnail ?: existing.thumbnailJpeg
            ).also { current[existingIndex] = it }
        } else {
            RegisteredPerson(
                id = UUID.randomUUID().toString(),
                name = cleanedName,
                embeddings = normalizedEmbeddings,
                createdAtMs = nowMs,
                thumbnailJpeg = validThumbnail
            ).also { current.add(it) }
        }

        saveToDisk(current)
        cachedPeople = current
        return person
    }

    @Synchronized
    fun renamePerson(personId: String, newName: String): Boolean {
        val cleaned = newName.trim().replace(Regex("\\s+"), " ").take(40)
        if (cleaned.isEmpty()) return false
        val current = listPeople().toMutableList()
        val index = current.indexOfFirst { it.id == personId }
        if (index < 0) return false
        current[index] = current[index].copy(name = cleaned)
        saveToDisk(current)
        cachedPeople = current
        return true
    }

    @Synchronized
    fun deletePersonById(personId: String): Boolean {
        val current = listPeople().toMutableList()
        val removed = current.removeAll { person ->
            if (person.id == personId) {
                zeroPersonMemory(person)
                true
            } else {
                false
            }
        }
        if (removed) {
            saveToDisk(current)
            cachedPeople = current
        }
        return removed
    }

    /**
     * Deletes a person matching [spokenOrTypedName] (used by voice command
     * `"<name> को भूल जाओ"` / `"forget <name>"`).
     * Returns the deleted person's display name if found, or `null` if no match.
     */
    @Synchronized
    fun deletePersonByName(spokenOrTypedName: String): String? {
        val target = spokenOrTypedName.trim().lowercase(Locale.ROOT)
        if (target.isEmpty()) return null
        val current = listPeople().toMutableList()
        val matchIndex = current.indexOfFirst { person ->
            val pName = person.name.trim().lowercase(Locale.ROOT)
            pName == target || pName.contains(target) || target.contains(pName)
        }
        if (matchIndex < 0) return null
        val removed = current.removeAt(matchIndex)
        val removedName = removed.name
        zeroPersonMemory(removed)
        saveToDisk(current)
        cachedPeople = current
        return removedName
    }

    /**
     * Strips all stored 64x64 JPEG thumbnails while preserving embeddings and names
     * (called when the user disables face thumbnails in Settings).
     */
    @Synchronized
    fun stripAllThumbnails() {
        val current = listPeople().map { person ->
            person.thumbnailJpeg?.fill(0)
            person.copy(thumbnailJpeg = null)
        }.toMutableList()
        saveToDisk(current)
        cachedPeople = current
    }

    /**
     * Wipes all registered people from memory, overwrites the encrypted file with zeros,
     * deletes the file, and destroys the Keystore AES-GCM key.
     */
    @Synchronized
    fun deleteEveryone() {
        cachedPeople?.forEach { zeroPersonMemory(it) }
        cachedPeople?.clear()
        cachedPeople = mutableListOf()

        try {
            if (storeFile.exists()) {
                val len = storeFile.length().coerceIn(64L, 1024L * 1024L).toInt()
                storeFile.writeBytes(ByteArray(len))
                storeFile.delete()
            }
        } catch (_: Throwable) {
            storeFile.delete()
        }
        cipher.destroyKey()
    }

    private fun zeroPersonMemory(person: RegisteredPerson) {
        person.embeddings.forEach { it.fill(0f) }
        person.thumbnailJpeg?.fill(0)
    }

    private fun loadFromDisk(): List<RegisteredPerson> {
        if (!storeFile.exists() || storeFile.length() <= 0L) return emptyList()
        return try {
            val encrypted = storeFile.readBytes()
            val plaintext = cipher.decrypt(encrypted)
            val result = deserialize(plaintext)
            plaintext.fill(0)
            result
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun saveToDisk(people: List<RegisteredPerson>) {
        if (people.isEmpty()) {
            if (storeFile.exists()) {
                runCatching {
                    storeFile.writeBytes(ByteArray(64))
                    storeFile.delete()
                }
            }
            return
        }
        storeFile.parentFile?.mkdirs()
        val plaintext = serialize(people)
        try {
            val encrypted = cipher.encrypt(plaintext)
            val tempFile = File(storeFile.parentFile, "${storeFile.name}.tmp")
            tempFile.writeBytes(encrypted)
            if (!tempFile.renameTo(storeFile)) {
                storeFile.writeBytes(encrypted)
                tempFile.delete()
            }
        } finally {
            plaintext.fill(0)
        }
    }

    internal fun serialize(people: List<RegisteredPerson>): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeInt(FORMAT_MAGIC)
            out.writeInt(FORMAT_VERSION)
            out.writeInt(people.size)
            for (person in people) {
                out.writeUTF(person.id)
                out.writeUTF(person.name)
                out.writeLong(person.createdAtMs)
                out.writeInt(person.embeddings.size)
                for (vec in person.embeddings) {
                    out.writeInt(vec.size)
                    for (v in vec) {
                        out.writeFloat(v)
                    }
                }
                val thumb = person.thumbnailJpeg
                if (thumb != null && thumb.isNotEmpty() && thumb.size <= MAX_THUMBNAIL_BYTES) {
                    out.writeInt(thumb.size)
                    out.write(thumb)
                } else {
                    out.writeInt(0)
                }
            }
        }
        return baos.toByteArray()
    }

    internal fun deserialize(bytes: ByteArray): List<RegisteredPerson> {
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            val magic = input.readInt()
            val version = input.readInt()
            require(magic == FORMAT_MAGIC && version == FORMAT_VERSION) { "Unsupported store header" }
            val count = input.readInt().coerceIn(0, 500)
            val people = ArrayList<RegisteredPerson>(count)
            for (i in 0 until count) {
                val id = input.readUTF()
                val name = input.readUTF()
                val createdAtMs = input.readLong()
                val embCount = input.readInt().coerceIn(0, MAX_EMBEDDINGS_PER_PERSON)
                val embeddings = ArrayList<FloatArray>(embCount)
                for (e in 0 until embCount) {
                    val dim = input.readInt().coerceIn(0, MAX_EMBEDDING_DIMENSION)
                    val vec = FloatArray(dim)
                    for (k in 0 until dim) {
                        vec[k] = input.readFloat()
                    }
                    embeddings.add(vec)
                }
                val thumbLen = input.readInt()
                val thumb = if (thumbLen in 1..MAX_THUMBNAIL_BYTES) {
                    ByteArray(thumbLen).also { input.readFully(it) }
                } else {
                    if (thumbLen > MAX_THUMBNAIL_BYTES) {
                        input.skipBytes(thumbLen)
                    }
                    null
                }
                people.add(
                    RegisteredPerson(
                        id = id,
                        name = name,
                        embeddings = embeddings,
                        createdAtMs = createdAtMs,
                        thumbnailJpeg = thumb
                    )
                )
            }
            return people
        }
    }
}
