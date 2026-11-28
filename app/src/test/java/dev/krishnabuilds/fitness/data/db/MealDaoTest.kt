package dev.krishnabuilds.fitness.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.data.repo.MealRepository
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.plan.MealDay
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class MealDaoTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: MealRepository
    private var profileId = 0L
    private val start = LocalDate.of(2026, 11, 30)

    @Before fun setUp() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java).allowMainThreadQueries().build()
        repo = MealRepository(db.mealDao(), Clock.fixed(Instant.parse("2026-11-30T08:00:00Z"), ZoneOffset.UTC))
        profileId = db.profileDao().upsert(
            Profile(
                name = "A", avatarEmoji = "🙂", colorIndex = 0, birthYear = 1990, sex = Sex.MALE, heightCm = 175.0, weightKg = 75.0,
                goal = Goal.MAINTAIN, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(), workoutDaysPerWeek = 3, workoutMinutes = 30,
                limitations = emptySet(), healthNotes = "", diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH,
            ),
        )
    }

    @After fun tearDown() = db.close()

    private fun dates(from: LocalDate, n: Int) = (0 until n).map { from.plusDays(it.toLong()) }
    private fun days(dates: List<LocalDate>): Map<LocalDate, MealDay> = dates.associateWith { PlanFixtures.day(it.toString()) }

    @Test fun `a plan saves its meals in order, and failed days stay inside the plan`() = runTest {
        val all = dates(start, 7)
        repo.savePlan(profileId, all, days(all - all[3]), 2000, 110)
        val plan = repo.latestPlan(profileId).first()!!
        assertThat(plan.dates).isEqualTo(all)
        assertThat(repo.mealsOn(profileId, start).first().map { it.position }).containsExactly(0, 1, 2, 3).inOrder()
        assertThat(repo.mealsOn(profileId, all[3]).first()).isEmpty()

        repo.saveDay(plan.id, profileId, all[3], PlanFixtures.day(all[3].toString()).meals)
        assertThat(repo.mealsOn(profileId, all[3]).first()).hasSize(4)
    }

    @Test fun `a new plan replaces overlapping days and trims the old plan`() = runTest {
        val first = dates(start, 7)
        repo.savePlan(profileId, first, days(first), 2000, 110)
        val second = dates(start.plusDays(3), 7)
        repo.savePlan(profileId, second, days(second), 2100, 120)

        val plans = repo.plansFrom(profileId, start).first()
        assertThat(plans.map { it.startDate to it.endDate }).containsExactly(start to start.plusDays(2), second.first() to second.last()).inOrder()
        val range = repo.mealsBetween(profileId, start, second.last()).first()
        assertThat(range.groupBy { it.day }.mapValues { it.value.size }.values.toSet()).containsExactly(4) // never doubled
        assertThat(range.filter { it.day == start.plusDays(4) }.map { it.planId }.toSet()).containsExactly(plans[1].id)
    }

    @Test fun `eaten, notes, swaps and grocery ticks`() = runTest {
        val all = dates(start, 1)
        repo.savePlan(profileId, all, days(all), 2000, 110)
        val meal = repo.mealsOn(profileId, start).first().first()

        repo.setEaten(meal.id, true)
        repo.setNote(meal.id, "  less chilli ")
        assertThat(repo.mealNow(meal.id)!!.eaten).isTrue()
        assertThat(repo.mealNow(meal.id)!!.note).isEqualTo("less chilli")

        repo.replaceMeal(repo.mealNow(meal.id)!!, meal.toMeal().copy(name = "Besan chilla"))
        val swapped = repo.mealNow(meal.id)!!
        assertThat(swapped.name).isEqualTo("Besan chilla")
        assertThat(swapped.eaten).isFalse() // a new dish hasn't been eaten yet
        assertThat(swapped.note).isEqualTo("less chilli")

        repo.setGroceryChecked(profileId, "paneer", true)
        assertThat(repo.checkedGroceries(profileId).first()).containsExactly("paneer")
        repo.savePlan(profileId, all, days(all), 2000, 110)
        assertThat(repo.checkedGroceries(profileId).first()).isEmpty() // new plan, new list
    }
}
