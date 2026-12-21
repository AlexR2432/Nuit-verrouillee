package com.nuitverrouillee.app.core

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Code de secours long : dérivé PBKDF2-HMAC-SHA256, jamais stocké en clair.
 * 10 à 16 chiffres imposés par l'UI (pavé numérique), 120 000 itérations.
 */
object EmergencyCode {

    const val MIN_LENGTH = 10
    const val MAX_LENGTH = 16
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16

    data class Hash(val salt: String, val hash: String)

    fun create(code: String): Hash {
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        return Hash(encode(salt), encode(derive(code, salt)))
    }

    fun verify(code: String, saltEncoded: String, hashEncoded: String): Boolean {
        return try {
            val salt = decode(saltEncoded)
            val expected = decode(hashEncoded)
            val actual = derive(code, salt)
            MessageDigest.isEqual(expected, actual)
        } catch (_: Exception) {
            false
        }
    }

    fun isValidFormat(code: String): Boolean =
        code.length in MIN_LENGTH..MAX_LENGTH && code.all { it.isDigit() }

    private fun derive(code: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(code.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun decode(value: String): ByteArray = Base64.getDecoder().decode(value)
}
