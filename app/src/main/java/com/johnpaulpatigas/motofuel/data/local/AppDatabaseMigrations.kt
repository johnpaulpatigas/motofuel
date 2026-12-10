package com.johnpaulpatigas.motofuel.data.local

import androidx.room.RoomDatabase
import androidx.room.migration.Migration

/**
 * Declarative Room migrations. Bump [AppDatabase] version and add a [Migration] here when the schema changes.
 */
object AppDatabaseMigrations {

    val ALL: Array<Migration> = arrayOf(
        // Example when moving to version 2:
        // object : Migration(1, 2) {
        //     override fun migrate(db: SupportSQLiteDatabase) { ... }
        // },
    )

    fun register(builder: RoomDatabase.Builder<AppDatabase>) {
        if (ALL.isNotEmpty()) {
            builder.addMigrations(*ALL)
        }
    }
}