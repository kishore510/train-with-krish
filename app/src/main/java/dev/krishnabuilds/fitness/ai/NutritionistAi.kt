package dev.krishnabuilds.fitness.ai

import dev.krishnabuilds.fitness.domain.nutritionist.Budget
import dev.krishnabuilds.fitness.domain.nutritionist.Dish
import dev.krishnabuilds.fitness.domain.nutritionist.DishesAnswer
import dev.krishnabuilds.fitness.domain.nutritionist.ImportAnswer
import dev.krishnabuilds.fitness.domain.nutritionist.NutriRules
import dev.krishnabuilds.fitness.domain.nutritionist.NutriSection
import dev.krishnabuilds.fitness.domain.nutritionist.NutriSectionsAnswer
import dev.krishnabuilds.fitness.domain.nutritionist.PlanSection
import dev.krishnabuilds.fitness.domain.nutritionist.ProteinRule
import dev.krishnabuilds.fitness.domain.plan.Ingredient
import dev.krishnabuilds.fitness.domain.plan.PlanJson
import dev.krishnabuilds.fitness.domain.plan.Validated
import dev.krishnabuilds.fitness.domain.plan.Violation
import kotlinx.serialization.KSerializer
import java.time.LocalDate

/**
 * AI on a nutritionist's plan, only ever on request. Each call is generate →
 * validate → retry with the exact problems, like [MealPlanGenerator]; nothing comes
 * back unless [NutriRules] passed it. The caller shows the result before saving.
 */
class NutritionistAi(private val client: PlanClient) {

    /** New items for one section of one day, within ±5 % of its calories and protein. */
    suspend fun swapSection(
        input: MealPlanInput,
        day: LocalDate,
        plan: Map<PlanSection, List<Ingredient>>,
        section: PlanSection,
        hint: SwapHint?,
        fridge: String,
    ): NutriSection {
        require(section in plan)
        val rule = if (hint == SwapHint.MORE_PROTEIN) ProteinRule.AT_LEAST else ProteinRule.KEEP
        val answer = run(Endpoint.NUTRITIONIST_SECTIONS, NutritionistPrompts.swapSection(input, day, plan, section, hint, fridge), NutriSectionsAnswer.serializer()) {
            NutriRules.validateSections(it, listOf(section), Budget.of(plan.getValue(section)), input.rules.checker, rule, plan, mustDiffer = true)
        }
        return answer.sections.single()
    }

    /** Every section of [day], changed as the person asked; the day stays within ±5 %. */
    suspend fun adjustDay(input: MealPlanInput, day: LocalDate, plan: Map<PlanSection, List<Ingredient>>, request: String): List<NutriSection> {
        require(plan.isNotEmpty())
        val rule = proteinRuleFor(request)
        val answer = run(Endpoint.NUTRITIONIST_SECTIONS, NutritionistPrompts.adjustDay(input, day, plan, request, rule), NutriSectionsAnswer.serializer()) {
            NutriRules.validateSections(it, plan.keys.toList(), Budget.of(plan.values.flatten()), input.rules.checker, rule)
        }
        return answer.sections.sortedBy { it.section.ordinal }
    }

    /** One dish per section of [plan], using its items exactly. */
    suspend fun dishes(input: MealPlanInput, day: LocalDate, plan: Map<PlanSection, List<Ingredient>>): List<Dish> {
        require(plan.isNotEmpty())
        val answer = run(Endpoint.NUTRITIONIST_DISHES, NutritionistPrompts.dishes(input, day, plan), DishesAnswer.serializer()) {
            NutriRules.validateDishes(it, plan, input.rules.checker, input.rules.maxCookMinutes)
        }
        return answer.dishes.sortedBy { it.section.ordinal }
    }

    /** A pasted plan read into sections and items, for the person to review. */
    suspend fun readPlan(input: MealPlanInput, pasted: String): ImportAnswer {
        require(pasted.isNotBlank())
        return run(Endpoint.NUTRITIONIST_IMPORT, NutritionistPrompts.readPlan(input, pasted), ImportAnswer.serializer(), NutriRules::validateImport)
    }

    private suspend fun <T> run(endpoint: Endpoint, prompt: String, serializer: KSerializer<T>, validate: (T) -> Validated<T>): T {
        val conversation = mutableListOf(ChatMessage.user(prompt))
        var last: List<Violation> = emptyList()
        repeat(MealPlanGenerator.MAX_ATTEMPTS) {
            val text = client.complete(endpoint, PlanRequest(NutritionistPrompts.SYSTEM, conversation))
            val result = when (val parsed = PlanJson.parse(serializer, text)) {
                is Validated.Invalid -> parsed
                is Validated.Valid -> validate(parsed.value)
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

    companion object {
        /** A request that mentions protein may raise it; nothing may lower it. */
        fun proteinRuleFor(request: String): ProteinRule =
            if (Regex("\\bprotein\\b", RegexOption.IGNORE_CASE).containsMatchIn(request)) ProteinRule.AT_LEAST else ProteinRule.KEEP
    }
}
