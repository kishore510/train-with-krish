package dev.krishnabuilds.fitness.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Hand-written migrations. Each SQL statement matches what Room generates for the
 *  new schema (see app/schemas), and MigrationTest checks that it does. */
object Migrations {
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `meal_plans` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` INTEGER NOT NULL, `startDate` INTEGER NOT NULL, `endDate` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `dailyKcal` INTEGER NOT NULL, `dailyProteinG` INTEGER NOT NULL, `source` TEXT NOT NULL, FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_meal_plans_profileId_endDate` ON `meal_plans` (`profileId`, `endDate`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `meals` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `planId` INTEGER NOT NULL, `profileId` INTEGER NOT NULL, `day` INTEGER NOT NULL, `position` INTEGER NOT NULL, `slot` TEXT NOT NULL, `name` TEXT NOT NULL, `cuisine` TEXT, `kcal` INTEGER NOT NULL, `proteinG` REAL NOT NULL, `carbsG` REAL NOT NULL, `fatG` REAL NOT NULL, `fiberG` REAL, `cookMinutes` INTEGER NOT NULL, `servings` INTEGER NOT NULL, `ingredients` TEXT NOT NULL, `steps` TEXT NOT NULL, `tags` TEXT NOT NULL, `eatenAt` INTEGER, `note` TEXT NOT NULL, `section` TEXT, FOREIGN KEY(`planId`) REFERENCES `meal_plans`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_meals_planId` ON `meals` (`planId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_meals_profileId_day` ON `meals` (`profileId`, `day`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `grocery_checks` (`profileId` INTEGER NOT NULL, `itemKey` TEXT NOT NULL, `checkedAt` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `itemKey`), FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE TABLE IF NOT EXISTS `diet_templates` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` INTEGER NOT NULL, `name` TEXT NOT NULL, `active` INTEGER NOT NULL, `kcalGoal` INTEGER, `proteinGoalG` INTEGER, `carbsGoalG` INTEGER, `fatGoalG` INTEGER, `updatedAt` INTEGER NOT NULL, FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_diet_templates_profileId` ON `diet_templates` (`profileId`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `template_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `templateId` INTEGER NOT NULL, `section` TEXT NOT NULL, `position` INTEGER NOT NULL, `name` TEXT NOT NULL, `quantity` REAL NOT NULL, `unit` TEXT NOT NULL, `kcal` REAL NOT NULL, `proteinG` REAL NOT NULL, `carbsG` REAL NOT NULL, `fatG` REAL NOT NULL, `aisle` TEXT NOT NULL, `options` TEXT NOT NULL, FOREIGN KEY(`templateId`) REFERENCES `diet_templates`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_template_items_templateId` ON `template_items` (`templateId`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `custom_foods` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `kcal` REAL NOT NULL, `proteinG` REAL NOT NULL, `carbsG` REAL NOT NULL, `fatG` REAL NOT NULL, `aisle` TEXT NOT NULL, `unit` TEXT NOT NULL)")
        }
    }

    /** Nutritionist plans with AI on request: a dish made from a section, and a one-off change. */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `meals` ADD COLUMN `dishName` TEXT")
            db.execSQL("ALTER TABLE `meals` ADD COLUMN `aiChange` TEXT")
        }
    }

    /** Workouts: weekly plans, their sessions, and logged sets (kept even when a week is re-planned). */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `workout_plans` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` INTEGER NOT NULL, `startDate` INTEGER NOT NULL, `endDate` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_plans_profileId_endDate` ON `workout_plans` (`profileId`, `endDate`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `workout_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `planId` INTEGER NOT NULL, `profileId` INTEGER NOT NULL, `day` INTEGER NOT NULL, `title` TEXT NOT NULL, `estimatedMinutes` INTEGER NOT NULL, `warmup` TEXT NOT NULL, `main` TEXT NOT NULL, `cooldown` TEXT NOT NULL, `startedAt` INTEGER, `completedAt` INTEGER, `note` TEXT NOT NULL, `adjusted` TEXT, `original` TEXT, FOREIGN KEY(`planId`) REFERENCES `workout_plans`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sessions_planId` ON `workout_sessions` (`planId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_sessions_profileId_day` ON `workout_sessions` (`profileId`, `day`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `set_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` INTEGER NOT NULL, `sessionId` INTEGER NOT NULL, `day` INTEGER NOT NULL, `exerciseId` TEXT NOT NULL, `block` TEXT NOT NULL, `itemIndex` INTEGER NOT NULL, `setIndex` INTEGER NOT NULL, `reps` INTEGER, `durationSec` INTEGER, `weightKg` REAL, `rpe` INTEGER, `doneAt` INTEGER NOT NULL, FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_set_logs_sessionId` ON `set_logs` (`sessionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_set_logs_profileId_exerciseId` ON `set_logs` (`profileId`, `exerciseId`)")
        }
    }

    /** Reminders: one row per profile and type (water, meals, workout, journal). */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `reminders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` INTEGER NOT NULL, `type` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `atMinute` INTEGER NOT NULL, `untilMinute` INTEGER NOT NULL, `everyMinutes` INTEGER NOT NULL, `leadMinutes` INTEGER NOT NULL, `days` INTEGER NOT NULL, FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_reminders_profileId_type` ON `reminders` (`profileId`, `type`)")
        }
    }

    /** Progress photos: one row per photo; the image itself is a file in app-private storage. */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `progress_photos` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` INTEGER NOT NULL, `day` INTEGER NOT NULL, `pose` TEXT NOT NULL, `fileName` TEXT NOT NULL, `takenAt` INTEGER NOT NULL, `weightKg` REAL, FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_progress_photos_profileId_pose_day` ON `progress_photos` (`profileId`, `pose`, `day`)")
        }
    }

    /** Weekly check-ins: one row per profile and week, and the profile's running calorie change. */
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `profiles` ADD COLUMN `kcalAdjustment` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE TABLE IF NOT EXISTS `check_ins` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` INTEGER NOT NULL, `weekStart` INTEGER NOT NULL, `status` TEXT NOT NULL, `kcalChange` INTEGER NOT NULL, `facts` TEXT NOT NULL, `advice` TEXT, `updatedAt` INTEGER NOT NULL, FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_check_ins_profileId_weekStart` ON `check_ins` (`profileId`, `weekStart`)")
        }
    }

    /** Body measurements (one row per profile and day) and the profile's optional ethnicity. */
    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `profiles` ADD COLUMN `ethnicity` TEXT")
            db.execSQL("CREATE TABLE IF NOT EXISTS `body_measurements` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` INTEGER NOT NULL, `day` INTEGER NOT NULL, `loggedAt` INTEGER NOT NULL, `waistCm` REAL, `hipCm` REAL, `chestCm` REAL, `neckCm` REAL, `armLeftCm` REAL, `armRightCm` REAL, `thighLeftCm` REAL, `thighRightCm` REAL, `calfCm` REAL, `bodyFatPct` REAL, FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_body_measurements_profileId_day` ON `body_measurements` (`profileId`, `day`)")
        }
    }

    /** Cycle tracking: one row per profile and day, and the profile's opt-in. */
    val MIGRATION_8_9 = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `profiles` ADD COLUMN `cycleTracking` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE TABLE IF NOT EXISTS `cycle_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` INTEGER NOT NULL, `day` INTEGER NOT NULL, `flow` TEXT NOT NULL, `symptoms` TEXT NOT NULL, `loggedAt` INTEGER NOT NULL, FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_cycle_logs_profileId_day` ON `cycle_logs` (`profileId`, `day`)")
        }
    }
}
