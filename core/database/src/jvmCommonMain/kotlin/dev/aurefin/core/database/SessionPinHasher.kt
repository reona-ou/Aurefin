package dev.aurefin.core.database

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Salted SHA-256 PIN hasher for local account locking (`saltHex:hashHex`).
 * Plaintext PINs are never persisted to SQLite or logged.
 */
object SessionPinHasher {
    private const val SALT_BYTES = 16
    private val secureRandom = SecureRandom()

    fun hash(pin: String): String {
        val normalized = pin.trim()
        require(normalized.isNotEmpty()) { "PIN must not be blank" }
        val salt = ByteArray(SALT_BYTES)
        secureRandom.nextBytes(salt)
        val digest = computeDigest(salt, normalized)
        return "${salt.toHex()}:${digest.toHex()}"
    }

    fun verify(pin: String, storedHash: String?): Boolean {
        val normalized = pin.trim()
        if (normalized.isEmpty() || storedHash.isNullOrBlank()) return false
        val sep = storedHash.indexOf(':')
        if (sep <= 0 || sep >= storedHash.lastIndex) return false
        val salt = storedHash.substring(0, sep).fromHexOrNull() ?: return false
        val expected = storedHash.substring(sep + 1).fromHexOrNull() ?: return false
        val actual = computeDigest(salt, normalized)
        return MessageDigest.isEqual(expected, actual)
    }

    private fun computeDigest(salt: ByteArray, pin: String): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        md.update(pin.toByteArray(StandardCharsets.UTF_8))
        return md.digest()
    }

    private fun ByteArray.toHex(): String = buildString(size * 2) {
        for (b in this@toHex) {
            val v = b.toInt() and 0xFF
            append(HEX_CHARS[v ushr 4])
            append(HEX_CHARS[v and 0x0F])
        }
    }

    private fun String.fromHexOrNull(): ByteArray? {
        if (isEmpty() || length % 2 != 0) return null
        val out = ByteArray(length / 2)
        for (i in out.indices) {
            val hi = hexDigit(this[i * 2]) ?: return null
            val lo = hexDigit(this[i * 2 + 1]) ?: return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun hexDigit(c: Char): Int? = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> null
    }

    private const val HEX_CHARS = "0123456789abcdef"
}
