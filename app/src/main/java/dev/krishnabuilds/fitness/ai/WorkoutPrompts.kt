package dev.krishnabuilds.fitness.ai

import dev.krishnabuilds.fitness.domain.exercise.Exercise
import dev.krishnabuilds.fitness.domain.exercise.ExerciseKind
import dev.krishnabuilds.fitness.domain.plan.WorkoutPlanValidator
import dev.krishnabuilds.fitness.domain.plan.WorkoutRules
import dev.krishnabuilds.fitness.domain.plan.WorkoutSession
import dev.krishnabuilds.fitness.domain.profile.Goal
import java.time.LocalDate

/** Everything a workout prompt needs about one profile. No name or age: only the
 *  goal, the training setup, protected areas, health notes and recent sets. */
data class WorkoutPlanInput(
    val rules: WorkoutRules,
    val goal: Goal,
    val healthNotes: String = "",
    /** What was actually done lately (see Progress.summary), newest first. */
    val history: List<String> = emptyList(),
) {
    /** The moves this profile may use, from the rules' library. */
    val available: List<Exercise>
        get() = rules.library.values.filter { it.isAvailableWith(rules.equipment) && (it.stresses intersect rules.limitations).isEmpty() }
}

/** Ways to change one session. */
enum class SessionHint(val label: String, val instruction: String) {
    DIFFERENT("Something different", "Make it clearly different from the current session, training the same muscles with other moves."),
    NO_EQUIPMENT("No equipment today", "Use only bodyweight moves: every exercise must need no equipment at all."),
    EASIER("Easier today", "Make it gentler: fewer sets, easier moves, target RPE at most 6. The person is tired or sore."),
}

object WorkoutPrompts {

    val SYSTEM = """
        You are a strength and conditioning coach who writes safe, effective home and gym workouts.
        You only use exercises from the list you are given, referenced by their exact id.
        Your answer is checked by a program before anyone sees it. Any session that breaks a hard rule is thrown away,
        so follow every hard rule exactly.
        Answer with JSON that matches the schema and nothing else.
    """.trimIndent()

    fun weekPrompt(input: WorkoutPlanInput, dates: List<LocalDate>): String = buildString {
        val r = input.rules
        appendLine("Plan ${dates.size} training session${if (dates.size == 1) "" else "s"}, one on each of these dates: ${dates.joinToString()}.")
        appendLine("Set schemaVersion to ${WorkoutPlanValidator.SCHEMA_VERSION}, weekStart to ${dates.first()}, and list the sessions in exactly that order with exactly those dates.")
        appendLine("The other days of the week are rest days.")
        appendLine()
        appendLine("Goal: ${input.goal.label} (${input.goal.blurb}).")
        appendLine("Each session should take about ${r.maxMinutes} minutes, warm-up and cool-down included (estimatedMinutes at most ${r.maxMinutes + WorkoutPlanValidator.MINUTES_SLACK}).")
        appendLine(splitAdvice(dates.size))
        appendHardRules(input)
        appendHistory(input)
        appendExercises(input)
    }

    fun sessionPrompt(input: WorkoutPlanInput, current: WorkoutSession, hint: SessionHint): String = buildString {
        val r = input.rules
        appendLine("Rewrite one training session for ${current.date}. Keep date ${current.date}.")
        appendLine("The current session is \"${current.title}\": " + current.main.joinToString { it.exerciseId } + ".")
        appendLine(hint.instruction)
        appendLine("Goal: ${input.goal.label}. It should take about ${minOf(r.maxMinutes, current.estimatedMinutes.coerceAtLeast(15))} minutes (estimatedMinutes at most ${r.maxMinutes + WorkoutPlanValidator.MINUTES_SLACK}).")
        appendHardRules(input)
        appendHistory(input)
        appendExercises(input)
    }

    private fun splitAdvice(sessions: Int): String = when (sessions) {
        1, 2 -> "With so few sessions, make each one full body."
        3 -> "Use full-body sessions, or push / pull / legs, so each muscle group is trained at least twice a week where possible."
        4 -> "Use an upper / lower split (two of each)."
        else -> "Alternate upper, lower and full-body sessions; make at least one session lighter (conditioning, core and mobility) so the week is recoverable."
    }

    private fun StringBuilder.appendHardRules(input: WorkoutPlanInput) {
        val r = input.rules
        appendLine()
        appendLine("HARD RULES:")
        appendLine("- Use only exerciseIds from the list below. Warm-up moves (WARMUP) go only in warmup, main moves (MAIN) only in main, cool-down moves (COOLDOWN) only in cooldown.")
        appendLine("- warmup: ${WorkoutPlanValidator.MIN_WARMUP}–${WorkoutPlanValidator.MAX_WARMUP_COOLDOWN} moves; main: 1–${WorkoutPlanValidator.MAX_MAIN} moves, each id at most once per session; cooldown: ${WorkoutPlanValidator.MIN_COOLDOWN}–${WorkoutPlanValidator.MAX_WARMUP_COOLDOWN} moves.")
        appendLine("- Every item has sets ${WorkoutPlanValidator.SETS.first}–${WorkoutPlanValidator.SETS.last} and exactly one of reps or durationSec.")
        appendLine("  reps is a string like \"10\", \"8-12\" or \"10/side\"; durationSec is ${WorkoutPlanValidator.DURATION_SEC.first}–${WorkoutPlanValidator.DURATION_SEC.last}. Use durationSec for holds, carries, stretches and cardio intervals.")
        appendLine("- restSec ${WorkoutPlanValidator.REST_SEC.first}–${WorkoutPlanValidator.REST_SEC.last} (usually 0 for warm-up and cool-down).")
        appendLine("- List main moves in order of importance: big compound moves first, small isolation and core moves last.")
        appendLine("- notes: an optional short tip for that item (tempo, a regression), or an empty string.")
        if (r.conservative) {
            appendLine("- Be conservative: targetRpe at most ${WorkoutPlanValidator.CONSERVATIVE_MAX_RPE}, prefer difficulty 1–2 moves, no jumping unless clearly safe.")
            if (r.limitations.isNotEmpty()) appendLine("- Areas to protect: ${r.limitations.joinToString { it.label.lowercase() }}. Moves that load them are already removed from the list.")
        } else {
            appendLine("- targetRpe 1–10 for main moves (about 7–8 for working sets), optional elsewhere.")
        }
        if (input.healthNotes.isNotBlank()) {
            appendLine()
            appendLine("The person wrote these health notes. Keep the session sensible for them; don't give medical advice:")
            appendLine("\"${input.healthNotes.trim().take(500).replace('"', '\'')}\"")
        }
    }

    private fun StringBuilder.appendHistory(input: WorkoutPlanInput) {
        if (input.history.isEmpty()) {
            appendLine()
            appendLine("No training has been logged yet: start with moderate volume and moves of difficulty 1–2.")
            return
        }
        appendLine()
        appendLine("Recently logged sets (progress from these: add a rep or a little weight where the RPE allowed, keep moves that went well):")
        input.history.forEach { appendLine("- $it") }
    }

    private fun StringBuilder.appendExercises(input: WorkoutPlanInput) {
        appendLine()
        appendLine("EXERCISES YOU MAY USE (id — name; muscles; difficulty):")
        input.available.groupBy { it.kind }.toSortedMap().forEach { (kind, list) ->
            appendLine("$kind:")
            list.forEach { e -> appendLine("  ${e.id} — ${e.name}; ${e.muscleGroups.joinToString("/")}; ${e.difficulty}") }
        }
        if (input.available.none { it.kind == ExerciseKind.MAIN }) appendLine("(No main moves fit; use the gentlest moves above.)")
    }
}
