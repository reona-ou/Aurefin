package dev.aurefin.core.database

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SessionTokenCipherTest {

    @Test
    fun roundTripsPlaintextAndPreservesLegacyPlaintextOnDecrypt() {
        val original = "jf-token-0123456789abcdef"
        val encrypted = SessionTokenCipher.encrypt(original)
        assertEquals(original, SessionTokenCipher.decrypt(encrypted))

        // Legacy plaintext tokens stored before WB-08 must remain readable as-is.
        val legacyPlain = "legacy-unencrypted-token"
        assertEquals(legacyPlain, SessionTokenCipher.decrypt(legacyPlain))
    }

    @Test
    fun returnsNullWhenEncryptedTokenCannotBeDecrypted() {
        assertNull(SessionTokenCipher.decrypt("enc:dpapi:!!!corrupted-base64!!!"))
    }
}
