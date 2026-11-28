package dev.krishnabuilds.fitness.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.data.db.AppDatabase
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.TemplateItem
import dev.krishnabuilds.fitness.domain.diet.DietRules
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
}
