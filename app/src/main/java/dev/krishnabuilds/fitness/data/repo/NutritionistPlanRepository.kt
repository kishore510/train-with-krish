package dev.krishnabuilds.fitness.data.repo

import dev.krishnabuilds.fitness.data.db.CustomFood
import dev.krishnabuilds.fitness.data.db.DietTemplate
import dev.krishnabuilds.fitness.data.db.DietTemplateDao
import dev.krishnabuilds.fitness.data.db.MealDao
import dev.krishnabuilds.fitness.data.db.MealEntity
import dev.krishnabuilds.fitness.data.db.MealPlanEntity
import dev.krishnabuilds.fitness.data.db.PlanSource
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.TemplateItem
import dev.krishnabuilds.fitness.domain.nutritionist.Food
import dev.krishnabuilds.fitness.domain.nutritionist.PlanSection
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** A profile's nutritionist plan with its items. */
data class NutritionistPlan(val template: DietTemplate, val items: List<TemplateItem>) {
    fun itemsIn(section: PlanSection): List<TemplateItem> = items.filter { it.section == section }.sortedBy { it.position }
}

/**
 * The nutritionist's plan is the source; each day's meals are copies of it, one row
 * per section, so Today, eaten totals, notes and the grocery list work the same as
 * for AI plans. Copies cover a rolling week from today. Editing the plan rewrites
 * today and later, keeping what was already ticked, noted or chosen.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class NutritionistPlanRepository @Inject constructor(
    private val dao: DietTemplateDao,
    private val meals: MealDao,
    private val clock: Clock,
) {
    fun template(profileId: Long): Flow<DietTemplate?> = dao.observe(profileId)

    fun plan(profileId: Long): Flow<NutritionistPlan?> = dao.observe(profileId).flatMapLatest { t ->
        if (t == null) flowOf(null) else dao.observeItems(t.id).map { NutritionistPlan(t, it) }
    }

    val customFoods: Flow<List<Food>> = dao.observeCustomFoods().map { list ->
        list.map { Food("custom_${it.id}", it.name, it.kcal, it.proteinG, it.carbsG, it.fatG, 0.0, it.aisle, it.unit) }
    }

    suspend fun addCustomFood(food: CustomFood) = dao.insertCustomFood(food)

    /** The profile's template, made (inactive until it has items) if there isn't one. */
    suspend fun ensureTemplate(profileId: Long): DietTemplate =
        dao.get(profileId) ?: DietTemplate(profileId = profileId, active = false, updatedAt = Instant.now(clock)).let { it.copy(id = dao.insert(it)) }

    suspend fun saveItem(profileId: Long, item: TemplateItem) {
        val t = ensureTemplate(profileId)
        val position = if (item.id == 0L) (dao.items(t.id).filter { it.section == item.section }.maxOfOrNull { it.position } ?: -1) + 1 else item.position
        dao.upsertItem(item.copy(templateId = t.id, position = position))
        touch(t, activate = true)
    }

    suspend fun deleteItem(profileId: Long, itemId: Long) {
        dao.deleteItem(itemId)
        dao.get(profileId)?.let { touch(it) }
    }

    /** Moves an item up or down within its section. */
    suspend fun moveItem(profileId: Long, item: TemplateItem, delta: Int) {
        val t = dao.get(profileId) ?: return
        val list = dao.items(t.id).filter { it.section == item.section }.sortedBy { it.position }.toMutableList()
        val i = list.indexOfFirst { it.id == item.id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        list.add(j, list.removeAt(i))
        list.forEachIndexed { pos, it -> dao.upsertItem(it.copy(position = pos)) }
        touch(t)
    }

    suspend fun saveGoals(profileId: Long, kcal: Int?, proteinG: Int?, carbsG: Int?, fatG: Int?) {
        val t = ensureTemplate(profileId)
        touch(t.copy(kcalGoal = kcal, proteinGoalG = proteinG, carbsGoalG = carbsG, fatGoalG = fatG))
    }

    /** On: Meals and Today follow the plan. Off: its days from today on are removed, so AI plans can be used. */
    suspend fun setActive(profileId: Long, active: Boolean) {
        val t = ensureTemplate(profileId)
        dao.update(t.copy(active = active, updatedAt = Instant.now(clock)))
        if (active) applyWindow(profileId) else meals.removeNutritionistFrom(profileId, LocalDate.now(clock))
    }

    /** Cheap check run when Meals or Today opens: re-copies only when the week has
     *  moved on or the plan changed since the last copy. */
    suspend fun ensureWindow(profile: Profile) {
        val t = dao.get(profile.id) ?: return
        if (!t.active) return
        val today = LocalDate.now(clock)
        val last = meals.latestNutritionistPlan(profile.id)
        val upToDate = last != null && !last.endDate.isBefore(today.plusDays(WINDOW_DAYS - 1)) && !last.startDate.isAfter(today) &&
            !last.createdAt.isBefore(t.updatedAt)
        if (!upToDate) applyWindow(profile.id)
    }

    /** Picks one option of an "any one" item for that day. */
    suspend fun choose(mealId: Long, itemIndex: Int, optionIndex: Int) {
        val row = meals.meal(mealId) ?: return
        val items = row.ingredients.mapIndexed { i, ing -> if (i == itemIndex && optionIndex in ing.options.indices) ing.copy(chosen = optionIndex) else ing }
        meals.update(row.withItems(items))
    }

    private suspend fun touch(t: DietTemplate, activate: Boolean = false) {
        val updated = t.copy(updatedAt = Instant.now(clock), active = t.active || activate)
        dao.update(updated)
        if (updated.active) applyWindow(t.profileId)
    }

    /** Writes today and the next six days from the plan. */
    suspend fun applyWindow(profileId: Long) {
        val t = dao.get(profileId) ?: return
        val items = dao.items(t.id)
        val today = LocalDate.now(clock)
        val end = today.plusDays(WINDOW_DAYS - 1)
        val existing = meals.range(profileId, today, end).filter { it.fromNutritionist }
        val days = (0 until WINDOW_DAYS).map { today.plusDays(it) }.associateWith { day ->
            PlanSection.entries.mapNotNull { section ->
                val sectionItems = items.filter { it.section == section }.sortedBy { it.position }
                if (sectionItems.isEmpty()) return@mapNotNull null
                val prev = existing.firstOrNull { it.day == day && it.section == section }
                val ingredients = sectionItems.map { item ->
                    // Keep the option picked for this day, matched by the option's name.
                    val prevChoice = prev?.ingredients?.firstOrNull { it.name == item.name }?.displayName
                    item.toIngredient(item.options.indexOf(prevChoice).coerceAtLeast(0))
                }
                MealEntity(
                    planId = 0, profileId = profileId, day = day, position = section.ordinal, slot = section.slot, name = "",
                    cuisine = null, kcal = 0, proteinG = 0.0, carbsG = 0.0, fatG = 0.0, fiberG = null, cookMinutes = 0, servings = 1,
                    ingredients = emptyList(), steps = emptyList(), tags = emptyList(),
                    eatenAt = prev?.eatenAt, note = prev?.note.orEmpty(), section = section,
                ).withItems(ingredients)
            }
        }
        val plan = MealPlanEntity(
            profileId = profileId, startDate = today, endDate = end, createdAt = Instant.now(clock),
            dailyKcal = t.kcalGoal ?: days.values.firstOrNull()?.sumOf { it.kcal } ?: 0,
            dailyProteinG = t.proteinGoalG ?: 0,
            source = PlanSource.NUTRITIONIST,
        )
        meals.replaceWithPlan(plan, days)
    }

    companion object {
        const val WINDOW_DAYS = 7L
    }
}
