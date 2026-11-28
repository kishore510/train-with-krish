package dev.krishnabuilds.fitness.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.krishnabuilds.fitness.domain.plan.Ingredient
import dev.krishnabuilds.fitness.domain.plan.Meal
import dev.krishnabuilds.fitness.domain.plan.MealSlot
import java.time.Instant
import java.time.LocalDate

/** One generated plan: the dates it covers and the targets it was made for. Its
 *  days may be incomplete when some never passed validation; those show a
 *  "Generate this day" button. */
@Entity(
    tableName = "meal_plans",
    foreignKeys = [ForeignKey(entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("profileId", "endDate")],
)
data class MealPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val createdAt: Instant,
    val dailyKcal: Int,
    val dailyProteinG: Int,
) {
    val dates: List<LocalDate> get() = generateSequence(startDate) { it.plusDays(1) }.takeWhile { !it.isAfter(endDate) }.toList()
}

/** One meal on one day. profileId is copied from the plan so "today's meals" is one
 *  indexed query. */
@Entity(
    tableName = "meals",
    foreignKeys = [ForeignKey(entity = MealPlanEntity::class, parentColumns = ["id"], childColumns = ["planId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("planId"), Index("profileId", "day")],
)
data class MealEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planId: Long,
    val profileId: Long,
    val day: LocalDate,
    /** Order within the day, as the plan listed them. */
    val position: Int,
    val slot: MealSlot,
    val name: String,
    val cuisine: String?,
    val kcal: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double?,
    val cookMinutes: Int,
    val servings: Int,
    val ingredients: List<Ingredient>,
    val steps: List<String>,
    val tags: List<String>,
    val eatenAt: Instant? = null,
    val note: String = "",
) {
    val eaten: Boolean get() = eatenAt != null

    fun toMeal(): Meal = Meal(slot, name, cuisine, kcal, proteinG, carbsG, fatG, fiberG, cookMinutes, servings, ingredients, steps, tags)

    /** Same row, new dish: keeps id, day, position and the note. */
    fun replacedWith(m: Meal): MealEntity = copy(
        slot = m.slot, name = m.name, cuisine = m.cuisine, kcal = m.kcal, proteinG = m.proteinG, carbsG = m.carbsG,
        fatG = m.fatG, fiberG = m.fiberG, cookMinutes = m.cookMinutes, servings = m.servings, ingredients = m.ingredients,
        steps = m.steps, tags = m.tags, eatenAt = null,
    )

    companion object {
        fun from(m: Meal, planId: Long, profileId: Long, day: LocalDate, position: Int) = MealEntity(
            planId = planId, profileId = profileId, day = day, position = position, slot = m.slot, name = m.name,
            cuisine = m.cuisine, kcal = m.kcal, proteinG = m.proteinG, carbsG = m.carbsG, fatG = m.fatG, fiberG = m.fiberG,
            cookMinutes = m.cookMinutes, servings = m.servings, ingredients = m.ingredients, steps = m.steps, tags = m.tags,
        )
    }
}

/** A ticked grocery line. The list itself is derived from the plan, so only ticks are stored. */
@Entity(
    tableName = "grocery_checks",
    primaryKeys = ["profileId", "itemKey"],
    foreignKeys = [ForeignKey(entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
)
data class GroceryCheck(
    val profileId: Long,
    val itemKey: String,
    val checkedAt: Instant,
)
