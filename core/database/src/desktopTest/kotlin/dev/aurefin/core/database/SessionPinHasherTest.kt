package dev.aurefin.core.database

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SessionPinHasherTest {

    @Test
    fun hashUsesRandomSaltAndProducesVerifiableFormat() {
        val hashA = SessionPinHasher.hash("1234")
        val hashB = SessionPinHasher.hash("1234")

        assertNotEquals(hashA, hashB, "Each hash call must use a fresh random salt")
        assertTrue(hashA.contains(':'))
        val parts = hashA.split(':')
        assertEquals(2, parts.size)
        assertEquals(32, parts[0].length, "16-byte salt should encode to 32 hex chars")
        assertEquals(64, parts[1].length, "SHA-256 digest should encode to 64 hex chars")

        assertTrue(SessionPinHasher.verify("1234", hashA))
        assertTrue(SessionPinHasher.verify("1234", hashB))
        assertFalse(SessionPinHasher.verify("4321", hashA))
        assertFalse(SessionPinHasher.verify("12345", hashA))
        assertFalse(SessionPinHasher.verify("", hashA))
    }

    @Test
    fun verifyRejectsMalformedOrNullStoredHashes() {
        assertFalse(SessionPinHasher.verify("1234", null))
        assertFalse(SessionPinHasher.verify("1234", ""))
        assertFalse(SessionPinHasher.verify("1234", "plaintext"))
        assertFalse(SessionPinHasher.verify("1234", ":abcdef"))
        assertFalse(SessionPinHasher.verify("1234", "zzzz:1234"))
    }
}
