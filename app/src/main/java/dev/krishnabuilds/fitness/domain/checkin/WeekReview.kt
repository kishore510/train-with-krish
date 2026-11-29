package dev.krishnabuilds.fitness.domain.checkin

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** One logged set, as the weekly numbers need it. */
data class SetRecord(val exerciseId: String, val day: LocalDate, val reps: Int?, val weightKg: Double?, val main: Boolean)

/** The extra numbers the Sunday review shows. Pure, so it runs as plain JVM tests. */
object WeekStats {
    /** Eaten protein counts as on target from this share of the target. */
    const val PROTEIN_ON_TARGET = 0.9

    /**
     * Days with a meal plan, up to [today], and how many of them reached 90 % of the
     * protein target from meals ticked as eaten.
     */
    fun proteinDays(plannedDays: Set<LocalDate>, eatenProteinG: Map<LocalDate, Double>, targetG: Int, today: LocalDate): Pair<Int, Int> {
        val days = plannedDays.filter { !it.isAfter(today) }
        if (targetG <= 0) return 0 to days.size
        return days.count { (eatenProteinG[it] ?: 0.0) >= targetG * PROTEIN_ON_TARGET } to days.size
    }

    /** kg lifted between [from] and [to]: reps × weight over main-block sets that have both. */
    fun volumeKg(sets: List<SetRecord>, from: LocalDate, to: LocalDate): Double =
        sets.filter { !it.day.isBefore(from) && !it.day.isAfter(to) && it.main }
            .sumOf { (it.reps ?: 0) * (it.weightKg ?: 0.0) }

    fun setsDone(sets: List<SetRecord>, from: LocalDate, to: LocalDate): Int =
        sets.count { !it.day.isBefore(from) && !it.day.isAfter(to) && it.main }

    /**
     * Exercise ids whose heaviest weight this week beats every earlier set of that move.
     * A move done for the first time isn't a personal best: there is nothing to beat.
     */
    fun personalBests(sets: List<SetRecord>, weekStart: LocalDate, weekEnd: LocalDate): List<String> {
        val (week, before) = sets.filter { !it.day.isAfter(weekEnd) && it.weightKg != null && it.weightKg > 0 }.partition { !it.day.isBefore(weekStart) }
        val bestBefore = before.groupBy { it.exerciseId }.mapValues { (_, s) -> s.maxOf { it.weightKg!! } }
        return week.groupBy { it.exerciseId }
            .filter { (id, s) -> bestBefore[id]?.let { prev -> s.maxOf { it.weightKg!! } > prev } == true }
            .keys.sorted()
    }

    /**
     * Waist change up to [weekEnd]: the newest reading within the last [RECENT_DAYS] days,
     * against the newest one at least [MIN_GAP_DAYS] days older (and no more than
     * [MAX_GAP_DAYS]). Null without such a pair. Returns the change and the days between.
     */
    fun waistChange(readings: List<Pair<LocalDate, Double>>, weekEnd: LocalDate): Pair<Double, Long>? {
        val upTo = readings.filter { !it.first.isAfter(weekEnd) }.sortedByDescending { it.first }
        val latest = upTo.firstOrNull()?.takeIf { ChronoUnit.DAYS.between(it.first, weekEnd) <= RECENT_DAYS } ?: return null
        val earlier = upTo.firstOrNull {
            val gap = ChronoUnit.DAYS.between(it.first, latest.first)
            gap in MIN_GAP_DAYS..MAX_GAP_DAYS
        } ?: return null
        val change = (latest.second - earlier.second) * 10
        return change.roundToInt() / 10.0 to ChronoUnit.DAYS.between(earlier.first, latest.first)
    }

    const val RECENT_DAYS = 10L
    const val MIN_GAP_DAYS = 10L
    const val MAX_GAP_DAYS = 35L
}

/** Where a focus item's button goes. */
enum class FocusAction(val label: String) {
    MEALS("Open meals"),
    WORKOUT("Open workouts"),
    REMINDERS("Reminders"),
    BODY("Measure"),
    JOURNAL("Log weight"),
}

data class Focus(val area: SuggestionArea, val title: String, val text: String, val action: FocusAction?) {
    /** The health guide that goes deeper, if there is one. */
    val guideId: String? get() = when {
        title.startsWith("More protein") -> "protein-vegetarian"
        area == SuggestionArea.SLEEP -> "sleep"
        title.startsWith("Weigh in") -> "scales"
        title.startsWith("Take your measurements") -> "measure"
        area == SuggestionArea.TRAINING -> "progressive-overload"
        title.startsWith("Keep it going") || title.startsWith("Stick closer") -> "habits"
        else -> null
    }
}

/**
 * Next week's focus: at most three changes, picked by rules from the week's facts,
 * weakest first. Each is specific and comes with a button where the app can help.
 */
object WeekFocus {
    const val MAX = 3

    fun of(f: CheckInFacts, measurementsDue: Boolean, waterRemindersOn: Boolean): List<Focus> {
        val picks = buildList {
            // Ordered by how much each matters for the goal.
            if (f.workoutsDue > 0 && f.workoutsDone < f.workoutsDue) {
                val missed = f.workoutsDue - f.workoutsDone
                add(
                    Focus(
                        SuggestionArea.TRAINING, "Get every workout in",
                        "You missed $missed of ${f.workoutsDue}. On a busy day, open the session and use \"Short on time?\" to fit it into 15–20 minutes instead of skipping.",
                        FocusAction.WORKOUT,
                    ),
                )
            }
            if (f.proteinPlanDays > 0 && f.proteinOnTargetDays * 10 < f.proteinPlanDays * 7) {
                add(
                    Focus(
                        SuggestionArea.MEALS, "More protein, earlier in the day",
                        "Protein reached ${f.proteinTargetG} g on ${f.proteinOnTargetDays} of ${f.proteinPlanDays} days. Breakfast is the easiest gap: curd, paneer, a dal or besan chilla, sprouts, or eggs if you eat them.",
                        FocusAction.MEALS,
                    ),
                )
            }
            if (f.planDays > 0 && f.kcalOnTargetDays * 10 < f.planDays * 7) {
                add(
                    Focus(
                        SuggestionArea.MEALS, "Stick closer to the plan",
                        "Calories were within 10 % on ${f.kcalOnTargetDays} of ${f.planDays} days. Tick meals as you eat them, and swap any meal you keep skipping for one you'll actually eat.",
                        FocusAction.MEALS,
                    ),
                )
            }
            if (f.weighIns < 3) {
                add(
                    Focus(
                        SuggestionArea.HABITS, "Weigh in three mornings",
                        "Only ${f.weighIns} weigh-ins in two weeks. Three or four mornings a week, after the toilet and before breakfast, keeps the trend honest.",
                        FocusAction.JOURNAL,
                    ),
                )
            }
            f.avgSleepHours?.let {
                if (it < 7) {
                    add(
                        Focus(
                            SuggestionArea.SLEEP, "Protect your sleep",
                            "You averaged ${"%.1f".format(Locale.ROOT, it)} h. Short sleep raises hunger and slows recovery. Aim for 7+: the same bedtime each night, and screens off 30 minutes before.",
                            null,
                        ),
                    )
                }
            }
            if (f.days > 0 && f.waterDaysMet * 2 < f.days) {
                add(
                    Focus(
                        SuggestionArea.WATER, "Drink more steadily",
                        "Water was on target on ${f.waterDaysMet} of ${f.days} days." +
                            if (waterRemindersOn) " Keep a bottle in sight and finish one before lunch." else " Water reminders can nudge you every 90 minutes.",
                        if (waterRemindersOn) null else FocusAction.REMINDERS,
                    ),
                )
            }
            if (measurementsDue) {
                add(
                    Focus(
                        SuggestionArea.HABITS, "Take your measurements",
                        "Your waist shows fat loss that the scales can miss. It takes two minutes with a tape.",
                        FocusAction.BODY,
                    ),
                )
            }
        }
        if (picks.isNotEmpty()) return picks.take(MAX)
        val praise = buildList {
            if (f.workoutsDue > 0) add("all ${f.workoutsDue} workouts")
            if (f.proteinPlanDays > 0) add("protein on ${f.proteinOnTargetDays} of ${f.proteinPlanDays} days")
            if (f.personalBests.isNotEmpty()) add("${f.personalBests.size} personal ${if (f.personalBests.size == 1) "best" else "bests"}")
        }
        return listOf(
            Focus(
                SuggestionArea.HABITS, "Keep it going",
                if (praise.isEmpty()) "Nothing stood out to fix. Same again next week." else "A strong week: ${praise.joinToString(", ")}. Same again next week.",
                null,
            ),
        )
    }
}

/** The one-line summary the Sunday notification shows. */
object WeekSummary {
    fun line(f: CheckInFacts): String {
        val parts = buildList {
            if (f.workoutsDue > 0) add("${f.workoutsDone}/${f.workoutsDue} workouts")
            if (f.proteinPlanDays > 0) add("protein ${f.proteinOnTargetDays}/${f.proteinPlanDays} days")
            f.kgPerWeek?.let { add("${FallbackAdvice.signed(it)} kg a week") }
            f.waistChangeCm?.let { if (kotlin.math.abs(it) >= 0.5) add("waist ${FallbackAdvice.signed(it).trimEnd('0').trimEnd('.')} cm") }
            if (f.personalBests.isNotEmpty()) add("${f.personalBests.size} personal ${if (f.personalBests.size == 1) "best" else "bests"}")
        }
        val head = if (parts.isEmpty()) "Your weekly review is ready." else parts.joinToString(" · ") + "."
        return "$head Tap for the full review and next week's focus."
    }
}
