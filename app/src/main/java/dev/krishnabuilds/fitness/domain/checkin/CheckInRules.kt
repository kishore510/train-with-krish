package dev.krishnabuilds.fitness.domain.checkin

import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.progress.Summary
import dev.krishnabuilds.fitness.domain.progress.TrendPoint
import dev.krishnabuilds.fitness.domain.progress.WeightTrend
import kotlinx.serialization.Serializable
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.roundToInt

/** What the rules decided for the week. Each comes with its own plain-language reason. */
enum class Decision {
    /** Under a week of weigh-ins: nothing to judge yet. */
    NOT_ENOUGH_DATA,
    /** Fewer than [CheckInRules.ADHERENCE_MIN_PCT] % of the plan followed: the numbers aren't the problem. */
    LOW_ADHERENCE,
    ON_TRACK,
    CUT,
    ADD,
    /** A cut was due, but the target is already at the safe minimum. */
    AT_SAFE_MINIMUM,
}

/** Everything the check-in looked at and decided, kept with the check-in so it reads the same later. */
@Serializable
data class CheckInFacts(
    /** Monday of the week reviewed, ISO date. */
    val weekStart: String,
    val goal: Goal,
    val weightKg: Double,
    /** Trend change per week over the last [trendDays] days, or null when there's too little data. */
    val kgPerWeek: Double? = null,
    val trendDays: Long = 0,
    /** Days with a weigh-in in the last two weeks. */
    val weighIns: Int,
    val days: Int,
    val workoutsDone: Int,
    val workoutsDue: Int,
    val kcalOnTargetDays: Int,
    val planDays: Int,
    val waterDaysMet: Int,
    val avgMood: Double? = null,
    val avgEnergy: Double? = null,
    val avgSleepHours: Double? = null,
    /** Mean of the meal and workout adherence that exist, 0–100; null when neither does. */
    val adherencePct: Int? = null,
    val decision: Decision,
    val kcalBefore: Int,
    val kcalAfter: Int,
    /** True when a nutritionist's plan sets the calories: the change is shown but never applied. */
    val advisoryOnly: Boolean = false,
) {
    val kcalChange: Int get() = kcalAfter - kcalBefore
    val weekStartDate: LocalDate get() = LocalDate.parse(weekStart)

    /** Weekly change as a percentage of body weight (negative is a loss). */
    val pctPerWeek: Double? get() = kgPerWeek?.let { it / weightKg * 100 }
}

/** What the rules need, gathered from the database by the caller. */
data class CheckInInput(
    val weekStart: LocalDate,
    val goal: Goal,
    val weightKg: Double,
    val bmr: Int,
    val tdee: Int,
    /** The calorie target in force now (with any earlier check-in change). */
    val kcalTarget: Int,
    val nutritionistSetsKcal: Boolean,
    /** Every weight reading's trend point, oldest first. */
    val trend: List<TrendPoint>,
    /** The reviewed week's adherence (Monday to Sunday). */
    val week: Summary,
)

/**
 * The weekly check-in's numbers, decided in code. The model may explain them but never
 * chooses them. Rates are in % of body weight per week, from the smoothed trend over
 * the two weeks up to the end of the reviewed week; "flat for two weeks" needs readings
 * that span at least [TWO_WEEKS_SPAN] days.
 *
 * Every new target stays at or above both safe floors: BMR × 1.1, and a deficit no
 * bigger than a loss of [MAX_LOSS_PCT] % of body weight a week would need.
 */
object CheckInRules {
    const val ADHERENCE_MIN_PCT = 80
    const val MAX_LOSS_PCT = 0.75
    const val TWO_WEEKS_SPAN = 13L
    const val KCAL_PER_KG = 7700.0
    const val MAX_ABOVE_TDEE = 500

    fun decide(input: CheckInInput): CheckInFacts {
        val weekEnd = input.weekStart.plusDays(6)
        val upToWeekEnd = input.trend.filter { !it.day.isAfter(weekEnd) }
        val change = WeightTrend.change(upToWeekEnd, weekEnd, 14)
        val kgPerWeek = change?.let { it.kg / it.overDays * 7 }
        val pct = kgPerWeek?.let { it / input.weightKg * 100 }
        val span = change?.overDays ?: 0
        val adherence = adherencePct(input.week)
        val weighIns = upToWeekEnd.count { !it.day.isBefore(weekEnd.minusDays(13)) }

        val (decision, wanted) = rule(input.goal, pct, span, adherence)
        val (floor, ceiling) = bounds(input)
        val kcal = input.kcalTarget
        val (finalDecision, after) = when {
            // Already below a safe floor (weight dropped, or an old target): raise it, whatever else.
            kcal < floor -> Decision.ADD to floor
            wanted < 0 && kcal + wanted < floor -> if (kcal > floor) Decision.CUT to floor else Decision.AT_SAFE_MINIMUM to kcal
            wanted > 0 && kcal + wanted > ceiling -> if (kcal < ceiling) Decision.ADD to ceiling else Decision.ON_TRACK to kcal
            else -> decision to kcal + wanted
        }
        val w = input.week
        return CheckInFacts(
            weekStart = input.weekStart.toString(),
            goal = input.goal,
            weightKg = input.weightKg,
            kgPerWeek = kgPerWeek,
            trendDays = span,
            weighIns = weighIns,
            days = w.days,
            workoutsDone = w.workoutsDone,
            workoutsDue = w.workoutsDue,
            kcalOnTargetDays = w.kcalOnTargetDays,
            planDays = w.planDays,
            waterDaysMet = w.waterDaysMet,
            avgMood = w.avgMood,
            avgEnergy = w.avgEnergy,
            avgSleepHours = w.avgSleepHours,
            adherencePct = adherence,
            decision = finalDecision,
            kcalBefore = kcal,
            kcalAfter = after,
            advisoryOnly = input.nutritionistSetsKcal,
        )
    }

    /** The change the goal calls for, before the safety bounds. */
    private fun rule(goal: Goal, pct: Double?, span: Long, adherence: Int?): Pair<Decision, Int> {
        if (pct == null) return Decision.NOT_ENOUGH_DATA to 0
        val twoWeeks = span >= TWO_WEEKS_SPAN
        val followed = adherence != null && adherence >= ADHERENCE_MIN_PCT
        return when (goal) {
            Goal.LOSE_FAT -> when {
                // Too fast is a safety issue, so it doesn't wait for adherence or two weeks.
                pct < -MAX_LOSS_PCT -> Decision.ADD to 150
                !followed -> Decision.LOW_ADHERENCE to 0
                twoWeeks && pct > 0.1 -> Decision.CUT to -150
                twoWeeks && pct > -0.1 -> Decision.CUT to -100
                else -> Decision.ON_TRACK to 0
            }
            Goal.BUILD_MUSCLE -> when {
                pct > 0.5 -> Decision.CUT to -100
                !followed -> Decision.LOW_ADHERENCE to 0
                twoWeeks && pct < -0.1 -> Decision.ADD to 150
                twoWeeks && pct < 0.1 -> Decision.ADD to 100
                else -> Decision.ON_TRACK to 0
            }
            Goal.MAINTAIN -> when {
                !followed -> Decision.LOW_ADHERENCE to 0
                twoWeeks && pct < -0.25 -> Decision.ADD to 100
                twoWeeks && pct > 0.25 -> Decision.CUT to -100
                else -> Decision.ON_TRACK to 0
            }
        }
    }

    /** The lowest and highest daily target allowed, rounded to 10 kcal inwards. */
    fun bounds(input: CheckInInput): Pair<Int, Int> {
        val bmrFloor = input.bmr * 1.1
        val maxDeficit = input.weightKg * MAX_LOSS_PCT / 100 * KCAL_PER_KG / 7
        // The epsilon keeps float noise (1700 × 1.1 = 1870.0000000000002) from adding 10 kcal.
        val floor = ceil(maxOf(bmrFloor, input.tdee - maxDeficit) / 10 - 1e-9).toInt() * 10
        val ceiling = maxOf(floor, (input.tdee + MAX_ABOVE_TDEE) / 10 * 10)
        return floor to ceiling
    }

    /** Meals and workouts weigh the same; whichever wasn't planned is left out. */
    fun adherencePct(w: Summary): Int? {
        val parts = buildList {
            if (w.planDays > 0) add(w.kcalOnTargetDays.toDouble() / w.planDays)
            if (w.workoutsDue > 0) add(w.workoutsDone.toDouble() / w.workoutsDue)
        }
        return if (parts.isEmpty()) null else (parts.average() * 100).roundToInt()
    }
}
