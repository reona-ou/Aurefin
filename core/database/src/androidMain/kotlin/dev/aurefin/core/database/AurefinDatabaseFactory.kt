package dev.aurefin.core.database

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.driver.android.AndroidSqliteDriver

/**
 * Android SQLite factory backed by `AndroidSqliteDriver`.
 *
 * WAL + foreign keys are applied in `onConfigure` so they are active for every connection
 * before SQLDelight creates/migrates the schema (Android 13+ / API 33 baseline).
 */
object AurefinDatabaseFactory {
    const val DEFAULT_DATABASE_NAME: String = "aurefin.db"

    private val REQUIRED_TABLES = listOf(
        "server_session",
        "library_view",
        "media_item",
        "home_section_item",
        "color_cache",
        "app_preference",
    )

    fun createManaged(
        context: Context,
        name: String = DEFAULT_DATABASE_NAME,
    ): ManagedDatabase {
        val callback = object : AndroidSqliteDriver.Callback(AurefinDatabase.Schema) {
            override fun onConfigure(db: SupportSQLiteDatabase) {
                super.onConfigure(db)
                db.setForeignKeyConstraintsEnabled(true)
                if (!db.isReadOnly) {
                    db.enableWriteAheadLogging()
                }
            }

            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                if (!db.isReadOnly) {
                    ensureSchemaTables(db)
                }
            }
        }
        val driver = AndroidSqliteDriver(
            schema = AurefinDatabase.Schema,
            context = context.applicationContext,
            name = name,
            callback = callback,
        )
        return ManagedDatabase(database = AurefinDatabase(driver), driver = driver)
    }

    private fun ensureSchemaTables(db: SupportSQLiteDatabase) {
        val hasMissingTable = REQUIRED_TABLES.any { !tableExists(db, it) }
        if (!hasMissingTable) return
        val startedTx = !db.inTransaction()
        if (startedTx) db.beginTransaction()
        try {
            AurefinDatabase.Schema.create(AndroidSqliteDriver(db))
            if (startedTx) db.setTransactionSuccessful()
        } finally {
            if (startedTx) db.endTransaction()
        }
    }

    private fun tableExists(db: SupportSQLiteDatabase, tableName: String): Boolean =
        db.query(
            "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ? LIMIT 1",
            arrayOf(tableName),
        ).use { cursor -> cursor.moveToFirst() }

    fun create(
        context: Context,
        name: String = DEFAULT_DATABASE_NAME,
    ): AurefinDatabase = createManaged(context, name).database
}
