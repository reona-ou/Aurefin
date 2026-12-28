package dev.aurefin.core.database

/**
 * Platform-backed encryption for persisted Jellyfin `access_token` values.
 *
 * - Encrypted tokens carry a platform prefix (`enc:dpapi:` on Windows, `enc:ks:` on Android).
 * - Legacy plaintext tokens remain readable on upgrade and are transparently encrypted on next save.
 */
internal expect object SessionTokenCipher {
    fun encrypt(plainToken: String): String
    fun decrypt(storedToken: String): String
}
