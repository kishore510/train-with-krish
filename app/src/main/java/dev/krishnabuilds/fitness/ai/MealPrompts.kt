package dev.krishnabuilds.fitness.ai

import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.diet.DietType
import dev.krishnabuilds.fitness.domain.plan.Meal
import dev.krishnabuilds.fitness.domain.plan.MealPreferenceRules
import dev.krishnabuilds.fitness.domain.plan.MealPlanValidator
import dev.krishnabuilds.fitness.domain.plan.MealRules
import java.time.LocalDate
import kotlin.math.roundToInt

/** Everything a meal prompt needs about one profile. No name, age or other personal
 *  details: only targets, diet rules and the person's own health notes. */
data class MealPlanInput(
    val rules: MealRules,
    val diet: DietRules,
    val carbsG: Int,
    val fatG: Int,
    val healthNotes: String = "",
    /** The person's own instructions for the plan, in their words, oldest first. */
    val instructions: List<String> = emptyList(),
) {
    /** The same input with [list] as the person's instructions; any instruction
     *  relaxes the meal count (see [MealRules.userInstructed]). */
    fun withInstructions(list: List<String>): MealPlanInput {
        val clean = list.map { it.trim() }.filter { it.isNotEmpty() }
        return copy(instructions = clean, rules = rules.copy(userInstructed = clean.isNotEmpty()))
    }
}

/** Ways to steer a single-meal swap. */
enum class SwapHint(val label: String, val instruction: String) {
    DIFFERENT("Something different", "Make it a clearly different dish from the current one."),
    MORE_PROTEIN("Higher protein", "Make it noticeably higher in protein than the current one, at similar calories."),
    QUICKER("Quicker", "Make it quicker to cook than the current one, ideally under 15 minutes."),
    LIGHTER("Lighter", "Make it lighter and easier to digest, with more vegetables."),
}

object MealPrompts {

    /** Stable across requests (so it caches well); the per-profile details go in the user turn. */
    val SYSTEM = """
        You are a dietitian and home cook who plans everyday meals for people cooking at home.
        You plan realistic, tasty dishes from the cuisines each person enjoys, with ingredients from an ordinary local grocery shop or supermarket.
        Your answer is checked by a program before anyone sees it. Any meal that breaks a hard rule is thrown away,
        so follow every hard rule exactly, including the forbidden-ingredient list and its synonyms.
        Answer with JSON that matches the schema and nothing else.
    """.trimIndent()

    /** [current] is the plan already saved for some of [dates]; when given, the model
     *  amends it (keeping what the instructions don't touch) rather than starting over. */
    fun weekPrompt(input: MealPlanInput, dates: List<LocalDate>, current: Map<LocalDate, List<Meal>> = emptyMap()): String = buildString {
        val r = input.rules
        appendLine("Plan meals for ${dates.size} day${if (dates.size == 1) "" else "s"}: ${dates.joinToString()}.")
        appendLine("Set schemaVersion to ${MealPlanValidator.SCHEMA_VERSION}, weekStart to ${dates.first()}, and list the days in exactly that order with exactly those dates.")
        appendLine("Set dailyTargets to kcal ${r.dailyKcal} and proteinG ${r.dailyProteinG}.")
        appendLine()
        appendTargets(input)
        appendLine()
        appendLine("Each day has ${r.mealsPerDay} meals: one BREAKFAST, one LUNCH, one DINNER" + snackText(r.mealsPerDay) + ".")
        if (r.userInstructed) {
            appendLine("If the person's instructions below ask for it, a day may have more or fewer SNACKs (at most ${r.allowedMealCount.last} meals), but always exactly one BREAKFAST, one LUNCH and one DINNER.")
        }
        appendLine("List them in eating order (breakfast first, dinner last; an evening snack may come after dinner).")
        appendHardRules(input)
        appendLine()
        appendLine("Variety: no dish more than twice in the plan; rotate grains, pulses and vegetables; leftovers can reappear as the next day's lunch.")
        appendInstructions(input, overridesVariety = true)
        val shown = dates.filter { !current[it].isNullOrEmpty() }
        if (shown.isNotEmpty()) {
            appendLine()
            appendLine("This is the plan saved now. Change it to follow the person's instructions; keep dishes the instructions don't affect where the day's targets still allow:")
            shown.forEach { d -> appendLine("- $d: " + current.getValue(d).joinToString("; ") { "${it.slot.name.lowercase()}: ${it.name}" }) }
        }
    }

    fun swapPrompt(input: MealPlanInput, day: LocalDate, current: Meal, others: List<Meal>, hint: SwapHint?, fridge: String): String = buildString {
        val target = slotTarget(input.rules, others)
        appendLine("Suggest one replacement ${current.slot.name} for $day.")
        appendLine("It replaces: \"${current.name}\" (${current.kcal} kcal, ${current.proteinG.roundToInt()} g protein).")
        if (others.isNotEmpty()) appendLine("The rest of that day: " + others.joinToString("; ") { "${it.slot.name.lowercase()}: ${it.name} (${it.kcal} kcal)" } + ".")
        appendLine("Aim for about ${target.kcal} kcal and at least ${target.proteinG} g protein, so the day stays on target.")
        appendLine("Set slot to ${current.slot.name}.")
        hint?.let { appendLine(it.instruction) }
        if (fridge.isNotBlank()) appendLine("Use mainly what's already in the kitchen: ${fridge.trim()}. Staples like spices, oil and flour are fine to add.")
        appendHardRules(input)
        appendInstructions(input, overridesVariety = false)
    }

    private fun StringBuilder.appendInstructions(input: MealPlanInput, overridesVariety: Boolean) {
        if (input.instructions.isEmpty()) return
        appendLine()
        appendLine("THE PERSON'S OWN INSTRUCTIONS (they typed these themselves; follow them exactly).")
        if (!overridesVariety) appendLine("This swap is itself their request for this one meal, so where an instruction fixes this exact meal, the swap wins; follow the rest.")
        if (overridesVariety) appendLine("They override the variety rule and the usual number of meals. If they ask for the same meal every day, use the identical dish, amounts and macros each day, and plan the other meals around it.")
        appendLine("They do not override the HARD RULES (forbidden foods, allergies, diet, cooking time) or the daily calorie and protein ranges: fit the other meals around them so each day still lands on target.")
        appendLine("Where they name a dish with amounts, work out its macros from those amounts.")
        input.instructions.take(MAX_INSTRUCTIONS).forEachIndexed { i, text ->
            appendLine("${i + 1}. \"${text.take(MAX_INSTRUCTION_CHARS).replace('"', '\'')}\"")
        }
    }

    /** Caps so a long list can't crowd out the rules in the prompt. */
    const val MAX_INSTRUCTIONS = 12
    const val MAX_INSTRUCTION_CHARS = 400

    data class SlotTarget(val kcal: Int, val proteinG: Int)

    /** What one meal should bring so the day still lands on target. */
    fun slotTarget(rules: MealRules, others: List<Meal>): SlotTarget {
        val share = rules.dailyKcal / rules.mealsPerDay
        val kcal = (rules.dailyKcal - others.sumOf { it.kcal }).coerceIn(maxOf(150, share / 2), minOf(1200, share * 2))
        val protein = (rules.dailyProteinG - others.sumOf { it.proteinG }).roundToInt().coerceIn(5, 60)
        return SlotTarget((kcal / 10) * 10, protein)
    }

    private fun StringBuilder.appendTargets(input: MealPlanInput) {
        val r = input.rules
        val low = (r.dailyKcal * (1 - MealPlanValidator.DAILY_KCAL_TOLERANCE)).toInt()
        val high = (r.dailyKcal * (1 + MealPlanValidator.DAILY_KCAL_TOLERANCE)).toInt()
        val minProtein = (r.dailyProteinG * MealPlanValidator.MIN_PROTEIN_FRACTION).toInt()
        appendLine("Daily targets: about ${r.dailyKcal} kcal (each day's total must be between $low and $high),")
        appendLine("protein about ${r.dailyProteinG} g (never under $minProtein g a day), carbs about ${input.carbsG} g, fat about ${input.fatG} g.")
        appendLine("Spread protein across the meals rather than loading one meal.")
    }

    private fun StringBuilder.appendHardRules(input: MealPlanInput) {
        val r = input.rules
        val d = input.diet
        appendLine()
        appendLine("HARD RULES:")
        appendLine("- Diet: ${d.dietType.label}. ${d.dietType.blurb}")
        if (d.dietType == DietType.JAIN) appendLine("- Jain: no onion, garlic, potato, carrot, beetroot, radish, ginger root or any other root or bulb vegetable; no mushrooms.")
        if (!r.checker.isEmpty) {
            appendLine("- Never use any of these, as a dish, an ingredient or in a step (each line is one food group with its synonyms):")
            r.checker.promptList().lines().forEach { appendLine("  $it") }
        }
        if (d.allergies.isNotEmpty()) {
            appendLine("- Allergies (serious; no traces, no 'optional' garnish): ${d.allergies.joinToString { it.label }}.")
        }
        appendLine("- Cooking time (cookMinutes, prep included) at most ${r.maxCookMinutes} minutes per meal.")
        appendLine("- kcal per meal ${MealPlanValidator.KCAL_PER_MEAL.first}–${MealPlanValidator.KCAL_PER_MEAL.last}, and it must match the macros: 4 × proteinG + 4 × carbsG + 9 × fatG within 15 %.")
        appendLine("- ${MealPlanValidator.INGREDIENT_COUNT.first}–${MealPlanValidator.INGREDIENT_COUNT.last} ingredients, each with a quantity above 0, a unit (g, ml, piece, tbsp, tsp or cup) and an aisle. Name ingredients plainly, e.g. " + (if (d.eatsIndian) "\"moong dal\", \"paneer\", \"tomato\"." else "\"red lentils\", \"chicken breast\", \"tomato\"."))
        appendLine("- ${MealPlanValidator.STEP_COUNT.first}–${MealPlanValidator.STEP_COUNT.last} short steps. servings is 1 unless the recipe is meant to be batch-cooked.")
        if (d.cuisines.isNotEmpty()) appendLine("- Cuisines to draw from: ${d.cuisines.joinToString { it.label }}. Set cuisine to one of these names.")
        if (!d.eatsIndian) appendLine("- No Indian dishes or Indian-only ingredients (no dal, paneer, atta or masala blends) unless the person's instructions ask for them; use ingredients a supermarket in the UK, Europe or US stocks, named in plain English.")
        MealPreferenceRules.promptLines(r.preferences).takeIf { it.isNotEmpty() }?.let { lines ->
            appendLine()
            lines.forEach { appendLine(it) }
        }
        if (input.healthNotes.isNotBlank()) {
            appendLine()
            appendLine("The person wrote these health notes. Keep meals conservative and sensible for them; don't give medical advice:")
            appendLine("\"${input.healthNotes.trim().take(500)}\"")
        }
    }

    private fun snackText(mealsPerDay: Int): String = when (val snacks = mealsPerDay - 3) {
        0 -> ""
        1 -> " and one SNACK"
        else -> " and $snacks SNACKs"
    }
}
