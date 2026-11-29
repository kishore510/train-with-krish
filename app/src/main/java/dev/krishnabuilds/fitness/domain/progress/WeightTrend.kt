package dev.krishnabuilds.fitness.domain.progress

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.pow

/** One logged weight. Several on a day collapse to the last one. */
data class WeightPoint(val day: LocalDate, val kg: Double)

/** A logged weight and the smoothed trend on that day. */
data class TrendPoint(val day: LocalDate, val kg: Double, val trendKg: Double)

/**
 * Weight trend as an exponential moving average, so a salty dinner or a glass of
 * water doesn't look like progress or a setback. Weights are rarely logged every day,
 * so the smoothing is per day: a gap of n days moves the trend as n daily steps of
 * [DAILY_ALPHA] would, towards the new reading.
 */
object WeightTrend {
    const val DAILY_ALPHA = 0.1

    /** [points] in any order; one result per day that has a weight, oldest first. */
    fun of(points: List<WeightPoint>): List<TrendPoint> {
        val daily = points.groupBy { it.day }.map { (day, ps) -> WeightPoint(day, ps.last().kg) }.sortedBy { it.day }
        if (daily.isEmpty()) return emptyList()
        var trend = daily.first().kg
        var last = daily.first().day
        return daily.map { p ->
            val gap = ChronoUnit.DAYS.between(last, p.day).coerceAtLeast(0)
            if (gap > 0) trend += (1 - (1 - DAILY_ALPHA).pow(gap.toDouble())) * (p.kg - trend)
            last = p.day
            TrendPoint(p.day, p.kg, trend)
        }
    }

    /**
     * How much the trend moved over the [days] before [today]: the latest trend minus
     * the trend as it stood on the cut-off day (or the first reading after it, if
     * logging started later). Null until the readings span at least [MIN_SPAN_DAYS],
     * because a change over two days is noise.
     */
    fun change(trend: List<TrendPoint>, today: LocalDate, days: Long): Change? {
        val latest = trend.lastOrNull() ?: return null
        val cutoff = today.minusDays(days)
        val start = trend.lastOrNull { !it.day.isAfter(cutoff) } ?: trend.first()
        val span = ChronoUnit.DAYS.between(start.day, latest.day)
        if (span < MIN_SPAN_DAYS) return null
        return Change(latest.trendKg - start.trendKg, span)
    }

    data class Change(val kg: Double, val overDays: Long)

    const val MIN_SPAN_DAYS = 7L
}
