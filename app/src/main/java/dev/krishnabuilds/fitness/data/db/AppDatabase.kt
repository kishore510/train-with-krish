package dev.krishnabuilds.fitness.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration

/**
 * Schema history lives in app/schemas (exported JSON). Every schema change bumps
 * [VERSION] and adds a real migration to [MIGRATIONS]. Never use destructive
 * fallback: it would wipe journals and logs on an update.
 */
@Database(
    entities = [Profile::class, WaterLog::class, JournalEntry::class],
    version = AppDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun waterDao(): WaterDao
    abstract fun journalDao(): JournalDao

    companion object {
        const val VERSION = 1
        const val NAME = "fitness.db"
        val MIGRATIONS: Array<Migration> = emptyArray()
    }
}
