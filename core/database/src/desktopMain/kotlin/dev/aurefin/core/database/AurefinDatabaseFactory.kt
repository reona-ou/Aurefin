package dev.aurefin.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

/**
 * Desktop (JVM) SQLite factory backed by `JdbcSqliteDriver`.
 * Android uses the `AndroidSqliteDriver`-based factory in `androidMain` with the same name.
 */
object AurefinDatabaseFactory {
    fun defaultDatabasePath(): Path {
        val roamingAppData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
        val dir = if (roamingAppData != null) {
            Path.of(roamingAppData, "Aurefin")
        } else {
            Path.of(System.getProperty("user.home"), ".aurefin")
        }
        Files.createDirectories(dir)
        val targetDb = dir.resolve("aurefin.db")
        migrateLegacyDatabaseIfNeeded(targetDb)
        return targetDb
    }

    /**
     * One-time migration from `%LOCALAPPDATA%\Aurefin\aurefin.db` (which collides with
     * jpackage `perUserInstall = true` MSI install dir and can be wiped on MSI upgrade)
     * into `%APPDATA%\Aurefin\aurefin.db`.
     */
    private fun migrateLegacyDatabaseIfNeeded(targetDb: Path) {
        if (Files.exists(targetDb)) return
        val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() } ?: return
        val legacyDir = Path.of(localAppData, "Aurefin")
        val legacyDb = legacyDir.resolve("aurefin.db")
        if (!Files.exists(legacyDb) || legacyDb.toAbsolutePath().normalize() == targetDb.toAbsolutePath().normalize()) {
            return
        }
        runCatching {
            val targetDir = targetDb.parent ?: return
            Files.createDirectories(targetDir)
            listOf("aurefin.db", "aurefin.db-wal", "aurefin.db-shm").forEach { fileName ->
                val src = legacyDir.resolve(fileName)
                val dst = targetDir.resolve(fileName)
                if (Files.exists(src) && !Files.exists(dst)) {
                    Files.copy(src, dst)
                }
            }
        }
    }

    fun createManaged(path: Path? = defaultDatabasePath()): ManagedDatabase {
        val url = if (path == null) {
            JdbcSqliteDriver.IN_MEMORY
        } else {
            path.parent?.let { Files.createDirectories(it) }
            "jdbc:sqlite:${path.toAbsolutePath()}"
        }
        val properties = Properties().apply {
            setProperty("foreign_keys", "true")
            setProperty("busy_timeout", "5000")
            setProperty("temp_store", "MEMORY")
            setProperty("cache_size", "-16000")
            if (path != null) {
                setProperty("journal_mode", "WAL")
                setProperty("synchronous", "NORMAL")
            }
        }
        val driver: SqlDriver = JdbcSqliteDriver(url = url, properties = properties)
        val schemaVersion = AurefinDatabase.Schema.version
        val currentVersion = queryUserVersion(driver)

        if (currentVersion < schemaVersion) {
            val hasServerSessionTable = if (currentVersion == 0L) {
                tableExists(driver, "server_session")
            } else {
                true
            }
            if (!hasServerSessionTable && currentVersion == 0L) {
                AurefinDatabase.Schema.create(driver)
                setUserVersion(driver, schemaVersion)
            } else {
                val fromVersion = maxOf(currentVersion, 1L)
                AurefinDatabase.Schema.migrate(driver, fromVersion, schemaVersion)
                setUserVersion(driver, schemaVersion)
            }
        }
        return ManagedDatabase(database = AurefinDatabase(driver), driver = driver)
    }

    private fun queryUserVersion(driver: SqlDriver): Long =
        driver.executeQuery(
            identifier = null,
            sql = "PRAGMA user_version;",
            mapper = { cursor ->
                val value = if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L
                QueryResult.Value(value)
            },
            parameters = 0,
        ).value

    private fun setUserVersion(driver: SqlDriver, version: Long) {
        driver.execute(null, "PRAGMA user_version = $version;", 0)
    }

    private fun tableExists(driver: SqlDriver, tableName: String): Boolean =
        driver.executeQuery(
            identifier = null,
            sql = "SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?;",
            mapper = { cursor -> QueryResult.Value(cursor.next().value) },
            parameters = 1,
            binders = { bindString(0, tableName) },
        ).value

    fun create(path: Path? = defaultDatabasePath()): AurefinDatabase =
        createManaged(path).database
}
