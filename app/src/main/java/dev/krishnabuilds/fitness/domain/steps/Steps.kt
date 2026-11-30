package dev.krishnabuilds.fitness.domain.steps

import java.time.LocalDate
import kotlin.math.roundToLong

/**
 * What Today shows: steps so far today, the average of the seven days before it, and
 * the last seven days ending today (oldest first) for the bar chart.
 */
data class StepsSummary(val today: Long, val weekAverage: Long?, val lastSevenDays: List<DaySteps> = emptyList())

data class DaySteps(val day: LocalDate, val steps: Long)

/** An average over the days that had any steps at all. */
data class StepsAverage(val perDay: Long, val days: Int)

object Steps {
    /** Fewer days than this with steps, and an average says more about a forgotten phone than about the person. */
    const val MIN_DAYS = 4

    /**
     * The average over [from]..[to] (both included). Days with no steps are left out:
     * they mean no phone or watch was counting, not that the person stayed still.
     */
    fun average(daily: Map<LocalDate, Long>, from: LocalDate, to: LocalDate): StepsAverage? {
        val counted = daily.filter { (day, n) -> n > 0 && !day.isBefore(from) && !day.isAfter(to) }.values
        if (counted.size < MIN_DAYS) return null
        return StepsAverage((counted.sum().toDouble() / counted.size).roundToLong(), counted.size)
    }

    /** Today so far, and the seven full days before it. Today isn't averaged in: it isn't over yet. */
    fun summary(today: LocalDate, daily: Map<LocalDate, Long>): StepsSummary = StepsSummary(
        today = daily[today] ?: 0,
        weekAverage = average(daily, today.minusDays(7), today.minusDays(1))?.perDay,
        lastSevenDays = (6L downTo 0L).map { back -> today.minusDays(back).let { DaySteps(it, daily[it] ?: 0) } },
    )
}
