package dev.aurefin.core.database

import app.cash.sqldelight.db.SqlDriver

/**
 * Owns a live [AurefinDatabase] together with its platform [SqlDriver] so callers can close both.
 * Shared by Desktop (JDBC SQLite) and Android (`AndroidSqliteDriver`).
 */
data class ManagedDatabase(
    val database: AurefinDatabase,
    val driver: SqlDriver,
) : AutoCloseable {
    override fun close() {
        driver.close()
    }
}
