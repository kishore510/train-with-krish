package dev.krishnabuilds.fitness.domain.exercise

import dev.krishnabuilds.fitness.domain.profile.BodyArea
import dev.krishnabuilds.fitness.domain.profile.Equipment
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * The bundled, read-only exercise library (assets/exercises.json). Plans reference
 * exercises by id; nothing outside this list can be planned. It isn't a Room table,
 * so it can grow without a migration (ids, once shipped, must never be renamed:
 * logged sets point at them).
 */
class ExerciseLibrary(val all: List<Exercise>) {

    val byId: Map<String, Exercise> = all.associateBy { it.id }

    init {
        require(byId.size == all.size) { "Duplicate exercise ids" }
    }

    operator fun get(id: String): Exercise? = byId[id]

    /** What this person can do: their equipment, and nothing that loads an area they protect. */
    fun availableFor(equipment: Set<Equipment>, limitations: Set<BodyArea>): List<Exercise> =
        all.filter { it.isAvailableWith(equipment) && (it.stresses intersect limitations).isEmpty() }

    companion object {
        const val ASSET = "exercises.json"
        private val json = Json { ignoreUnknownKeys = false }

        fun parse(text: String): ExerciseLibrary = ExerciseLibrary(json.decodeFromString(ListSerializer(Exercise.serializer()), text))
    }
}

/** Equipment that takes a load you'd write down (kg); bodyweight and bands log reps only. */
val Exercise.logsWeight: Boolean
    get() = equipment.any { it in WEIGHTED } && "cardio" !in muscleGroups

private val WEIGHTED = setOf(Equipment.DUMBBELLS, Equipment.KETTLEBELL, Equipment.BARBELL, Equipment.FULL_GYM)
