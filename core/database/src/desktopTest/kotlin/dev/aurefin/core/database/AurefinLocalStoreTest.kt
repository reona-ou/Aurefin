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
    fun `library sort orders cover name desc and year asc with remote sort fallback`() = runTest {
        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)
        val alpha = sampleItem("a", "Alpha", year = 2022)
        val beta = sampleItem("b", "Beta", year = 2020)
        val gamma = sampleItem("c", "Gamma", year = 2024)
        store.upsertLibraryItems("srv-1", "lib-movies", listOf(alpha, beta, gamma))

        val nameDesc = store.observeLibraryItems("srv-1", "lib-movies", LibrarySortOrder.NAME_DESC).first()
        assertEquals(listOf("c", "b", "a"), nameDesc.map { it.id })

        val yearAsc = store.observeLibraryItems("srv-1", "lib-movies", LibrarySortOrder.YEAR_ASC).first()
        assertEquals(listOf("b", "a", "c"), yearAsc.map { it.id })

        // Remote-only orders are never served from SQLite; fallback keeps name order and never throws.
        val remoteFallback = store.observeLibraryItems("srv-1", "lib-movies", LibrarySortOrder.RANDOM).first()
        assertEquals(listOf("a", "b", "c"), remoteFallback.map { it.id })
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
        assertEquals(0.0, defaults.subtitleDelaySeconds)
        assertEquals(1.0f, defaults.subtitleScale)
        assertEquals(95, defaults.subtitleVerticalPosition)
        assertEquals(0.0f, defaults.subtitleBackgroundAlpha)
        assertEquals("fit", defaults.aspectRatioModeCode)
        assertEquals(false, defaults.hdrComputePeak)
        assertEquals("fast", defaults.renderQualityModeCode)
        assertEquals("auto", defaults.transcodeCodecModeCode)
        assertEquals("auto", defaults.transcodeBitrateCode)

        store.savePlayerPreferences(
            PlayerPreferences(
                autoSkipIntro = true,
                autoSkipOutro = true,
                autoPlayNextEpisode = false,
                subtitleDelaySeconds = -0.3,
                subtitleScale = 1.25f,
                subtitleVerticalPosition = 90,
                subtitleBackgroundAlpha = 0.65f,
                aspectRatioModeCode = "fill",
                hdrComputePeak = true,
                renderQualityModeCode = "high_quality",
                transcodeCodecModeCode = "hevc",
                transcodeBitrateCode = "12m",
            ),
        )
        val reloaded = store.loadPlayerPreferences()
        assertEquals(true, reloaded.autoSkipIntro)
        assertEquals(true, reloaded.autoSkipOutro)
        assertEquals(false, reloaded.autoPlayNextEpisode)
        assertEquals(-0.3, reloaded.subtitleDelaySeconds)
        assertEquals(1.25f, reloaded.subtitleScale)
        assertEquals(90, reloaded.subtitleVerticalPosition)
        assertEquals(0.65f, reloaded.subtitleBackgroundAlpha)
        assertEquals("fill", reloaded.aspectRatioModeCode)
        assertEquals(true, reloaded.hdrComputePeak)
        assertEquals("high_quality", reloaded.renderQualityModeCode)
        assertEquals("hevc", reloaded.transcodeCodecModeCode)
        assertEquals("12m", reloaded.transcodeBitrateCode)

        store.setPreference(AurefinLocalStore.PREF_APPEARANCE_MODE, "system")
        assertEquals("system", store.getPreference(AurefinLocalStore.PREF_APPEARANCE_MODE))
    }

    @Test
    fun `next up home section caches independently with primary key diff sync`() = runTest {
        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)
        val ep1 = sampleEpisode("ep-1", "Episode One", season = 1, episode = 1)
        val ep2 = sampleEpisode("ep-2", "Episode Two", season = 1, episode = 2)

        assertEquals("next_up", HomeSectionKey.NEXT_UP.value)
        store.syncHomeSection("srv-1", HomeSectionKey.NEXT_UP, listOf(ep1, ep2))

        // Reuses home_section_item with its own section key: other rails stay untouched.
        assertEquals(emptyList(), store.observeHomeSection("srv-1", HomeSectionKey.CONTINUE_WATCHING).first())
        val cached = store.observeHomeSection("srv-1", HomeSectionKey.NEXT_UP).first()
        assertEquals(listOf("ep-1", "ep-2"), cached.map { it.id })
        assertEquals("Episode Two", cached[1].name)
        assertEquals(1, cached[1].seasonNumber)
        assertEquals(2, cached[1].episodeNumber)

        // Next sync keeps only the remaining item, preserving order for what stays.
        store.syncHomeSection("srv-1", HomeSectionKey.NEXT_UP, listOf(ep2))
        assertEquals(listOf("ep-2"), store.observeHomeSection("srv-1", HomeSectionKey.NEXT_UP).first().map { it.id })
    }

    private fun sampleEpisode(id: String, name: String, season: Int, episode: Int) = CachedMediaItem(
        id = id,
        serverId = "srv-1",
        parentId = "season-1",
        itemType = "Episode",
        name = name,
        seriesName = "Test Series",
        seriesId = "series-1",
        seasonNumber = season,
        episodeNumber = episode,
        productionYear = 2024,
        communityRating = 8.1,
        officialRating = "TV-14",
        runtimeTicks = 1_440_000_000L,
        playbackPositionTicks = 0L,
        played = false,
        primaryImageTag = "tag-$id",
        backdropImageTag = "bd-series-1",
        backdropItemId = "series-1",
        videoResolution = null,
        videoRange = null,
        audioChannels = null,
    )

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
