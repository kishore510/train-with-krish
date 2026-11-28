package dev.krishnabuilds.fitness.ui

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import dev.krishnabuilds.fitness.data.db.MealEntity
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.plan.Aisle
import dev.krishnabuilds.fitness.domain.plan.GroceryList
import dev.krishnabuilds.fitness.domain.plan.Ingredient
import dev.krishnabuilds.fitness.domain.plan.MealSlot
import dev.krishnabuilds.fitness.domain.plan.QuantityUnit
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import dev.krishnabuilds.fitness.ui.meals.GroceryContent
import dev.krishnabuilds.fitness.ui.meals.GroceryState
import dev.krishnabuilds.fitness.ui.meals.MealDetailContent
import dev.krishnabuilds.fitness.ui.meals.MealsActions
import dev.krishnabuilds.fitness.ui.meals.MealsContent
import dev.krishnabuilds.fitness.ui.meals.MealsUiState
import dev.krishnabuilds.fitness.ui.theme.FitnessTheme
import dev.krishnabuilds.fitness.work.PlanJob
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Renders the Meals screens for a look without a phone (PNG files only with -Dscreenshots=true). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h1500dp-xxhdpi", sdk = [35])
class MealsRenderTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.of(2026, 11, 30)
    private val profile = Profile(
        id = 1, name = "Krish", avatarEmoji = "🏋️", colorIndex = 0, birthYear = 1989, sex = Sex.MALE, heightCm = 175.0,
        weightKg = 76.0, goal = Goal.LOSE_FAT, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(),
        workoutDaysPerWeek = 4, workoutMinutes = 45, limitations = emptySet(), healthNotes = "",
        diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH,
    )

    private fun meal(id: Long, slot: MealSlot, name: String, kcal: Int, p: Double, c: Double, f: Double, eaten: Boolean = false) = MealEntity(
        id = id, planId = 1, profileId = 1, day = today, position = id.toInt(), slot = slot, name = name, cuisine = "North Indian",
        kcal = kcal, proteinG = p, carbsG = c, fatG = f, fiberG = 8.0, cookMinutes = 20, servings = 1,
        ingredients = listOf(
            Ingredient("moong dal (split, soaked)", 60.0, QuantityUnit.G, Aisle.PULSES),
            Ingredient("paneer", 50.0, QuantityUnit.G, Aisle.DAIRY),
            Ingredient("green chilli", 1.0, QuantityUnit.PIECE, Aisle.VEGETABLES),
            Ingredient("ghee", 1.0, QuantityUnit.TSP, Aisle.OILS),
        ),
        steps = listOf("Blend the soaked dal with ginger and chilli into a smooth batter.", "Spread thin on a hot tawa, add crumbled paneer, fold and serve."),
        tags = listOf("high-protein"),
        eatenAt = if (eaten) Instant.EPOCH else null,
        note = "",
    )

    private val meals = listOf(
        meal(1, MealSlot.BREAKFAST, "Moong dal chilla with paneer stuffing", 420, 28.0, 45.0, 12.0, eaten = true),
        meal(2, MealSlot.LUNCH, "Rajma chawal with cucumber raita", 610, 26.0, 92.0, 14.0),
        meal(3, MealSlot.SNACK, "Roasted chana and masala chaas", 230, 14.0, 28.0, 6.0),
        meal(4, MealSlot.DINNER, "Palak paneer with two phulkas", 560, 30.0, 48.0, 26.0),
    )

    private fun state(job: PlanJob = PlanJob.Idle, aiReady: Boolean = true, withPlan: Boolean = true) = MealsUiState.Ready(
        profile = profile, targets = profile.targets(today), today = today, aiReady = aiReady, job = job,
        days = if (withPlan) (0L until 7).map { today.plusDays(it) } else emptyList(),
        selected = if (withPlan) today else null,
        dayMeals = if (withPlan) meals else emptyList(),
        emptyDays = if (withPlan) setOf(today.plusDays(4)) else emptySet(),
        swapping = setOf(3L),
        mealTimes = mapOf(1L to LocalTime.of(8, 0), 2L to LocalTime.of(13, 0), 3L to LocalTime.of(16, 30), 4L to LocalTime.of(20, 0)),
    )

    private fun render(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent {
            FitnessTheme(darkTheme = dark, accentIndex = 0) {
                Surface(color = MaterialTheme.colorScheme.background) { content() }
            }
        }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            val dir = File("build/screenshots").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun meals_plan_light() = render("meals_plan_light") { MealsContent(state(), MealsActions()) }
    @Test fun meals_plan_dark() = render("meals_plan_dark", dark = true) { MealsContent(state(), MealsActions()) }
    @Test fun meals_empty_needs_setup() = render("meals_empty_setup") { MealsContent(state(aiReady = false, withPlan = false), MealsActions()) }
    @Test fun meals_generating() = render("meals_generating") {
        MealsContent(state(job = PlanJob.Running(3, 7, 1, null), withPlan = false), MealsActions())
    }
    @Test fun meal_detail() = render("meal_detail") { MealDetailContent(meals[0], swapping = false, aiReady = true) }
    @Test fun grocery() = render("grocery", dark = true) {
        GroceryContent(GroceryState(aisles = GroceryList.build(meals.map { it.toMeal() }), checked = setOf("paneer"), mealCount = 4, loaded = true))
    }
}
