package dev.krishnabuilds.fitness.domain.plan

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.ai.MealPlanInput
import dev.krishnabuilds.fitness.ai.MealPrompts
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures.mealRules
import dev.krishnabuilds.fitness.domain.today.NextUpRules
import dev.krishnabuilds.fitness.domain.today.PlannedMeal
import dev.krishnabuilds.fitness.ui.meals.MealsViewModel
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** The person's own instructions ("same breakfast every day", "add a whey shake"). */
class UserInstructionsTest {
    private val date = LocalDate.parse(PlanFixtures.WEEK_START)
    private val shake = PlanFixtures.meal(MealSlot.SNACK, "Whey protein shake", 150, 25.0, 6.0, 2.0)
    private val input = MealPlanInput(mealRules, PlanFixtures.vegNoEgg, 240, 60)

    /** The fixture day, trimmed so an added shake keeps it on target. */
    private fun dayWithShake(): MealDay {
        val d = PlanFixtures.day(date.toString())
        return d.copy(meals = d.meals.map { if (it.slot == MealSlot.LUNCH) it.copy(kcal = 450, carbsG = 48.0) else it } + shake)
    }

    @Test fun `an extra meal is rejected without instructions`() {
        assertThat(MealPlanValidator.validateDay(dayWithShake(), date, mealRules)).isInstanceOf(Validated.Invalid::class.java)
    }

    @Test fun `an extra meal passes once the person asked for it`() {
        val rules = input.withInstructions(listOf("Add a whey protein shake in the evening")).rules
        assertThat(rules.userInstructed).isTrue()
        assertThat(MealPlanValidator.validateDay(dayWithShake(), date, rules)).isInstanceOf(Validated.Valid::class.java)
    }

    @Test fun `instructions never lift the calorie, protein or one-dinner rules`() {
        val rules = input.withInstructions(listOf("Two dinners")).rules
        val d = PlanFixtures.day(date.toString())
        val twoDinners = d.copy(meals = d.meals + d.meals.last())
        assertThat(MealPlanValidator.validateDay(twoDinners, date, rules)).isInstanceOf(Validated.Invalid::class.java)
    }

    @Test fun `blank instructions change nothing`() {
        val i = input.withInstructions(listOf("  ", ""))
        assertThat(i.instructions).isEmpty()
        assertThat(i.rules.userInstructed).isFalse()
    }

    @Test fun `week prompt carries the instructions and the current plan`() {
        val i = input.withInstructions(listOf("Same breakfast every day: shredded wheat with milk"))
        val p = MealPrompts.weekPrompt(i, listOf(date), mapOf(date to PlanFixtures.day(date.toString()).meals))
        assertThat(p).contains("THE PERSON'S OWN INSTRUCTIONS")
        assertThat(p).contains("\"Same breakfast every day: shredded wheat with milk\"")
        assertThat(p).contains("override the variety rule")
        assertThat(p).contains("This is the plan saved now")
        assertThat(p).contains("breakfast: Moong dal chilla with paneer")
    }

    @Test fun `prompts without instructions are unchanged in spirit`() {
        val p = MealPrompts.weekPrompt(input, listOf(date))
        assertThat(p).doesNotContain("INSTRUCTIONS")
        assertThat(p).doesNotContain("plan saved now")
    }

    @Test fun `an added snack gets a time of its own`() {
        val planned = dayWithShake().meals.mapIndexed { i, m -> PlannedMeal(i.toLong(), m.slot, m.name, m.kcal, m.proteinG.toInt(), eaten = false) }
        val times = NextUpRules.schedule(4, planned)
        assertThat(times.mapNotNull { it.third }).hasSize(5)
        assertThat(times.map { it.second }).contains(LocalTime.of(11, 0))
    }

    @Test fun `amending skips today once something is eaten`() {
        assertThat(MealsViewModel.amendStart(date, todayHasEaten = false)).isEqualTo(date)
        assertThat(MealsViewModel.amendStart(date, todayHasEaten = true)).isEqualTo(date.plusDays(1))
    }
}
