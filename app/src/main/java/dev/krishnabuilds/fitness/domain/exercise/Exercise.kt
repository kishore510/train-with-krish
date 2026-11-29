package dev.krishnabuilds.fitness.domain.exercise

import dev.krishnabuilds.fitness.domain.profile.BodyArea
import dev.krishnabuilds.fitness.domain.profile.Equipment
import kotlinx.serialization.Serializable

@Serializable
enum class ExerciseKind { WARMUP, MAIN, COOLDOWN }

/** One entry of the curated exercise library (assets/exercises.json, phase 3). */
@Serializable
data class Exercise(
    val id: String,
    val name: String,
    val kind: ExerciseKind,
    val muscleGroups: List<String>,
    /** All of these are needed. Empty means bodyweight. */
    val equipment: Set<Equipment> = emptySet(),
    /** 1 = beginner, 3 = advanced. */
    val difficulty: Int,
    /** A short form cue, shown during the set. */
    val cue: String,
    /** Body areas this movement loads noticeably. */
    val stresses: Set<BodyArea> = emptySet(),
    /** How the move looks, for the animated figure. */
    val motion: Motion = Motion.BREATHE,
    /** Why the move is worth doing, in a line: shown in the session list and the player. */
    val benefit: String = "",
) {
    fun isAvailableWith(owned: Set<Equipment>): Boolean =
        Equipment.FULL_GYM in owned || owned.containsAll(equipment)
}
