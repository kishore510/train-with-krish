package dev.krishnabuilds.fitness.domain.plan

import dev.krishnabuilds.fitness.domain.exercise.Exercise
import dev.krishnabuilds.fitness.domain.profile.Equipment
import dev.krishnabuilds.fitness.domain.workout.LoggedSet
import dev.krishnabuilds.fitness.domain.workout.Progress
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * "Repeat last week, adjusted" for meals, done in code with no network: each day's
 * dishes move on 7 days, portions are scaled to today's calorie target, and every day
 * goes through the same validator as an AI plan (exclusions, Avoids, meal count,
 * cooking time, the day's calorie and protein range). Days that no longer pass, or
 * would need more than [MAX_SCALE] of scaling, are left for the AI to plan.
 */
object MealRepeat {

    /** Beyond ±15 % the dishes would change too much; plan the day afresh instead. */
    const val MAX_SCALE = 0.15
    /** Within ±3 % portions are left as they were. */
    const val NO_CHANGE = 0.03

    data class Result(
        val days: Map<LocalDate, MealDay>,
        /** New dates that need an AI plan, with why. */
        val toPlan: Map<LocalDate, List<Violation>>,
        /** Average portion change over the copied days, e.g. 1.06 = 6 % bigger. */
        val averageScale: Double,
    ) {
        val portionChangePct: Int get() = ((averageScale - 1) * 100).roundToInt()
    }

    /** [source] is last week's meals by date, starting at [sourceStart]; the copy starts at [newStart]. */
    fun repeat(source: Map<LocalDate, List<Meal>>, sourceStart: LocalDate, newStart: LocalDate, rules: MealRules, days: Int = 7): Result {
        val kept = linkedMapOf<LocalDate, MealDay>()
        val toPlan = linkedMapOf<LocalDate, List<Violation>>()
        val scales = mutableListOf<Double>()
        for (i in 0 until days) {
            val date = newStart.plusDays(i.toLong())
            val meals = source[sourceStart.plusDays(i.toLong())].orEmpty()
            if (meals.isEmpty()) {
                toPlan[date] = listOf(Violation("day $date", "had no meals last week"))
                continue
            }
            val factor = rules.dailyKcal.toDouble() / meals.sumOf { it.kcal }.coerceAtLeast(1)
            if (abs(factor - 1) > MAX_SCALE) {
                toPlan[date] = listOf(Violation("day $date", "portions would change by ${((factor - 1) * 100).roundToInt()} %"))
                continue
            }
            val scaled = if (abs(factor - 1) < NO_CHANGE) meals else meals.map { scale(it, factor) }
            when (val v = MealPlanValidator.validateDay(MealDay(date.toString(), scaled), date, rules)) {
                is Validated.Valid -> { kept[date] = v.value; scales += if (scaled === meals) 1.0 else factor }
                is Validated.Invalid -> toPlan[date] = v.violations
            }
        }
        return Result(kept, toPlan, if (scales.isEmpty()) 1.0 else scales.average())
    }

    /** One dish at [factor] times the portion: amounts, calories and macros together. */
    fun scale(meal: Meal, factor: Double): Meal = meal.copy(
        kcal = (meal.kcal * factor).roundToInt(),
        proteinG = round1(meal.proteinG * factor),
        carbsG = round1(meal.carbsG * factor),
        fatG = round1(meal.fatG * factor),
        fiberG = meal.fiberG?.let { round1(it * factor) },
        ingredients = meal.ingredients.map { it.copy(quantity = roundQuantity(it.quantity * factor, it.unit)) },
    )

    /** Kitchen-friendly amounts: grams to 5 (1 under 20), pieces to a half, spoons and cups to a quarter. */
    fun roundQuantity(q: Double, unit: QuantityUnit): Double = when (unit) {
        QuantityUnit.G, QuantityUnit.ML -> if (q >= 20) (q / 5).roundToInt() * 5.0 else q.roundToInt().coerceAtLeast(1).toDouble()
        QuantityUnit.PIECE -> ((q * 2).roundToInt() / 2.0).coerceAtLeast(0.5)
        QuantityUnit.TBSP, QuantityUnit.TSP, QuantityUnit.CUP -> ((q * 4).roundToInt() / 4.0).coerceAtLeast(0.25)
    }

    private fun round1(x: Double) = (x * 10).roundToInt() / 10.0
}

/**
 * "Repeat last week" for workouts: the same sessions on the same weekdays, checked
 * against today's equipment, protected areas, days and minutes, with each main move
 * progressed from what was logged (double progression):
 *  - every set reached the top of the rep range, not too hard → a little more weight,
 *    or 2 more reps for bodyweight moves; holds get 5 s longer;
 *  - any set short of the bottom of the range → stay at that weight;
 *  - otherwise, or not logged → unchanged.
 */
object WorkoutRepeat {

    const val NOTE_PREFIX = "Last week:"
    const val EASY_ENOUGH_RPE = 8
    const val HOLD_STEP_SEC = 5
    const val REP_STEP = 2
    /** In every note that raises a target, so they can be counted. */
    private const val PROGRESSED_MARK = ", so try"

    data class Result(
        val sessions: Map<LocalDate, WorkoutSession>,
        /** Main moves given a harder target. */
        val progressed: Int,
        /** Non-empty when the week can't be repeated as it was; plan afresh instead. */
        val problems: List<Violation>,
    ) {
        val ok: Boolean get() = problems.isEmpty()
    }

    fun repeat(
        source: Map<LocalDate, WorkoutSession>,
        sourceStart: LocalDate,
        newStart: LocalDate,
        rules: WorkoutRules,
        logs: List<LoggedSet>,
    ): Result {
        val problems = mutableListOf<Violation>()
        if (source.size != rules.sessionsPerWeek) {
            problems += Violation("sessions", "last week had ${source.size} sessions, the profile now wants ${rules.sessionsPerWeek}")
        }
        var progressed = 0
        val out = linkedMapOf<LocalDate, WorkoutSession>()
        for ((date, session) in source.toSortedMap()) {
            val offset = ChronoUnit.DAYS.between(sourceStart, date)
            if (offset !in 0..6) continue
            val newDate = newStart.plusDays(offset)
            val dayLogs = logs.filter { it.day == date }
            val main = session.main.map { item ->
                val next = progress(item, dayLogs.filter { it.exerciseId == item.exerciseId }, rules.library[item.exerciseId])
                if (next.notes.contains(PROGRESSED_MARK)) progressed++
                next
            }
            val copy = session.copy(date = newDate.toString(), main = main)
            when (val v = WorkoutPlanValidator.validateSession(copy, rules)) {
                is Validated.Valid -> out[newDate] = v.value
                is Validated.Invalid -> problems += v.violations.map { it.copy(path = "$newDate ${it.path}") }
            }
        }
        return Result(out, progressed, problems)
    }

    /** One main move's target for next week, from the sets logged for it last week. */
    fun progress(item: ExerciseItem, sets: List<LoggedSet>, exercise: Exercise?): ExerciseItem {
        val base = if (item.notes.startsWith(NOTE_PREFIX)) item.copy(notes = "") else item
        if (sets.isEmpty()) return base
        item.durationSec?.let { target ->
            val all = sets.size >= item.sets && sets.all { (it.durationSec ?: 0) >= target }
            if (!all) return base
            val next = (target + HOLD_STEP_SEC).coerceAtMost(WorkoutPlanValidator.DURATION_SEC.last)
            return base.copy(durationSec = next, notes = "$NOTE_PREFIX held ${target} s on every set, so try $next s.")
        }
        val range = parseReps(item.reps ?: return base) ?: return base
        val reps = sets.mapNotNull { it.reps }
        if (reps.isEmpty()) return base
        val weight = sets.mapNotNull { it.weightKg }.filter { it > 0 }.maxOrNull()
        val easy = sets.all { (it.rpe ?: 0) <= maxOf(item.targetRpe ?: EASY_ENOUGH_RPE, EASY_ENOUGH_RPE) }
        val hitTop = sets.size >= item.sets && reps.size == sets.size && reps.all { it >= range.top } && easy
        return when {
            hitTop && weight != null -> {
                val next = weight + step(weight, exercise)
                base.copy(notes = "$NOTE_PREFIX ${range.top} reps on every set at ${Progress.fmt(weight)} kg, so try ${Progress.fmt(next)} kg.")
            }
            hitTop -> {
                val bumped = range.bumped(REP_STEP) ?: return base
                base.copy(reps = bumped, notes = "$NOTE_PREFIX every rep done, so try $REP_STEP more each set.")
            }
            reps.any { it < range.bottom } && weight != null ->
                base.copy(notes = "$NOTE_PREFIX stay at ${Progress.fmt(weight)} kg until every set reaches ${range.bottom}–${range.top} reps.")
            else -> base
        }
    }

    /** Barbells and machines go up 2.5 kg; dumbbells and kettlebells 2 kg (1 kg when light). */
    fun step(weight: Double, exercise: Exercise?): Double {
        val eq = exercise?.equipment.orEmpty()
        return when {
            Equipment.BARBELL in eq || Equipment.FULL_GYM in eq -> 2.5
            weight < 10 -> 1.0
            else -> 2.0
        }
    }

    data class RepRange(val bottom: Int, val top: Int, val perSide: Boolean) {
        fun bumped(by: Int): String? {
            val b = bottom + by
            val t = top + by
            if (t > 99) return null
            val core = if (b == t) "$t" else "$b-$t"
            return if (perSide) "$core/side" else core
        }
    }

    fun parseReps(reps: String): RepRange? {
        val m = Regex("""^(\d{1,2})(?:-(\d{1,2}))?(/side)?$""").matchEntire(reps) ?: return null
        val a = m.groupValues[1].toInt()
        val b = m.groupValues[2].toIntOrNull() ?: a
        return RepRange(minOf(a, b), maxOf(a, b), m.groupValues[3].isNotEmpty())
    }

}
