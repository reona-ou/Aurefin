package dev.aurefin.core.jellyfin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class JellyfinImageFallbackResolverTest {
    @Test
    fun `resolvePosterTag preserves plain tag when own Primary exists`() {
        val resolved = JellyfinImageFallbackResolver.resolvePosterTag(
            itemId = "movie-1",
            ownPrimaryTag = "own-primary",
            ownThumbTag = "own-thumb",
            ownBackdropTag = "own-bd",
        )
        assertEquals("own-primary", resolved)
    }

    @Test
    fun `resolvePosterTag falls back to series Primary, then own Thumb, then own Backdrop`() {
        assertEquals(
            "Primary@series-1:series-primary",
            JellyfinImageFallbackResolver.resolvePosterTag(
                itemId = "season-1",
                ownPrimaryTag = null,
                ownThumbTag = "season-thumb",
                ownBackdropTag = null,
                seriesId = "series-1",
                seriesPrimaryTag = "series-primary",
            ),
        )

        assertEquals(
            "Thumb:own-thumb",
            JellyfinImageFallbackResolver.resolvePosterTag(
                itemId = "movie-2",
                ownPrimaryTag = null,
                ownThumbTag = "own-thumb",
                ownBackdropTag = "own-bd",
            ),
        )

        assertEquals(
            "Backdrop:own-bd",
            JellyfinImageFallbackResolver.resolvePosterTag(
                itemId = "movie-3",
                ownPrimaryTag = null,
                ownThumbTag = null,
                ownBackdropTag = "own-bd",
            ),
        )
    }

    @Test
    fun `resolveEpisodeImageTag prefers landscape Thumb and Backdrop before series Primary`() {
        assertEquals(
            "Thumb@series-9:parent-thumb",
            JellyfinImageFallbackResolver.resolveEpisodeImageTag(
                itemId = "ep-1",
                ownPrimaryTag = null,
                ownThumbTag = null,
                ownBackdropTag = null,
                seriesId = "series-9",
                seriesPrimaryTag = "series-primary",
                parentThumbItemId = "series-9",
                parentThumbTag = "parent-thumb",
            ),
        )

        assertEquals(
            "Primary@series-9:series-primary",
            JellyfinImageFallbackResolver.resolveEpisodeImageTag(
                itemId = "ep-2",
                ownPrimaryTag = null,
                ownThumbTag = null,
                ownBackdropTag = null,
                seriesId = "series-9",
                seriesPrimaryTag = "series-primary",
            ),
        )
    }

    @Test
    fun `resolveBackdrop falls back to Thumb then Primary with explicit image type`() {
        val ownBackdrop = JellyfinImageFallbackResolver.resolveBackdrop(
            itemId = "m1",
            ownBackdropTag = "bd-1",
            ownPrimaryTag = "p-1",
        )
        assertEquals("m1", ownBackdrop.itemId)
        assertEquals("bd-1", ownBackdrop.imageTag)

        val thumbFallback = JellyfinImageFallbackResolver.resolveBackdrop(
            itemId = "m2",
            ownBackdropTag = null,
            ownThumbTag = "th-2",
            ownPrimaryTag = "p-2",
        )
        assertEquals("m2", thumbFallback.itemId)
        assertEquals("Thumb:th-2", thumbFallback.imageTag)

        val primaryFallback = JellyfinImageFallbackResolver.resolveBackdrop(
            itemId = "m3",
            ownBackdropTag = null,
            ownPrimaryTag = "p-3",
        )
        assertEquals("m3", primaryFallback.itemId)
        assertEquals("Primary:p-3", primaryFallback.imageTag)

        val none = JellyfinImageFallbackResolver.resolveBackdrop(
            itemId = "m4",
            ownBackdropTag = null,
        )
        assertNull(none.itemId)
        assertNull(none.imageTag)
    }
}
