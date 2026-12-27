package dev.aurefin.core.jellyfin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JellyfinAdminModelsTest {

    @Test
    fun mergeMetadataPatchPreservesAllUntouchedFields() {
        val original = JellyfinMetadataSnapshot(
            name = "Original Title",
            originalTitle = "Japanese Title",
            overview = "Original overview text",
            productionYear = 2024,
            officialRating = "PG-13",
            tags = listOf("anime", "sci-fi"),
            genres = listOf("Animation", "Adventure"),
        )

        val patch = JellyfinMetadataPatch(
            name = "Updated Title",
            overview = "Updated overview text",
        )

        val merged = mergeMetadataPatch(original, patch)
        assertEquals("Updated Title", merged.name)
        assertEquals("Japanese Title", merged.originalTitle)
        assertEquals("Updated overview text", merged.overview)
        assertEquals(2024, merged.productionYear)
        assertEquals("PG-13", merged.officialRating)
        assertEquals(listOf("anime", "sci-fi"), merged.tags)
        assertEquals(listOf("Animation", "Adventure"), merged.genres)
    }

    @Test
    fun emptyPatchLeavesSnapshotIdentical() {
        val original = JellyfinMetadataSnapshot(
            name = "Movie",
            originalTitle = "Film",
            overview = "Desc",
            productionYear = 2020,
            officialRating = "R",
            tags = listOf("classic"),
            genres = listOf("Drama"),
        )
        assertEquals(original, mergeMetadataPatch(original, JellyfinMetadataPatch()))
    }

    @Test
    fun adminGateCacheIsolatesSessionsAndClearsCleanly() {
        val cache = JellyfinAdminGateCache()
        assertNull(cache.get("srv-1", "user-a"))

        cache.put("srv-1", "user-a", isAdmin = true)
        cache.put("srv-1", "user-b", isAdmin = false)

        assertTrue(cache.get("srv-1", "user-a") == true)
        assertFalse(cache.get("srv-1", "user-b") == true)
        assertNull(cache.get("srv-2", "user-a"))

        cache.clear()
        assertNull(cache.get("srv-1", "user-a"))
        assertNull(cache.get("srv-1", "user-b"))
    }
}
