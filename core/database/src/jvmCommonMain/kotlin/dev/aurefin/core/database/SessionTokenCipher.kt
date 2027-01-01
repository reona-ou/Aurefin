package dev.aurefin.core.database

/**
 * Platform-backed encryption for persisted Jellyfin `access_token` values.
 *
 * - Encrypted tokens carry a platform prefix (`enc:dpapi:` on Windows, `enc:ks:` on Android).
 * - Legacy plaintext tokens remain readable on upgrade and are transparently encrypted on next save.
 */
internal expect object SessionTokenCipher {
    fun encrypt(plainToken: String): String

    /**
     * Decrypts a stored token.
     *
     * Returns `null` when [storedToken] carries an encrypted prefix (`enc:dpapi:` / `enc:ks:`)
     * but cannot be decrypted (e.g. rotated key, different machine, or corrupted payload), so
     * callers clear the invalid session instead of sending ciphertext as an AccessToken.
     */
    fun decrypt(storedToken: String): String?
}
