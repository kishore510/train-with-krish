package dev.krishnabuilds.fitness.domain.progress

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class Pose(val label: String) { FRONT("Front"), SIDE("Side"), BACK("Back") }

/** Progress photos are taken as a set every [EVERY_DAYS] days. */
object PhotoSchedule {
    const val EVERY_DAYS = 14L

    /** Days until the next set is due: 0 or less means due now. Null when none was ever taken. */
    fun daysUntilDue(lastTaken: LocalDate?, today: LocalDate): Long? =
        lastTaken?.let { ChronoUnit.DAYS.between(today, it.plusDays(EVERY_DAYS)) }
}
