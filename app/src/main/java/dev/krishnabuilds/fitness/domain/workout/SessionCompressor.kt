package dev.krishnabuilds.fitness.domain.workout

import dev.krishnabuilds.fitness.domain.plan.ExerciseItem
import dev.krishnabuilds.fitness.domain.plan.WorkoutPlanValidator
import dev.krishnabuilds.fitness.domain.plan.WorkoutSession

/**
 * "I have 20 minutes": fits a session into less time without the network. Keeps a
 * short warm-up and cool-down (never skipped), keeps the first main moves (the
 * plan lists the most important first), then trims sets and rest until it fits.
 * Only ever removes or shortens: it never adds a move the plan didn't have.
 */
object SessionCompressor {
    val CHOICES = listOf(15, 20, 30)
    private const val MAX_REST_SEC = 60
    private const val MAX_SETS = 3

    fun fit(session: WorkoutSession, minutes: Int): WorkoutSession {
        if (SessionTiming.minutes(session) <= minutes) return session
        val budget = minutes * 60
        val warmup = session.warmup.take(WorkoutPlanValidator.MIN_WARMUP).map { it.oneSet() }
        val cooldown = session.cooldown.take(WorkoutPlanValidator.MIN_COOLDOWN).map { it.oneSet() }
        val main = session.main.map { it.copy(sets = it.sets.coerceAtMost(MAX_SETS), restSec = it.restSec.coerceAtMost(MAX_REST_SEC)) }.toMutableList()

        fun total() = (warmup + main + cooldown).sumOf(SessionTiming::itemSeconds)

        // Drop moves from the end, but keep at least two if they fit with fewer sets.
        while (total() > budget && main.size > 2) main.removeAt(main.lastIndex)
        // Then trim sets, most first, down to one each.
        while (total() > budget) {
            val i = main.indices.filter { main[it].sets > 1 }.maxByOrNull { main[it].sets } ?: break
            main[i] = main[i].copy(sets = main[i].sets - 1)
        }
        while (total() > budget && main.size > 1) main.removeAt(main.lastIndex)

        val fitted = session.copy(warmup = warmup, main = main, cooldown = cooldown)
        return fitted.copy(estimatedMinutes = SessionTiming.minutes(fitted).coerceIn(5, maxOf(5, minutes)))
    }

    private fun ExerciseItem.oneSet() = copy(sets = 1, restSec = 0)
}
