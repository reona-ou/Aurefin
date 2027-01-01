package dev.aurefin.core.database

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal actual object SessionTokenCipher {
    private const val TAG = "AurefinSecurity"
    private const val PREFIX = "enc:ks:"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "aurefin_session_token_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    actual fun encrypt(plainToken: String): String {
        if (plainToken.isBlank() || plainToken.startsWith(PREFIX)) return plainToken
        return runCatching {
            val key = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainToken.toByteArray(Charsets.UTF_8))
            val payload = ByteArray(1 + iv.size + cipherBytes.size)
            payload[0] = iv.size.toByte()
            System.arraycopy(iv, 0, payload, 1, iv.size)
            System.arraycopy(cipherBytes, 0, payload, 1 + iv.size, cipherBytes.size)
            PREFIX + Base64.getEncoder().encodeToString(payload)
        }.onFailure { err ->
            Log.w(TAG, "Failed to encrypt session token with Android Keystore: ${err.message}")
        }.getOrElse { plainToken }
    }

    actual fun decrypt(storedToken: String): String? {
        if (!storedToken.startsWith(PREFIX)) return storedToken
        return runCatching {
            val raw = Base64.getDecoder().decode(storedToken.removePrefix(PREFIX))
            if (raw.size < 2) {
                Log.w(TAG, "Invalid Keystore session token payload length: ${raw.size}")
                return null
            }
            val ivLen = raw[0].toInt() and 0xFF
            if (ivLen <= 0 || raw.size <= 1 + ivLen) {
                Log.w(TAG, "Invalid Keystore session token IV length: $ivLen")
                return null
            }
            val iv = raw.copyOfRange(1, 1 + ivLen)
            val cipherBytes = raw.copyOfRange(1 + ivLen, raw.size)
            val key = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8).takeIf { it.isNotBlank() }
        }.onFailure { err ->
            Log.w(TAG, "Failed to decrypt Keystore session token: ${err.message}")
        }.getOrNull()
    }

    @Synchronized
    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}
