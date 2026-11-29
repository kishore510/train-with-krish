package dev.krishnabuilds.fitness.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles ORDER BY createdAt")
    fun observeAll(): Flow<List<Profile>>

    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun get(id: Long): Profile?

    @Query("SELECT * FROM profiles ORDER BY createdAt")
    suspend fun all(): List<Profile>

    @Upsert
    suspend fun upsert(profile: Profile): Long

    @Delete
    suspend fun delete(profile: Profile)
}

@Dao
interface WaterDao {
    @Insert
    suspend fun insert(log: WaterLog): Long

    @Query("SELECT COALESCE(SUM(amountMl), 0) FROM water_logs WHERE profileId = :profileId AND day = :day")
    fun observeTotal(profileId: Long, day: LocalDate): Flow<Int>

    @Query("SELECT * FROM water_logs WHERE profileId = :profileId ORDER BY loggedAt DESC LIMIT 1")
    suspend fun latest(profileId: Long): WaterLog?

    @Query("DELETE FROM water_logs WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT DISTINCT day FROM water_logs WHERE profileId = :profileId AND day >= :from")
    fun observeActiveDays(profileId: Long, from: LocalDate): Flow<List<LocalDate>>

    @Query("SELECT day, SUM(amountMl) AS totalMl FROM water_logs WHERE profileId = :profileId AND day BETWEEN :from AND :to GROUP BY day")
    fun observeDailyTotals(profileId: Long, from: LocalDate, to: LocalDate): Flow<List<DayTotal>>
}

data class DayTotal(val day: LocalDate, val totalMl: Int)

/** A logged weight, oldest first when listed. */
data class WeightRow(val day: LocalDate, val weightKg: Double)

@Dao
interface JournalDao {
    @Insert
    suspend fun insert(entry: JournalEntry): Long

    @Query("SELECT * FROM journal_entries WHERE profileId = :profileId AND day = :day ORDER BY loggedAt DESC")
    fun observeDay(profileId: Long, day: LocalDate): Flow<List<JournalEntry>>

    @Update
    suspend fun update(entry: JournalEntry)

    @Query("DELETE FROM journal_entries WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM journal_entries WHERE id = :id")
    suspend fun get(id: Long): JournalEntry?

    /** Newest first; an entry written later for an earlier day sorts by its day. */
    @Query("SELECT * FROM journal_entries WHERE profileId = :profileId AND day >= :from ORDER BY day DESC, loggedAt DESC")
    fun observeSince(profileId: Long, from: LocalDate): Flow<List<JournalEntry>>

    @Query("SELECT day, weightKg FROM journal_entries WHERE profileId = :profileId AND weightKg IS NOT NULL ORDER BY day, loggedAt")
    fun observeWeights(profileId: Long): Flow<List<WeightRow>>

    @Query("SELECT weightKg FROM journal_entries WHERE profileId = :profileId AND weightKg IS NOT NULL ORDER BY day DESC, loggedAt DESC LIMIT 1")
    suspend fun latestWeight(profileId: Long): Double?

    @Query("SELECT DISTINCT day FROM journal_entries WHERE profileId = :profileId AND day >= :from")
    fun observeActiveDays(profileId: Long, from: LocalDate): Flow<List<LocalDate>>
}

@Dao
interface MealDao {
    @Query("SELECT * FROM meal_plans WHERE profileId = :profileId ORDER BY endDate DESC, id DESC LIMIT 1")
    fun observeLatestPlan(profileId: Long): Flow<MealPlanEntity?>

    /** Plans still running on or after [day], oldest first. */
    @Query("SELECT * FROM meal_plans WHERE profileId = :profileId AND endDate >= :day ORDER BY startDate")
    fun observePlansFrom(profileId: Long, day: LocalDate): Flow<List<MealPlanEntity>>

    @Query("SELECT * FROM meal_plans WHERE profileId = :profileId AND startDate <= :day AND endDate >= :day ORDER BY id DESC LIMIT 1")
    suspend fun planCovering(profileId: Long, day: LocalDate): MealPlanEntity?

    @Query("SELECT * FROM meal_plans WHERE id = :id")
    suspend fun plan(id: Long): MealPlanEntity?

    @Query("SELECT * FROM meals WHERE profileId = :profileId AND day = :day ORDER BY position")
    fun observeDay(profileId: Long, day: LocalDate): Flow<List<MealEntity>>

    @Query("SELECT * FROM meals WHERE profileId = :profileId AND day = :day ORDER BY position")
    suspend fun day(profileId: Long, day: LocalDate): List<MealEntity>

    @Query("SELECT * FROM meals WHERE profileId = :profileId AND day BETWEEN :from AND :to ORDER BY day, position")
    fun observeRange(profileId: Long, from: LocalDate, to: LocalDate): Flow<List<MealEntity>>

    @Query("SELECT * FROM meals WHERE id = :id")
    fun observeMeal(id: Long): Flow<MealEntity?>

    @Query("SELECT * FROM meals WHERE id = :id")
    suspend fun meal(id: Long): MealEntity?

    @Query("UPDATE meals SET eatenAt = :at WHERE id = :id")
    suspend fun setEaten(id: Long, at: Instant?)

    @Query("UPDATE meals SET note = :note WHERE id = :id")
    suspend fun setNote(id: Long, note: String)

    @Update
    suspend fun update(meal: MealEntity)

    @Insert
    suspend fun insertPlan(plan: MealPlanEntity): Long

    @Insert
    suspend fun insertMeals(meals: List<MealEntity>)

    @Query("DELETE FROM meals WHERE profileId = :profileId AND day BETWEEN :from AND :to")
    suspend fun deleteMeals(profileId: Long, from: LocalDate, to: LocalDate)

    @Query("DELETE FROM meals WHERE profileId = :profileId AND day = :day")
    suspend fun deleteDay(profileId: Long, day: LocalDate)

    /** Plans that a newer plan fully replaced. A plan whose days only partly failed
     *  keeps its row, so its range still shows "Generate this day". */
    @Query("DELETE FROM meal_plans WHERE profileId = :profileId AND startDate >= :from AND endDate <= :to")
    suspend fun deletePlansWithin(profileId: Long, from: LocalDate, to: LocalDate)

    /** Ends overlapping older plans the day before a new one starts. */
    @Query("UPDATE meal_plans SET endDate = :newEnd WHERE profileId = :profileId AND startDate < :from AND endDate >= :from")
    suspend fun trimPlansBefore(profileId: Long, from: LocalDate, newEnd: LocalDate)

    /** Saves a new plan over [plan]'s dates: older meals and plans on those dates go. */
    @Transaction
    suspend fun replaceWithPlan(plan: MealPlanEntity, days: Map<LocalDate, List<MealEntity>>): Long {
        deleteMeals(plan.profileId, plan.startDate, plan.endDate)
        deletePlansWithin(plan.profileId, plan.startDate, plan.endDate)
        trimPlansBefore(plan.profileId, plan.startDate, plan.startDate.minusDays(1))
        val id = insertPlan(plan)
        insertMeals(days.values.flatten().map { it.copy(planId = id) })
        return id
    }

    @Transaction
    suspend fun replaceDay(profileId: Long, day: LocalDate, meals: List<MealEntity>) {
        deleteDay(profileId, day)
        insertMeals(meals)
    }

    @Query("SELECT * FROM meals WHERE profileId = :profileId AND day BETWEEN :from AND :to ORDER BY day, position")
    suspend fun range(profileId: Long, from: LocalDate, to: LocalDate): List<MealEntity>

    @Query("SELECT * FROM meal_plans WHERE profileId = :profileId AND source = 'NUTRITIONIST' ORDER BY endDate DESC, id DESC LIMIT 1")
    suspend fun latestNutritionistPlan(profileId: Long): MealPlanEntity?

    /** Takes a nutritionist's plan off the days from [from] on; earlier days stay as history. */
    @Transaction
    suspend fun removeNutritionistFrom(profileId: Long, from: LocalDate) {
        deleteSectionMealsFrom(profileId, from)
        deleteNutritionistPlansFrom(profileId, from)
        trimNutritionistPlans(profileId, from, from.minusDays(1))
    }

    @Query("DELETE FROM meals WHERE profileId = :profileId AND section IS NOT NULL AND day >= :from")
    suspend fun deleteSectionMealsFrom(profileId: Long, from: LocalDate)

    @Query("DELETE FROM meal_plans WHERE profileId = :profileId AND source = 'NUTRITIONIST' AND startDate >= :from")
    suspend fun deleteNutritionistPlansFrom(profileId: Long, from: LocalDate)

    @Query("UPDATE meal_plans SET endDate = :newEnd WHERE profileId = :profileId AND source = 'NUTRITIONIST' AND endDate >= :from")
    suspend fun trimNutritionistPlans(profileId: Long, from: LocalDate, newEnd: LocalDate)

    @Query("SELECT itemKey FROM grocery_checks WHERE profileId = :profileId")
    fun observeChecks(profileId: Long): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun check(check: GroceryCheck)

    @Query("DELETE FROM grocery_checks WHERE profileId = :profileId AND itemKey = :key")
    suspend fun uncheck(profileId: Long, key: String)

    @Query("DELETE FROM grocery_checks WHERE profileId = :profileId")
    suspend fun clearChecks(profileId: Long)
}

@Dao
interface DietTemplateDao {
    @Query("SELECT * FROM diet_templates WHERE profileId = :profileId")
    fun observe(profileId: Long): Flow<DietTemplate?>

    @Query("SELECT * FROM diet_templates WHERE profileId = :profileId")
    suspend fun get(profileId: Long): DietTemplate?

    @Query("SELECT * FROM template_items WHERE templateId = :templateId ORDER BY section, position, id")
    fun observeItems(templateId: Long): Flow<List<TemplateItem>>

    @Query("SELECT * FROM template_items WHERE templateId = :templateId ORDER BY position, id")
    suspend fun items(templateId: Long): List<TemplateItem>

    @Insert
    suspend fun insert(template: DietTemplate): Long

    @Update
    suspend fun update(template: DietTemplate)

    @Upsert
    suspend fun upsertItem(item: TemplateItem): Long

    @Query("DELETE FROM template_items WHERE id = :id")
    suspend fun deleteItem(id: Long)

    @Query("SELECT * FROM custom_foods ORDER BY name")
    fun observeCustomFoods(): Flow<List<CustomFood>>

    @Insert
    suspend fun insertCustomFood(food: CustomFood): Long
}

@Dao
interface WorkoutDao {
    /** Plans still running on or after [day], oldest first. */
    @Query("SELECT * FROM workout_plans WHERE profileId = :profileId AND endDate >= :day ORDER BY startDate")
    fun observePlansFrom(profileId: Long, day: LocalDate): Flow<List<WorkoutPlanEntity>>

    @Query("SELECT * FROM workout_sessions WHERE profileId = :profileId AND day BETWEEN :from AND :to ORDER BY day, id")
    fun observeRange(profileId: Long, from: LocalDate, to: LocalDate): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT * FROM workout_sessions WHERE profileId = :profileId AND day BETWEEN :from AND :to ORDER BY day, id")
    suspend fun range(profileId: Long, from: LocalDate, to: LocalDate): List<WorkoutSessionEntity>

    @Query("SELECT * FROM workout_sessions WHERE profileId = :profileId AND day = :day ORDER BY id LIMIT 1")
    fun observeDay(profileId: Long, day: LocalDate): Flow<WorkoutSessionEntity?>

    @Query("SELECT * FROM workout_sessions WHERE profileId = :profileId AND day = :day ORDER BY id LIMIT 1")
    suspend fun day(profileId: Long, day: LocalDate): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_sessions WHERE id = :id")
    fun observeSession(id: Long): Flow<WorkoutSessionEntity?>

    @Query("SELECT * FROM workout_sessions WHERE id = :id")
    suspend fun session(id: Long): WorkoutSessionEntity?

    @Update
    suspend fun update(session: WorkoutSessionEntity)

    @Query("UPDATE workout_sessions SET startedAt = :at WHERE id = :id AND startedAt IS NULL")
    suspend fun markStarted(id: Long, at: Instant)

    @Query("UPDATE workout_sessions SET completedAt = :at, note = :note WHERE id = :id")
    suspend fun markCompleted(id: Long, at: Instant?, note: String)

    @Insert
    suspend fun insertPlan(plan: WorkoutPlanEntity): Long

    @Insert
    suspend fun insertSessions(sessions: List<WorkoutSessionEntity>)

    @Query("DELETE FROM workout_sessions WHERE profileId = :profileId AND day BETWEEN :from AND :to")
    suspend fun deleteSessions(profileId: Long, from: LocalDate, to: LocalDate)

    @Query("DELETE FROM workout_plans WHERE profileId = :profileId AND startDate >= :from AND endDate <= :to")
    suspend fun deletePlansWithin(profileId: Long, from: LocalDate, to: LocalDate)

    @Query("UPDATE workout_plans SET endDate = :newEnd WHERE profileId = :profileId AND startDate < :from AND endDate >= :from")
    suspend fun trimPlansBefore(profileId: Long, from: LocalDate, newEnd: LocalDate)

    /** Saves a new week over [plan]'s dates; older sessions on those dates go. Logged sets stay. */
    @Transaction
    suspend fun replaceWithPlan(plan: WorkoutPlanEntity, sessions: List<WorkoutSessionEntity>): Long {
        deleteSessions(plan.profileId, plan.startDate, plan.endDate)
        deletePlansWithin(plan.profileId, plan.startDate, plan.endDate)
        trimPlansBefore(plan.profileId, plan.startDate, plan.startDate.minusDays(1))
        val id = insertPlan(plan)
        insertSessions(sessions.map { it.copy(planId = id) })
        return id
    }

    @Insert
    suspend fun insertSet(log: SetLog): Long

    @Query("DELETE FROM set_logs WHERE id = :id")
    suspend fun deleteSet(id: Long)

    @Query("SELECT * FROM set_logs WHERE sessionId = :sessionId ORDER BY doneAt")
    fun observeSets(sessionId: Long): Flow<List<SetLog>>

    @Query("SELECT * FROM set_logs WHERE profileId = :profileId AND day >= :from ORDER BY doneAt")
    suspend fun setsSince(profileId: Long, from: LocalDate): List<SetLog>

    @Query("SELECT * FROM set_logs WHERE profileId = :profileId AND exerciseId IN (:ids) ORDER BY doneAt DESC LIMIT 500")
    suspend fun recentSetsFor(profileId: Long, ids: List<String>): List<SetLog>
}
