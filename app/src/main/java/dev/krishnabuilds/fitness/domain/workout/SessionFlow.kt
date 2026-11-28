package dev.krishnabuilds.fitness.domain.workout

import dev.krishnabuilds.fitness.domain.exercise.ExerciseKind
import dev.krishnabuilds.fitness.domain.plan.ExerciseItem
import dev.krishnabuilds.fitness.domain.plan.WorkoutSession

/** One set of one move, in the order the player walks through them. */
data class Step(val block: ExerciseKind, val itemIndex: Int, val setIndex: Int, val item: ExerciseItem) {
    val key: String get() = key(block, itemIndex, setIndex)
    val isLastSet: Boolean get() = setIndex == item.sets - 1
    val timed: Boolean get() = item.durationSec != null

    companion object {
        fun key(block: ExerciseKind, itemIndex: Int, setIndex: Int) = "${block.name}:$itemIndex:$setIndex"
    }
}

/** The session player's rules: warm-up → main → cool-down, set by set, with rest after
 *  each set except the very last. */
object SessionFlow {

    fun steps(session: WorkoutSession): List<Step> = buildList {
        listOf(ExerciseKind.WARMUP to session.warmup, ExerciseKind.MAIN to session.main, ExerciseKind.COOLDOWN to session.cooldown)
            .forEach { (block, items) ->
                items.forEachIndexed { i, item -> repeat(item.sets) { s -> add(Step(block, i, s, item)) } }
            }
    }

    /** Rest after [index]: the move's own rest, and none after the final step. Warm-up
     *  and cool-down moves usually have none, so they flow straight on. */
    fun restAfter(steps: List<Step>, index: Int): Int = if (index >= steps.lastIndex) 0 else steps[index].item.restSec

    /** Where to pick up: the first step not yet done. Equals steps.size when all are done. */
    fun resumeIndex(steps: List<Step>, done: Set<String>): Int = steps.indexOfFirst { it.key !in done }.let { if (it < 0) steps.size else it }

    /** Total weight moved in the main block: reps × kg, summed. */
    fun volumeKg(sets: List<Pair<Int?, Double?>>): Double = sets.sumOf { (reps, kg) -> (reps ?: 0) * (kg ?: 0.0) }
}
