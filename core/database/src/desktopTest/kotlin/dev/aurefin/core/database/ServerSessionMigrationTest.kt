package dev.aurefin.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ServerSessionMigrationTest {

    @Test
    fun legacySinglePrimaryKeyDatabaseMigratesAndSupportsMultipleUsersPerServer() = runTest {
        val tempDir = Files.createTempDirectory("aurefin-migration-test")
        val dbFile = tempDir.resolve("legacy.db")
        try {
            // Seed a legacy v1 database with user_version = 0 and single-PK server_session(server_id).
            val legacyDriver = JdbcSqliteDriver("jdbc:sqlite:${dbFile.toAbsolutePath()}")
            legacyDriver.execute(
                identifier = null,
                sql = """
                    CREATE TABLE server_session (
                        server_id TEXT NOT NULL PRIMARY KEY,
                        server_name TEXT NOT NULL,
                        server_url TEXT NOT NULL,
                        user_id TEXT NOT NULL,
                        username TEXT NOT NULL,
                        access_token TEXT NOT NULL,
                        device_id TEXT NOT NULL,
                        is_active INTEGER NOT NULL DEFAULT 1,
                        updated_at INTEGER NOT NULL
                    );
                """.trimIndent(),
                parameters = 0,
            )
            legacyDriver.execute(
                identifier = null,
                sql = """
                    CREATE TABLE IF NOT EXISTS library_view (
                        id TEXT NOT NULL,
                        server_id TEXT NOT NULL,
                        name TEXT NOT NULL,
                        collection_type TEXT NOT NULL,
                        image_tag TEXT,
                        sort_order INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        PRIMARY KEY (server_id, id)
                    );
                """.trimIndent(),
                parameters = 0,
            )
            legacyDriver.execute(
                identifier = null,
                sql = """
                    CREATE TABLE IF NOT EXISTS media_item (
                        id TEXT NOT NULL,
                        server_id TEXT NOT NULL,
                        parent_id TEXT,
                        item_type TEXT NOT NULL,
                        name TEXT NOT NULL,
                        series_name TEXT,
                        series_id TEXT,
                        season_number INTEGER,
                        episode_number INTEGER,
                        production_year INTEGER,
                        community_rating REAL,
                        official_rating TEXT,
                        runtime_ticks INTEGER NOT NULL DEFAULT 0,
                        playback_position_ticks INTEGER NOT NULL DEFAULT 0,
                        played INTEGER NOT NULL DEFAULT 0,
                        primary_image_tag TEXT,
                        backdrop_image_tag TEXT,
                        backdrop_item_id TEXT,
                        video_resolution TEXT,
                        video_range TEXT,
                        audio_channels TEXT,
                        updated_at INTEGER NOT NULL,
                        PRIMARY KEY (server_id, id)
                    );
                """.trimIndent(),
                parameters = 0,
            )
            legacyDriver.execute(
                identifier = null,
                sql = """
                    CREATE TABLE IF NOT EXISTS home_section_item (
                        server_id TEXT NOT NULL,
                        section_key TEXT NOT NULL,
                        item_id TEXT NOT NULL,
                        position INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        PRIMARY KEY (server_id, section_key, item_id)
                    );
                """.trimIndent(),
                parameters = 0,
            )
            legacyDriver.execute(
                identifier = null,
                sql = """
                    INSERT INTO server_session (
                        server_id, server_name, server_url, user_id, username, access_token, device_id, is_active, updated_at
                    ) VALUES (
                        'srv-1', 'Home NAS', 'http://nas.local:8096', 'user-a', 'alice', 'tok-a', 'dev-1', 1, 1000
                    );
                """.trimIndent(),
                parameters = 0,
            )
            legacyDriver.close()

            // Open through AurefinDatabaseFactory -> must run 1.sqm migration and bump user_version.
            val managed = AurefinDatabaseFactory.createManaged(dbFile)
            managed.use { m ->
                val userVersion = m.driver.executeQuery(
                    identifier = null,
                    sql = "PRAGMA user_version;",
                    mapper = { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L) },
                    parameters = 0,
                ).value
                assertEquals(AurefinDatabase.Schema.version, userVersion)

                val store = AurefinLocalStore(m.database)
                val initial = store.getAllSessions()
                assertEquals(1, initial.size)
                assertEquals("user-a", initial[0].userId)
                assertEquals("alice", initial[0].username)

                // Add a second user under the SAME server_id -> composite PK keeps both.
                store.saveActiveSession(
                    CachedSession(
                        serverId = "srv-1",
                        serverName = "Home NAS",
                        serverUrl = "http://nas.local:8096",
                        userId = "user-b",
                        username = "bob",
                        accessToken = "tok-b",
                        deviceId = "dev-1",
                        isActive = true,
                        updatedAt = 2000L,
                    ),
                )
                val both = store.getAllSessions()
                assertEquals(2, both.size)
                assertEquals("user-b", store.getActiveSession()?.userId)

                // Verify per-server content cache clears cleanly on user switch.
                store.syncLibraries(
                    serverId = "srv-1",
                    libraries = listOf(
                        CachedLibraryView(
                            id = "lib-1",
                            serverId = "srv-1",
                            name = "Movies",
                            collectionType = "movies",
                            imageTag = null,
                            sortOrder = 0,
                        ),
                    ),
                )
                assertEquals(1, store.observeLibraries("srv-1").first().size)
                store.clearServerContentCache("srv-1")
                assertEquals(0, store.observeLibraries("srv-1").first().size)

                val switched = store.switchActiveSession("srv-1", "user-a")
                assertNotNull(switched)
                assertEquals("user-a", store.getActiveSession()?.userId)

                store.removeSession("srv-1", "user-b")
                assertEquals(1, store.getAllSessions().size)
                assertNull(store.getAllSessions().firstOrNull { it.userId == "user-b" })
            }
        } finally {
            Files.deleteIfExists(dbFile)
            Files.deleteIfExists(tempDir.resolve("legacy.db-wal"))
            Files.deleteIfExists(tempDir.resolve("legacy.db-shm"))
            Files.deleteIfExists(tempDir)
        }
    }
}
