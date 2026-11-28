package dev.krishnabuilds.fitness.domain.today

import dev.krishnabuilds.fitness.domain.plan.MealSlot
import java.time.LocalTime
import kotlin.math.roundToInt

/** The single most useful thing to do right now, shown as the hero card on Today. */
sealed interface NextUp {
    /** You're behind your water pace for this time of day. */
    data class Water(val behindMl: Int) : NextUp

    /** The next meal window, with the planned dish when there's a plan for today. */
    data class Meal(val slot: MealSlot, val at: LocalTime, val planned: PlannedMeal? = null) : NextUp

    /** Evening and nothing logged yet today. */
    data object Journal : NextUp

    /** Late at night: everything done, go to bed. */
    data object WindDown : NextUp
}

/** Today's planned meal, as much of it as Today needs. */
data class PlannedMeal(
    val id: Long,
    val slot: MealSlot,
    val name: String,
    val kcal: Int,
    val proteinG: Int,
    val eaten: Boolean,
    /** Its own time (a nutritionist plan's section); null uses the default meal times. */
    val at: LocalTime? = null,
    /** Shown instead of the slot name, e.g. "Evening snacks". */
    val title: String? = null,
)

object NextUpRules {
    val DAY_START: LocalTime = LocalTime.of(7, 0)
    val DAY_END: LocalTime = LocalTime.of(22, 0)
    val JOURNAL_FROM: LocalTime = LocalTime.of(19, 30)
    const val WATER_BEHIND_THRESHOLD_ML = 500

    private val breakfast = MealSlot.BREAKFAST to LocalTime.of(8, 0)
    private val morningSnack = MealSlot.SNACK to LocalTime.of(11, 0)
    private val lunch = MealSlot.LUNCH to LocalTime.of(13, 0)
    private val eveningSnack = MealSlot.SNACK to LocalTime.of(16, 30)
    private val dinner = MealSlot.DINNER to LocalTime.of(20, 0)
    private val lateSnack = MealSlot.SNACK to LocalTime.of(21, 30)

    /** Default meal times for a number of meals; reminders (phase 4) make these editable. */
    fun mealTimes(mealsPerDay: Int): List<Pair<MealSlot, LocalTime>> = when {
        mealsPerDay <= 3 -> listOf(breakfast, lunch, dinner)
        mealsPerDay == 4 -> listOf(breakfast, lunch, eveningSnack, dinner)
        mealsPerDay == 5 -> listOf(breakfast, morningSnack, lunch, eveningSnack, dinner)
        else -> listOf(breakfast, morningSnack, lunch, eveningSnack, dinner, lateSnack)
    }

    /** How much water you'd ideally have had by [now], spread evenly over the waking day. */
    fun expectedWaterBy(now: LocalTime, targetMl: Int): Int {
        if (!now.isAfter(DAY_START)) return 0
        if (!now.isBefore(DAY_END)) return targetMl
        val fraction = (now.toSecondOfDay() - DAY_START.toSecondOfDay()).toDouble() /
            (DAY_END.toSecondOfDay() - DAY_START.toSecondOfDay())
        return (targetMl * fraction).roundToInt()
    }

    /** Pairs each meal time with the plan's meal for that slot (the 2nd SNACK time with
     *  the 2nd snack, and so on). */
    fun schedule(mealsPerDay: Int, planned: List<PlannedMeal>): List<Triple<MealSlot, LocalTime, PlannedMeal?>> {
        if (planned.isNotEmpty() && planned.all { it.at != null }) {
            return planned.sortedBy { it.at }.map { Triple(it.slot, it.at!!, it) }
        }
        val bySlot = planned.groupBy { it.slot }
        val seen = mutableMapOf<MealSlot, Int>()
        // A plan can hold more meals than the profile's setting when the person asked
        // for an extra one (e.g. "add a whey shake in the evening").
        return mealTimes(maxOf(mealsPerDay, planned.size)).map { (slot, at) ->
            val k = seen.merge(slot, 1, Int::plus)!! - 1
            Triple(slot, at, bySlot[slot]?.getOrNull(k))
        }
    }

    fun compute(
        now: LocalTime,
        waterMl: Int,
        waterTargetMl: Int,
        journaledToday: Boolean,
        mealsPerDay: Int = 4,
        planned: List<PlannedMeal> = emptyList(),
    ): NextUp {
        val behind = expectedWaterBy(now, waterTargetMl) - waterMl
        if (behind >= WATER_BEHIND_THRESHOLD_ML && now.isBefore(DAY_END)) return NextUp.Water(behind)
        if (!now.isBefore(JOURNAL_FROM) && !journaledToday) return NextUp.Journal
        // Show a meal until 45 minutes after its time, then move on to the next one.
        // Meals already marked eaten are skipped.
        val next = schedule(mealsPerDay, planned).firstOrNull { (_, at, meal) -> now.isBefore(at.plusMinutes(45)) && meal?.eaten != true }
        return next?.let { NextUp.Meal(it.first, it.second, it.third) } ?: NextUp.WindDown
    }
}
