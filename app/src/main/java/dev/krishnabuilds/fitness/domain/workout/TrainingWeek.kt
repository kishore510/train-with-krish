package dev.krishnabuilds.fitness.domain.workout

import dev.krishnabuilds.fitness.domain.exercise.Exercise
import java.time.LocalDate

/** Which days of a 7-day block are training days, spread so hard days get rest between them. */
object TrainingDays {
    private val OFFSETS = mapOf(
        1 to listOf(0),
        2 to listOf(0, 3),
        3 to listOf(0, 2, 4),
        4 to listOf(0, 1, 3, 4),
        5 to listOf(0, 1, 2, 4, 5),
        6 to listOf(0, 1, 2, 3, 4, 5),
        7 to listOf(0, 1, 2, 3, 4, 5, 6),
    )

    fun offsets(daysPerWeek: Int): List<Int> = OFFSETS.getValue(daysPerWeek.coerceIn(1, 7))

    fun dates(start: LocalDate, daysPerWeek: Int): List<LocalDate> = offsets(daysPerWeek).map { start.plusDays(it.toLong()) }
}

/** One logged set, as much as progression needs. */
data class LoggedSet(
    val exerciseId: String,
    val day: LocalDate,
    val reps: Int?,
    val durationSec: Int?,
    val weightKg: Double?,
    val rpe: Int?,
)

/** What the person actually did recently, so the next plan can progress from it. */
object Progress {

    /** One line per exercise, from its most recent day: "goblet_squat on 2026-11-24: 3 sets, best 12 reps at 14 kg, hardest RPE 8". */
    fun summary(logs: List<LoggedSet>, library: Map<String, Exercise>, max: Int = 25): List<String> =
        logs.groupBy { it.exerciseId }
            .filterKeys { it in library }
            .mapValues { (_, sets) -> sets.filter { s -> s.day == sets.maxOf { it.day } } }
            .entries
            .sortedByDescending { (_, sets) -> sets.first().day }
            .take(max)
            .map { (id, sets) -> line(id, sets) }

    private fun line(id: String, sets: List<LoggedSet>): String = buildString {
        append("$id on ${sets.first().day}: ${sets.size} set${if (sets.size == 1) "" else "s"}")
        val best = sets.maxWithOrNull(compareBy<LoggedSet>({ it.weightKg ?: 0.0 }, { it.reps ?: 0 }, { it.durationSec ?: 0 }))
        when {
            best?.reps != null && best.weightKg != null && best.weightKg > 0 -> append(", best ${best.reps} reps at ${fmt(best.weightKg)} kg")
            best?.reps != null -> append(", best ${best.reps} reps")
            best?.durationSec != null -> append(", best ${best.durationSec} s")
        }
        sets.mapNotNull { it.rpe }.maxOrNull()?.let { append(", hardest RPE $it") }
    }

    /** The weight to prefill for a move: the heaviest set of the last day it was done. */
    fun lastWeight(logs: List<LoggedSet>, exerciseId: String): Double? {
        val mine = logs.filter { it.exerciseId == exerciseId && it.weightKg != null }
        val last = mine.maxOfOrNull { it.day } ?: return null
        return mine.filter { it.day == last }.maxOf { it.weightKg!! }
    }

    fun fmt(kg: Double): String = if (kg % 1.0 == 0.0) kg.toInt().toString() else "%.1f".format(java.util.Locale.ROOT, kg)
}
