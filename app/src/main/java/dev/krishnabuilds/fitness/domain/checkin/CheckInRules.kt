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
    // Added with the Sunday review; older stored check-ins read these as their defaults.
    /** Days with a meal plan (up to today) and, of those, days eaten protein reached 90 % of target. */
    val proteinOnTargetDays: Int = 0,
    val proteinPlanDays: Int = 0,
    val proteinTargetG: Int = 0,
    /** Main-block sets logged this week, and kg lifted (reps × weight) this week and the week before. */
    val setsDone: Int = 0,
    val volumeKg: Double = 0.0,
    val lastWeekVolumeKg: Double = 0.0,
    /** Moves with a heavier weight this week than ever before, by name. */
    val personalBests: List<String> = emptyList(),
    /** Waist change over about two weeks up to the end of the week (negative is smaller). */
    val waistChangeCm: Double? = null,
    val waistChangeDays: Long = 0,
    /** Weight flat or up but waist down: losing fat while keeping or building muscle, so no cut. */
    val recomposition: Boolean = false,
    /** The week ended just before or at the start of a period: a cut for a weight rise is held, as it's likely water. */
    val waterHold: Boolean = false,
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
    /** Waist change over about two weeks up to the week's end, if measured. */
    val waistChangeCm: Double? = null,
    /** From cycle tracking: the week ended where water retention is likely. */
    val waterRetentionLikely: Boolean = false,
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
    /** Waist down by at least this much over two weeks counts as real change. */
    const val RECOMP_WAIST_CM = 1.0

    fun decide(input: CheckInInput): CheckInFacts {
        val weekEnd = input.weekStart.plusDays(6)
        val upToWeekEnd = input.trend.filter { !it.day.isAfter(weekEnd) }
        val change = WeightTrend.change(upToWeekEnd, weekEnd, 14)
        val kgPerWeek = change?.let { it.kg / it.overDays * 7 }
        val pct = kgPerWeek?.let { it / input.weightKg * 100 }
        val span = change?.overDays ?: 0
        val adherence = adherencePct(input.week)
        val weighIns = upToWeekEnd.count { !it.day.isBefore(weekEnd.minusDays(13)) }

        val (ruled, ruledChange) = rule(input.goal, pct, span, adherence)
        // A cut for a stall on fat loss waits when the waist is clearly shrinking: the
        // scales hide fat lost while muscle is gained, and cutting then costs muscle.
        val recomposition = input.goal == Goal.LOSE_FAT && ruled == Decision.CUT && ruledChange < 0 &&
            (input.waistChangeCm ?: 0.0) <= -RECOMP_WAIST_CM
        // Before a period the scales often read 0.5–2 kg high from water; a cut then would
        // chase water, so it waits a week. Only cuts are held, never a raise.
        val waterHold = !recomposition && input.waterRetentionLikely && ruled == Decision.CUT && ruledChange < 0 && input.goal != Goal.BUILD_MUSCLE
        val (decision, wanted) = if (recomposition || waterHold) Decision.ON_TRACK to 0 else ruled to ruledChange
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
            waistChangeCm = input.waistChangeCm,
            recomposition = recomposition && finalDecision == Decision.ON_TRACK,
            waterHold = waterHold && finalDecision == Decision.ON_TRACK,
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
