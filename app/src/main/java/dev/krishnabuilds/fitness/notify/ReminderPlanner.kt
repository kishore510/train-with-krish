package dev.krishnabuilds.fitness.notify

import dev.krishnabuilds.fitness.data.db.JournalDao
import dev.krishnabuilds.fitness.data.db.MealDao
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.ProfileDao
import dev.krishnabuilds.fitness.data.db.ReminderDao
import dev.krishnabuilds.fitness.data.db.WaterDao
import dev.krishnabuilds.fitness.data.db.WorkoutDao
import dev.krishnabuilds.fitness.data.db.configs
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import dev.krishnabuilds.fitness.domain.reminders.QuietHours
import dev.krishnabuilds.fitness.domain.reminders.ReminderConfig
import dev.krishnabuilds.fitness.domain.reminders.ReminderTimes
import dev.krishnabuilds.fitness.domain.reminders.ReminderType
import dev.krishnabuilds.fitness.domain.reminders.SkipRules
import dev.krishnabuilds.fitness.domain.reminders.minuteOfDay
import dev.krishnabuilds.fitness.domain.today.NextUpRules
import dev.krishnabuilds.fitness.domain.today.PlannedMeal
import dev.krishnabuilds.fitness.ui.today.toPlanned
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/** A reminder that is due and worth showing. */
data class DueReminder(
    val profileId: Long,
    val type: ReminderType,
    val title: String,
    val body: String,
    /** MEAL: the planned meal, so "Eaten" can tick it. */
    val mealId: Long? = null,
    /** WORKOUT: today's session, so a tap opens the player. */
    val sessionId: Long? = null,
    /** MEAL: the meal's time, so a snooze reminds about the same meal. */
    val targetMinute: Int? = null,
)

/** One meal time on one day, with the planned meal when there is one. */
data class MealTime(val label: String, val at: LocalTime, val meal: PlannedMeal?)

/**
 * Works out when each reminder fires next, and, when one is due, whether to show it
 * and what it says. It reads Room and settings only; [ReminderScheduler] sets the
 * alarms and [ReminderNotifier] posts the notifications.
 */
@Singleton
class ReminderPlanner @Inject constructor(
    private val profiles: ProfileDao,
    private val reminders: ReminderDao,
    private val meals: MealDao,
    private val workouts: WorkoutDao,
    private val water: WaterDao,
    private val journal: JournalDao,
    private val settings: SettingsStore,
    private val clock: Clock,
    private val weekly: WeeklyReviewSource = WeeklyReviewSource { _, _ -> null },
) {
    suspend fun quietHours(): QuietHours = settings.settings.first().quietHours

    suspend fun configs(profileId: Long): Map<ReminderType, ReminderConfig> = reminders.forProfile(profileId).configs()

    /** The meal times for [date]: the plan's (a nutritionist's sections have their
     *  own), or the defaults for the profile's number of meals. */
    suspend fun mealTimes(profile: Profile, date: LocalDate): List<MealTime> {
        val planned = meals.day(profile.id, date).map { it.toPlanned() }
        return NextUpRules.schedule(profile.diet.mealsPerDay, planned).map { (slot, at, meal) ->
            MealTime(meal?.title ?: slot.label, at, meal)
        }
    }

    /** When [cfg] should fire next, strictly after [after]. */
    suspend fun next(profile: Profile, cfg: ReminderConfig, quiet: QuietHours, after: LocalDateTime): LocalDateTime? {
        if (!cfg.enabled) return null
        val from = after.toLocalDate()
        val to = from.plusDays(ReminderTimes.LOOKAHEAD_DAYS)
        return when (cfg.type) {
            ReminderType.WATER -> {
                val slots = ReminderTimes.waterSlots(cfg)
                ReminderTimes.next(after, cfg, quiet) { slots }
            }
            ReminderType.JOURNAL, ReminderType.WEEKLY_REVIEW -> ReminderTimes.next(after, cfg, quiet) { listOf(cfg.at) }
            ReminderType.WORKOUT -> {
                // Only days with a session still to do; rest days stay quiet.
                val open = workouts.range(profile.id, from, to).filter { !it.done }.map { it.day }.toSet()
                ReminderTimes.next(after, cfg, quiet) { d -> if (d in open) listOf(cfg.at) else emptyList() }
            }
            ReminderType.MEAL -> {
                val byDay = meals.range(profile.id, from, to).groupBy { it.day }
                ReminderTimes.next(after, cfg, quiet) { d ->
                    val planned = byDay[d].orEmpty().map { it.toPlanned() }
                    // Meals already eaten (ticked early) need no reminder.
                    val times = NextUpRules.schedule(profile.diet.mealsPerDay, planned).filter { it.third?.eaten != true }.map { it.second }
                    ReminderTimes.mealSlots(times, cfg.leadMinutes)
                }
            }
        }
    }

    /**
     * What to show for a reminder firing now, or null when it should be skipped
     * (the smart-skipping rules) or no longer applies (profile deleted, reminder
     * switched off). [targetMinute] picks the meal for a MEAL reminder.
     */
    suspend fun due(profileId: Long, type: ReminderType, targetMinute: Int?, snoozed: Boolean): DueReminder? {
        val profile = profiles.get(profileId) ?: return null
        val cfg = configs(profileId).getValue(type)
        if (!cfg.enabled) return null
        val now = LocalDateTime.now(clock)
        val today = now.toLocalDate()
        if (!snoozed && quietHours().contains(now.toLocalTime())) return null
        val who = if (profiles.all().size > 1) "${profile.name} · " else ""
        return when (type) {
            ReminderType.WATER -> {
                val target = profile.targets(today).waterMl
                val total = water.observeTotal(profileId, today).first()
                val skip = SkipRules.water(clock.instant(), water.latest(profileId)?.loggedAt, total, target)
                if (skip != null) return null
                DueReminder(
                    profileId, type,
                    title = "${who}Time for a glass of water",
                    body = "${litres(total)} of ${litres(target)} L so far today.",
                )
            }
            ReminderType.MEAL -> {
                val times = mealTimes(profile, today)
                val minute = targetMinute ?: return null
                val hit = times.firstOrNull { it.at.minuteOfDay() == minute } ?: return null
                if (SkipRules.meal(hit.meal?.eaten == true) != null) return null
                val meal = hit.meal
                DueReminder(
                    profileId, type,
                    title = "$who${hit.label} at ${hit.at.format(TIME)}",
                    body = meal?.let { "${it.name} · ${it.kcal} kcal · ${it.proteinG} g protein" } ?: "No plan for today yet. Open Meals to make one.",
                    mealId = meal?.id,
                    targetMinute = minute,
                )
            }
            ReminderType.WORKOUT -> {
                val session = workouts.day(profileId, today)
                if (SkipRules.workout(session != null, session?.done == true) != null) return null
                DueReminder(
                    profileId, type,
                    title = "$who${session!!.title}",
                    body = "About ${session.estimatedMinutes} min. Tap to start.",
                    sessionId = session.id,
                )
            }
            ReminderType.JOURNAL -> {
                val logged = journal.observeDay(profileId, today).first().isNotEmpty()
                if (SkipRules.journal(logged) != null) return null
                DueReminder(profileId, type, title = "${who}How was today?", body = "Tap a mood below, or open the app to add sleep, energy and a note.")
            }
            ReminderType.WEEKLY_REVIEW -> {
                val body = weekly.summary(profile, today) ?: return null
                DueReminder(profileId, type, title = "${who}Your week in review", body = body)
            }
        }
    }

    private fun litres(ml: Int): String = String.format(Locale.UK, "%.1f", (ml / 100.0).roundToInt() / 10.0)

    private companion object {
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
