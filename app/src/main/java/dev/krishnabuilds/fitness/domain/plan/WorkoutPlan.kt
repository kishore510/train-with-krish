package dev.krishnabuilds.fitness.domain.plan

import kotlinx.serialization.Serializable

/** What the LLM must return for a weekly workout plan (schema v1). Exercises are
 *  referenced by id from the bundled library, never invented. JSON Schema:
 *  `assets/schemas/workout_plan.v1.json`. */
@Serializable
data class WorkoutPlan(
    val schemaVersion: Int,
    val weekStart: String,
    val sessions: List<WorkoutSession>,
)

@Serializable
data class WorkoutSession(
    val date: String,
    val title: String,
    val estimatedMinutes: Int,
    val warmup: List<ExerciseItem>,
    val main: List<ExerciseItem>,
    val cooldown: List<ExerciseItem>,
)

@Serializable
data class ExerciseItem(
    val exerciseId: String,
    val sets: Int,
    /** "10", "8-12" or "10/side". Exactly one of [reps] and [durationSec] is set. */
    val reps: String? = null,
    val durationSec: Int? = null,
    val restSec: Int = 0,
    val targetRpe: Int? = null,
    val notes: String = "",
)
