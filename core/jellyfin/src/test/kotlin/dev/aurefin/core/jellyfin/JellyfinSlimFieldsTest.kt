package dev.aurefin.core.jellyfin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JellyfinSlimFieldsTest {
    @Test
    fun `list fields strictly exclude heavy payload fields`() {
        val overlap = JellyfinSlimFields.LIST_FIELDS.toSet().intersect(JellyfinSlimFields.FORBIDDEN_LIST_FIELDS)
        assertTrue(overlap.isEmpty(), "Forbidden heavy fields found in list query: $overlap")
    }

    @Test
    fun `normalizeServerUrl adds http scheme when missing and trims trailing slash`() {
        assertEquals("http://192.168.1.10:8096", AurefinJellyfinClient.normalizeServerUrl("192.168.1.10:8096/"))
        assertEquals("https://media.example.com", AurefinJellyfinClient.normalizeServerUrl("https://media.example.com///"))
    }
}
