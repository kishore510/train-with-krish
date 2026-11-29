package dev.krishnabuilds.fitness.notify

import android.app.AlarmManager
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.data.db.AppDatabase
import dev.krishnabuilds.fitness.data.db.JournalEntry
import dev.krishnabuilds.fitness.data.db.MealEntity
import dev.krishnabuilds.fitness.data.db.MealPlanEntity
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.ReminderEntity
import dev.krishnabuilds.fitness.data.db.WaterLog
import dev.krishnabuilds.fitness.data.db.WorkoutPlanEntity
import dev.krishnabuilds.fitness.data.db.WorkoutSessionEntity
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.plan.MealSlot
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import dev.krishnabuilds.fitness.domain.reminders.QuietHours
import dev.krishnabuilds.fitness.domain.reminders.ReminderConfig
import dev.krishnabuilds.fitness.domain.reminders.ReminderType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class ReminderPlannerTest {
    private class MovableClock(var now: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant(): Instant = now
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var planner: ReminderPlanner
    private val today = LocalDate.of(2026, 11, 30)
    private val clock = MovableClock(today.atTime(9, 0).toInstant(ZoneOffset.UTC))
    private val noQuiet = QuietHours(enabled = false)
    private lateinit var profile: Profile

    private fun setNow(h: Int, m: Int = 0) {
        clock.now = today.atTime(h, m).toInstant(ZoneOffset.UTC)
    }

    @Before fun setUp() = runTest {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val store = PreferenceDataStoreFactory.create { File(context.filesDir, "test-${UUID.randomUUID()}.preferences_pb") }
        val p = Profile(
            name = "A", avatarEmoji = "🙂", colorIndex = 0, birthYear = 1990, sex = Sex.MALE, heightCm = 175.0, weightKg = 75.0,
            goal = Goal.MAINTAIN, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(), workoutDaysPerWeek = 3, workoutMinutes = 30,
            limitations = emptySet(), healthNotes = "", diet = DietRules(mealsPerDay = 4), waterTargetMlOverride = 2_500, createdAt = Instant.EPOCH,
        )
        profile = p.copy(id = db.profileDao().upsert(p))
        planner = ReminderPlanner(
            db.profileDao(), db.reminderDao(), db.mealDao(), db.workoutDao(), db.waterDao(), db.journalDao(),
            SettingsStore(store), clock,
        )
    }

    @After fun tearDown() = db.close()

    private suspend fun enable(type: ReminderType, change: (ReminderConfig) -> ReminderConfig = { it }): ReminderConfig {
        val cfg = change(ReminderConfig.default(type).copy(enabled = true))
        db.reminderDao().upsert(ReminderEntity.from(profile.id, cfg))
        return cfg
    }

    private suspend fun planLunch(eaten: Boolean): Long {
        val planId = db.mealDao().insertPlan(MealPlanEntity(profileId = profile.id, startDate = today, endDate = today, createdAt = Instant.EPOCH, dailyKcal = 2000, dailyProteinG = 100))
        db.mealDao().insertMeals(
            listOf(
                MealEntity(
                    planId = planId, profileId = profile.id, day = today, position = 0, slot = MealSlot.LUNCH, name = "Rajma chawal", cuisine = null,
                    kcal = 550, proteinG = 22.0, carbsG = 80.0, fatG = 12.0, fiberG = null, cookMinutes = 30, servings = 1,
                    ingredients = emptyList(), steps = emptyList(), tags = emptyList(), eatenAt = if (eaten) Instant.EPOCH else null,
                ),
            ),
        )
        return db.mealDao().day(profile.id, today).first().id
    }

    @Test fun `the weekly review fires Sunday 19_00 and says what the source says`() = runTest {
        val cfg = ReminderConfig.default(ReminderType.WEEKLY_REVIEW)
        // today is Monday 30 Nov: next is Sunday 6 Dec at 19:00, with no row stored (on by default).
        assertThat(planner.next(profile, planner.configs(profile.id).getValue(ReminderType.WEEKLY_REVIEW), noQuiet, today.atTime(9, 0)))
            .isEqualTo(today.plusDays(6).atTime(19, 0))
        val withSource = ReminderPlanner(
            db.profileDao(), db.reminderDao(), db.mealDao(), db.workoutDao(), db.waterDao(), db.journalDao(),
            SettingsStore(PreferenceDataStoreFactory.create { File(context.filesDir, "test-${UUID.randomUUID()}.preferences_pb") }), clock,
        ) { _, _ -> "4/4 workouts." }
        setNow(19)
        val due = withSource.due(profile.id, ReminderType.WEEKLY_REVIEW, null, snoozed = false)!!
        assertThat(due.title).isEqualTo("Your week in review")
        assertThat(due.body).isEqualTo("4/4 workouts.")
        // Nothing to review (source says null): skipped.
        assertThat(planner.due(profile.id, ReminderType.WEEKLY_REVIEW, null, snoozed = false)).isNull()
        assertThat(cfg.enabled).isTrue()
    }

    @Test fun `meal reminders follow the default times for four meals`() = runTest {
        val cfg = enable(ReminderType.MEAL)
        // Breakfast 08:00, lunch 13:00, snack 16:30, dinner 20:00; ten minutes early.
        assertThat(planner.next(profile, cfg, noQuiet, today.atTime(9, 0))).isEqualTo(today.atTime(12, 50))
        assertThat(planner.next(profile, cfg, noQuiet, today.atTime(12, 50))).isEqualTo(today.atTime(16, 20))
        assertThat(planner.next(profile, cfg, noQuiet, today.atTime(20, 0))).isEqualTo(today.plusDays(1).atTime(7, 50))
    }

    @Test fun `a meal ticked eaten early gets no reminder`() = runTest {
        val cfg = enable(ReminderType.MEAL)
        planLunch(eaten = true)
        assertThat(planner.next(profile, cfg, noQuiet, today.atTime(9, 0))).isEqualTo(today.atTime(16, 20))
    }

    @Test fun `a due meal reminder names the planned dish, and skips once eaten`() = runTest {
        enable(ReminderType.MEAL)
        val id = planLunch(eaten = false)
        setNow(12, 50)
        val due = planner.due(profile.id, ReminderType.MEAL, targetMinute = 13 * 60, snoozed = false)!!
        assertThat(due.title).isEqualTo("Lunch at 13:00")
        assertThat(due.body).contains("Rajma chawal")
        assertThat(due.mealId).isEqualTo(id)

        db.mealDao().setEaten(id, Instant.EPOCH)
        assertThat(planner.due(profile.id, ReminderType.MEAL, targetMinute = 13 * 60, snoozed = false)).isNull()
    }

    @Test fun `workout reminders only on days with a session still to do`() = runTest {
        val cfg = enable(ReminderType.WORKOUT)
        val planId = db.workoutDao().insertPlan(WorkoutPlanEntity(profileId = profile.id, startDate = today, endDate = today.plusDays(6), createdAt = Instant.EPOCH))
        fun session(day: LocalDate, done: Boolean) = WorkoutSessionEntity(
            planId = planId, profileId = profile.id, day = day, title = "Lower body", estimatedMinutes = 40,
            warmup = emptyList(), main = emptyList(), cooldown = emptyList(), completedAt = if (done) Instant.EPOCH else null,
        )
        db.workoutDao().insertSessions(listOf(session(today, done = true), session(today.plusDays(2), done = false)))
        assertThat(planner.next(profile, cfg, noQuiet, today.atTime(9, 0))).isEqualTo(today.plusDays(2).atTime(18, 0))

        // Due on a rest day: skipped.
        setNow(18)
        assertThat(planner.due(profile.id, ReminderType.WORKOUT, null, snoozed = false)).isNull()
        // Due on the training day: shown, with the session to open.
        clock.now = today.plusDays(2).atTime(18, 0).toInstant(ZoneOffset.UTC)
        val due = planner.due(profile.id, ReminderType.WORKOUT, null, snoozed = false)!!
        assertThat(due.title).isEqualTo("Lower body")
        assertThat(due.sessionId).isNotNull()
    }

    @Test fun `water skips after a recent drink and shows progress otherwise`() = runTest {
        enable(ReminderType.WATER)
        setNow(10, 30)
        db.waterDao().insert(WaterLog(profileId = profile.id, amountMl = 500, loggedAt = today.atTime(10, 0).toInstant(ZoneOffset.UTC), day = today))
        assertThat(planner.due(profile.id, ReminderType.WATER, null, snoozed = false)).isNull()

        setNow(11, 0)
        val due = planner.due(profile.id, ReminderType.WATER, null, snoozed = false)!!
        assertThat(due.body).isEqualTo("0.5 of 2.5 L so far today.")
    }

    @Test fun `journal skips once something is logged today`() = runTest {
        enable(ReminderType.JOURNAL)
        setNow(21)
        assertThat(planner.due(profile.id, ReminderType.JOURNAL, null, snoozed = false)).isNotNull()
        db.journalDao().insert(JournalEntry(profileId = profile.id, day = today, loggedAt = clock.now, mood = 4))
        assertThat(planner.due(profile.id, ReminderType.JOURNAL, null, snoozed = false)).isNull()
    }

    @Test fun `nothing shows when switched off, in quiet hours, or for a deleted profile`() = runTest {
        setNow(21)
        assertThat(planner.due(profile.id, ReminderType.JOURNAL, null, snoozed = false)).isNull()
        enable(ReminderType.JOURNAL)
        setNow(23)
        // Default quiet hours are 22:00–07:00; a snooze still rings.
        assertThat(planner.due(profile.id, ReminderType.JOURNAL, null, snoozed = false)).isNull()
        assertThat(planner.due(profile.id, ReminderType.JOURNAL, null, snoozed = true)).isNotNull()
        assertThat(planner.due(999, ReminderType.JOURNAL, null, snoozed = false)).isNull()
    }

    @Test fun `with two profiles the title says whose reminder it is`() = runTest {
        db.profileDao().upsert(profile.copy(id = 0, name = "B"))
        enable(ReminderType.JOURNAL)
        setNow(21)
        assertThat(planner.due(profile.id, ReminderType.JOURNAL, null, snoozed = false)!!.title).startsWith("A · ")
    }

    @Test fun `next is null when off`() = runTest {
        val off = ReminderConfig.default(ReminderType.WATER)
        assertThat(planner.next(profile, off, noQuiet, LocalDateTime.of(today, java.time.LocalTime.NOON))).isNull()
    }

    private fun scheduler() = ReminderScheduler(context, planner, db.profileDao(), clock)
    private val alarms get() = shadowOf(context.getSystemService(AlarmManager::class.java))

    /** The Sunday review is on by default; the alarm tests below look at one other type at a time. */
    private suspend fun weeklyOff() =
        db.reminderDao().upsert(ReminderEntity.from(profile.id, ReminderConfig.default(ReminderType.WEEKLY_REVIEW).copy(enabled = false)))

    @Test fun `with nothing switched on, only the Sunday review is armed`() = runTest {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        scheduler().rescheduleAll()
        assertThat(alarms.scheduledAlarms.single().triggerAtTime).isEqualTo(today.plusDays(6).atTime(19, 0).toInstant(ZoneOffset.UTC).toEpochMilli())
    }

    @Test fun `scheduler arms enabled reminders only, exactly when allowed`() = runTest {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        weeklyOff()
        enable(ReminderType.JOURNAL)
        scheduler().rescheduleAll()
        val alarm = alarms.scheduledAlarms.single()
        assertThat(alarm.triggerAtTime).isEqualTo(today.atTime(21, 0).toInstant(ZoneOffset.UTC).toEpochMilli())
        assertThat(alarm.isAllowWhileIdle).isTrue()

        // Switched off: the alarm goes.
        db.reminderDao().upsert(db.reminderDao().get(profile.id, ReminderType.JOURNAL)!!.copy(enabled = false))
        scheduler().rescheduleAll()
        assertThat(alarms.scheduledAlarms).isEmpty()
    }

    @Test fun `without exact alarms it still arms an inexact one`() = runTest {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        weeklyOff()
        enable(ReminderType.WATER)
        val s = scheduler()
        assertThat(s.canScheduleExact()).isFalse()
        s.rescheduleAll()
        assertThat(alarms.scheduledAlarms.single().triggerAtTime).isEqualTo(today.atTime(10, 30).toInstant(ZoneOffset.UTC).toEpochMilli())
    }

    @Test fun `a snooze is a separate alarm that leaves the chain alone`() = runTest {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        weeklyOff()
        enable(ReminderType.JOURNAL)
        val s = scheduler()
        s.rescheduleAll()
        s.snooze(profile.id, ReminderType.JOURNAL, null)
        assertThat(alarms.scheduledAlarms.map { it.triggerAtTime }).containsExactly(
            today.atTime(21, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
            clock.now.plusSeconds(15 * 60).toEpochMilli(),
        )
    }
}
