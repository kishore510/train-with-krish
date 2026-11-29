package dev.krishnabuilds.fitness.domain.plan

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.diet.FoodGroup
import dev.krishnabuilds.fitness.domain.diet.checker
import dev.krishnabuilds.fitness.domain.profile.Equipment
import dev.krishnabuilds.fitness.domain.workout.LoggedSet
import org.junit.Test
import java.time.LocalDate

class WeekRepeatTest {

    private val sourceStart = LocalDate.parse(PlanFixtures.WEEK_START)
    private val newStart = sourceStart.plusDays(7)
    private val lastWeek: Map<LocalDate, List<Meal>> = (0L until 7).associate { sourceStart.plusDays(it) to PlanFixtures.day(sourceStart.plusDays(it).toString()).meals }

    // ── Meals ──

    @Test fun `same target copies the week unchanged onto the next dates`() {
        val r = MealRepeat.repeat(lastWeek, sourceStart, newStart, PlanFixtures.mealRules)
        assertThat(r.toPlan).isEmpty()
        assertThat(r.days.keys.first()).isEqualTo(newStart)
        assertThat(r.days.getValue(newStart).date).isEqualTo(newStart.toString())
        assertThat(r.days.getValue(newStart).meals).isEqualTo(lastWeek.getValue(sourceStart))
        assertThat(r.portionChangePct).isEqualTo(0)
    }

    @Test fun `a new calorie target scales portions, amounts and macros together`() {
        val rules = PlanFixtures.mealRules.copy(dailyKcal = 2200, dailyProteinG = 120)
        val r = MealRepeat.repeat(lastWeek, sourceStart, newStart, rules)
        assertThat(r.toPlan).isEmpty()
        val day = r.days.getValue(newStart)
        assertThat(day.meals.sumOf { it.kcal }).isIn(2195..2205)
        assertThat(day.meals[0].ingredients[0].quantity).isEqualTo(110.0)
        assertThat(r.portionChangePct).isEqualTo(10)
    }

    @Test fun `a big change in target re-plans instead of stretching portions`() {
        val r = MealRepeat.repeat(lastWeek, sourceStart, newStart, PlanFixtures.mealRules.copy(dailyKcal = 1500))
        assertThat(r.days).isEmpty()
        assertThat(r.toPlan).hasSize(7)
    }

    @Test fun `days that break a new rule go to the AI, the rest are kept`() {
        // Dairy is now excluded: only the day edited to be dairy-free still passes.
        val rules = PlanFixtures.mealRules.copy(checker = DietRules(exclusions = setOf(FoodGroup.DAIRY)).checker())
        val edited = lastWeek.toMutableMap().also { m ->
            val wed = sourceStart.plusDays(2)
            m[wed] = m.getValue(wed).map { it.copy(name = it.name.replace("paneer", "tofu").replace("curd", "pickle").replace("buttermilk", "lemon water")) }
        }
        val r = MealRepeat.repeat(edited, sourceStart, newStart, rules)
        assertThat(r.days.keys).containsExactly(newStart.plusDays(2))
        assertThat(r.toPlan).hasSize(6)
        assertThat(r.toPlan.values.first().joinToString()).contains("Dairy")
    }

    @Test fun `a changed meal count and missing days are re-planned`() {
        val source = lastWeek - sourceStart.plusDays(3)
        val r = MealRepeat.repeat(source, sourceStart, newStart, PlanFixtures.mealRules)
        assertThat(r.toPlan.keys).containsExactly(newStart.plusDays(3))
        val five = MealRepeat.repeat(lastWeek, sourceStart, newStart, PlanFixtures.mealRules.copy(mealsPerDay = 5))
        assertThat(five.days).isEmpty()
    }

    @Test fun `amounts round to kitchen sizes`() {
        assertThat(MealRepeat.roundQuantity(107.0, QuantityUnit.G)).isEqualTo(105.0)
        assertThat(MealRepeat.roundQuantity(2.2, QuantityUnit.PIECE)).isEqualTo(2.0)
        assertThat(MealRepeat.roundQuantity(0.1, QuantityUnit.PIECE)).isEqualTo(0.5)
        assertThat(MealRepeat.roundQuantity(1.1, QuantityUnit.TSP)).isEqualTo(1.0)
        assertThat(MealRepeat.roundQuantity(7.4, QuantityUnit.ML)).isEqualTo(7.0)
    }

    // ── Workouts ──

    private val dates = listOf(0L, 2L, 4L).map { sourceStart.plusDays(it) }
    private val sessions = dates.associateWith { PlanFixtures.session(it.toString()) }
    private fun sets(day: LocalDate, reps: Int, kg: Double?, rpe: Int? = 7, n: Int = 3) =
        List(n) { LoggedSet("goblet_squat", day, reps, null, kg, rpe) }

    @Test fun `hitting the top of the range on every set adds weight`() {
        val logs = sets(dates[0], 12, 14.0)
        val r = WorkoutRepeat.repeat(sessions, sourceStart, newStart, PlanFixtures.workoutRules, logs)
        assertThat(r.ok).isTrue()
        assertThat(r.sessions.keys).containsExactly(newStart, newStart.plusDays(2), newStart.plusDays(4)).inOrder()
        assertThat(r.sessions.getValue(newStart).main[0].notes).contains("try 16 kg")
        assertThat(r.sessions.getValue(newStart).date).isEqualTo(newStart.toString())
        assertThat(r.sessions.getValue(newStart.plusDays(2)).main[0].notes).isEmpty()
        assertThat(r.progressed).isEqualTo(1)
    }

    @Test fun `bodyweight moves get more reps, misses stay, hard sets don't progress`() {
        val item = ExerciseItem("pushup", 3, reps = "8-12", restSec = 60)
        val day = dates[0]
        val bw = List(3) { LoggedSet("pushup", day, 12, null, null, 7) }
        assertThat(WorkoutRepeat.progress(item, bw, PlanFixtures.library["pushup"]).reps).isEqualTo("10-14")
        val missed = List(3) { i -> LoggedSet("goblet_squat", day, if (i == 2) 6 else 10, null, 14.0, 8) }
        val squat = ExerciseItem("goblet_squat", 3, reps = "8-12")
        assertThat(WorkoutRepeat.progress(squat, missed, null).notes).contains("stay at 14 kg")
        val tooHard = List(3) { LoggedSet("goblet_squat", day, 12, null, 14.0, 10) }
        assertThat(WorkoutRepeat.progress(squat, tooHard, null).notes).isEmpty()
        // An old progression note doesn't carry over when nothing was logged.
        assertThat(WorkoutRepeat.progress(squat.copy(notes = "Last week: something"), emptyList(), null).notes).isEmpty()
    }

    @Test fun `holds get longer and barbells go up in 2,5 kg steps`() {
        val plank = ExerciseItem("glute_bridge", 2, durationSec = 30)
        val held = List(2) { LoggedSet("glute_bridge", dates[0], null, 30, null, 6) }
        assertThat(WorkoutRepeat.progress(plank, held, null).durationSec).isEqualTo(35)
        assertThat(WorkoutRepeat.step(60.0, PlanFixtures.library["barbell_deadlift"])).isEqualTo(2.5)
        assertThat(WorkoutRepeat.step(8.0, PlanFixtures.library["goblet_squat"])).isEqualTo(1.0)
    }

    @Test fun `a week that no longer fits the profile can't be repeated`() {
        val fewer = WorkoutRepeat.repeat(sessions, sourceStart, newStart, PlanFixtures.workoutRules.copy(sessionsPerWeek = 4), emptyList())
        assertThat(fewer.ok).isFalse()
        val noDumbbells = WorkoutRepeat.repeat(sessions, sourceStart, newStart, PlanFixtures.workoutRules.copy(equipment = emptySet()), emptyList())
        assertThat(noDumbbells.ok).isFalse()
        assertThat(noDumbbells.problems.first().message).contains("doesn't have")
    }
}
