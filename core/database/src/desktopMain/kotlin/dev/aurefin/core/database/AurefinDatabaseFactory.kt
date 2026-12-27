package dev.aurefin.core.database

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
        val localAppData = System.getenv("LOCALAPPDATA")
            ?: System.getProperty("user.home")
        val dir = Path.of(localAppData, "Aurefin")
        Files.createDirectories(dir)
        return dir.resolve("aurefin.db")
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
        AurefinDatabase.Schema.create(driver)
        return ManagedDatabase(database = AurefinDatabase(driver), driver = driver)
    }

    fun create(path: Path? = defaultDatabasePath()): AurefinDatabase =
        createManaged(path).database
}
