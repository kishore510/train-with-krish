package dev.krishnabuilds.fitness.ai

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.diet.Allergen
import dev.krishnabuilds.fitness.domain.diet.Cuisine
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.diet.DietType
import dev.krishnabuilds.fitness.domain.diet.FoodGroup
import dev.krishnabuilds.fitness.domain.diet.checker
import dev.krishnabuilds.fitness.domain.plan.MealRules
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures
import org.junit.Test
import java.time.LocalDate

class MealPromptsTest {
    private val diet = DietRules(DietType.VEGETARIAN, setOf(FoodGroup.EGG), listOf("capsicum"), setOf(Allergen.PEANUT), maxCookMinutes = 20, mealsPerDay = 5)
    private val input = MealPlanInput(MealRules(diet.checker(), 5, 20, 1800, 100), diet, 220, 50, healthNotes = "Mild acidity")
    private val dates = listOf(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 1))

    @Test fun `week prompt carries every hard rule the validator checks`() {
        val p = MealPrompts.weekPrompt(input, dates)
        assertThat(p).contains("2026-11-30, 2026-12-01")
        assertThat(p).contains("one BREAKFAST, one LUNCH, one DINNER and 2 SNACKs")
        assertThat(p).contains("between 1530 and 2070")
        assertThat(p).contains("never under 85 g")
        assertThat(p).contains("at most 20 minutes")
        // Synonyms from the same catalogue the checker uses.
        assertThat(p).contains("mayonnaise")
        assertThat(p).contains("capsicum")
        assertThat(p).contains("Allergies (serious")
        assertThat(p).contains("Peanut")
        assertThat(p).contains("Mild acidity")
    }

    @Test fun `prompts follow the profile's cuisines, not one country`() {
        assertThat(MealPrompts.SYSTEM).doesNotContain("India")
        assertThat(MealPrompts.weekPrompt(input, dates)).doesNotContain("No Indian dishes")
        val british = diet.copy(cuisines = setOf(Cuisine.BRITISH, Cuisine.MEDITERRANEAN))
        val p = MealPrompts.weekPrompt(input.copy(diet = british), dates)
        assertThat(p).contains("British & Irish, Mediterranean")
        assertThat(p).contains("No Indian dishes")
        assertThat(p).doesNotContain("moong dal")
    }

    @Test fun `swap prompt asks for what keeps the day on target`() {
        val day = PlanFixtures.day("2026-11-30")
        val current = day.meals[1]
        val p = MealPrompts.swapPrompt(input, dates[0], current, day.meals - current, SwapHint.QUICKER, "spinach, tofu")
        assertThat(p).contains("replacement LUNCH")
        assertThat(p).contains(current.name)
        assertThat(p).contains("spinach, tofu")
        assertThat(p).contains(SwapHint.QUICKER.instruction)
    }

    @Test fun `slot target fills the gap but stays sensible`() {
        val rules = PlanFixtures.mealRules // 2000 kcal, 4 meals
        val others = PlanFixtures.day("2026-11-30").meals.drop(1) // 1550 kcal without breakfast
        assertThat(MealPrompts.slotTarget(rules, others).kcal).isEqualTo(450)
        assertThat(MealPrompts.slotTarget(rules, others + others).kcal).isEqualTo(250) // floor at half a share
    }
}
