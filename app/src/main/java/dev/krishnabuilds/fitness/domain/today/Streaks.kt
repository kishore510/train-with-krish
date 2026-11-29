package dev.krishnabuilds.fitness.domain.today

object Streaks {
    /**
     * Consecutive active days ending today. If today has no activity yet the streak
     * still counts up to yesterday, so it doesn't look broken first thing in the
     * morning. [activeDays] and [today] are epoch days.
     */
    fun current(activeDays: Set<Long>, today: Long): Int {
        var day = if (today in activeDays) today else today - 1
        var count = 0
        while (day in activeDays) {
            count++
            day--
        }
        return count
    }

    /** The longest run of consecutive days in [activeDays] (epoch days). */
    fun best(activeDays: Set<Long>): Int {
        var best = 0
        for (day in activeDays) {
            if (day - 1 in activeDays) continue
            var length = 0
            while (day + length in activeDays) length++
            if (length > best) best = length
        }
        return best
    }
}
