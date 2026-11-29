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
    entities = [
        Profile::class, WaterLog::class, JournalEntry::class, MealPlanEntity::class, MealEntity::class, GroceryCheck::class,
        DietTemplate::class, TemplateItem::class, CustomFood::class, WorkoutPlanEntity::class, WorkoutSessionEntity::class, SetLog::class,
        ReminderEntity::class, ProgressPhoto::class, CheckInEntity::class, BodyMeasurement::class, CycleLog::class,
    ],
    version = AppDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun waterDao(): WaterDao
    abstract fun journalDao(): JournalDao
    abstract fun mealDao(): MealDao
    abstract fun dietTemplateDao(): DietTemplateDao
    abstract fun workoutDao(): WorkoutDao
    abstract fun reminderDao(): ReminderDao
    abstract fun progressPhotoDao(): ProgressPhotoDao
    abstract fun checkInDao(): CheckInDao
    abstract fun bodyMeasurementDao(): BodyMeasurementDao
    abstract fun cycleDao(): CycleDao

    companion object {
        const val VERSION = 9
        const val NAME = "fitness.db"
        val MIGRATIONS: Array<Migration> = arrayOf(Migrations.MIGRATION_1_2, Migrations.MIGRATION_2_3, Migrations.MIGRATION_3_4, Migrations.MIGRATION_4_5, Migrations.MIGRATION_5_6, Migrations.MIGRATION_6_7, Migrations.MIGRATION_7_8, Migrations.MIGRATION_8_9)
    }
}
