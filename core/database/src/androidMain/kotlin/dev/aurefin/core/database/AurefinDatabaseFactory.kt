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
        }
        val driver = AndroidSqliteDriver(
            schema = AurefinDatabase.Schema,
            context = context.applicationContext,
            name = name,
            callback = callback,
        )
        return ManagedDatabase(database = AurefinDatabase(driver), driver = driver)
    }

    fun create(
        context: Context,
        name: String = DEFAULT_DATABASE_NAME,
    ): AurefinDatabase = createManaged(context, name).database
}
