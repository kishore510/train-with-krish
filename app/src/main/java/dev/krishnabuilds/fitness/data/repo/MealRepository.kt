package dev.krishnabuilds.fitness.data.repo

import dev.krishnabuilds.fitness.data.db.GroceryCheck
import dev.krishnabuilds.fitness.data.db.MealDao
import dev.krishnabuilds.fitness.data.db.MealEntity
import dev.krishnabuilds.fitness.data.db.MealPlanEntity
import dev.krishnabuilds.fitness.domain.plan.Meal
import dev.krishnabuilds.fitness.domain.plan.MealDay
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MealRepository @Inject constructor(private val dao: MealDao, private val clock: Clock) {

    fun latestPlan(profileId: Long): Flow<MealPlanEntity?> = dao.observeLatestPlan(profileId)
    fun plansFrom(profileId: Long, day: LocalDate): Flow<List<MealPlanEntity>> = dao.observePlansFrom(profileId, day)
    fun mealsOn(profileId: Long, day: LocalDate): Flow<List<MealEntity>> = dao.observeDay(profileId, day)
    fun mealsBetween(profileId: Long, from: LocalDate, to: LocalDate): Flow<List<MealEntity>> = dao.observeRange(profileId, from, to)
    fun meal(id: Long): Flow<MealEntity?> = dao.observeMeal(id)
    suspend fun mealNow(id: Long): MealEntity? = dao.meal(id)
    suspend fun dayNow(profileId: Long, day: LocalDate): List<MealEntity> = dao.day(profileId, day)
    suspend fun planCovering(profileId: Long, day: LocalDate): MealPlanEntity? = dao.planCovering(profileId, day)

    /** Saves the days that passed validation. [dates] is every date asked for, so
     *  failed days stay inside the plan and can be generated on their own later. */
    suspend fun savePlan(profileId: Long, dates: List<LocalDate>, days: Map<LocalDate, MealDay>, kcal: Int, proteinG: Int): Long {
        val plan = MealPlanEntity(
            profileId = profileId, startDate = dates.min(), endDate = dates.max(), createdAt = Instant.now(clock),
            dailyKcal = kcal, dailyProteinG = proteinG,
        )
        val rows = days.mapValues { (date, day) -> day.meals.mapIndexed { i, m -> MealEntity.from(m, 0, profileId, date, i) } }
        val id = dao.replaceWithPlan(plan, rows)
        dao.clearChecks(profileId) // a new plan means a new shopping list
        return id
    }

    /** Fills (or refills) one day of an existing plan. */
    suspend fun saveDay(planId: Long, profileId: Long, day: LocalDate, meals: List<Meal>) {
        dao.replaceDay(profileId, day, meals.mapIndexed { i, m -> MealEntity.from(m, planId, profileId, day, i) })
    }

    suspend fun replaceMeal(row: MealEntity, with: Meal) = dao.update(row.replacedWith(with))

    suspend fun setEaten(id: Long, eaten: Boolean) = dao.setEaten(id, if (eaten) Instant.now(clock) else null)

    suspend fun setNote(id: Long, note: String) = dao.setNote(id, note.trim())

    fun checkedGroceries(profileId: Long): Flow<List<String>> = dao.observeChecks(profileId)

    suspend fun setGroceryChecked(profileId: Long, key: String, checked: Boolean) {
        if (checked) dao.check(GroceryCheck(profileId, key, Instant.now(clock))) else dao.uncheck(profileId, key)
    }

    suspend fun clearGroceryChecks(profileId: Long) = dao.clearChecks(profileId)
}
