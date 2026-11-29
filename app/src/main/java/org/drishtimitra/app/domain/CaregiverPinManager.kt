package org.drishtimitra.app.domain

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PIN authentication and brute-force lockout manager for Caregiver Mode.
 *
 * Security properties:
 * - Never stores a plaintext PIN or a fast hash.
 * - Uses PBKDF2WithHmacSHA256 with [PBKDF2_ITERATIONS] (120,000) iterations, a
 *   16-byte cryptographic random salt per PIN change, and a 256-bit derived key.
 * - Verifies hashes in constant time via [MessageDigest.isEqual].
 * - Enforces a lockout of [LOCKOUT_DURATION_MS] (5 minutes) after
 *   [MAX_FAILED_ATTEMPTS] (5) wrong attempts.
 */
class CaregiverPinManager(
    private val storage: PinStorage = InMemoryPinStorage(),
    private val iterations: Int = PBKDF2_ITERATIONS
) {
    companion object {
        const val PBKDF2_ITERATIONS = 120_000
        const val SALT_BYTES = 16
        const val KEY_LENGTH_BITS = 256
        const val MIN_PIN_LENGTH = 4
        const val MAX_PIN_LENGTH = 8
        const val MAX_FAILED_ATTEMPTS = 5
        const val LOCKOUT_DURATION_MS = 5L * 60L * 1000L // 5 minutes
    }

    interface PinStorage {
        var saltBase64: String?
        var hashBase64: String?
        var iterationCount: Int
        var failedAttempts: Int
        var lockoutUntilEpochMs: Long
    }

    class InMemoryPinStorage : PinStorage {
        override var saltBase64: String? = null
        override var hashBase64: String? = null
        override var iterationCount: Int = PBKDF2_ITERATIONS
        override var failedAttempts: Int = 0
        override var lockoutUntilEpochMs: Long = 0L
    }

    sealed interface VerifyResult {
        data object Success : VerifyResult
        data class InvalidPin(val remainingAttempts: Int) : VerifyResult
        data class LockedOut(val remainingLockoutMs: Long) : VerifyResult
        data object PinNotConfigured : VerifyResult
    }

    private val secureRandom = SecureRandom()

    fun isPinConfigured(): Boolean =
        !storage.saltBase64.isNullOrBlank() && !storage.hashBase64.isNullOrBlank()

    fun isValidPinFormat(pin: String): Boolean {
        val trimmed = pin.trim()
        return trimmed.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && trimmed.all { it.isDigit() }
    }

    fun remainingLockoutMs(nowEpochMs: Long = System.currentTimeMillis()): Long {
        val until = storage.lockoutUntilEpochMs
        if (until <= 0L) return 0L
        val remaining = until - nowEpochMs
        return if (remaining > 0L) remaining else 0L
    }

    /**
     * Sets or replaces the Caregiver PIN. Generates a fresh 16-byte random salt
     * and stores only the PBKDF2-HMAC-SHA256 derived key and salt.
     */
    fun setPin(pin: String): Boolean {
        val trimmed = pin.trim()
        if (!isValidPinFormat(trimmed)) return false

        val salt = ByteArray(SALT_BYTES)
        secureRandom.nextBytes(salt)
        val derived = deriveKey(trimmed.toCharArray(), salt, iterations)

        storage.saltBase64 = Base64.getEncoder().encodeToString(salt)
        storage.hashBase64 = Base64.getEncoder().encodeToString(derived)
        storage.iterationCount = iterations
        storage.failedAttempts = 0
        storage.lockoutUntilEpochMs = 0L
        derived.fill(0)
        return true
    }

    /**
     * Verifies a candidate [pin] against the stored PBKDF2 hash, enforcing the
     * 5-attempt / 5-minute lockout policy.
     */
    fun verifyPin(
        pin: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): VerifyResult {
        val saltB64 = storage.saltBase64
        val hashB64 = storage.hashBase64
        if (saltB64.isNullOrBlank() || hashB64.isNullOrBlank()) {
            return VerifyResult.PinNotConfigured
        }

        val lockoutRemaining = remainingLockoutMs(nowEpochMs)
        if (lockoutRemaining > 0L) {
            return VerifyResult.LockedOut(lockoutRemaining)
        } else if (storage.lockoutUntilEpochMs > 0L) {
            // Previous lockout expired; reset failed attempt counter.
            storage.lockoutUntilEpochMs = 0L
            storage.failedAttempts = 0
        }

        val salt = runCatching { Base64.getDecoder().decode(saltB64) }.getOrNull()
            ?: return VerifyResult.PinNotConfigured
        val expectedHash = runCatching { Base64.getDecoder().decode(hashB64) }.getOrNull()
            ?: return VerifyResult.PinNotConfigured
        val storedIterations = storage.iterationCount.takeIf { it >= 10_000 } ?: iterations

        val candidateChars = pin.trim().toCharArray()
        val candidateHash = deriveKey(candidateChars, salt, storedIterations)
        candidateChars.fill('\u0000')

        val matches = MessageDigest.isEqual(expectedHash, candidateHash)
        candidateHash.fill(0)

        if (matches) {
            storage.failedAttempts = 0
            storage.lockoutUntilEpochMs = 0L
            return VerifyResult.Success
        }

        val newFailures = storage.failedAttempts + 1
        storage.failedAttempts = newFailures
        if (newFailures >= MAX_FAILED_ATTEMPTS) {
            storage.lockoutUntilEpochMs = nowEpochMs + LOCKOUT_DURATION_MS
            return VerifyResult.LockedOut(LOCKOUT_DURATION_MS)
        }
        return VerifyResult.InvalidPin(remainingAttempts = MAX_FAILED_ATTEMPTS - newFailures)
    }

    private fun deriveKey(pinChars: CharArray, salt: ByteArray, iter: Int): ByteArray {
        val spec = PBEKeySpec(pinChars, salt, iter, KEY_LENGTH_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
