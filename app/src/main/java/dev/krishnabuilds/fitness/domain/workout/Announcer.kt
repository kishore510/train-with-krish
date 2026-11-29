package dev.krishnabuilds.fitness.domain.workout

import dev.krishnabuilds.fitness.domain.exercise.Exercise
import dev.krishnabuilds.fitness.domain.plan.ExerciseItem

/**
 * What the voice coach says, as plain sentences for text to speech. Kept short: a
 * person mid-set wants the move and the dose, not a paragraph. The cue is read once,
 * on a move's first set; later sets only say which set it is.
 */
object Announcer {

    fun step(step: Step, exercise: Exercise?): String {
        val name = exercise?.name ?: step.item.exerciseId.replace('_', ' ')
        val dose = dose(step.item)
        return if (step.setIndex == 0) {
            val sets = if (step.item.sets > 1) "${step.item.sets} sets. " else ""
            listOfNotNull("$name.", "$sets$dose.", exercise?.cue?.takeIf { it.isNotBlank() }).joinToString(" ")
        } else {
            "Set ${step.setIndex + 1} of ${step.item.sets}. $dose."
        }
    }

    /** "8 to 12 reps", "10 reps each side", "Hold for 30 seconds". */
    fun dose(item: ExerciseItem): String = when {
        item.durationSec != null -> "Hold for ${seconds(item.durationSec)}"
        else -> {
            val reps = item.reps.orEmpty()
            val side = reps.endsWith("/side")
            val range = reps.removeSuffix("/side").replace("-", " to ").trim()
            if (range.isEmpty()) "Your reps" else "$range reps" + if (side) " each side" else ""
        }
    }

    fun rest(seconds: Int, next: Step?, nextExercise: Exercise?): String {
        val upNext = next?.let { n ->
            if (n.setIndex == 0) " Next: ${nextExercise?.name ?: n.item.exerciseId.replace('_', ' ')}." else " Then set ${n.setIndex + 1}."
        }.orEmpty()
        return "Rest ${seconds(seconds)}.$upNext"
    }

    /**
     * What to say as a countdown ticks ([left] seconds of [total]): the halfway mark on
     * longer holds, ten seconds to go on long ones, and the last three seconds. Null
     * means stay quiet this second.
     */
    fun tick(left: Int, total: Int): String? = when {
        left in 1..3 -> "$left"
        left == 10 && total >= 30 -> "10 seconds"
        total >= 20 && left == total / 2 && left > 10 -> "Halfway"
        else -> null
    }

    const val GO = "Go."
    const val HOLD_DONE = "Done."
    const val REST_OVER = "Rest over. Let's go."
    const val FINISHED = "Workout done. Nice work."

    private fun seconds(s: Int): String = when {
        s >= 60 && s % 60 == 0 -> "${s / 60} minute${if (s >= 120) "s" else ""}"
        s >= 60 -> "${s / 60} minute${if (s >= 120) "s" else ""} ${s % 60} seconds"
        else -> "$s seconds"
    }
}
