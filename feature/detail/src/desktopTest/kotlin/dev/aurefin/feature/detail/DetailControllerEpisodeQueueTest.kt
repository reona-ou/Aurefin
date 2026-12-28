package dev.aurefin.feature.detail

import com.sun.net.httpserver.HttpServer
import dev.aurefin.core.database.AurefinDatabaseFactory
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.image.HctSeedColorExtractor
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinAuthSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DetailControllerEpisodeQueueTest {

    private val userId = UUID.randomUUID().toString()
    private val seriesId = UUID.randomUUID().toString()
    private val season1Id = UUID.randomUUID().toString()
    private val ep1Id = UUID.randomUUID().toString()
    private val ep2Id = UUID.randomUUID().toString()
    private val ep3Id = UUID.randomUUID().toString()
    private val s2Ep1Id = UUID.randomUUID().toString()

    private fun episodeSeed(id: String, seriesId: String? = this.seriesId, seasonNumber: Int? = 1, episodeNumber: Int? = 2) =
        CachedMediaItem(
            id = id,
            serverId = "srv-1",
            parentId = "lib-1",
            itemType = "Episode",
            name = "Second Episode",
            seriesName = "Test Show",
            seriesId = seriesId,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            productionYear = 2025,
            communityRating = null,
            officialRating = null,
            runtimeTicks = 15_000_000_000L,
            playbackPositionTicks = 3_000_000_000L,
            played = false,
            primaryImageTag = "tag-ep2",
            backdropImageTag = null,
            backdropItemId = null,
            videoResolution = null,
            videoRange = null,
            audioChannels = null,
        )

    private fun startMockServer(includeSeasonIdInDetail: Boolean, includeSeriesIdInDetail: Boolean): HttpServer {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val detailJson = buildString {
            append("{")
            append("\"Id\":\"$ep2Id\",")
            append("\"Name\":\"Second Episode\",")
            append("\"Type\":\"Episode\",")
            if (includeSeriesIdInDetail) {
                append("\"SeriesId\":\"$seriesId\",")
                append("\"SeriesName\":\"Test Show\",")
            }
            if (includeSeasonIdInDetail) {
                append("\"SeasonId\":\"$season1Id\",")
            }
            append("\"ParentIndexNumber\":1,")
            append("\"IndexNumber\":2,")
            append("\"RunTimeTicks\":15000000000,")
            append("\"UserData\":{\"PlaybackPositionTicks\":3000000000,\"Played\":false,\"PlayCount\":0,\"IsFavorite\":false,\"Key\":\"ep2\",\"ItemId\":\"$ep2Id\"},")
            append("\"MediaSources\":[{")
            append("\"Id\":\"src-main\",")
            append("\"Name\":\"1080p HEVC\",")
            append("\"Container\":\"mkv\",")
            append("\"Protocol\":\"File\",")
            append("\"Type\":\"Default\",")
            append("\"IsRemote\":false,")
            append("\"ReadAtNativeFramerate\":false,")
            append("\"IgnoreDts\":false,")
            append("\"IgnoreIndex\":false,")
            append("\"GenPtsInput\":false,")
            append("\"SupportsTranscoding\":false,")
            append("\"SupportsDirectStream\":true,")
            append("\"SupportsDirectPlay\":true,")
            append("\"IsInfiniteStream\":false,")
            append("\"RequiresOpening\":false,")
            append("\"RequiresClosing\":false,")
            append("\"RequiresLooping\":false,")
            append("\"SupportsProbing\":false,")
            append("\"TranscodingSubProtocol\":\"http\",")
            append("\"HasSegments\":false,")
            append("\"MediaStreams\":[")
            append("{\"Index\":1,\"Type\":\"Audio\",\"Codec\":\"aac\",\"Language\":\"jpn\",\"IsDefault\":true,\"IsForced\":false,\"IsExternal\":false,\"IsInterlaced\":false,\"IsHearingImpaired\":false,\"IsOriginal\":false,\"IsTextSubtitleStream\":false,\"SupportsExternalStream\":false},")
            append("{\"Index\":2,\"Type\":\"Subtitle\",\"Codec\":\"ass\",\"Language\":\"chi\",\"IsDefault\":true,\"IsForced\":false,\"IsExternal\":false,\"IsInterlaced\":false,\"IsHearingImpaired\":false,\"IsOriginal\":false,\"IsTextSubtitleStream\":true,\"SupportsExternalStream\":false}")
            append("]")
            append("}]")
            append("}")
        }.toByteArray(Charsets.UTF_8)

        val episodesJson = """
            {
              "Items": [
                {"Id":"$ep1Id","Name":"Pilot","Type":"Episode","SeriesId":"$seriesId","SeasonId":"$season1Id","ParentIndexNumber":1,"IndexNumber":1,"RunTimeTicks":14000000000,"UserData":{"PlaybackPositionTicks":0,"Played":true,"PlayCount":1,"IsFavorite":false,"Key":"ep1","ItemId":"$ep1Id"}},
                {"Id":"$ep2Id","Name":"Second Episode","Type":"Episode","SeriesId":"$seriesId","SeasonId":"$season1Id","ParentIndexNumber":1,"IndexNumber":2,"RunTimeTicks":15000000000,"UserData":{"PlaybackPositionTicks":3000000000,"Played":false,"PlayCount":0,"IsFavorite":false,"Key":"ep2","ItemId":"$ep2Id"}},
                {"Id":"$ep3Id","Name":"Third Episode","Type":"Episode","SeriesId":"$seriesId","SeasonId":"$season1Id","ParentIndexNumber":1,"IndexNumber":3,"RunTimeTicks":16000000000,"UserData":{"PlaybackPositionTicks":0,"Played":false,"PlayCount":0,"IsFavorite":false,"Key":"ep3","ItemId":"$ep3Id"}},
                {"Id":"$s2Ep1Id","Name":"Season 2 Premiere","Type":"Episode","SeriesId":"$seriesId","ParentIndexNumber":2,"IndexNumber":1,"RunTimeTicks":15000000000,"UserData":{"PlaybackPositionTicks":0,"Played":false,"PlayCount":0,"IsFavorite":false,"Key":"s2ep1","ItemId":"$s2Ep1Id"}}
              ],
              "TotalRecordCount": 4,
              "StartIndex": 0
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val season1OnlyJson = """
            {
              "Items": [
                {"Id":"$ep1Id","Name":"Pilot","Type":"Episode","SeriesId":"$seriesId","SeasonId":"$season1Id","ParentIndexNumber":1,"IndexNumber":1,"RunTimeTicks":14000000000,"UserData":{"PlaybackPositionTicks":0,"Played":true,"PlayCount":1,"IsFavorite":false,"Key":"ep1","ItemId":"$ep1Id"}},
                {"Id":"$ep2Id","Name":"Second Episode","Type":"Episode","SeriesId":"$seriesId","SeasonId":"$season1Id","ParentIndexNumber":1,"IndexNumber":2,"RunTimeTicks":15000000000,"UserData":{"PlaybackPositionTicks":3000000000,"Played":false,"PlayCount":0,"IsFavorite":false,"Key":"ep2","ItemId":"$ep2Id"}},
                {"Id":"$ep3Id","Name":"Third Episode","Type":"Episode","SeriesId":"$seriesId","SeasonId":"$season1Id","ParentIndexNumber":1,"IndexNumber":3,"RunTimeTicks":16000000000,"UserData":{"PlaybackPositionTicks":0,"Played":false,"PlayCount":0,"IsFavorite":false,"Key":"ep3","ItemId":"$ep3Id"}}
              ],
              "TotalRecordCount": 3,
              "StartIndex": 0
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val emptyItemsJson = """{"Items":[],"TotalRecordCount":0,"StartIndex":0}""".toByteArray(Charsets.UTF_8)

        server.createContext("/Items/$ep2Id/Similar") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, emptyItemsJson.size.toLong())
            exchange.responseBody.use { it.write(emptyItemsJson) }
        }
        server.createContext("/Items/$ep2Id") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, detailJson.size.toLong())
            exchange.responseBody.use { it.write(detailJson) }
        }
        server.createContext("/Users/$userId/Items/$ep2Id") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, detailJson.size.toLong())
            exchange.responseBody.use { it.write(detailJson) }
        }
        server.createContext("/Shows/$seriesId/Episodes") { exchange ->
            val query = exchange.requestURI.query.orEmpty()
            val payload = if (query.contains("seasonId=")) season1OnlyJson else episodesJson
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }
        server.createContext("/") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, emptyItemsJson.size.toLong())
            exchange.responseBody.use { it.write(emptyItemsJson) }
        }
        server.start()
        return server
    }

    @Test
    fun episodeDetailLoadsSameSeasonEpisodesAndBuildsQueueAtCurrentIndex() = runBlocking {
        val server = startMockServer(includeSeasonIdInDetail = true, includeSeriesIdInDetail = true)
        val db = AurefinDatabaseFactory.create(path = null)
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val store = AurefinLocalStore(db)
            val client = AurefinJellyfinClient(clientVersion = "0.2.2", hostName = "TestHost")
            val session = CachedSession(
                serverId = "srv-1",
                serverName = "Test",
                serverUrl = baseUrl,
                userId = userId,
                username = "tester",
                accessToken = "tok",
                deviceId = "dev-1",
                isActive = true,
                updatedAt = 0L,
            )
            client.restoreSession(
                JellyfinAuthSession(
                    serverId = session.serverId,
                    serverName = session.serverName,
                    serverUrl = session.serverUrl,
                    userId = session.userId,
                    username = session.username,
                    accessToken = session.accessToken,
                    deviceId = session.deviceId,
                ),
            )

            val controller = DetailController(
                session = session,
                seedItem = episodeSeed(ep2Id),
                jellyfinClient = client,
                localStore = store,
                colorExtractor = HctSeedColorExtractor(),
                scope = this,
            )
            controller.start()

            var waitedMs = 0L
            while ((controller.state.value.isLoading || controller.state.value.episodes.isEmpty()) && waitedMs < 5_000L) {
                delay(25L)
                waitedMs += 25L
            }

            assertEquals(season1Id, controller.state.value.detail?.seasonId)
            assertEquals(listOf(ep1Id, ep2Id, ep3Id), controller.state.value.episodes.map { it.id })

            val req = controller.buildPlaybackRequest()
            assertEquals(ep2Id, req.itemId)
            assertEquals(listOf(ep1Id, ep2Id, ep3Id), req.episodeQueue.map { it.itemId })
            assertEquals(1, req.queueIndex)
            assertEquals("src-main", req.mediaSourceId)
            assertEquals(1, req.audioStreamIndex)
            assertEquals(2, req.subtitleStreamIndex)
            assertEquals(3_000_000_000L, req.startPositionTicks)

            controller.stop()
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun episodeDetailWithoutSeasonIdFiltersBySeasonNumberAndWithoutSeriesIdFallsBackCleanly() = runBlocking {
        // Case A: detail has no seasonId, only seriesId + seasonNumber = 1
        val serverA = startMockServer(includeSeasonIdInDetail = false, includeSeriesIdInDetail = true)
        val dbA = AurefinDatabaseFactory.create(path = null)
        try {
            val baseUrl = "http://127.0.0.1:${serverA.address.port}"
            val store = AurefinLocalStore(dbA)
            val client = AurefinJellyfinClient(clientVersion = "0.2.2", hostName = "TestHost")
            val session = CachedSession("srv-1", "Test", baseUrl, userId, "tester", "tok", "dev-1", true, 0L)
            client.restoreSession(JellyfinAuthSession("srv-1", "Test", baseUrl, userId, "tester", "tok", "dev-1"))

            val controller = DetailController(
                session = session,
                seedItem = episodeSeed(ep2Id, seriesId = seriesId, seasonNumber = 1),
                jellyfinClient = client,
                localStore = store,
                colorExtractor = HctSeedColorExtractor(),
                scope = this,
            )
            controller.start()

            var waitedMs = 0L
            while ((controller.state.value.isLoading || controller.state.value.episodes.isEmpty()) && waitedMs < 5_000L) {
                delay(25L)
                waitedMs += 25L
            }

            assertEquals(listOf(ep1Id, ep2Id, ep3Id), controller.state.value.episodes.map { it.id })
            val req = controller.buildPlaybackRequest()
            assertEquals(1, req.queueIndex)
            assertEquals(3, req.episodeQueue.size)
            controller.stop()
        } finally {
            serverA.stop(0)
        }

        // Case B: detail has neither seriesId nor seasonId -> graceful single-episode fallback
        val serverB = startMockServer(includeSeasonIdInDetail = false, includeSeriesIdInDetail = false)
        val dbB = AurefinDatabaseFactory.create(path = null)
        try {
            val baseUrl = "http://127.0.0.1:${serverB.address.port}"
            val store = AurefinLocalStore(dbB)
            val client = AurefinJellyfinClient(clientVersion = "0.2.2", hostName = "TestHost")
            val session = CachedSession("srv-1", "Test", baseUrl, userId, "tester", "tok", "dev-1", true, 0L)
            client.restoreSession(JellyfinAuthSession("srv-1", "Test", baseUrl, userId, "tester", "tok", "dev-1"))

            val controller = DetailController(
                session = session,
                seedItem = episodeSeed(ep2Id, seriesId = null, seasonNumber = null),
                jellyfinClient = client,
                localStore = store,
                colorExtractor = HctSeedColorExtractor(),
                scope = this,
            )
            controller.start()

            var waitedMs = 0L
            while (controller.state.value.isLoading && waitedMs < 5_000L) {
                delay(25L)
                waitedMs += 25L
            }

            val req = controller.buildPlaybackRequest()
            assertEquals(ep2Id, req.itemId)
            assertTrue(req.episodeQueue.isEmpty())
            assertEquals(-1, req.queueIndex)
            assertEquals("src-main", req.mediaSourceId)
            controller.stop()
        } finally {
            serverB.stop(0)
        }
    }
}
