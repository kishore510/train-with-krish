package dev.krishnabuilds.fitness.domain.reminders

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

enum class ReminderType(val label: String) {
    WATER("Water"),
    MEAL("Meals"),
    WORKOUT("Workout"),
    JOURNAL("Journal"),
    /** Sunday evening: the week's review is ready. The only one on by default. */
    WEEKLY_REVIEW("Weekly review"),
}

/** Days a reminder runs on, as a bit set: bit 0 is Monday … bit 6 is Sunday. */
object WeekDays {
    const val ALL = 0b111_1111

    fun has(mask: Int, day: DayOfWeek): Boolean = mask and bit(day) != 0
    fun toggle(mask: Int, day: DayOfWeek): Int = mask xor bit(day)
    fun bit(day: DayOfWeek): Int = 1 shl (day.value - 1)
}

/** No reminders between [start] and [end]. The span may run past midnight
 *  (22:00–07:00). Equal times mean no quiet hours. */
data class QuietHours(val enabled: Boolean = true, val start: LocalTime = LocalTime.of(22, 0), val end: LocalTime = LocalTime.of(7, 0)) {
    fun contains(t: LocalTime): Boolean {
        if (!enabled || start == end) return false
        return if (start < end) !t.isBefore(start) && t.isBefore(end) else !t.isBefore(start) || t.isBefore(end)
    }
}

/** What a reminder is set to. Times are minutes after midnight. */
data class ReminderConfig(
    val type: ReminderType,
    val enabled: Boolean,
    /** WATER: first nudge. WORKOUT, JOURNAL: the time. MEAL: unused (meal times come from the plan). */
    val atMinute: Int,
    /** WATER: last nudge. */
    val untilMinute: Int,
    /** WATER: minutes between nudges. */
    val everyMinutes: Int,
    /** MEAL: minutes before each meal. */
    val leadMinutes: Int,
    val days: Int = WeekDays.ALL,
) {
    val at: LocalTime get() = minuteToTime(atMinute)
    val until: LocalTime get() = minuteToTime(untilMinute)

    companion object {
        fun default(type: ReminderType) = when (type) {
            ReminderType.WATER -> ReminderConfig(type, false, atMinute = 9 * 60, untilMinute = 20 * 60, everyMinutes = 90, leadMinutes = 0)
            ReminderType.MEAL -> ReminderConfig(type, false, atMinute = 0, untilMinute = 0, everyMinutes = 0, leadMinutes = 10)
            ReminderType.WORKOUT -> ReminderConfig(type, false, atMinute = 18 * 60, untilMinute = 0, everyMinutes = 0, leadMinutes = 0)
            ReminderType.JOURNAL -> ReminderConfig(type, false, atMinute = 21 * 60, untilMinute = 0, everyMinutes = 0, leadMinutes = 0)
            ReminderType.WEEKLY_REVIEW -> ReminderConfig(
                type, true, atMinute = 19 * 60, untilMinute = 0, everyMinutes = 0, leadMinutes = 0, days = WeekDays.bit(DayOfWeek.SUNDAY),
            )
        }

        val WATER_INTERVALS = listOf(60, 90, 120, 180)
        val MEAL_LEADS = listOf(0, 10, 15, 30)
    }
}

fun minuteToTime(minute: Int): LocalTime = LocalTime.of((minute / 60).coerceIn(0, 23), minute % 60)
fun LocalTime.minuteOfDay(): Int = hour * 60 + minute

/** When reminders should fire. Pure, so it runs as plain JVM tests. */
object ReminderTimes {
    /** How many days ahead to look for the next reminder. */
    const val LOOKAHEAD_DAYS = 8L

    /** Water nudges for one day: from [ReminderConfig.at] to [ReminderConfig.until], every [ReminderConfig.everyMinutes]. */
    fun waterSlots(cfg: ReminderConfig): List<LocalTime> {
        val step = cfg.everyMinutes.coerceAtLeast(15)
        if (cfg.untilMinute < cfg.atMinute) return listOf(cfg.at)
        return (cfg.atMinute..cfg.untilMinute step step).map(::minuteToTime)
    }

    /**
     * The first reminder strictly after [now]: on a day the config runs on, outside
     * quiet hours. [slotsOn] gives the candidate times for a date (for meals and
     * workouts these depend on that day's plan). Null when nothing fits within
     * [LOOKAHEAD_DAYS], for example when every day is switched off.
     */
    fun next(now: LocalDateTime, cfg: ReminderConfig, quiet: QuietHours, slotsOn: (LocalDate) -> List<LocalTime>): LocalDateTime? {
        if (!cfg.enabled || cfg.days and WeekDays.ALL == 0) return null
        for (offset in 0..LOOKAHEAD_DAYS) {
            val date = now.toLocalDate().plusDays(offset)
            if (!WeekDays.has(cfg.days, date.dayOfWeek)) continue
            val hit = slotsOn(date).sorted().map { date.atTime(it) }.firstOrNull { it.isAfter(now) && !quiet.contains(it.toLocalTime()) }
            if (hit != null) return hit
        }
        return null
    }

    /** A meal reminder [lead] minutes before each meal time. A meal just after
     *  midnight keeps its reminder on the same day (never the day before). */
    fun mealSlots(mealTimes: List<LocalTime>, leadMinutes: Int): List<LocalTime> =
        mealTimes.map { minuteToTime((it.minuteOfDay() - leadMinutes).coerceAtLeast(0)) }
}

/** Whether a due reminder is still worth showing. Each returns the reason it was
 *  skipped, or null to show it. */
object SkipRules {
    /** A water nudge waits if a drink was logged this recently. */
    val WATER_RECENT: Duration = Duration.ofMinutes(45)

    fun water(now: Instant, lastLoggedAt: Instant?, totalTodayMl: Int, targetMl: Int): String? = when {
        targetMl > 0 && totalTodayMl >= targetMl -> "target met"
        lastLoggedAt != null && Duration.between(lastLoggedAt, now) < WATER_RECENT -> "logged recently"
        else -> null
    }

    fun meal(eaten: Boolean): String? = if (eaten) "already eaten" else null

    /** No session that day means a rest day (or no plan). */
    fun workout(hasSession: Boolean, completed: Boolean): String? = when {
        !hasSession -> "rest day"
        completed -> "already done"
        else -> null
    }

    fun journal(loggedToday: Boolean): String? = if (loggedToday) "already logged" else null

    /** No review before a profile has a full week behind it, and none once it's been done. */
    fun weeklyReview(profileHasWeek: Boolean, alreadyDecided: Boolean): String? = when {
        !profileHasWeek -> "profile too new"
        alreadyDecided -> "already reviewed"
        else -> null
    }
}
