package dev.krishnabuilds.fitness.domain.plan

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.diet.DietType
import dev.krishnabuilds.fitness.domain.diet.FoodItem
import dev.krishnabuilds.fitness.domain.diet.Liking
import dev.krishnabuilds.fitness.domain.diet.checker
import dev.krishnabuilds.fitness.domain.diet.onlyTheseMeats
import dev.krishnabuilds.fitness.domain.diet.withLiking
import org.junit.Test
import java.time.LocalDate

class MealPreferenceRulesTest {

    /** Loves chicken, lamb and fish are fine, every other meat is avoided. */
    private val diet = DietRules(dietType = DietType.NON_VEGETARIAN, mealsPerDay = 4)
        .withLiking(FoodItem.CHICKEN, Liking.LOVE)
        .onlyTheseMeats(setOf(FoodItem.CHICKEN, FoodItem.LAMB, FoodItem.FISH))
    private val prefs = diet.mealPreferences()
    private val rules = PlanFixtures.mealRules.copy(checker = diet.checker(), preferences = prefs)
    private val start = LocalDate.parse(PlanFixtures.WEEK_START)

    private fun dinner(name: String, ingredient: String) = PlanFixtures.meal(MealSlot.DINNER, name, 700, 38.0, 80.0, 25.0, listOf(ingredient))

    private fun day(i: Int, dinner: Meal): MealDay {
        val base = PlanFixtures.day(start.plusDays(i.toLong()).toString())
        return base.copy(meals = base.meals.map { if (it.slot == MealSlot.DINNER) dinner else it })
    }

    @Test fun `preferences come from the marks`() {
        assertThat(prefs.lovedMeat).containsExactly(FoodItem.CHICKEN)
        assertThat(prefs.avoidsSomeMeat).isTrue()
        assertThat(DietRules(dietType = DietType.NON_VEGETARIAN).mealPreferences().avoidsSomeMeat).isFalse()
    }

    @Test fun `a dish must name its meat when some meat is avoided`() {
        assertThat(MealPreferenceRules.unnamedMeat(dinner("Keema matar", "keema"), prefs)).contains("without saying which meat")
        assertThat(MealPreferenceRules.unnamedMeat(dinner("Chicken keema matar", "chicken mince"), prefs)).isNull()
        assertThat(MealPreferenceRules.unnamedMeat(dinner("Soya keema", "soya keema"), prefs)).isNull()
        assertThat(MealPreferenceRules.unnamedMeat(dinner("Keema matar", "keema"), MealPreferences.NONE)).isNull()
        val v = MealPlanValidator.validateMeal(dinner("Keema pav", "keema"), rules)
        assertThat(v).isInstanceOf(Validated.Invalid::class.java)
    }

    @Test fun `avoided meat fails the validator, fine meat passes`() {
        assertThat(MealPlanValidator.validateMeal(dinner("Pork vindaloo", "pork"), rules)).isInstanceOf(Validated.Invalid::class.java)
        assertThat(MealPlanValidator.validateMeal(dinner("Lamb curry", "lamb"), rules)).isInstanceOf(Validated.Valid::class.java)
    }

    @Test fun `a week heavy on other meat asks for the fewest days to redo`() {
        // 5 lamb dinners, 2 chicken: 2 of 7 loved; 60 % of 7 is 5, so 3 days go back.
        val week = (0 until 7).associate { i ->
            val d = if (i < 5) dinner("Lamb curry", "lamb") else dinner("Chicken curry", "chicken")
            start.plusDays(i.toLong()) to day(i, d)
        }
        assertThat(MealPreferenceRules.balance(week.values, prefs)).isEqualTo(MealPreferenceRules.Balance(7, 2))
        val redo = MealPreferenceRules.rebalance(week, prefs)
        assertThat(redo).hasSize(3)
        assertThat(redo.values.flatten().first().message).contains("loves chicken")
    }

    @Test fun `a week that is mostly loved meat is left alone`() {
        val week = (0 until 7).associate { i ->
            val d = if (i < 2) dinner("Fish curry", "rohu fish") else dinner("Chicken curry", "chicken")
            start.plusDays(i.toLong()) to day(i, d)
        }
        assertThat(MealPreferenceRules.rebalance(week, prefs)).isEmpty()
    }

    @Test fun `the prompt names loves and asks for named meat`() {
        val lines = MealPreferenceRules.promptLines(prefs.copy(loved = prefs.loved + FoodItem.OKRA))
        assertThat(lines.joinToString("\n")).contains("Loves chicken")
        assertThat(lines.joinToString("\n")).contains("okra")
        assertThat(lines.joinToString("\n")).contains("name the meat")
        assertThat(rules.checker.promptList()).contains("Pork, ham & bacon (they marked it Avoid)")
    }
}
