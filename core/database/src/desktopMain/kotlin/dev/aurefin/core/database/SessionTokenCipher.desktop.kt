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
        if (!isWindows) return plainToken
        return runCatching {
            val protectedBytes = Crypt32Util.cryptProtectData(plainToken.toByteArray(Charsets.UTF_8))
            PREFIX + Base64.getEncoder().encodeToString(protectedBytes)
        }.getOrElse { plainToken }
    }

    actual fun decrypt(storedToken: String): String {
        if (!storedToken.startsWith(PREFIX)) return storedToken
        if (!isWindows) return storedToken
        return runCatching {
            val encoded = storedToken.removePrefix(PREFIX)
            val protectedBytes = Base64.getDecoder().decode(encoded)
            val plainBytes = Crypt32Util.cryptUnprotectData(protectedBytes)
            String(plainBytes, Charsets.UTF_8)
        }.getOrElse { storedToken }
    }
}
