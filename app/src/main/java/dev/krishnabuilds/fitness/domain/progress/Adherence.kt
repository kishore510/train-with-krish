package dev.krishnabuilds.fitness.domain.progress

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/** What a journal entry recorded, without the database around it. */
data class Reading(val day: LocalDate, val mood: Int? = null, val energy: Int? = null, val sleepHours: Double? = null)

/** A day's meals: how many were planned, how many ticked as eaten, and their kcal. */
data class MealTally(val planned: Int, val eaten: Int, val kcalEaten: Int)

enum class WorkoutMark { NONE, DONE, MISSED, UPCOMING }

/** One cell column of the adherence grid. */
data class DayMarks(
    val day: LocalDate,
    val workout: WorkoutMark,
    /** Null when the day had no meal plan. */
    val meals: MealTally?,
    val kcalOnTarget: Boolean?,
    val waterMl: Int,
    val waterMet: Boolean,
    /** Mean mood that day (1–5), null when none was logged. */
    val mood: Double?,
    val energy: Double?,
    val sleepHours: Double?,
    val future: Boolean,
    /** Water drunk as a share of the target, 0–1. */
    val waterFraction: Float = 0f,
)

/** The stat tiles above the grid, over the days that have happened. */
data class Summary(
    val days: Int,
    val waterDaysMet: Int,
    val avgSleepHours: Double?,
    /** Days whose eaten kcal was within ±[Adherence.KCAL_TOLERANCE] of the target, of the days with a plan. */
    val kcalOnTargetDays: Int,
    val planDays: Int,
    val workoutsDone: Int,
    /** Sessions done plus sessions missed; today's session counts only once it's done. */
    val workoutsDue: Int,
    val avgMood: Double?,
    val avgEnergy: Double?,
)

/** A per-day value for the small trend charts. */
data class DailyValue(val day: LocalDate, val value: Double)

object Adherence {
    const val KCAL_TOLERANCE = 0.10

    fun days(
        from: LocalDate,
        to: LocalDate,
        today: LocalDate,
        meals: Map<LocalDate, MealTally>,
        waterMl: Map<LocalDate, Int>,
        /** Day → whether that day's session is completed. Days without a session are rest days. */
        sessions: Map<LocalDate, Boolean>,
        readings: List<Reading>,
        kcalTarget: Int,
        waterTargetMl: Int,
    ): List<DayMarks> {
        val byDay = readings.groupBy { it.day }
        return generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.map { day ->
            val future = day.isAfter(today)
            val done = sessions[day]
            val workout = when {
                done == null -> WorkoutMark.NONE
                done -> WorkoutMark.DONE
                day.isBefore(today) -> WorkoutMark.MISSED
                else -> WorkoutMark.UPCOMING
            }
            val tally = meals[day]?.takeIf { it.planned > 0 }
            val water = waterMl[day] ?: 0
            val rs = byDay[day].orEmpty()
            DayMarks(
                day = day,
                workout = workout,
                meals = tally,
                // Today isn't judged until it's over, unless it's already on target.
                kcalOnTarget = tally?.takeIf { !future }?.let { onTarget(it.kcalEaten, kcalTarget) }?.takeIf { it || day.isBefore(today) },
                waterMl = water,
                waterMet = waterTargetMl > 0 && water >= waterTargetMl,
                waterFraction = if (waterTargetMl > 0) (water / waterTargetMl.toFloat()).coerceIn(0f, 1f) else 0f,
                mood = rs.mapNotNull { it.mood }.averageOrNull(),
                energy = rs.mapNotNull { it.energy }.averageOrNull(),
                sleepHours = rs.mapNotNull { it.sleepHours }.lastOrNull(),
                future = future,
            )
        }.toList()
    }

    fun onTarget(kcal: Int, target: Int): Boolean = target > 0 && abs(kcal - target) <= target * KCAL_TOLERANCE

    fun summary(days: List<DayMarks>): Summary {
        val past = days.filter { !it.future }
        return Summary(
            days = past.size,
            waterDaysMet = past.count { it.waterMet },
            avgSleepHours = past.mapNotNull { it.sleepHours }.averageOrNull(),
            kcalOnTargetDays = past.count { it.kcalOnTarget == true },
            planDays = past.count { it.kcalOnTarget != null },
            workoutsDone = past.count { it.workout == WorkoutMark.DONE },
            workoutsDue = past.count { it.workout == WorkoutMark.DONE || it.workout == WorkoutMark.MISSED },
            avgMood = past.mapNotNull { it.mood }.averageOrNull(),
            avgEnergy = past.mapNotNull { it.energy }.averageOrNull(),
        )
    }

    /** Mean of each day's readings for one measure, oldest first, days without one left out. */
    fun daily(readings: List<Reading>, pick: (Reading) -> Number?): List<DailyValue> =
        readings.groupBy { it.day }.mapNotNull { (day, rs) ->
            rs.mapNotNull { pick(it)?.toDouble() }.averageOrNull()?.let { DailyValue(day, it) }
        }.sortedBy { it.day }

    /** Rounds a 1–5 mean to the emoji scale's index (0–4). */
    fun moodIndex(mood: Double): Int = (mood.roundToInt() - 1).coerceIn(0, 4)

    private fun <T : Number> List<T>.averageOrNull(): Double? = if (isEmpty()) null else sumOf { it.toDouble() } / size
}
