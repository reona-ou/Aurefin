package dev.aurefin.core.database

import com.sun.jna.platform.win32.Crypt32Util
import java.util.Base64
import java.util.Locale

internal actual object SessionTokenCipher {
    private const val PREFIX = "enc:dpapi:"

    private val isWindows: Boolean by lazy {
        System.getProperty("os.name").orEmpty().lowercase(Locale.US).contains("win")
    }

    actual fun encrypt(plainToken: String): String {
        if (plainToken.isBlank() || plainToken.startsWith(PREFIX)) return plainToken
        if (!isWindows) {
            System.err.println("[Aurefin][security] DPAPI unavailable on non-Windows OS; storing token without DPAPI.")
            return plainToken
        }
        return runCatching {
            val protectedBytes = Crypt32Util.cryptProtectData(plainToken.toByteArray(Charsets.UTF_8))
            PREFIX + Base64.getEncoder().encodeToString(protectedBytes)
        }.onFailure { err ->
            System.err.println("[Aurefin][security] Failed to encrypt session token with DPAPI: ${err.message}")
        }.getOrElse { plainToken }
    }

    actual fun decrypt(storedToken: String): String? {
        if (!storedToken.startsWith(PREFIX)) return storedToken
        if (!isWindows) {
            System.err.println("[Aurefin][security] Cannot decrypt DPAPI session token on non-Windows OS.")
            return null
        }
        return runCatching {
            val encoded = storedToken.removePrefix(PREFIX)
            val protectedBytes = Base64.getDecoder().decode(encoded)
            val plainBytes = Crypt32Util.cryptUnprotectData(protectedBytes)
            String(plainBytes, Charsets.UTF_8).takeIf { it.isNotBlank() }
        }.onFailure { err ->
            System.err.println("[Aurefin][security] Failed to decrypt DPAPI session token: ${err.message}")
        }.getOrNull()
    }
}
