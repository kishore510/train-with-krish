package dev.krishnabuilds.fitness.domain.today

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.plan.MealSlot
import org.junit.Test
import java.time.LocalTime

class NextUpPlanTest {
    private val planned = listOf(
        PlannedMeal(1, MealSlot.BREAKFAST, "Poha", 400, 15, eaten = true),
        PlannedMeal(2, MealSlot.SNACK, "Fruit", 150, 3, eaten = false),
        PlannedMeal(3, MealSlot.LUNCH, "Rajma chawal", 600, 25, eaten = false),
        PlannedMeal(4, MealSlot.SNACK, "Roasted chana", 200, 12, eaten = false),
        PlannedMeal(5, MealSlot.DINNER, "Paneer roti", 650, 35, eaten = false),
    )

    @Test fun `snacks pair with snack times in order`() {
        val s = NextUpRules.schedule(5, planned)
        assertThat(s.map { it.third?.id }).containsExactly(1L, 2L, 3L, 4L, 5L).inOrder()
    }

    @Test fun `next up shows the planned dish and skips eaten meals`() {
        // 7:50 with a full water target met: breakfast is eaten, so the 11:00 snack is next.
        val next = NextUpRules.compute(LocalTime.of(7, 50), waterMl = 3000, waterTargetMl = 2500, journaledToday = false, mealsPerDay = 5, planned = planned)
        assertThat(next).isEqualTo(NextUp.Meal(MealSlot.SNACK, LocalTime.of(11, 0), planned[1]))
    }

    @Test fun `without a plan the meal has no dish`() {
        val next = NextUpRules.compute(LocalTime.of(12, 30), 3000, 2500, false, 5)
        assertThat(next).isEqualTo(NextUp.Meal(MealSlot.LUNCH, LocalTime.of(13, 0), null))
    }

    @Test fun `a nutritionist plan's sections bring their own times`() {
        val sections = listOf(
            PlannedMeal(10, MealSlot.SNACK, "Protein shake", 172, 33, eaten = false, at = LocalTime.of(16, 30), title = "Evening snacks"),
            PlannedMeal(11, MealSlot.BREAKFAST, "Milk, fruit", 439, 15, eaten = true, at = LocalTime.of(8, 0), title = "Breakfast"),
            PlannedMeal(12, MealSlot.LUNCH, "Rice, dal", 695, 27, eaten = false, at = LocalTime.of(13, 0), title = "Lunch"),
        )
        val next = NextUpRules.compute(LocalTime.of(13, 50), 3000, 2500, false, mealsPerDay = 3, planned = sections)
        assertThat(next).isEqualTo(NextUp.Meal(MealSlot.SNACK, LocalTime.of(16, 30), sections[0]))
    }
}
