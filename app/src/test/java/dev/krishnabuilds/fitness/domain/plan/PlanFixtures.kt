package dev.krishnabuilds.fitness.domain.plan

import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.diet.DietType
import dev.krishnabuilds.fitness.domain.diet.FoodGroup
import dev.krishnabuilds.fitness.domain.diet.checker
import dev.krishnabuilds.fitness.domain.exercise.Exercise
import dev.krishnabuilds.fitness.domain.exercise.ExerciseKind
import dev.krishnabuilds.fitness.domain.profile.BodyArea
import dev.krishnabuilds.fitness.domain.profile.Equipment

object PlanFixtures {
    const val WEEK_START = "2026-11-30"

    val vegNoEgg = DietRules(dietType = DietType.VEGETARIAN, exclusions = setOf(FoodGroup.EGG), mealsPerDay = 4, maxCookMinutes = 30)

    val mealRules = MealRules(checker = vegNoEgg.checker(), mealsPerDay = 4, maxCookMinutes = 30, dailyKcal = 2000, dailyProteinG = 110)

    fun meal(slot: MealSlot, name: String, kcal: Int, p: Double, c: Double, f: Double, ingredients: List<String> = listOf("moong dal")) = Meal(
        slot = slot,
        name = name,
        kcal = kcal,
        proteinG = p,
        carbsG = c,
        fatG = f,
        cookMinutes = 20,
        ingredients = ingredients.map { Ingredient(it, 100.0, QuantityUnit.G, Aisle.PULSES) },
        steps = listOf("Cook it.", "Serve hot."),
    )

    // 4p + 4c + 9f roughly equals kcal for each; the day totals 2000 kcal and 112 g protein.
    fun day(date: String) = MealDay(
        date,
        listOf(
            meal(MealSlot.BREAKFAST, "Moong dal chilla with paneer", 450, 28.0, 50.0, 15.0),
            meal(MealSlot.LUNCH, "Rajma chawal with curd", 600, 30.0, 85.0, 15.0),
            meal(MealSlot.SNACK, "Roasted chana and buttermilk", 250, 16.0, 30.0, 7.0),
            meal(MealSlot.DINNER, "Tofu bhurji with roti", 700, 38.0, 80.0, 25.0),
        ),
    )

    fun validPlan(): MealPlan = MealPlan(
        schemaVersion = 1,
        weekStart = WEEK_START,
        dailyTargets = DailyTargets(2000, 110),
        days = (0 until 7).map { day(java.time.LocalDate.parse(WEEK_START).plusDays(it.toLong()).toString()) },
    )

    // ── Workouts ──
    private fun ex(id: String, kind: ExerciseKind, eq: Set<Equipment> = emptySet(), stresses: Set<BodyArea> = emptySet()) =
        Exercise(id, id.replace('_', ' '), kind, listOf("full body"), eq, 1, "Brace and breathe.", stresses, benefit = "Builds strength you use every day.")

    val library: Map<String, Exercise> = listOf(
        ex("wu_arm_circles", ExerciseKind.WARMUP),
        ex("wu_leg_swings", ExerciseKind.WARMUP),
        ex("goblet_squat", ExerciseKind.MAIN, setOf(Equipment.DUMBBELLS), setOf(BodyArea.KNEE)),
        ex("pushup", ExerciseKind.MAIN, stresses = setOf(BodyArea.WRIST)),
        ex("glute_bridge", ExerciseKind.MAIN),
        ex("barbell_deadlift", ExerciseKind.MAIN, setOf(Equipment.BARBELL), setOf(BodyArea.LOWER_BACK)),
        ex("cd_hamstring_stretch", ExerciseKind.COOLDOWN),
        ex("cd_child_pose", ExerciseKind.COOLDOWN),
    ).associateBy { it.id }

    val workoutRules = WorkoutRules(library = library, equipment = setOf(Equipment.DUMBBELLS), sessionsPerWeek = 3, maxMinutes = 45)

    fun session(date: String, main: List<ExerciseItem> = listOf(ExerciseItem("goblet_squat", 3, reps = "8-12", restSec = 75, targetRpe = 7))) = WorkoutSession(
        date = date,
        title = "Lower body",
        estimatedMinutes = 40,
        warmup = listOf(ExerciseItem("wu_arm_circles", 1, reps = "10"), ExerciseItem("wu_leg_swings", 1, reps = "10/side")),
        main = main,
        cooldown = listOf(ExerciseItem("cd_hamstring_stretch", 1, durationSec = 40), ExerciseItem("cd_child_pose", 1, durationSec = 60)),
    )

    fun validWorkout() = WorkoutPlan(1, WEEK_START, listOf(session("2026-11-30"), session("2026-12-02"), session("2026-12-04")))
}
