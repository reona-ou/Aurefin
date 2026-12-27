package dev.aurefin.feature.downloads

import com.sun.net.httpserver.HttpServer
import dev.aurefin.core.database.AurefinDatabaseFactory
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.PendingPlaybackSyncRecord
import dev.aurefin.core.database.PendingSyncActionType
import kotlinx.coroutines.test.runTest
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OfflineDownloadsTest {

    @Test
    fun storageBudgetAndDownloadUrlBehaveAsExpected() {
        val budget = DownloadStorageBudget(maxBytes = 1000L)
        assertTrue(budget.canAccept(usedBytes = 400L, incomingBytes = 600L))
        assertFalse(budget.canAccept(usedBytes = 400L, incomingBytes = 601L))

        val url = buildJellyfinDownloadUrl(
            serverUrl = "http://nas.local:8096/",
            itemId = "item 1",
            accessToken = "tok 2",
        )
        assertEquals("http://nas.local:8096/Items/item%201/Download?api_key=tok%202", url)
    }

    @Test
    fun syncReplayerReplaysInOrderAndKeepsFailedEntries() = runTest {
        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)
        val executed = mutableListOf<String>()

        store.enqueuePendingSync(
            PendingPlaybackSyncRecord(
                serverId = "s",
                userId = "u",
                itemId = "m1",
                actionType = PendingSyncActionType.FAVORITE,
                isFavorite = true,
                recordedAt = 300L,
            ),
        )
        store.enqueuePendingSync(
            PendingPlaybackSyncRecord(
                serverId = "s",
                userId = "u",
                itemId = "m1",
                actionType = PendingSyncActionType.PROGRESS,
                positionTicks = 999L,
                recordedAt = 100L,
            ),
        )
        store.enqueuePendingSync(
            PendingPlaybackSyncRecord(
                serverId = "s",
                userId = "u",
                itemId = "m1",
                actionType = PendingSyncActionType.PLAYED,
                played = true,
                recordedAt = 200L,
            ),
        )

        val replayer = OfflineSyncReplayer(
            localStore = store,
            onReportProgress = { id, ticks ->
                executed.add("PROGRESS:$id:$ticks")
                Result.success(Unit)
            },
            onSetPlayed = { id, played ->
                executed.add("PLAYED:$id:$played")
                Result.failure(RuntimeException("temporary failure"))
            },
            onSetFavorite = { id, fav ->
                executed.add("FAVORITE:$id:$fav")
                Result.success(Unit)
            },
        )

        val summary = replayer.replayPending("s", "u")
        assertEquals(OfflineSyncSummary(attempted = 3, succeeded = 2, failed = 1), summary)
        assertEquals(
            listOf("PROGRESS:m1:999", "PLAYED:m1:true", "FAVORITE:m1:true"),
            executed,
        )
        val remaining = store.listPendingSyncs("s", "u")
        assertEquals(1, remaining.size)
        assertEquals(PendingSyncActionType.PLAYED, remaining[0].actionType)
    }

    @Test
    fun resumableDownloadEngineAppendsPartialContentUsingRangeHeader() = runTest {
        val fullPayload = "0123456789ABCDEF".encodeToByteArray()
        var observedRange: String? = null

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/file.mkv") { exchange ->
            observedRange = exchange.requestHeaders.getFirst("Range")
            val start = observedRange?.removePrefix("bytes=")?.substringBefore('-')?.toIntOrNull() ?: 0
            val slice = fullPayload.copyOfRange(start, fullPayload.size)
            exchange.sendResponseHeaders(if (start > 0) 206 else 200, slice.size.toLong())
            exchange.responseBody.use { it.write(slice) }
        }
        server.start()

        val tempDir = Files.createTempDirectory("aurefin-dl-test")
        try {
            val target = tempDir.resolve("file.mkv").toFile()
            val part = File(tempDir.toFile(), "file.mkv.part")
            part.writeBytes(fullPayload.copyOfRange(0, 6))

            val port = server.address.port
            val engine = ResumableDownloadEngine()
            val res = engine.download(
                url = "http://127.0.0.1:$port/file.mkv",
                targetFile = target,
            )

            assertEquals("bytes=6-", observedRange)
            assertTrue(res is ResumableDownloadResult.Completed)
            assertTrue(target.exists())
            assertFalse(part.exists())
            assertEquals("0123456789ABCDEF", target.readText())
        } finally {
            server.stop(0)
            Files.deleteIfExists(tempDir.resolve("file.mkv"))
            Files.deleteIfExists(tempDir.resolve("file.mkv.part"))
            Files.deleteIfExists(tempDir)
        }
    }
}
