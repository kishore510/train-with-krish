package dev.krishnabuilds.fitness.domain.workout

import dev.krishnabuilds.fitness.domain.exercise.Exercise
import dev.krishnabuilds.fitness.domain.exercise.ExerciseKind
import dev.krishnabuilds.fitness.domain.exercise.logsWeight
import dev.krishnabuilds.fitness.domain.plan.ExerciseItem
import dev.krishnabuilds.fitness.domain.plan.Validated
import dev.krishnabuilds.fitness.domain.plan.WorkoutPlanValidator
import dev.krishnabuilds.fitness.domain.plan.WorkoutRules
import dev.krishnabuilds.fitness.domain.plan.WorkoutSession
import dev.krishnabuilds.fitness.domain.profile.Goal
import java.time.LocalDate

/**
 * A week of workouts made on the phone, with no AI and no network: a classic split for
 * the number of days, filled from the moves this profile's equipment and protected
 * areas allow. Simpler than an AI plan, but it goes through the same validator, so it
 * is just as safe. "Repeat these 7 days" then progresses it from the logs.
 */
object StarterWorkouts {

    /** A main-move slot: any of [groups] among the move's muscle groups. */
    private data class Slot(val groups: Set<String>)

    private data class Template(val title: String, val slots: List<Slot>)

    private fun slot(vararg groups: String) = Slot(groups.toSet())

    private val FULL_A = Template("Full body A", listOf(slot("quads"), slot("chest"), slot("back"), slot("hamstrings", "glutes"), slot("core")))
    private val FULL_B = Template("Full body B", listOf(slot("hamstrings", "glutes"), slot("shoulders", "chest"), slot("back", "upper back"), slot("quads"), slot("core", "obliques")))
    private val FULL_C = Template("Full body C", listOf(slot("quads", "glutes"), slot("back"), slot("chest", "triceps"), slot("upper back", "shoulders"), slot("core")))
    private val UPPER = Template("Upper body", listOf(slot("chest"), slot("back"), slot("shoulders"), slot("upper back"), slot("biceps"), slot("triceps")))
    private val LOWER = Template("Lower body", listOf(slot("quads"), slot("hamstrings"), slot("glutes"), slot("quads", "adductors"), slot("calves"), slot("core")))
    private val PUSH = Template("Push", listOf(slot("chest"), slot("shoulders"), slot("chest", "triceps"), slot("triceps"), slot("core")))
    private val PULL = Template("Pull", listOf(slot("back"), slot("upper back"), slot("back"), slot("biceps"), slot("core", "grip")))
    private val LEGS = Template("Legs", listOf(slot("quads"), slot("hamstrings", "glutes"), slot("glutes"), slot("calves"), slot("core")))
    private val CONDITIONING = Template("Conditioning and core", listOf(slot("cardio"), slot("full body"), slot("core"), slot("glutes"), slot("cardio")))

    private fun templates(days: Int): List<Template> = when (days.coerceIn(1, 7)) {
        1 -> listOf(FULL_A)
        2 -> listOf(FULL_A, FULL_B)
        3 -> listOf(FULL_A, FULL_B, FULL_C)
        4 -> listOf(UPPER, LOWER, UPPER, LOWER)
        5 -> listOf(PUSH, PULL, LEGS, UPPER, LOWER)
        6 -> listOf(PUSH, PULL, LEGS, PUSH, PULL, LEGS)
        else -> listOf(PUSH, PULL, LEGS, PUSH, PULL, LEGS, CONDITIONING)
    }

    /** How hard and how much, by goal. */
    private data class Dose(val sets: Int, val reps: String, val restSec: Int, val rpe: Int)

    private fun dose(goal: Goal, conservative: Boolean): Dose {
        val d = when (goal) {
            Goal.BUILD_MUSCLE -> Dose(3, "8-12", 90, 8)
            Goal.LOSE_FAT -> Dose(3, "12-15", 45, 7)
            Goal.MAINTAIN -> Dose(3, "10-12", 60, 7)
        }
        return if (conservative) d.copy(sets = 2, restSec = maxOf(d.restSec, 60), rpe = 6) else d
    }

    private val HOLD_WORDS = listOf("plank", "hold", "wall_sit", "hang", "carry")
    private val SIDE_WORDS = listOf("single_leg", "split_squat", "lunge", "one_arm", "step_up", "bulgarian")

    private fun Exercise.isHold(): Boolean = HOLD_WORDS.any { it in id }
    private fun Exercise.isCardio(): Boolean = "cardio" in muscleGroups
    private fun Exercise.isSided(): Boolean = SIDE_WORDS.any { it in id }

    /** Sessions for [dates] that passed the validator; a date is left out if none could. */
    fun week(rules: WorkoutRules, goal: Goal, dates: List<LocalDate>): Map<LocalDate, WorkoutSession> {
        val plan = templates(dates.size)
        val seen = mutableMapOf<Template, Int>()
        return dates.mapIndexedNotNull { i, date ->
            val template = plan[i % plan.size]
            val round = seen[template] ?: 0
            seen[template] = round + 1
            val session = session(rules, goal, template, round, i, date)
            val checked = WorkoutPlanValidator.validateSession(session, rules)
            if (checked is Validated.Valid) date to checked.value else null
        }.toMap()
    }

    private fun session(rules: WorkoutRules, goal: Goal, template: Template, round: Int, dayIndex: Int, date: LocalDate): WorkoutSession {
        val available = rules.library.values
            .filter { it.isAvailableWith(rules.equipment) && (it.stresses intersect rules.limitations).isEmpty() }
            .sortedBy { it.id }
        val maxDifficulty = if (rules.conservative) 1 else 2
        val dose = dose(goal, rules.conservative)

        val mains = available.filter { it.kind == ExerciseKind.MAIN }
        val picked = mutableListOf<Exercise>()
        val slots = template.slots + if (goal == Goal.LOSE_FAT && template !== CONDITIONING) listOf(slot("cardio")) else emptyList()
        slots.forEachIndexed { s, slot ->
            val fits = mains.filter { m -> m !in picked && m.muscleGroups.any { it in slot.groups } }
            // Easier moves first; weighted moves first when building muscle. Then rotate
            // by round and slot, so a second Push day isn't a copy of the first.
            val easy = fits.filter { it.difficulty <= maxDifficulty }.ifEmpty { if (rules.conservative) emptyList() else fits }
            val ranked = if (goal == Goal.BUILD_MUSCLE) easy.sortedByDescending { it.logsWeight } else easy
            if (ranked.isNotEmpty()) picked += ranked[(round + s) % ranked.size]
        }
        if (picked.isEmpty()) mains.filter { it.difficulty <= maxDifficulty }.firstOrNull()?.let { picked += it }

        val main = picked.map { ex -> mainItem(ex, dose) }
        val warmup = pick(available.filter { it.kind == ExerciseKind.WARMUP }, WARMUP_MOVES, dayIndex).map { ex ->
            if (ex.isSided()) ExerciseItem(ex.id, sets = 1, reps = "8/side") else ExerciseItem(ex.id, sets = 1, durationSec = 40)
        }
        val cooldown = pick(available.filter { it.kind == ExerciseKind.COOLDOWN }, COOLDOWN_MOVES, dayIndex).map { ex ->
            ExerciseItem(ex.id, sets = 1, durationSec = 40)
        }
        val draft = WorkoutSession(date.toString(), template.title, 0, warmup, main, cooldown)
        val fitted = fit(draft, rules.maxMinutes)
        return fitted.copy(estimatedMinutes = SessionTiming.minutes(fitted).coerceIn(5, maxOf(5, rules.maxMinutes)))
    }

    private fun mainItem(ex: Exercise, dose: Dose): ExerciseItem = when {
        ex.isCardio() -> ExerciseItem(ex.id, sets = dose.sets, durationSec = 45, restSec = 30, targetRpe = dose.rpe)
        ex.isHold() -> ExerciseItem(ex.id, sets = dose.sets, durationSec = 30, restSec = 45, targetRpe = dose.rpe)
        else -> ExerciseItem(
            ex.id,
            sets = dose.sets,
            reps = if (ex.isSided()) "${dose.reps}/side" else dose.reps,
            restSec = dose.restSec,
            targetRpe = dose.rpe,
            notes = if (ex.logsWeight) "When every set reaches the top of the range, go a little heavier." else "",
        )
    }

    /** [count] moves, rotated by day so warm-ups vary. Repeats the list if it's short,
     *  so there are always enough to pass the validator's minimum. */
    private fun pick(moves: List<Exercise>, count: Int, offset: Int): List<Exercise> {
        if (moves.isEmpty()) return emptyList()
        return List(count) { moves[(offset * count + it) % moves.size] }.distinct().let { distinct ->
            if (distinct.size >= WorkoutPlanValidator.MIN_WARMUP) distinct else List(count) { moves[it % moves.size] }
        }
    }

    /** Trims to fit the time (as "short on time" does), or adds a set when there's lots spare. */
    private fun fit(session: WorkoutSession, maxMinutes: Int): WorkoutSession {
        var s = session
        while (SessionTiming.minutes(s) < maxMinutes * 0.7 && s.main.isNotEmpty() && s.main.all { it.sets < MAX_SETS }) {
            val more = s.copy(main = s.main.map { it.copy(sets = it.sets + 1) })
            if (SessionTiming.minutes(more) > maxMinutes) break
            s = more
        }
        return SessionCompressor.fit(s, maxMinutes)
    }

    private const val WARMUP_MOVES = 3
    private const val COOLDOWN_MOVES = 3
    private const val MAX_SETS = 4
}
