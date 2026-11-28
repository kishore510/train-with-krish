package dev.krishnabuilds.fitness.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.data.db.AppDatabase
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.TemplateItem
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.nutritionist.Dish
import dev.krishnabuilds.fitness.domain.nutritionist.ImportGoals
import dev.krishnabuilds.fitness.domain.nutritionist.ImportItem
import dev.krishnabuilds.fitness.domain.nutritionist.NutriItem
import dev.krishnabuilds.fitness.domain.nutritionist.NutriSection
import dev.krishnabuilds.fitness.domain.nutritionist.PlanSection
import dev.krishnabuilds.fitness.domain.plan.Aisle
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures
import dev.krishnabuilds.fitness.domain.plan.QuantityUnit
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class NutritionistPlanRepositoryTest {
    private class MovableClock(var now: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant(): Instant = now
    }

    private lateinit var db: AppDatabase
    private lateinit var repo: NutritionistPlanRepository
    private lateinit var meals: MealRepository
    private val clock = MovableClock(Instant.parse("2026-11-30T07:00:00Z"))
    private val today = LocalDate.of(2026, 11, 30)
    private lateinit var profile: Profile

    @Before fun setUp() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java).allowMainThreadQueries().build()
        repo = NutritionistPlanRepository(db.dietTemplateDao(), db.mealDao(), clock)
        meals = MealRepository(db.mealDao(), clock)
        val p = Profile(
            name = "A", avatarEmoji = "🙂", colorIndex = 0, birthYear = 1990, sex = Sex.MALE, heightCm = 175.0, weightKg = 75.0,
            goal = Goal.MAINTAIN, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(), workoutDaysPerWeek = 3, workoutMinutes = 30,
            limitations = emptySet(), healthNotes = "", diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH,
        )
        profile = p.copy(id = db.profileDao().upsert(p))
    }

    @After fun tearDown() = db.close()

    private fun item(section: PlanSection, name: String, kcal: Double, p: Double, options: List<String> = emptyList()) = TemplateItem(
        templateId = 0, section = section, position = 0, name = name, quantity = 100.0, unit = QuantityUnit.G,
        kcal = kcal, proteinG = p, carbsG = 10.0, fatG = 2.0, aisle = Aisle.OTHER, options = options,
    )

    private suspend fun todayRows() = meals.dayNow(profile.id, today)

    @Test fun `adding items turns the plan on and fills a week, one row per section`() = runTest {
        repo.saveItem(profile.id, item(PlanSection.BREAKFAST, "Milk", 64.0, 4.0))
        repo.saveItem(profile.id, item(PlanSection.BREAKFAST, "Chia seeds", 53.0, 2.0))
        repo.saveItem(profile.id, item(PlanSection.DINNER, "Paneer", 282.0, 18.0))

        assertThat(repo.template(profile.id).first()!!.active).isTrue()
        val rows = todayRows()
        assertThat(rows.map { it.section }).containsExactly(PlanSection.BREAKFAST, PlanSection.DINNER).inOrder()
        assertThat(rows[0].kcal).isEqualTo(117)
        assertThat(rows[0].proteinG).isEqualTo(6.0)
        assertThat(rows[0].ingredients.map { it.name }).containsExactly("Milk", "Chia seeds").inOrder()
        assertThat(meals.mealsBetween(profile.id, today, today.plusDays(6)).first().map { it.day }.toSet()).hasSize(7)
    }

    @Test fun `editing the plan keeps eaten, notes and today's choice`() = runTest {
        repo.saveItem(profile.id, item(PlanSection.LUNCH, "Cereal (any one)", 207.0, 2.0, listOf("Rice", "Oats", "Ragi")))
        val lunch = todayRows().single()
        repo.choose(lunch.id, 0, 2)
        meals.setEaten(lunch.id, true)
        meals.setNote(lunch.id, "Felt full")
        assertThat(meals.mealNow(lunch.id)!!.name).isEqualTo("Ragi")

        clock.now = clock.now.plus(Duration.ofMinutes(5))
        repo.saveItem(profile.id, item(PlanSection.LUNCH, "Paneer", 282.0, 18.0))

        val after = todayRows().single()
        assertThat(after.ingredients.map { it.displayName }).containsExactly("Ragi", "Paneer").inOrder()
        assertThat(after.eaten).isTrue()
        assertThat(after.note).isEqualTo("Felt full")
        assertThat(after.kcal).isEqualTo(489)
        // Other days start from the first option.
        assertThat(meals.dayNow(profile.id, today.plusDays(1)).single().ingredients[0].displayName).isEqualTo("Rice")
    }

    @Test fun `the plan replaces AI meals, and turning it off brings AI back for later days`() = runTest {
        val dates = (0L until 7).map { today.plusDays(it) }
        meals.savePlan(profile.id, dates, dates.associateWith { PlanFixtures.day(it.toString()) }, 2000, 110)
        repo.saveItem(profile.id, item(PlanSection.BREAKFAST, "Milk", 64.0, 4.0))
        assertThat(todayRows().map { it.fromNutritionist }).containsExactly(true)

        repo.setActive(profile.id, false)
        assertThat(todayRows()).isEmpty()
        assertThat(repo.template(profile.id).first()!!.active).isFalse()
    }

    @Test fun `the window only rewrites when the day moves on or the plan changes`() = runTest {
        repo.saveItem(profile.id, item(PlanSection.BREAKFAST, "Milk", 64.0, 4.0))
        val id = todayRows().single().id
        repo.ensureWindow(profile)
        assertThat(todayRows().single().id).isEqualTo(id) // nothing changed: same rows

        clock.now = clock.now.plus(Duration.ofDays(1))
        repo.ensureWindow(profile)
        val tomorrow = today.plusDays(1)
        assertThat(meals.mealsBetween(profile.id, tomorrow, tomorrow.plusDays(6)).first().map { it.day }.toSet()).hasSize(7)
        assertThat(meals.dayNow(profile.id, today)).hasSize(1) // yesterday stays as history
    }

    @Test fun `goals override the profile's targets`() = runTest {
        repo.saveGoals(profile.id, 2100, 184, 131, 93)
        val t = repo.template(profile.id).first()!!.applyGoals(profile.targets(today))
        assertThat(listOf(t.kcal, t.proteinG, t.carbsG, t.fatG)).containsExactly(2100, 184, 131, 93).inOrder()
    }

    private fun nutri(name: String, kcal: Double, p: Double) = NutriItem(name, 100.0, QuantityUnit.G, Aisle.OTHER, kcal, p, 10.0, 2.0)

    @Test fun `a one-off AI change stays on its day when the plan is edited, and back to plan undoes it`() = runTest {
        repo.saveItem(profile.id, item(PlanSection.BREAKFAST, "Poha", 250.0, 5.0))
        repo.applyForDay(profile.id, today, listOf(NutriSection(PlanSection.BREAKFAST, listOf(nutri("Besan chilla", 255.0, 14.0)))), "Higher protein today")
        val changed = todayRows().single()
        assertThat(changed.aiChange).isEqualTo("Higher protein today")
        assertThat(changed.name).isEqualTo("Besan chilla")
        assertThat(changed.kcal).isEqualTo(255)

        clock.now = clock.now.plus(Duration.ofMinutes(5))
        repo.saveItem(profile.id, item(PlanSection.BREAKFAST, "Banana", 90.0, 1.0))
        assertThat(todayRows().single().name).isEqualTo("Besan chilla") // today keeps the change
        assertThat(meals.dayNow(profile.id, today.plusDays(1)).single().name).isEqualTo("Poha, Banana") // other days follow the plan

        repo.backToPlan(todayRows().single().id)
        val back = todayRows().single()
        assertThat(back.aiChange).isNull()
        assertThat(back.name).isEqualTo("Poha, Banana")
    }

    @Test fun `a swap kept for every day becomes the plan's own section`() = runTest {
        repo.saveItem(profile.id, item(PlanSection.DINNER, "Rice", 200.0, 4.0))
        repo.replaceSectionInPlan(profile.id, PlanSection.DINNER, listOf(nutri("Jowar roti", 150.0, 5.0), nutri("Dal", 55.0, 4.0)))
        assertThat(repo.plan(profile.id).first()!!.itemsIn(PlanSection.DINNER).map { it.name }).containsExactly("Jowar roti", "Dal").inOrder()
        assertThat(meals.dayNow(profile.id, today.plusDays(3)).single().name).isEqualTo("Jowar roti, Dal")
        assertThat(todayRows().single().aiChange).isNull()
    }

    @Test fun `dishes are saved with their recipe and dropped once the items change`() = runTest {
        repo.saveItem(profile.id, item(PlanSection.LUNCH, "Moong dal", 120.0, 8.0))
        val asked = mapOf(PlanSection.LUNCH to todayRows().single().ingredients)
        repo.saveDishes(profile.id, today, listOf(Dish(PlanSection.LUNCH, "Moong dal tadka", 20, listOf("cumin"), listOf("Boil the dal.", "Temper with cumin."))), asked)
        val row = todayRows().single()
        assertThat(row.displayName).isEqualTo("Moong dal tadka")
        assertThat(row.steps).hasSize(2)
        assertThat(row.tags).containsExactly("cumin")
        assertThat(row.kcal).isEqualTo(120) // the numbers are still the plan's

        // A re-copy with the same items keeps the dish.
        clock.now = clock.now.plus(Duration.ofMinutes(5))
        repo.saveGoals(profile.id, 1800, null, null, null)
        assertThat(todayRows().single().dishName).isEqualTo("Moong dal tadka")

        // Changing the items drops it, since it no longer matches.
        clock.now = clock.now.plus(Duration.ofMinutes(5))
        repo.saveItem(profile.id, item(PlanSection.LUNCH, "Rice", 130.0, 3.0))
        assertThat(todayRows().single().dishName).isNull()
        assertThat(todayRows().single().steps).isEmpty()
    }

    @Test fun `a dish isn't saved on a section that changed since it was asked for`() = runTest {
        repo.saveItem(profile.id, item(PlanSection.LUNCH, "Moong dal", 120.0, 8.0))
        repo.saveDishes(profile.id, today, listOf(Dish(PlanSection.LUNCH, "Khichdi", 20, emptyList(), listOf("Cook."))), mapOf(PlanSection.LUNCH to emptyList()))
        assertThat(todayRows().single().dishName).isNull()
    }

    @Test fun `importing adds reviewed items, with options and goals, and can replace the plan`() = runTest {
        repo.saveItem(profile.id, item(PlanSection.BREAKFAST, "Milk", 64.0, 4.0))
        val grain = ImportItem("Grain", 60.0, QuantityUnit.G, Aisle.GRAINS, 207.0, 6.0, 43.0, 1.0, listOf("Rice", "Oats"), estimated = false)
        val curd = ImportItem("Curd", 100.0, QuantityUnit.G, Aisle.DAIRY, 60.0, 3.0, 4.0, 3.0, emptyList(), estimated = true)
        repo.importItems(profile.id, listOf(PlanSection.LUNCH to grain, PlanSection.LUNCH to curd), ImportGoals(1900, 90, 0, 0), replace = false)

        val plan = repo.plan(profile.id).first()!!
        assertThat(plan.items).hasSize(3)
        assertThat(plan.itemsIn(PlanSection.LUNCH).map { it.name }).containsExactly("Grain", "Curd").inOrder()
        assertThat(plan.itemsIn(PlanSection.LUNCH)[0].options).containsExactly("Rice", "Oats").inOrder()
        assertThat(plan.template.kcalGoal).isEqualTo(1900)
        assertThat(plan.template.carbsGoalG).isNull() // 0 means the sheet didn't say

        repo.importItems(profile.id, listOf(PlanSection.DINNER to curd), ImportGoals(2000, 0, 0, 0), replace = true)
        val replaced = repo.plan(profile.id).first()!!
        assertThat(replaced.items.map { it.name }).containsExactly("Curd")
        assertThat(replaced.template.kcalGoal).isEqualTo(2000)
        assertThat(replaced.template.proteinGoalG).isEqualTo(90)
    }
}
