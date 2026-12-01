package dev.krishnabuilds.fitness.domain.plan

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.diet.Allergen
import dev.krishnabuilds.fitness.domain.diet.Cuisine
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.diet.DietType
import dev.krishnabuilds.fitness.domain.diet.checker
import org.junit.Test
import java.io.File
import java.time.LocalDate
import kotlin.math.abs

class StarterMealsTest {

    private val dishes: StarterDishes by lazy {
        val file = listOf("src/main/assets/${StarterDishes.ASSET}", "app/src/main/assets/${StarterDishes.ASSET}").map(::File).first { it.exists() }
        StarterDishes.parse(file.readText())
    }

    private val start = LocalDate.of(2026, 11, 30)
    private val week = (0L until 7).map { start.plusDays(it) }

    private fun rules(diet: DietRules, kcal: Int, protein: Int) =
        MealRules(diet.checker(), diet.mealsPerDay, diet.maxCookMinutes, kcal, protein, preferences = diet.mealPreferences())

    @Test fun `every dish is well formed and its calories match its macros`() {
        assertThat(dishes.all.size).isAtLeast(40)
        dishes.all.forEach { d ->
            assertThat(d.id).matches("[a-z][a-z0-9_]*")
            assertThat(d.slots).isNotEmpty()
            assertThat(d.kcal).isIn(com.google.common.collect.Range.closed(100.0, 700.0))
            val meal = d.toMeal(d.slots.first())
            assertThat(abs(meal.kcal - (4 * meal.proteinG + 4 * meal.carbsG + 9 * meal.fatG))).isLessThan(1.0)
            assertThat(meal.ingredients.size).isIn(MealPlanValidator.INGREDIENT_COUNT)
            assertThat(meal.steps.size).isIn(MealPlanValidator.STEP_COUNT)
        }
    }

    @Test fun `every diet type gets a full week that passes the validator, at low and high targets`() {
        for (type in DietType.entries) for ((kcal, protein) in listOf(1300 to 85, 2000 to 110, 3000 to 140)) for (meals in 3..6) {
            val diet = DietRules(dietType = type, mealsPerDay = meals, maxCookMinutes = 30, cuisines = setOf(Cuisine.NORTH_INDIAN, Cuisine.SOUTH_INDIAN))
            val r = rules(diet, kcal, protein)
            val days = StarterMeals.days(dishes, r, diet.cuisines, week)
            assertThat(days.keys).containsExactlyElementsIn(week)
            days.forEach { (date, day) ->
                assertThat(MealPlanValidator.validateDay(day, date, r)).isInstanceOf(Validated.Valid::class.java)
                assertThat(day.meals.map { it.tags }).doesNotContain(emptyList<String>())
            }
        }
    }

    private val british = setOf(Cuisine.BRITISH, Cuisine.CONTINENTAL, Cuisine.MEDITERRANEAN)

    @Test fun `a British profile gets full weeks without Indian dishes`() {
        val indianNames = dishes.all.filter { it.cuisine.indian }.map { it.name }.toSet()
        for (type in DietType.entries - DietType.JAIN) for (meals in 3..5) {
            val diet = DietRules(dietType = type, mealsPerDay = meals, maxCookMinutes = 30, cuisines = british)
            val r = rules(diet, 2000, 110)
            val days = StarterMeals.days(dishes, r, diet.cuisines, week)
            assertThat(days.keys).containsExactlyElementsIn(week)
            val served = days.values.flatMap { d -> d.meals.map { it.name } }
            assertThat(served.filter { it in indianNames }).isEmpty()
            assertThat(days.values.map { d -> d.meals.first { it.slot == MealSlot.LUNCH }.name }.toSet().size).isAtLeast(3)
        }
    }

    @Test fun `non-Indian cuisines still get a full week at hard targets, borrowing dishes only if they must`() {
        for (cuisines in listOf(british, setOf(Cuisine.EAST_ASIAN), setOf(Cuisine.LATIN_AMERICAN), setOf(Cuisine.AFRICAN_CARIBBEAN), setOf(Cuisine.MIDDLE_EASTERN)))
            for (type in DietType.entries) for ((kcal, protein) in listOf(1300 to 85, 3000 to 140)) {
                val diet = DietRules(dietType = type, mealsPerDay = 4, maxCookMinutes = 30, cuisines = cuisines)
                val r = rules(diet, kcal, protein)
                val days = StarterMeals.days(dishes, r, diet.cuisines, week)
                assertThat(days.keys).containsExactlyElementsIn(week)
                days.forEach { (date, day) -> assertThat(MealPlanValidator.validateDay(day, date, r)).isInstanceOf(Validated.Valid::class.java) }
            }
    }

    @Test fun `common allergies still leave a full week`() {
        for (allergy in listOf(Allergen.GLUTEN, Allergen.DAIRY, Allergen.PEANUT, Allergen.TREE_NUT, Allergen.SOY)) {
            val diet = DietRules(dietType = DietType.VEGETARIAN, allergies = setOf(allergy), mealsPerDay = 4, maxCookMinutes = 30)
            val days = StarterMeals.days(dishes, rules(diet, 1800, 100), diet.cuisines, week)
            assertThat(days.keys).containsExactlyElementsIn(week)
        }
    }

    @Test fun `the week isn't the same day seven times`() {
        val diet = DietRules(dietType = DietType.VEGETARIAN, mealsPerDay = 4, maxCookMinutes = 30)
        val days = StarterMeals.days(dishes, rules(diet, 2000, 100), diet.cuisines, week)
        val lunches = days.values.map { d -> d.meals.first { it.slot == MealSlot.LUNCH }.name }.toSet()
        assertThat(lunches.size).isAtLeast(3)
    }

    @Test fun `a swap keeps the slot and calories and changes the dish`() {
        val diet = DietRules(dietType = DietType.VEGAN, mealsPerDay = 4, maxCookMinutes = 30)
        val r = rules(diet, 2000, 100)
        val day = StarterMeals.days(dishes, r, diet.cuisines, listOf(start)).getValue(start)
        val lunch = day.meals.first { it.slot == MealSlot.LUNCH }
        val swapped = StarterMeals.swap(dishes, r, diet.cuisines, lunch, day.meals.map { it.name }.toSet())!!
        assertThat(swapped.slot).isEqualTo(MealSlot.LUNCH)
        assertThat(swapped.name).isNotEqualTo(lunch.name)
        assertThat(abs(swapped.kcal - lunch.kcal).toDouble()).isAtMost(lunch.kcal * 0.1)
        assertThat(MealPlanValidator.validateMeal(swapped, r, MealSlot.LUNCH)).isInstanceOf(Validated.Valid::class.java)
    }
}
