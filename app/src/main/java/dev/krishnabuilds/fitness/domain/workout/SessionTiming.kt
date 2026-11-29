package dev.krishnabuilds.fitness.domain.workout

import dev.krishnabuilds.fitness.domain.plan.ExerciseItem
import dev.krishnabuilds.fitness.domain.plan.WorkoutSession
import kotlin.math.ceil

/** A rough, honest clock for a session: work, rest between sets and moving between
 *  exercises. Used to show the length and to fit a session into less time. */
object SessionTiming {
    const val SEC_PER_REP = 3
    const val TRANSITION_SEC = 20

    /** The top of a rep target: "8-12" → 12, "10/side" → 10. Null if it isn't a rep target. */
    fun repsUpper(reps: String?): Int? = reps?.substringBefore("/")?.split("-")?.lastOrNull()?.trim()?.toIntOrNull()

    /** The bottom of a rep target: "8-12" → 8. */
    fun repsLower(reps: String?): Int? = reps?.substringBefore("/")?.split("-")?.firstOrNull()?.trim()?.toIntOrNull()

    fun perSide(reps: String?): Boolean = reps?.endsWith("/side") == true

    /** Seconds one set takes, without rest. */
    fun setSeconds(item: ExerciseItem): Int = item.durationSec
        ?: ((repsUpper(item.reps) ?: 10) * SEC_PER_REP * (if (perSide(item.reps)) 2 else 1))

    fun itemSeconds(item: ExerciseItem): Int =
        item.sets * setSeconds(item) + item.restSec * (item.sets - 1).coerceAtLeast(0) + TRANSITION_SEC

    fun seconds(session: WorkoutSession): Int = (session.warmup + session.main + session.cooldown).sumOf(::itemSeconds)

    fun minutes(session: WorkoutSession): Int = ceil(seconds(session) / 60.0).toInt()

    /**
     * About how long is left: every step not done or skipped, with its rest, plus moving
     * between moves. [done] holds the keys of steps already finished.
     */
    fun remainingSeconds(steps: List<Step>, done: Set<String>): Int {
        var total = 0
        steps.forEachIndexed { i, step ->
            if (step.key in done) return@forEachIndexed
            total += setSeconds(step.item) + SessionFlow.restAfter(steps, i)
            if (step.setIndex == 0) total += TRANSITION_SEC
        }
        return total
    }
}
