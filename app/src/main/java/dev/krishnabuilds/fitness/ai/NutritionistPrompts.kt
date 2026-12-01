package dev.krishnabuilds.fitness.ai

import dev.krishnabuilds.fitness.domain.diet.DietType
import dev.krishnabuilds.fitness.domain.nutritionist.Budget
import dev.krishnabuilds.fitness.domain.nutritionist.NutriRules
import dev.krishnabuilds.fitness.domain.nutritionist.PlanSection
import dev.krishnabuilds.fitness.domain.nutritionist.ProteinRule
import dev.krishnabuilds.fitness.domain.plan.Ingredient
import dev.krishnabuilds.fitness.domain.plan.formatQuantity
import java.time.LocalDate
import kotlin.math.roundToInt

/** Prompts for working on a plan a nutritionist wrote. The plan is theirs: the AI
 *  changes only what the person asked for, keeps the numbers, and the app shows
 *  every change before it's saved. */
object NutritionistPrompts {

    val SYSTEM = """
        You help someone follow a diet plan written by their nutritionist.
        The nutritionist's calories and protein are the budget: keep to them exactly as asked.
        Use everyday foods from an ordinary local grocery shop or supermarket, in realistic home portions, and give honest calories and macros
        for the amount stated (raw weight unless the name says cooked).
        Your answer is checked by a program before anyone sees it. Anything that breaks a hard rule is thrown away,
        so follow every hard rule exactly, including the forbidden-food list and its synonyms.
        Answer with JSON that matches the schema and nothing else.
    """.trimIndent()

    /** Most a pasted plan may be, so the request stays well inside the proxy's limit. */
    const val MAX_PASTE_CHARS = 12_000

    fun swapSection(input: MealPlanInput, day: LocalDate, plan: Map<PlanSection, List<Ingredient>>, section: PlanSection, hint: SwapHint?, fridge: String): String = buildString {
        val budget = Budget.of(plan[section].orEmpty())
        val protein = if (hint == SwapHint.MORE_PROTEIN) ProteinRule.AT_LEAST else ProteinRule.KEEP
        appendLine("The person wants a different ${section.label.lowercase()} on $day than their plan has. Suggest replacement items for ${section.name} only.")
        appendDay(plan)
        appendLine()
        appendLine("Return exactly one section, ${section.name}, with its new items.")
        appendBudget("Its", budget, protein)
        when (hint) {
            SwapHint.DIFFERENT -> appendLine("Make it clearly different food from what the plan has now.")
            SwapHint.MORE_PROTEIN -> appendLine("Make it noticeably higher in protein than it is now, at the same calories.")
            SwapHint.QUICKER -> appendLine("Make it quick: little or no cooking, ready in about 10 minutes.")
            SwapHint.LIGHTER -> appendLine("Make it lighter on the stomach and easier to digest, with more vegetables, at the same calories.")
            null -> Unit
        }
        if (fridge.isNotBlank()) appendLine("Use mainly what's already in the kitchen: \"${clean(fridge, 200)}\". Spices and salt are fine to add.")
        appendLine("Keep the kind of meal it is: a ${section.label.lowercase()} someone would actually eat at that time.")
        appendHardRules(input)
    }

    fun adjustDay(input: MealPlanInput, day: LocalDate, plan: Map<PlanSection, List<Ingredient>>, request: String, protein: ProteinRule): String = buildString {
        val budget = Budget.of(plan.values.flatten())
        appendLine("The person wants a one-off change to their plan for $day only. Their request, in their own words:")
        appendLine("\"${clean(request, 400)}\"")
        appendLine()
        appendDay(plan)
        appendLine()
        appendLine("Return every section listed above (${plan.keys.joinToString { it.name }}), each with its items for that day.")
        appendLine("Change only what the request needs; copy the other sections back exactly as they are, same names, amounts and numbers.")
        appendLine("If they are eating out, give that meal as a sensible restaurant choice with estimated amounts, and balance the other sections around it.")
        appendBudget("The day's", budget, protein)
        appendLine("If the request would break that budget (for example \"skip dinner\"), do the nearest thing that keeps it.")
        appendHardRules(input)
    }

    fun dishes(input: MealPlanInput, day: LocalDate, plan: Map<PlanSection, List<Ingredient>>): String = buildString {
        appendLine("Turn each section of this day's plan ($day) into one real dish or plate, with a short recipe.")
        appendDay(plan)
        appendLine()
        appendLine("Rules for every dish:")
        appendLine("- One dish per section listed above (${plan.keys.joinToString { it.name }}), nothing more.")
        appendLine("- Use the section's items exactly, in exactly their amounts. Never add or leave out a food, and don't change amounts.")
        appendLine("- extras may only be things with almost no calories: spices, masala, fresh herbs, salt, green chilli, lemon, vinegar, water.")
        appendLine("  No oil, ghee, butter, sugar, nuts, cream or any other food unless it is one of the section's items.")
        appendLine("- If cooking needs fat and the section has none, cook without it (dry roast, steam, boil, non-stick pan).")
        appendLine("- If an item is fruit, a drink or needs no cooking, the dish can be simply that, with one or two steps.")
        appendLine("- cookMinutes (prep included) at most ${input.rules.maxCookMinutes}. ${NutriRules.STEP_COUNT.first}–${NutriRules.STEP_COUNT.last} short steps that name the amounts.")
        appendHardRules(input)
    }

    fun readPlan(input: MealPlanInput, pasted: String): String = buildString {
        appendLine("Read this diet plan, pasted from a nutritionist's sheet or message, into sections and items.")
        appendLine("Sections: " + PlanSection.entries.joinToString { "${it.name} (${it.label}, around ${it.at})" } + ".")
        appendLine("Put each line in the section it belongs to; use the nearest section for times like \"post-workout\" or \"11 am\".")
        appendLine("For each item give the amount and unit as written, and its kcal, protein, carbs and fat for that amount.")
        appendLine("Where the sheet gives numbers, copy them exactly and set estimated to false. Where it doesn't, estimate typical values and set estimated to true.")
        appendLine("\"Any one of\" lines (e.g. \"rice / roti / oats\") are one item: name it for the group (e.g. \"Grain\"), list the foods in options, and give the numbers for the amount as one exchange. Otherwise options is empty.")
        appendLine("Leave out instructions, notes and general advice; only foods and drinks with calories (plain water and black tea or coffee can be left out).")
        appendLine("If the sheet states daily goals for calories, protein, carbs or fat, put them in goals; use 0 for any it doesn't state.")
        appendLine("Copy everything faithfully even if it breaks the person's usual rules; the app flags those for them.")
        appendLine()
        appendLine("THE PLAN:")
        appendLine("\"\"\"")
        appendLine(pasted.take(MAX_PASTE_CHARS).replace("\"\"\"", "\"\""))
        appendLine("\"\"\"")
    }

    private fun StringBuilder.appendDay(plan: Map<PlanSection, List<Ingredient>>) {
        appendLine("The day's plan, section by section (amount, kcal, protein P, carbs C, fat F):")
        plan.forEach { (section, items) ->
            val b = Budget.of(items)
            appendLine("- ${section.name} (${section.label}), ${b.kcal.roundToInt()} kcal, P ${g(b.proteinG)} g:")
            items.forEach { appendLine("    · ${it.displayName}, ${formatQuantity(it.quantity, it.unit)}: ${(it.kcal ?: 0.0).roundToInt()} kcal, P ${g(it.proteinG)} C ${g(it.carbsG)} F ${g(it.fatG)}") }
        }
    }

    private fun StringBuilder.appendBudget(whose: String, b: Budget, rule: ProteinRule) {
        val k = NutriRules.kcalRange(b)
        val p = NutriRules.proteinRange(b, rule)
        appendLine("$whose total must be ${k.start.roundToInt()}–${k.endInclusive.roundToInt()} kcal (now ${b.kcal.roundToInt()}).")
        if (rule == ProteinRule.AT_LEAST) appendLine("$whose protein must be at least ${g(p.start)} g (now ${g(b.proteinG)} g); more is welcome.")
        else appendLine("$whose protein must be ${g(p.start)}–${g(p.endInclusive)} g (now ${g(b.proteinG)} g).")
        appendLine("Each item's kcal must match its macros: 4 × proteinG + 4 × carbsG + 9 × fatG within 15 %.")
    }

    private fun StringBuilder.appendHardRules(input: MealPlanInput) {
        val d = input.diet
        appendLine()
        appendLine("HARD RULES:")
        appendLine("- Diet: ${d.dietType.label}. ${d.dietType.blurb}")
        if (d.dietType == DietType.JAIN) appendLine("- Jain: no onion, garlic, potato, carrot, beetroot, radish, ginger root or any other root or bulb vegetable; no mushrooms.")
        if (!input.rules.checker.isEmpty) {
            appendLine("- Never use any of these, as an item, an ingredient or in a step (each line is one food group with its synonyms):")
            input.rules.checker.promptList().lines().forEach { appendLine("  $it") }
        }
        if (d.allergies.isNotEmpty()) appendLine("- Allergies (serious; no traces, no 'optional' garnish): ${d.allergies.joinToString { it.label }}.")
        if (input.healthNotes.isNotBlank()) {
            appendLine("- The person wrote these health notes; keep food conservative and sensible for them, without medical advice:")
            appendLine("  \"${clean(input.healthNotes, 500)}\"")
        }
    }

    private fun clean(s: String, max: Int) = s.trim().take(max).replace('"', '\'')
    private fun g(v: Double?) = ((v ?: 0.0) * 10).roundToInt().div(10.0).toString().removeSuffix(".0")
}
