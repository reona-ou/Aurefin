package dev.aurefin.feature.person

import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinMediaSummary
import dev.aurefin.core.jellyfin.JellyfinPersonDetail
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PersonControllerTest {

    private val session = CachedSession(
        serverId = "srv-1",
        serverName = "Home Jellyfin",
        serverUrl = "http://127.0.0.1:8096",
        userId = "u-1",
        username = "tester",
        accessToken = "dummy-test-token",
        deviceId = "dev-1",
        isActive = true,
        updatedAt = 0L,
    )

    private fun summary(id: String, type: String, name: String) = JellyfinMediaSummary(
        id = id,
        parentId = "lib-1",
        itemType = type,
        name = name,
        seriesName = null,
        seriesId = null,
        seasonNumber = null,
        episodeNumber = null,
        productionYear = 2021,
        communityRating = 7.5,
        officialRating = "PG",
        runtimeTicks = 0L,
        playbackPositionTicks = 0L,
        played = false,
        primaryImageTag = "p-$id",
        backdropImageTag = null,
        backdropItemId = null,
    )

    private val detail = JellyfinPersonDetail(
        id = "p-1",
        name = "Keanu Reeves",
        overview = "Canadian actor.",
        birthDate = "1964-09-02",
        deathDate = null,
        birthPlace = "Beirut, Lebanon",
        primaryImageTag = "tag-detail",
    )

    @Test
    fun loadsProfileAndWorksConcurrently() = runTest {
        val controller = PersonController(
            session = session,
            personId = "p-1",
            initialName = "K. Reeves",
            initialImageTag = "tag-initial",
            initialRole = "Actor",
            jellyfinClient = AurefinJellyfinClient(clientVersion = "test"),
            scope = backgroundScope,
            loadPersonDetail = { Result.success(detail) },
            loadWorks = { _, _ ->
                Result.success(persistentListOf(summary("m1", "Movie", "Matrix"), summary("s1", "Series", "Show")))
            },
        )
        controller.start()
        runCurrent()

        val state = controller.state.value
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertEquals("Keanu Reeves", state.displayName)
        assertEquals("tag-detail", state.displayImageTag)
        assertEquals("Actor", state.displayRole)
        assertEquals("1964-09-02", state.detail?.birthDate)
        assertEquals(listOf("m1", "s1"), state.works.map { it.id })
        assertEquals(listOf("Movie", "Series"), state.works.map { it.itemType })
        assertFalse(state.hasFatalError)
    }

    @Test
    fun keepsInitialIdentityWhileLoadingAndOnFailure() = runTest {
        val controller = PersonController(
            session = session,
            personId = "p-2",
            initialName = "Initial Name",
            initialImageTag = "tag-initial",
            initialRole = null,
            jellyfinClient = AurefinJellyfinClient(clientVersion = "test"),
            scope = backgroundScope,
            loadPersonDetail = { Result.failure(IllegalStateException("boom")) },
            loadWorks = { _, _ -> Result.failure(IllegalStateException("boom")) },
        )
        // Before start: seeded from the route arguments for 0ms header paint.
        assertEquals("Initial Name", controller.state.value.displayName)
        assertEquals("tag-initial", controller.state.value.displayImageTag)

        controller.start()
        runCurrent()

        val state = controller.state.value
        assertFalse(state.isLoading)
        assertTrue(state.hasFatalError)
        assertNotNull(state.errorMessage)
        assertTrue(state.errorMessage!!.contains("boom"))
        assertEquals("Initial Name", state.displayName)
        assertEquals("tag-initial", state.displayImageTag)
    }

    @Test
    fun partialFailureStillShowsWorks() = runTest {
        val controller = PersonController(
            session = session,
            personId = "p-3",
            initialName = "Initial",
            jellyfinClient = AurefinJellyfinClient(clientVersion = "test"),
            scope = backgroundScope,
            loadPersonDetail = { Result.failure(IllegalStateException("no profile")) },
            loadWorks = { _, _ -> Result.success(persistentListOf(summary("m9", "Movie", "Solo Work"))) },
        )
        controller.start()
        runCurrent()

        val state = controller.state.value
        assertFalse(state.hasFatalError)
        assertNull(state.errorMessage)
        assertEquals(listOf("m9"), state.works.map { it.id })
        assertEquals("Initial", state.displayName)
    }

    @Test
    fun metaEntriesAndWorkCardTextAreFormatted() {
        val entries = buildPersonMetaEntries(
            birthDate = "1964-09-02",
            deathDate = " ",
            birthPlace = "Beirut",
        )
        assertEquals(
            listOf(
                PersonMetaEntry(PersonMetaKind.BIRTH_DATE, "1964-09-02"),
                PersonMetaEntry(PersonMetaKind.BIRTH_PLACE, "Beirut"),
            ),
            entries,
        )
        assertTrue(buildPersonMetaEntries(null, null, null).isEmpty())

        val work = CachedMediaItem(
            id = "m1",
            serverId = "srv-1",
            parentId = null,
            itemType = "Movie",
            name = "Matrix",
            seriesName = null,
            seriesId = null,
            seasonNumber = null,
            episodeNumber = null,
            productionYear = 1999,
            communityRating = 8.7,
            officialRating = "R",
            runtimeTicks = 0L,
            playbackPositionTicks = 0L,
            played = false,
            primaryImageTag = null,
            backdropImageTag = null,
            backdropItemId = null,
            videoResolution = null,
            videoRange = null,
            audioChannels = null,
        )
        assertEquals("Matrix" to "1999", personWorkCardText(work))
    }
}
