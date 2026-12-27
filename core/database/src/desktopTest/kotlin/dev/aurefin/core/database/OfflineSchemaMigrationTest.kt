package dev.aurefin.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class OfflineSchemaMigrationTest {

    @Test
    fun v2DatabaseMigratesToV3PreservingSessionsAndAddingOfflineTables() = runTest {
        val tempDir = Files.createTempDirectory("aurefin-v2-migration")
        val dbFile = tempDir.resolve("v2.db")
        try {
            val v2Driver = JdbcSqliteDriver("jdbc:sqlite:${dbFile.toAbsolutePath()}")
            v2Driver.execute(
                identifier = null,
                sql = """
                    CREATE TABLE server_session (
                        server_id TEXT NOT NULL,
                        server_name TEXT NOT NULL,
                        server_url TEXT NOT NULL,
                        user_id TEXT NOT NULL,
                        username TEXT NOT NULL,
                        access_token TEXT NOT NULL,
                        device_id TEXT NOT NULL,
                        is_active INTEGER NOT NULL DEFAULT 1,
                        updated_at INTEGER NOT NULL,
                        pin_hash TEXT,
                        pin_lock_timeout_minutes INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY (server_id, user_id)
                    );
                """.trimIndent(),
                parameters = 0,
            )
            v2Driver.execute(
                identifier = null,
                sql = """
                    INSERT INTO server_session (
                        server_id, server_name, server_url, user_id, username, access_token, device_id,
                        is_active, updated_at, pin_hash, pin_lock_timeout_minutes
                    ) VALUES (
                        'srv-1', 'Home NAS', 'http://nas.local:8096', 'user-1', 'alice', 'tok-1', 'dev-1',
                        1, 5000, 'salt:hash', 15
                    );
                """.trimIndent(),
                parameters = 0,
            )
            v2Driver.execute(null, "PRAGMA user_version = 2;", 0)
            v2Driver.close()

            val managed = AurefinDatabaseFactory.createManaged(dbFile)
            managed.use { m ->
                val version = m.driver.executeQuery(
                    identifier = null,
                    sql = "PRAGMA user_version;",
                    mapper = { c -> QueryResult.Value(if (c.next().value) c.getLong(0) ?: 0L else 0L) },
                    parameters = 0,
                ).value
                assertEquals(AurefinDatabase.Schema.version, version)

                val store = AurefinLocalStore(m.database)
                val active = store.getActiveSession()
                assertNotNull(active)
                assertEquals("alice", active.username)
                assertEquals("salt:hash", active.pinHash)
                assertEquals(15, active.pinLockTimeoutMinutes)

                store.upsertOfflineDownload(
                    OfflineDownloadRecord(
                        serverId = "srv-1",
                        userId = "user-1",
                        itemId = "movie-1",
                        title = "Spirited Away",
                        status = OfflineDownloadStatus.COMPLETED,
                        progress = 1f,
                        fileSizeBytes = 1024L,
                        downloadedBytes = 1024L,
                        localMediaPath = "/tmp/movie-1.mkv",
                    ),
                )
                assertEquals(1024L, store.totalOfflineStorageBytes("srv-1", "user-1"))
                assertEquals(1, store.getOfflineDownloads("srv-1", "user-1").size)

                store.enqueuePendingSync(
                    PendingPlaybackSyncRecord(
                        serverId = "srv-1",
                        userId = "user-1",
                        itemId = "movie-1",
                        actionType = PendingSyncActionType.PLAYED,
                        played = true,
                        recordedAt = 200L,
                    ),
                )
                store.enqueuePendingSync(
                    PendingPlaybackSyncRecord(
                        serverId = "srv-1",
                        userId = "user-1",
                        itemId = "movie-1",
                        actionType = PendingSyncActionType.PROGRESS,
                        positionTicks = 123_456L,
                        recordedAt = 100L,
                    ),
                )
                val pending = store.listPendingSyncs("srv-1", "user-1")
                assertEquals(2, pending.size)
                assertEquals(PendingSyncActionType.PROGRESS, pending[0].actionType)
                assertEquals(PendingSyncActionType.PLAYED, pending[1].actionType)
                store.deletePendingSync(pending[0].id)
                assertEquals(1, store.listPendingSyncs("srv-1", "user-1").size)
            }
        } finally {
            Files.deleteIfExists(dbFile)
            Files.deleteIfExists(tempDir.resolve("v2.db-wal"))
            Files.deleteIfExists(tempDir.resolve("v2.db-shm"))
            Files.deleteIfExists(tempDir)
        }
    }
}
