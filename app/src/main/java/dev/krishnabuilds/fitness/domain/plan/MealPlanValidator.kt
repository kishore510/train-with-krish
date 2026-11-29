package dev.krishnabuilds.fitness.domain.plan

import dev.krishnabuilds.fitness.domain.diet.ExclusionChecker
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlin.math.abs

/** The per-profile rules a meal plan must satisfy. Built from the profile's
 *  [dev.krishnabuilds.fitness.domain.diet.DietRules] and nutrition targets. */
data class MealRules(
    val checker: ExclusionChecker,
    val mealsPerDay: Int,
    val maxCookMinutes: Int,
    val dailyKcal: Int,
    val dailyProteinG: Int,
    val days: Int = 7,
    /** The person gave their own instructions for the plan. Those override the usual
     *  meal count: a day may drop or add snacks (e.g. "add a whey shake in the
     *  evening"), but still has one breakfast, lunch and dinner. */
    val userInstructed: Boolean = false,
    /** Loves and the "name the meat" rule; Avoids are already in [checker]. */
    val preferences: MealPreferences = MealPreferences.NONE,
) {
    val allowedMealCount: IntRange
        get() = if (userInstructed) 3..maxOf(mealsPerDay, 3) + MealPlanValidator.MAX_EXTRA_MEALS else mealsPerDay..mealsPerDay
}

/**
 * Re-checks everything the prompt asked for, in code. A plan is only saved if this
 * returns [Validated.Valid]; otherwise the violations go back to the model.
 */
object MealPlanValidator {

    const val SCHEMA_VERSION = 1
    val KCAL_PER_MEAL = 50..1500
    const val MACRO_TOLERANCE = 0.15
    const val DAILY_KCAL_TOLERANCE = 0.15
    const val MIN_PROTEIN_FRACTION = 0.85
    val INGREDIENT_COUNT = 1..25
    val STEP_COUNT = 1..15
    /** How many meals beyond the profile's setting the person's instructions may add. */
    const val MAX_EXTRA_MEALS = 3

    fun parseAndValidate(json: String, rules: MealRules): Validated<MealPlan> =
        when (val parsed = PlanJson.parse(MealPlan.serializer(), json)) {
            is Validated.Invalid -> parsed
            is Validated.Valid -> validate(parsed.value, rules)
        }

    fun validate(plan: MealPlan, rules: MealRules): Validated<MealPlan> {
        val v = ViolationCollector()
        v.check(plan.schemaVersion == SCHEMA_VERSION, "schemaVersion") { "must be $SCHEMA_VERSION" }
        val weekStart = parseDate(plan.weekStart)
        v.check(weekStart != null, "weekStart") { "\"${plan.weekStart}\" is not a yyyy-MM-dd date" }
        v.check(plan.days.size == rules.days, "days") { "must have ${rules.days} days, has ${plan.days.size}" }

        plan.days.forEachIndexed { d, day ->
            val dp = "days[$d]"
            val date = parseDate(day.date)
            v.check(date != null, "$dp.date") { "\"${day.date}\" is not a yyyy-MM-dd date" }
            if (weekStart != null && date != null) {
                v.check(date == weekStart.plusDays(d.toLong()), "$dp.date") { "should be ${weekStart.plusDays(d.toLong())}" }
            }
            validateDay(day, dp, rules, v)
        }
        return v.result(plan)
    }

    /**
     * One day on its own, for keeping the good days of a plan and regenerating only
     * the rest. The date must be [expected]; paths start with the date so a retry
     * prompt names the day.
     */
    fun validateDay(day: MealDay, expected: LocalDate, rules: MealRules): Validated<MealDay> {
        val v = ViolationCollector()
        val dp = "day ${expected}"
        v.check(parseDate(day.date) == expected, dp) { "date \"${day.date}\" should be $expected" }
        validateDay(day, dp, rules, v)
        return v.result(day)
    }

    /** For single-item regeneration ("swap this lunch"): the same per-meal rules. */
    fun validateMeal(meal: Meal, rules: MealRules, expectedSlot: MealSlot? = null): Validated<Meal> {
        val v = ViolationCollector()
        if (expectedSlot != null) v.check(meal.slot == expectedSlot, "slot") { "must be $expectedSlot" }
        validateMealInto(meal, "meal", rules, v)
        return v.result(meal)
    }

    private fun validateDay(day: MealDay, dp: String, rules: MealRules, v: ViolationCollector) {
        val count = rules.allowedMealCount
        v.check(day.meals.size in count, "$dp.meals") {
            if (count.first == count.last) "must have ${count.first} meals, has ${day.meals.size}"
            else "must have ${count.first}–${count.last} meals, has ${day.meals.size}"
        }
        for (slot in listOf(MealSlot.BREAKFAST, MealSlot.LUNCH, MealSlot.DINNER)) {
            val count = day.meals.count { it.slot == slot }
            v.check(count == 1, "$dp.meals") { "must have exactly one $slot, has $count" }
        }
        day.meals.forEachIndexed { m, meal -> validateMealInto(meal, "$dp.meals[$m]", rules, v) }

        val kcal = day.meals.sumOf { it.kcal }
        val low = (rules.dailyKcal * (1 - DAILY_KCAL_TOLERANCE)).toInt()
        val high = (rules.dailyKcal * (1 + DAILY_KCAL_TOLERANCE)).toInt()
        v.check(kcal in low..high, dp) { "day total is $kcal kcal, must be $low–$high (target ${rules.dailyKcal})" }
        val protein = day.meals.sumOf { it.proteinG }
        val minProtein = rules.dailyProteinG * MIN_PROTEIN_FRACTION
        v.check(protein >= minProtein, dp) { "day protein is ${protein.toInt()} g, must be at least ${minProtein.toInt()} g" }
    }

    private fun validateMealInto(meal: Meal, p: String, rules: MealRules, v: ViolationCollector) {
        v.check(meal.name.isNotBlank(), "$p.name") { "is empty" }
        v.check(meal.kcal in KCAL_PER_MEAL, "$p.kcal") { "${meal.kcal} is outside ${KCAL_PER_MEAL.first}–${KCAL_PER_MEAL.last}" }
        v.check(meal.proteinG >= 0 && meal.carbsG >= 0 && meal.fatG >= 0, p) { "macros must not be negative" }
        val fromMacros = 4 * meal.proteinG + 4 * meal.carbsG + 9 * meal.fatG
        val tolerance = maxOf(meal.kcal * MACRO_TOLERANCE, 40.0)
        v.check(abs(fromMacros - meal.kcal) <= tolerance, "$p.kcal") {
            "${meal.kcal} kcal doesn't match its macros (4×P + 4×C + 9×F = ${fromMacros.toInt()})"
        }
        v.check(meal.cookMinutes in 0..rules.maxCookMinutes, "$p.cookMinutes") {
            "${meal.cookMinutes} min is over the ${rules.maxCookMinutes} min limit"
        }
        v.check(meal.servings in 1..8, "$p.servings") { "must be 1–8" }
        v.check(meal.ingredients.size in INGREDIENT_COUNT, "$p.ingredients") { "must have ${INGREDIENT_COUNT.first}–${INGREDIENT_COUNT.last} items" }
        meal.ingredients.forEachIndexed { i, ing ->
            v.check(ing.name.isNotBlank(), "$p.ingredients[$i].name") { "is empty" }
            v.check(ing.quantity > 0, "$p.ingredients[$i].quantity") { "must be greater than 0" }
        }
        v.check(meal.steps.size in STEP_COUNT && meal.steps.all { it.isNotBlank() }, "$p.steps") {
            "must have ${STEP_COUNT.first}–${STEP_COUNT.last} non-empty steps"
        }
        rules.checker.checkDish(meal.name, meal.ingredients.map { it.name }, meal.steps).forEach { hit ->
            v.violations += Violation(p, "\"${meal.name}\": $hit, which this profile never eats. Replace the dish.")
        }
        MealPreferenceRules.unnamedMeat(meal, rules.preferences)?.let { v.violations += Violation("$p.name", it) }
    }

    private fun parseDate(s: String): LocalDate? = try {
        LocalDate.parse(s)
    } catch (_: DateTimeParseException) {
        null
    }
}
