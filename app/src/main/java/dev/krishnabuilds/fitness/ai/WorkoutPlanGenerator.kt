package dev.krishnabuilds.fitness.ai

import dev.krishnabuilds.fitness.domain.plan.PlanJson
import dev.krishnabuilds.fitness.domain.plan.Validated
import dev.krishnabuilds.fitness.domain.plan.Violation
import dev.krishnabuilds.fitness.domain.plan.WorkoutPlan
import dev.krishnabuilds.fitness.domain.plan.WorkoutPlanValidator
import dev.krishnabuilds.fitness.domain.plan.WorkoutSession
import java.time.LocalDate

/** Sessions that passed every check, and the reasons for the ones that never did. */
data class WorkoutWeekResult(val sessions: Map<LocalDate, WorkoutSession>, val failed: Map<LocalDate, List<Violation>>) {
    val complete: Boolean get() = failed.isEmpty()
}

/**
 * Generate → validate → retry, as for meals. Nothing is saved unless the validator
 * passed it in code; a retry asks only for the sessions that failed, with the exact
 * problems, and keeps the good ones.
 */
class WorkoutPlanGenerator(private val client: PlanClient) {

    suspend fun generateSessions(
        input: WorkoutPlanInput,
        dates: List<LocalDate>,
        onProgress: (done: Int, total: Int, attempt: Int) -> Unit = { _, _, _ -> },
    ): WorkoutWeekResult {
        require(dates.isNotEmpty())
        val kept = linkedMapOf<LocalDate, WorkoutSession>()
        var failed: Map<LocalDate, List<Violation>> = emptyMap()
        val conversation = mutableListOf(ChatMessage.user(WorkoutPrompts.weekPrompt(input, dates)))

        for (attempt in 1..MAX_ATTEMPTS) {
            val wanted = dates.filterNot { it in kept }
            onProgress(0, wanted.size, attempt)
            var count = 0
            val text = client.complete(Endpoint.WORKOUT_PLAN, PlanRequest(WorkoutPrompts.SYSTEM, conversation)) { chunk ->
                val n = Regex("\"title\"").findAll(chunk).count()
                if (n > 0) { count += n; onProgress(count.coerceAtMost(wanted.size), wanted.size, attempt) }
            }
            val feedback: String
            when (val parsed = PlanJson.parse(WorkoutPlan.serializer(), text)) {
                is Validated.Invalid -> {
                    failed = wanted.associateWith { parsed.violations }
                    feedback = parsed.retryFeedback()
                }
                is Validated.Valid -> {
                    val problems = linkedMapOf<LocalDate, List<Violation>>()
                    for (date in wanted) {
                        val s = parsed.value.sessions.firstOrNull { it.date == date.toString() }
                        if (s == null) {
                            problems[date] = listOf(Violation("session $date", "is missing"))
                            continue
                        }
                        when (val v = WorkoutPlanValidator.validateSession(s, input.rules)) {
                            is Validated.Valid -> kept[date] = v.value
                            is Validated.Invalid -> problems[date] = v.violations.map { it.copy(path = "session $date ${it.path.removePrefix("session")}".trim()) }
                        }
                    }
                    failed = problems
                    if (problems.isEmpty()) break
                    feedback = buildString {
                        appendLine("Some sessions were rejected. Return the JSON again with ONLY these sessions, in this order: ${problems.keys.joinToString()}.")
                        appendLine("Set weekStart to ${problems.keys.first()}. Problems to fix:")
                        problems.values.flatten().take(Validated.MAX_FEEDBACK_LINES).forEach { appendLine("- $it") }
                    }
                }
            }
            conversation += ChatMessage.assistant(text)
            conversation += ChatMessage.user(feedback)
        }
        return WorkoutWeekResult(dates.filter { it in kept }.associateWith { kept.getValue(it) }, failed.filterKeys { it !in kept })
    }

    /** One rewritten session for [current]'s date. Throws [InvalidWorkoutException] if no attempt passed. */
    suspend fun rewriteSession(input: WorkoutPlanInput, current: WorkoutSession, hint: SessionHint): WorkoutSession {
        val effective = if (hint == SessionHint.NO_EQUIPMENT) input.copy(rules = input.rules.copy(equipment = emptySet())) else input
        val conversation = mutableListOf(ChatMessage.user(WorkoutPrompts.sessionPrompt(effective, current, hint)))
        var last: List<Violation> = emptyList()
        repeat(MAX_ATTEMPTS) {
            val text = client.complete(Endpoint.WORKOUT_ITEM, PlanRequest(WorkoutPrompts.SYSTEM, conversation))
            val result = when (val parsed = PlanJson.parse(WorkoutSession.serializer(), text)) {
                is Validated.Invalid -> parsed
                is Validated.Valid -> WorkoutPlanValidator.validateSession(parsed.value.copy(date = current.date), effective.rules).let { v ->
                    if (v is Validated.Valid) checkHint(v.value, current, hint) else v
                }
            }
            when (result) {
                is Validated.Valid -> return result.value
                is Validated.Invalid -> {
                    last = result.violations
                    conversation += ChatMessage.assistant(text)
                    conversation += ChatMessage.user(result.retryFeedback())
                }
            }
        }
        throw InvalidWorkoutException(last)
    }

    private fun checkHint(s: WorkoutSession, current: WorkoutSession, hint: SessionHint): Validated<WorkoutSession> {
        val problems = buildList {
            when (hint) {
                SessionHint.DIFFERENT -> if (s.main.map { it.exerciseId }.toSet() == current.main.map { it.exerciseId }.toSet()) {
                    add(Violation("main", "uses the same moves as before; choose different ones"))
                }
                SessionHint.EASIER -> {
                    if (s.main.sumOf { it.sets } > current.main.sumOf { it.sets }) add(Violation("main", "has more sets than before; make it easier"))
                    s.main.forEachIndexed { i, it -> if ((it.targetRpe ?: 0) > EASY_MAX_RPE) add(Violation("main[$i].targetRpe", "must be at most $EASY_MAX_RPE today")) }
                }
                SessionHint.NO_EQUIPMENT -> Unit // the rules already had no equipment
            }
        }
        return if (problems.isEmpty()) Validated.Valid(s) else Validated.Invalid(problems)
    }

    companion object {
        const val MAX_ATTEMPTS = 3
        const val EASY_MAX_RPE = 6
    }
}

class InvalidWorkoutException(val violations: List<Violation>) :
    Exception("Couldn't get a session that fits your rules. " + (violations.firstOrNull()?.toString() ?: ""))
