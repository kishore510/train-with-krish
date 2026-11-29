package dev.krishnabuilds.fitness.ai

import dev.krishnabuilds.fitness.domain.plan.Meal
import dev.krishnabuilds.fitness.domain.plan.MealDay
import dev.krishnabuilds.fitness.domain.plan.MealPlan
import dev.krishnabuilds.fitness.domain.plan.MealPlanValidator
import dev.krishnabuilds.fitness.domain.plan.MealPreferenceRules
import dev.krishnabuilds.fitness.domain.plan.PlanJson
import dev.krishnabuilds.fitness.domain.plan.Validated
import dev.krishnabuilds.fitness.domain.plan.Violation
import java.time.LocalDate
import kotlin.math.abs

/** Days that passed every check, and the reasons for the ones that never did. */
data class WeekResult(val days: Map<LocalDate, MealDay>, val failed: Map<LocalDate, List<Violation>>) {
    val complete: Boolean get() = failed.isEmpty()
}

/**
 * Generate → validate → retry. Nothing reaches the database unless the validator
 * passed it in code. On a retry the model sees its previous answer and the exact
 * list of problems, and is asked only for the days that failed; good days are kept.
 */
class MealPlanGenerator(private val client: PlanClient) {

    /** [onProgress] gets (days written so far in this attempt, days asked for, attempt). */
    suspend fun generateDays(
        input: MealPlanInput,
        dates: List<LocalDate>,
        current: Map<LocalDate, List<Meal>> = emptyMap(),
        onProgress: (done: Int, total: Int, attempt: Int) -> Unit = { _, _, _ -> },
    ): WeekResult {
        require(dates.isNotEmpty())
        val kept = linkedMapOf<LocalDate, MealDay>()
        var failed: Map<LocalDate, List<Violation>> = emptyMap()
        val conversation = mutableListOf(ChatMessage.user(MealPrompts.weekPrompt(input, dates, current)))

        // Kept days the week-level taste check asked to redo; they stay kept until a
        // better version passes, so a failed redo never loses a good day.
        val redo = mutableSetOf<LocalDate>()
        for (attempt in 1..MAX_ATTEMPTS) {
            val wanted = dates.filter { it !in kept || it in redo }
            val counter = DayCounter { onProgress(it.coerceAtMost(wanted.size), wanted.size, attempt) }
            onProgress(0, wanted.size, attempt)
            val text = client.complete(Endpoint.MEAL_PLAN, PlanRequest(MealPrompts.SYSTEM, conversation), counter::feed)

            val feedback: String
            when (val parsed = PlanJson.parse(MealPlan.serializer(), text)) {
                is Validated.Invalid -> {
                    failed = wanted.associateWith { parsed.violations }
                    feedback = parsed.retryFeedback()
                }
                is Validated.Valid -> {
                    val problems = linkedMapOf<LocalDate, List<Violation>>()
                    for (date in wanted) {
                        val day = parsed.value.days.firstOrNull { it.date == date.toString() }
                        if (day == null) {
                            problems[date] = listOf(Violation("day $date", "is missing"))
                            continue
                        }
                        when (val v = MealPlanValidator.validateDay(day, date, input.rules)) {
                            is Validated.Valid -> { kept[date] = v.value; redo -= date }
                            is Validated.Invalid -> problems[date] = v.violations
                        }
                    }
                    if (problems.isEmpty() && attempt < MAX_ATTEMPTS && !input.rules.userInstructed) {
                        val unbalanced = MealPreferenceRules.rebalance(dates.associateWith { kept.getValue(it) }, input.rules.preferences)
                        redo += unbalanced.keys
                        problems.putAll(unbalanced)
                    }
                    failed = problems
                    if (problems.isEmpty()) break
                    feedback = retryForDays(problems)
                }
            }
            conversation += ChatMessage.assistant(text)
            conversation += ChatMessage.user(feedback)
        }
        return WeekResult(dates.filter { it in kept }.associateWith { kept.getValue(it) }, failed.filterKeys { it !in kept })
    }

    /** One replacement meal. Throws [InvalidPlanException] if no attempt passed. */
    suspend fun swapMeal(
        input: MealPlanInput,
        day: LocalDate,
        current: Meal,
        others: List<Meal>,
        hint: SwapHint? = null,
        fridge: String = "",
    ): Meal {
        val target = MealPrompts.slotTarget(input.rules, others)
        val conversation = mutableListOf(ChatMessage.user(MealPrompts.swapPrompt(input, day, current, others, hint, fridge)))
        var last: List<Violation> = emptyList()
        repeat(MAX_ATTEMPTS) {
            val text = client.complete(Endpoint.MEAL_ITEM, PlanRequest(MealPrompts.SYSTEM, conversation))
            val result = when (val parsed = PlanJson.parse(Meal.serializer(), text)) {
                is Validated.Invalid -> parsed
                is Validated.Valid -> MealPlanValidator.validateMeal(parsed.value, input.rules, current.slot).let { v ->
                    if (v is Validated.Valid) checkSwap(v.value, current, target) else v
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
        throw InvalidPlanException(last)
    }

    private fun checkSwap(meal: Meal, current: Meal, target: MealPrompts.SlotTarget): Validated<Meal> {
        val problems = buildList {
            if (meal.name.trim().equals(current.name.trim(), ignoreCase = true)) add(Violation("name", "is the same dish as before; suggest a different one"))
            val allowed = maxOf(target.kcal * SWAP_KCAL_TOLERANCE, 120.0)
            if (abs(meal.kcal - target.kcal) > allowed) add(Violation("kcal", "${meal.kcal} is too far from the ${target.kcal} kcal this meal needs"))
        }
        return if (problems.isEmpty()) Validated.Valid(meal) else Validated.Invalid(problems)
    }

    private fun retryForDays(problems: Map<LocalDate, List<Violation>>): String = buildString {
        appendLine("Some days were rejected. Return the JSON again with ONLY these days, in this order: ${problems.keys.joinToString()}.")
        appendLine("Set weekStart to ${problems.keys.first()}. Keep everything else the same. Problems to fix:")
        problems.values.flatten().take(Validated.MAX_FEEDBACK_LINES).forEach { appendLine("- $it") }
    }

    /** Counts `"date"` keys in the streamed JSON: one per finished day header. */
    private class DayCounter(private val onCount: (Int) -> Unit) {
        private val tail = StringBuilder()
        private var count = 0
        fun feed(chunk: String) {
            tail.append(chunk)
            var i = tail.indexOf(KEY)
            while (i >= 0) {
                count++
                onCount(count)
                tail.delete(0, i + KEY.length)
                i = tail.indexOf(KEY)
            }
            if (tail.length > KEY.length) tail.delete(0, tail.length - KEY.length)
        }
        private companion object { const val KEY = "\"date\"" }
    }

    companion object {
        /** One try plus two retries, as in PLAN.md. */
        const val MAX_ATTEMPTS = 3
        const val SWAP_KCAL_TOLERANCE = 0.25
    }
}

class InvalidPlanException(val violations: List<Violation>) :
    Exception("Couldn't get a meal that fits your rules. " + (violations.firstOrNull()?.toString() ?: ""))
