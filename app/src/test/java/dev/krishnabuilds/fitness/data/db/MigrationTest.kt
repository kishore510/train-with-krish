package dev.krishnabuilds.fitness.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.progress.Pose
import dev.krishnabuilds.fitness.domain.reminders.ReminderConfig
import dev.krishnabuilds.fitness.domain.reminders.ReminderType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Instant
import java.time.LocalDate

/**
 * Builds a database exactly as an older version left it, from that version's
 * exported schema (app/schemas), then opens it with the current Room database.
 * Room compares every table, column, index and foreign key with the current schema
 * on open and throws if a migration got anything wrong.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "migration-test.db"

    private fun schemaFile(version: Int): File =
        listOf("schemas", "app/schemas").map { File(it, "${AppDatabase::class.java.name}/$version.json") }.first { it.exists() }

    /** Creates [name] at [version] from the exported JSON, the way Room would have. */
    private fun createAt(version: Int, seed: SQLiteDatabase.() -> Unit) {
        context.deleteDatabase(name)
        val db = Json.parseToJsonElement(schemaFile(version).readText()).jsonObject.getValue("database").jsonObject
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name).apply { parentFile?.mkdirs() }, null).use { sql ->
            db.getValue("entities").jsonArray.forEach { e ->
                val table = e.jsonObject.getValue("tableName").jsonPrimitive.content
                sql.execSQL(e.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                e.jsonObject["indices"]?.jsonArray?.forEach { i ->
                    sql.execSQL(i.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                }
            }
            db.getValue("setupQueries").jsonArray.forEach { sql.execSQL(it.jsonPrimitive.content) }
            sql.version = version
            sql.seed()
        }
    }

    private fun openCurrent(): AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, name)
        .addMigrations(*AppDatabase.MIGRATIONS)
        .allowMainThreadQueries()
        .build()

    @Test fun `1 to 2 keeps profiles, water and journal, and adds meal tables`() = runTest {
        createAt(1) {
            execSQL(
                "INSERT INTO profiles (id, name, avatarEmoji, colorIndex, birthYear, sex, heightCm, weightKg, goal, activityLevel, equipment, " +
                    "workoutDaysPerWeek, workoutMinutes, limitations, healthNotes, diet, waterTargetMlOverride, createdAt) VALUES " +
                    "(1, 'A', '🙂', 0, 1990, 'FEMALE', 160.0, 58.0, 'MAINTAIN', 'LIGHT', '[]', 3, 30, '[]', '', '{}', 0, 0)",
            )
            execSQL("INSERT INTO water_logs (profileId, amountMl, loggedAt, day) VALUES (1, 250, 0, 20000)")
        }
        val db = openCurrent()
        try {
            // The first query opens the database, which runs the migration and validates the schema.
            assertThat(db.profileDao().get(1)?.name).isEqualTo("A")
            assertThat(db.waterDao().observeTotal(1, LocalDate.ofEpochDay(20000)).first()).isEqualTo(250)
            assertThat(db.mealDao().observeLatestPlan(1).first()).isNull()
            assertThat(db.openHelper.readableDatabase.version).isEqualTo(AppDatabase.VERSION)
        } finally {
            db.close()
        }
    }

    @Test fun `2 to 3 keeps meals and adds the dish and one-off change columns`() = runTest {
        createAt(2) {
            execSQL(
                "INSERT INTO profiles (id, name, avatarEmoji, colorIndex, birthYear, sex, heightCm, weightKg, goal, activityLevel, equipment, " +
                    "workoutDaysPerWeek, workoutMinutes, limitations, healthNotes, diet, waterTargetMlOverride, createdAt) VALUES " +
                    "(1, 'A', '🙂', 0, 1990, 'FEMALE', 160.0, 58.0, 'MAINTAIN', 'LIGHT', '[]', 3, 30, '[]', '', '{}', 0, 0)",
            )
            execSQL("INSERT INTO meal_plans (id, profileId, startDate, endDate, createdAt, dailyKcal, dailyProteinG, source) VALUES (1, 1, 20000, 20006, 0, 1800, 90, 'NUTRITIONIST')")
            execSQL(
                "INSERT INTO meals (id, planId, profileId, day, position, slot, name, cuisine, kcal, proteinG, carbsG, fatG, fiberG, cookMinutes, servings, " +
                    "ingredients, steps, tags, eatenAt, note, section) VALUES (7, 1, 1, 20000, 1, 'BREAKFAST', 'Poha', NULL, 250, 5.0, 45.0, 5.0, NULL, 0, 1, " +
                    "'[]', '[]', '[]', 5, 'Good', 'BREAKFAST')",
            )
        }
        val db = openCurrent()
        try {
            val meal = db.mealDao().meal(7)!!
            assertThat(meal.name).isEqualTo("Poha")
            assertThat(meal.note).isEqualTo("Good")
            assertThat(meal.eaten).isTrue()
            assertThat(meal.dishName).isNull()
            assertThat(meal.aiChange).isNull()
            assertThat(db.openHelper.readableDatabase.version).isEqualTo(AppDatabase.VERSION)
        } finally {
            db.close()
        }
    }

    @Test fun `3 to 4 keeps meals and adds workout tables`() = runTest {
        createAt(3) {
            execSQL(
                "INSERT INTO profiles (id, name, avatarEmoji, colorIndex, birthYear, sex, heightCm, weightKg, goal, activityLevel, equipment, " +
                    "workoutDaysPerWeek, workoutMinutes, limitations, healthNotes, diet, waterTargetMlOverride, createdAt) VALUES " +
                    "(1, 'A', '🙂', 0, 1990, 'FEMALE', 160.0, 58.0, 'MAINTAIN', 'LIGHT', '[]', 3, 30, '[]', '', '{}', 0, 0)",
            )
            execSQL("INSERT INTO meal_plans (id, profileId, startDate, endDate, createdAt, dailyKcal, dailyProteinG, source) VALUES (1, 1, 20000, 20006, 0, 1800, 90, 'AI')")
            execSQL(
                "INSERT INTO meals (id, planId, profileId, day, position, slot, name, cuisine, kcal, proteinG, carbsG, fatG, fiberG, cookMinutes, servings, " +
                    "ingredients, steps, tags, eatenAt, note, section, dishName, aiChange) VALUES (7, 1, 1, 20000, 0, 'LUNCH', 'Dal', NULL, 400, 20.0, 50.0, 10.0, NULL, 20, 1, " +
                    "'[]', '[]', '[]', NULL, '', NULL, NULL, NULL)",
            )
        }
        val db = openCurrent()
        try {
            assertThat(db.mealDao().meal(7)!!.name).isEqualTo("Dal")
            assertThat(db.workoutDao().day(1, LocalDate.ofEpochDay(20000))).isNull()
            assertThat(db.workoutDao().setsSince(1, LocalDate.ofEpochDay(0))).isEmpty()
            assertThat(db.openHelper.readableDatabase.version).isEqualTo(AppDatabase.VERSION)
        } finally {
            db.close()
        }
    }

    @Test fun `4 to 5 keeps workouts and adds reminders`() = runTest {
        createAt(4) {
            execSQL(
                "INSERT INTO profiles (id, name, avatarEmoji, colorIndex, birthYear, sex, heightCm, weightKg, goal, activityLevel, equipment, " +
                    "workoutDaysPerWeek, workoutMinutes, limitations, healthNotes, diet, waterTargetMlOverride, createdAt) VALUES " +
                    "(1, 'A', '🙂', 0, 1990, 'FEMALE', 160.0, 58.0, 'MAINTAIN', 'LIGHT', '[]', 3, 30, '[]', '', '{}', 0, 0)",
            )
            execSQL("INSERT INTO workout_plans (id, profileId, startDate, endDate, createdAt) VALUES (1, 1, 20000, 20006, 0)")
            execSQL(
                "INSERT INTO workout_sessions (id, planId, profileId, day, title, estimatedMinutes, warmup, main, cooldown, startedAt, completedAt, note, adjusted, original) " +
                    "VALUES (3, 1, 1, 20000, 'Push', 40, '[]', '[]', '[]', NULL, NULL, '', NULL, NULL)",
            )
        }
        val db = openCurrent()
        try {
            assertThat(db.workoutDao().session(3)!!.title).isEqualTo("Push")
            assertThat(db.reminderDao().forProfile(1)).isEmpty()
            db.reminderDao().upsert(ReminderEntity.from(1, ReminderConfig.default(ReminderType.WATER).copy(enabled = true)))
            assertThat(db.reminderDao().get(1, ReminderType.WATER)!!.enabled).isTrue()
            assertThat(db.openHelper.readableDatabase.version).isEqualTo(AppDatabase.VERSION)
        } finally {
            db.close()
        }
    }

    @Test fun `5 to 6 keeps the journal and adds progress photos`() = runTest {
        createAt(5) {
            execSQL(
                "INSERT INTO profiles (id, name, avatarEmoji, colorIndex, birthYear, sex, heightCm, weightKg, goal, activityLevel, equipment, " +
                    "workoutDaysPerWeek, workoutMinutes, limitations, healthNotes, diet, waterTargetMlOverride, createdAt) VALUES " +
                    "(1, 'A', '🙂', 0, 1990, 'FEMALE', 160.0, 58.0, 'MAINTAIN', 'LIGHT', '[]', 3, 30, '[]', '', '{}', 0, 0)",
            )
            execSQL("INSERT INTO journal_entries (profileId, day, loggedAt, mood, energy, sleepHours, weightKg, note) VALUES (1, 20000, 0, 4, NULL, NULL, 57.5, 'ok')")
        }
        val db = openCurrent()
        try {
            assertThat(db.journalDao().latestWeight(1)).isEqualTo(57.5)
            val id = db.progressPhotoDao().insert(ProgressPhoto(profileId = 1, day = LocalDate.ofEpochDay(20001), pose = Pose.SIDE, fileName = "a.jpg", takenAt = Instant.EPOCH))
            assertThat(db.progressPhotoDao().latest(1, Pose.SIDE)!!.id).isEqualTo(id)
            assertThat(db.openHelper.readableDatabase.version).isEqualTo(AppDatabase.VERSION)
        } finally {
            db.close()
        }
    }

    @Test fun `6 to 7 keeps profiles and adds check-ins with no calorie change`() = runTest {
        createAt(6) {
            execSQL(
                "INSERT INTO profiles (id, name, avatarEmoji, colorIndex, birthYear, sex, heightCm, weightKg, goal, activityLevel, equipment, " +
                    "workoutDaysPerWeek, workoutMinutes, limitations, healthNotes, diet, waterTargetMlOverride, createdAt) VALUES " +
                    "(1, 'A', '🙂', 0, 1990, 'FEMALE', 160.0, 58.0, 'MAINTAIN', 'LIGHT', '[]', 3, 30, '[]', '', '{}', 0, 0)",
            )
        }
        val db = openCurrent()
        try {
            assertThat(db.profileDao().get(1)!!.kcalAdjustment).isEqualTo(0)
            val week = LocalDate.of(2026, 11, 16)
            assertThat(db.checkInDao().get(1, week)).isNull()
            db.checkInDao().upsert(CheckInEntity(profileId = 1, weekStart = week, status = CheckInStatus.KEPT, kcalChange = 0, facts = "{}", updatedAt = Instant.EPOCH))
            assertThat(db.checkInDao().get(1, week)!!.status).isEqualTo(CheckInStatus.KEPT)
            assertThat(db.openHelper.readableDatabase.version).isEqualTo(AppDatabase.VERSION)
        } finally {
            db.close()
        }
    }

    @Test fun `7 to 8 keeps profiles with no ethnicity and adds body measurements`() = runTest {
        createAt(7) {
            execSQL(
                "INSERT INTO profiles (id, name, avatarEmoji, colorIndex, birthYear, sex, heightCm, weightKg, goal, activityLevel, equipment, " +
                    "workoutDaysPerWeek, workoutMinutes, limitations, healthNotes, diet, waterTargetMlOverride, createdAt, kcalAdjustment) VALUES " +
                    "(1, 'A', '🙂', 0, 1990, 'FEMALE', 160.0, 58.0, 'MAINTAIN', 'LIGHT', '[]', 3, 30, '[]', '', '{}', 0, 0, -100)",
            )
        }
        val db = openCurrent()
        try {
            val p = db.profileDao().get(1)!!
            assertThat(p.ethnicity).isNull()
            assertThat(p.kcalAdjustment).isEqualTo(-100)
            val day = LocalDate.of(2026, 11, 29)
            db.bodyMeasurementDao().upsert(BodyMeasurement(profileId = 1, day = day, loggedAt = Instant.EPOCH, waistCm = 74.0))
            assertThat(db.bodyMeasurementDao().onDay(1, day)!!.waistCm).isEqualTo(74.0)
            db.profileDao().upsert(p.copy(ethnicity = dev.krishnabuilds.fitness.domain.profile.Ethnicity.ASIAN_INDIAN))
            assertThat(db.profileDao().get(1)!!.ethnicity).isEqualTo(dev.krishnabuilds.fitness.domain.profile.Ethnicity.ASIAN_INDIAN)
            assertThat(db.openHelper.readableDatabase.version).isEqualTo(AppDatabase.VERSION)
        } finally {
            db.close()
        }
    }

    @Test fun `8 to 9 keeps profiles untracked and adds cycle logs`() = runTest {
        createAt(8) {
            execSQL(
                "INSERT INTO profiles (id, name, avatarEmoji, colorIndex, birthYear, sex, heightCm, weightKg, goal, activityLevel, equipment, " +
                    "workoutDaysPerWeek, workoutMinutes, limitations, healthNotes, diet, waterTargetMlOverride, createdAt, kcalAdjustment, ethnicity) VALUES " +
                    "(1, 'A', '🙂', 0, 1990, 'FEMALE', 160.0, 58.0, 'MAINTAIN', 'LIGHT', '[]', 3, 30, '[]', '', '{}', 0, 0, 0, 'ASIAN_INDIAN')",
            )
            execSQL("INSERT INTO body_measurements (profileId, day, loggedAt, waistCm) VALUES (1, 20000, 0, 72.0)")
        }
        val db = openCurrent()
        try {
            val p = db.profileDao().get(1)!!
            assertThat(p.cycleTracking).isFalse()
            assertThat(p.ethnicity).isEqualTo(dev.krishnabuilds.fitness.domain.profile.Ethnicity.ASIAN_INDIAN)
            assertThat(db.bodyMeasurementDao().onDay(1, LocalDate.ofEpochDay(20000))!!.waistCm).isEqualTo(72.0)
            val day = LocalDate.of(2026, 11, 29)
            db.cycleDao().upsert(CycleLog(profileId = 1, day = day, flow = dev.krishnabuilds.fitness.domain.cycle.Flow.HEAVY, symptoms = setOf(dev.krishnabuilds.fitness.domain.cycle.Symptom.CRAMPS), loggedAt = Instant.EPOCH))
            assertThat(db.cycleDao().onDay(1, day)!!.symptoms).containsExactly(dev.krishnabuilds.fitness.domain.cycle.Symptom.CRAMPS)
            assertThat(db.openHelper.readableDatabase.version).isEqualTo(AppDatabase.VERSION)
        } finally {
            db.close()
        }
    }

    @Test fun `every version step has a migration and an exported schema`() {
        val covered = AppDatabase.MIGRATIONS.map { it.startVersion to it.endVersion }
        assertThat(covered).containsExactlyElementsIn((1 until AppDatabase.VERSION).map { it to it + 1 })
        (1..AppDatabase.VERSION).forEach { assertThat(schemaFile(it).exists()).isTrue() }
    }
}
