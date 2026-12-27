package dev.aurefin.feature.detail

import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinMediaSummary
import dev.aurefin.core.jellyfin.JellyfinPageResult
import dev.aurefin.core.jellyfin.JellyfinPlaylistSummary
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaylistActionControllerTest {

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

    private fun summary(id: String, playlistItemId: String? = null) = JellyfinMediaSummary(
        id = id,
        parentId = null,
        itemType = "Movie",
        name = "Movie $id",
        seriesName = null,
        seriesId = null,
        seasonNumber = null,
        episodeNumber = null,
        productionYear = 2024,
        communityRating = null,
        officialRating = null,
        runtimeTicks = 0L,
        playbackPositionTicks = 0L,
        played = false,
        primaryImageTag = null,
        backdropImageTag = null,
        backdropItemId = null,
        playlistItemId = playlistItemId,
    )

    private val playlists = persistentListOf(
        JellyfinPlaylistSummary(id = "pl-1", name = "Watchlist", itemCount = 2),
        JellyfinPlaylistSummary(id = "pl-2", name = "Anime", itemCount = 0),
    )

    @Test
    fun resolvesMembershipAddsRemovesAndCreatesPlaylists() = runTest {
        val membership = mutableMapOf(
            "pl-1" to listOf(summary("m-1", playlistItemId = "entry-1")),
            "pl-2" to emptyList(),
        )
        val addCalls = mutableListOf<Pair<String, List<String>>>()
        val removeCalls = mutableListOf<Pair<String, List<String>>>()
        val createCalls = mutableListOf<Pair<String, List<String>>>()

        val controller = PlaylistActionController(
            session = session,
            itemId = "m-1",
            jellyfinClient = AurefinJellyfinClient(clientVersion = "test"),
            scope = backgroundScope,
            loadPlaylists = { Result.success(playlists) },
            loadPlaylistItems = { playlistId ->
                Result.success(
                    JellyfinPageResult(
                        items = membership[playlistId].orEmpty().toImmutableList(),
                        totalRecordCount = membership[playlistId].orEmpty().size,
                    ),
                )
            },
            createPlaylist = { name, ids ->
                createCalls += name to ids
                Result.success("pl-new")
            },
            addToPlaylist = { playlistId, ids ->
                addCalls += playlistId to ids
                if (playlistId == "pl-2") membership["pl-2"] = listOf(summary("m-1", playlistItemId = "entry-2"))
                Result.success(Unit)
            },
            removeFromPlaylist = { playlistId, entryIds ->
                removeCalls += playlistId to entryIds
                if (playlistId == "pl-1") membership["pl-1"] = emptyList()
                Result.success(Unit)
            },
        )

        controller.refresh()
        repeat(8) { runCurrent() }
        var state = controller.state.value
        assertTrue(state.loaded)
        assertFalse(state.isLoading)
        assertNull(state.errorMessage)
        assertEquals(listOf("pl-1", "pl-2"), state.playlists.map { it.id })
        assertTrue(state.contains("pl-1"))
        assertEquals("entry-1", state.membershipEntryIds["pl-1"])
        assertFalse(state.contains("pl-2"))

        controller.add("pl-2")
        repeat(8) { runCurrent() }
        state = controller.state.value
        assertEquals(listOf("pl-2" to listOf("m-1")), addCalls)
        assertTrue(state.contains("pl-2"))
        assertEquals("entry-2", state.membershipEntryIds["pl-2"])
        assertEquals("已添加到播放列表", state.message)
        assertNull(state.busyPlaylistId)

        controller.remove("pl-1")
        repeat(4) { runCurrent() }
        state = controller.state.value
        assertEquals(listOf("pl-1" to listOf("entry-1")), removeCalls)
        assertFalse(state.contains("pl-1"))
        assertEquals("已从播放列表移除", state.message)

        controller.createAndAdd("  新合集  ")
        repeat(8) { runCurrent() }
        state = controller.state.value
        assertEquals(listOf("新合集" to listOf("m-1")), createCalls)
        assertEquals("已创建「新合集」并添加", state.message)
        assertFalse(state.isCreating)

        // Already-contained / unknown-entry removals are ignored without extra calls.
        controller.remove("pl-1")
        repeat(4) { runCurrent() }
        assertEquals(1, removeCalls.size)
    }

    @Test
    fun surfacesFailuresForLoadAddAndCreate() = runTest {
        val controller = PlaylistActionController(
            session = session,
            itemId = "m-1",
            jellyfinClient = AurefinJellyfinClient(clientVersion = "test"),
            scope = backgroundScope,
            loadPlaylists = { Result.failure(IllegalStateException("offline")) },
        )
        controller.refresh()
        repeat(4) { runCurrent() }
        var state = controller.state.value
        assertTrue(state.loaded)
        assertFalse(state.isLoading)
        assertNotNull(state.errorMessage)
        assertTrue(state.errorMessage!!.contains("offline"))
        assertTrue(state.playlists.isEmpty())

        var loadCount = 0
        val controller2 = PlaylistActionController(
            session = session,
            itemId = "m-1",
            jellyfinClient = AurefinJellyfinClient(clientVersion = "test"),
            scope = backgroundScope,
            loadPlaylists = {
                loadCount++
                Result.success(playlists)
            },
            loadPlaylistItems = { Result.success(JellyfinPageResult(persistentListOf(), 0)) },
            addToPlaylist = { _, _ -> Result.failure(IllegalStateException("denied")) },
            createPlaylist = { _, _ -> Result.failure(IllegalStateException("quota")) },
        )
        controller2.refresh()
        repeat(8) { runCurrent() }
        controller2.add("pl-1")
        repeat(4) { runCurrent() }
        state = controller2.state.value
        assertNotNull(state.errorMessage)
        assertTrue(state.errorMessage!!.contains("添加失败"))
        assertNull(state.busyPlaylistId)

        controller2.createAndAdd("New")
        repeat(4) { runCurrent() }
        state = controller2.state.value
        assertNotNull(state.errorMessage)
        assertTrue(state.errorMessage!!.contains("新建播放列表失败"))
        assertFalse(state.isCreating)
        assertEquals(1, loadCount, "failed mutations must not reload playlists")
    }
}
