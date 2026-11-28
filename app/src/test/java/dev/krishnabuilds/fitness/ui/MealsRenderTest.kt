package dev.krishnabuilds.fitness.ui

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import dev.krishnabuilds.fitness.data.db.DietTemplate
import dev.krishnabuilds.fitness.data.db.MealEntity
import dev.krishnabuilds.fitness.data.db.TemplateItem
import dev.krishnabuilds.fitness.data.repo.NutritionistPlan
import dev.krishnabuilds.fitness.data.repo.ImportLine
import dev.krishnabuilds.fitness.data.repo.NutriAiState
import dev.krishnabuilds.fitness.data.repo.NutriProposal
import dev.krishnabuilds.fitness.data.repo.NutriTask
import dev.krishnabuilds.fitness.data.repo.SectionChange
import dev.krishnabuilds.fitness.domain.nutritionist.Dish
import dev.krishnabuilds.fitness.domain.nutritionist.ImportGoals
import dev.krishnabuilds.fitness.domain.nutritionist.ImportItem
import dev.krishnabuilds.fitness.domain.nutritionist.PlanSection
import dev.krishnabuilds.fitness.ui.meals.NutritionistPlanContent
import dev.krishnabuilds.fitness.ui.meals.PlanEditorState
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
import dev.krishnabuilds.fitness.ui.meals.ImportReviewContent
import dev.krishnabuilds.fitness.ui.meals.ProposalContent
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

    // ── A nutritionist's plan ──
    private fun pi(name: String, q: Double, kcal: Double, p: Double, c: Double, f: Double, options: List<String> = emptyList(), unit: QuantityUnit = QuantityUnit.G) =
        Ingredient(name, q, unit, Aisle.OTHER, kcal, p, c, f, options)

    private fun section(id: Long, section: PlanSection, items: List<Ingredient>, eaten: Boolean = false, note: String = "") = MealEntity(
        id = id, planId = 2, profileId = 1, day = today, position = section.ordinal, slot = section.slot, name = "", cuisine = null,
        kcal = 0, proteinG = 0.0, carbsG = 0.0, fatG = 0.0, fiberG = null, cookMinutes = 0, servings = 1, ingredients = emptyList(),
        steps = emptyList(), tags = emptyList(), eatenAt = if (eaten) Instant.EPOCH else null, note = note, section = section,
    ).withItems(items)

    private val sections = listOf(
        section(11, PlanSection.BREAKFAST, listOf(
            pi("Fruit (any one)", 100.0, 76.0, 1.0, 18.0, 0.0, listOf("Banana", "Pineapple", "Apple", "Grapes")),
            pi("Milk", 100.0, 64.0, 4.0, 3.0, 4.0, unit = QuantityUnit.ML),
            pi("Chia seeds", 10.0, 53.0, 2.0, 3.0, 3.0),
        ), eaten = true),
        section(12, PlanSection.LUNCH, listOf(
            pi("Cereal (any one)", 60.0, 207.0, 2.0, 48.0, 0.0, listOf("Rice", "Wheat", "Oats", "Quinoa", "Ragi")),
            pi("Cooking oil (any one)", 10.0, 90.0, 0.0, 0.0, 10.0, listOf("Groundnut", "Gingelly", "Mustard")),
            pi("Paneer", 100.0, 282.0, 18.0, 3.0, 22.0),
        ), note = "Less oil today"),
        section(13, PlanSection.EVENING_SNACK, listOf(pi("Plant protein powder", 45.0, 172.0, 33.0, 7.0, 0.0))),
    )

    private fun nutritionistState() = state().copy(
        dayMeals = sections, emptyDays = emptySet(), swapping = emptySet(),
        mealTimes = sections.associate { it.id to it.section!!.at },
        nutritionist = DietTemplate(profileId = 1, kcalGoal = 2100, proteinGoalG = 184, carbsGoalG = 131, fatGoalG = 93, updatedAt = Instant.EPOCH),
        targets = profile.targets(today).copy(kcal = 2100, proteinG = 184, carbsG = 131, fatG = 93),
    )

    @Test fun nutritionist_day_dark() = render("nutritionist_day_dark", dark = true) { MealsContent(nutritionistState(), MealsActions()) }
    @Test fun nutritionist_section_detail() = render("nutritionist_detail") { MealDetailContent(sections[1], swapping = false, aiReady = true) }
    @Test fun nutritionist_editor() = render("nutritionist_editor") {
        val template = DietTemplate(id = 1, profileId = 1, kcalGoal = 2100, proteinGoalG = 184, updatedAt = Instant.EPOCH)
        val items = sections.flatMap { m -> m.ingredients.mapIndexed { i, ing ->
            TemplateItem(i.toLong() + m.id * 10, 1, m.section!!, i, ing.name, ing.quantity, ing.unit, ing.kcal!!, ing.proteinG!!, ing.carbsG!!, ing.fatG!!, Aisle.OTHER, ing.options)
        } }
        NutritionistPlanContent(PlanEditorState(loaded = true, profile = profile, plan = NutritionistPlan(template, items), profileTargets = profile.targets(today)))
    }

    // ── AI on a nutritionist's plan ──
    private val aiSections = listOf(
        sections[0],
        sections[1].copy(dishName = "Paneer pulao", steps = listOf("Rinse the rice.", "Cook rice and paneer with the oil."), tags = listOf("cumin", "salt"), cookMinutes = 25),
        section(13, PlanSection.EVENING_SNACK, listOf(pi("Roasted chana", 45.0, 170.0, 9.0, 27.0, 2.6))).copy(aiChange = "Higher protein today"),
    )

    @Test fun nutritionist_day_with_ai() = render("nutritionist_day_ai") {
        MealsContent(nutritionistState().copy(dayMeals = aiSections, nutriAi = NutriAiState.Working(1, NutriTask.SWAP, mealId = 13)), MealsActions())
    }

    @Test fun nutritionist_dish_detail() = render("nutritionist_dish_detail") { MealDetailContent(aiSections[1], swapping = false, aiReady = true) }

    @Test fun nutritionist_swap_review() = render("nutritionist_swap_review") {
        ProposalContent(
            NutriProposal.Sections(
                1, today, "Higher protein",
                listOf(SectionChange(PlanSection.EVENING_SNACK, sections[2].ingredients, listOf(pi("Roasted chana", 45.0, 170.0, 9.0, 27.0, 2.6), pi("Buttermilk", 200.0, 30.0, 2.0, 3.0, 1.0)))),
                swapped = PlanSection.EVENING_SNACK,
            ),
            onSave = {}, onDiscard = {},
        )
    }

    @Test fun nutritionist_dishes_review() = render("nutritionist_dishes_review", dark = true) {
        ProposalContent(
            NutriProposal.Dishes(1, today, listOf(Dish(PlanSection.LUNCH, "Paneer pulao", 25, listOf("cumin", "salt"), listOf("Rinse the rice.", "Cook rice and paneer with the oil."))), emptyMap()),
            onSave = {}, onDiscard = {},
        )
    }

    @Test fun nutritionist_import_review() = render("nutritionist_import_review") {
        val grain = ImportItem("Grain", 60.0, QuantityUnit.G, Aisle.GRAINS, 207.0, 6.0, 43.0, 1.0, listOf("Rice", "Ragi"), estimated = false)
        val egg = ImportItem("Boiled egg", 1.0, QuantityUnit.PIECE, Aisle.OTHER, 78.0, 6.0, 0.6, 5.3, emptyList(), estimated = true)
        ImportReviewContent(
            NutriProposal.Import(
                1,
                listOf(ImportLine(PlanSection.LUNCH, grain, emptyList(), false), ImportLine(PlanSection.BREAKFAST, egg, listOf("Has egg, which this profile never eats", "Numbers estimated by AI; the sheet didn't give them"), true)),
                ImportGoals(2100, 184, 0, 0),
            ),
            hasItems = true, onSave = { _, _, _ -> }, onDiscard = {},
        )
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
