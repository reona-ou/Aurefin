package dev.aurefin.core.database

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AurefinLocalStoreTest {
    @Test
    fun `session save and clear works atomically`() = runTest {
        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)

        assertNull(store.getActiveSession())

        val session = CachedSession(
            serverId = "srv-1",
            serverName = "Home Jellyfin",
            serverUrl = "http://127.0.0.1:8096",
            userId = "u-1",
            username = "tester",
            accessToken = "dummy-test-token",
            deviceId = "dev-1",
            isActive = true,
            updatedAt = 1000L,
        )
        store.saveActiveSession(session)

        val restored = store.getActiveSession()
        assertNotNull(restored)
        assertEquals("Home Jellyfin", restored.serverName)

        store.clearActiveSession()
        assertNull(store.getActiveSession())
    }

    @Test
    fun `swr home section primary key diff preserves order and prunes removed rows`() = runTest {
        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)

        val itemA = sampleItem("a", "Alpha", year = 2024)
        val itemB = sampleItem("b", "Beta", year = 2023)
        val itemC = sampleItem("c", "Gamma", year = 2025)

        store.syncHomeSection("srv-1", HomeSectionKey.LATEST, listOf(itemA, itemB))
        val firstPass = store.observeHomeSection("srv-1", HomeSectionKey.LATEST).first()
        assertEquals(listOf("a", "b"), firstPass.map { it.id })

        store.syncHomeSection("srv-1", HomeSectionKey.LATEST, listOf(itemC, itemA))
        val secondPass = store.observeHomeSection("srv-1", HomeSectionKey.LATEST).first()
        assertEquals(listOf("c", "a"), secondPass.map { it.id })
    }

    @Test
    fun `color cache round trips seed color by itemId and imageTag`() = runTest {
        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)

        assertNull(store.getCachedSeedColor("item-1", "tag-1"))
        store.putCachedSeedColor("item-1", "tag-1", 0xFF5B7CFAL)
        assertEquals(0xFF5B7CFAL, store.getCachedSeedColor("item-1", "tag-1"))
        assertNull(store.getCachedSeedColor("item-1", "tag-2"))
    }

    @Test
    fun `updateItemPlaybackProgress updates resume ticks and marks completed past 92 percent`() = runTest {
        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)
        val item = sampleItem("m1", "Dune", year = 2024)
        store.syncHomeSection("srv-1", HomeSectionKey.LATEST, listOf(item))

        store.updateItemPlaybackProgress(
            serverId = "srv-1",
            itemId = "m1",
            positionTicks = 3_600_000_000L,
            runtimeTicks = 7_200_000_000L,
        )
        val mid = store.observeHomeSection("srv-1", HomeSectionKey.LATEST).first().first { it.id == "m1" }
        assertEquals(3_600_000_000L, mid.playbackPositionTicks)
        assertEquals(false, mid.played)

        store.updateItemPlaybackProgress(
            serverId = "srv-1",
            itemId = "m1",
            positionTicks = 6_800_000_000L,
            runtimeTicks = 7_200_000_000L,
        )
        val done = store.observeHomeSection("srv-1", HomeSectionKey.LATEST).first().first { it.id == "m1" }
        assertEquals(0L, done.playbackPositionTicks)
        assertEquals(true, done.played)
    }

    @Test
    fun `player preferences default and persist cleanly`() = runTest {
        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)

        val defaults = store.loadPlayerPreferences()
        assertEquals(false, defaults.autoSkipIntro)
        assertEquals(false, defaults.autoSkipOutro)
        assertEquals(true, defaults.autoPlayNextEpisode)

        store.savePlayerPreferences(
            PlayerPreferences(
                autoSkipIntro = true,
                autoSkipOutro = true,
                autoPlayNextEpisode = false,
            ),
        )
        val reloaded = store.loadPlayerPreferences()
        assertEquals(true, reloaded.autoSkipIntro)
        assertEquals(true, reloaded.autoSkipOutro)
        assertEquals(false, reloaded.autoPlayNextEpisode)

        store.setPreference(AurefinLocalStore.PREF_APPEARANCE_MODE, "system")
        assertEquals("system", store.getPreference(AurefinLocalStore.PREF_APPEARANCE_MODE))
    }

    private fun sampleItem(id: String, name: String, year: Int) = CachedMediaItem(
        id = id,
        serverId = "srv-1",
        parentId = "lib-movies",
        itemType = "Movie",
        name = name,
        seriesName = null,
        seriesId = null,
        seasonNumber = null,
        episodeNumber = null,
        productionYear = year,
        communityRating = 8.4,
        officialRating = "PG-13",
        runtimeTicks = 7_200_000_000L,
        playbackPositionTicks = 1_800_000_000L,
        played = false,
        primaryImageTag = "tag-$id",
        backdropImageTag = "bd-$id",
        backdropItemId = id,
        videoResolution = null,
        videoRange = null,
        audioChannels = null,
    )
}
