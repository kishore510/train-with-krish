package dev.krishnabuilds.fitness.domain.today

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.plan.MealSlot
import org.junit.Test
import java.time.LocalTime

class TodayRulesTest {

    @Test fun `streak counts back from today, or from yesterday if today is empty`() {
        assertThat(Streaks.current(setOf(10, 9, 8, 6), today = 10)).isEqualTo(3)
        assertThat(Streaks.current(setOf(9, 8), today = 10)).isEqualTo(2)
        assertThat(Streaks.current(setOf(7), today = 10)).isEqualTo(0)
        assertThat(Streaks.current(emptySet(), today = 10)).isEqualTo(0)
    }

    @Test fun `water pace is spread across the waking day`() {
        assertThat(NextUpRules.expectedWaterBy(LocalTime.of(6, 0), 3000)).isEqualTo(0)
        assertThat(NextUpRules.expectedWaterBy(LocalTime.of(14, 30), 3000)).isEqualTo(1500)
        assertThat(NextUpRules.expectedWaterBy(LocalTime.of(23, 0), 3000)).isEqualTo(3000)
    }

    @Test fun `behind on water comes first`() {
        val next = NextUpRules.compute(LocalTime.of(15, 0), waterMl = 250, waterTargetMl = 3000, journaledToday = false)
        assertThat(next).isInstanceOf(NextUp.Water::class.java)
    }

    @Test fun `otherwise the next meal is shown`() {
        val next = NextUpRules.compute(LocalTime.of(12, 0), waterMl = 2000, waterTargetMl = 3000, journaledToday = false, mealsPerDay = 3)
        assertThat(next).isEqualTo(NextUp.Meal(MealSlot.LUNCH, LocalTime.of(13, 0)))
        val snack = NextUpRules.compute(LocalTime.of(15, 0), waterMl = 2000, waterTargetMl = 3000, journaledToday = false, mealsPerDay = 4)
        assertThat(snack).isEqualTo(NextUp.Meal(MealSlot.SNACK, LocalTime.of(16, 30)))
    }

    @Test fun `evening asks for a journal entry, then winds down`() {
        assertThat(NextUpRules.compute(LocalTime.of(20, 0), 3000, 3000, journaledToday = false)).isEqualTo(NextUp.Journal)
        assertThat(NextUpRules.compute(LocalTime.of(21, 30), 3000, 3000, journaledToday = true)).isEqualTo(NextUp.WindDown)
    }
}
