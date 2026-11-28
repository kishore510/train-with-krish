package dev.krishnabuilds.fitness.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.krishnabuilds.fitness.domain.nutrition.Targets
import dev.krishnabuilds.fitness.domain.nutritionist.PlanSection
import dev.krishnabuilds.fitness.domain.plan.Aisle
import dev.krishnabuilds.fitness.domain.plan.Ingredient
import dev.krishnabuilds.fitness.domain.plan.Meal
import dev.krishnabuilds.fitness.domain.plan.MealSlot
import dev.krishnabuilds.fitness.domain.plan.QuantityUnit
import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToInt

/** Where a plan's meals came from. */
enum class PlanSource { AI, NUTRITIONIST }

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
    val source: PlanSource = PlanSource.AI,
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
    /** Set for meals from a nutritionist's plan: the section it belongs to. */
    val section: PlanSection? = null,
    /** A dish the AI made from this section's items, on request. Its recipe is in
     *  [steps] and its seasonings in [tags]; the items and their amounts are unchanged. */
    val dishName: String? = null,
    /** Set when the AI changed this section for this day only, on request: what was
     *  asked ("Higher protein today"). Such a day keeps its items when the plan is re-copied. */
    val aiChange: String? = null,
) {
    val eaten: Boolean get() = eatenAt != null
    val fromNutritionist: Boolean get() = section != null
    val title: String get() = section?.label ?: slot.label
    /** What to call it: the AI's dish name if there is one. */
    val displayName: String get() = dishName ?: name
    val hasDish: Boolean get() = dishName != null

    /** The same section with the AI's dish and recipe taken off. */
    fun withoutDish(): MealEntity = copy(dishName = null, steps = emptyList(), tags = emptyList(), cookMinutes = 0)

    fun toMeal(): Meal = Meal(slot, name, cuisine, kcal, proteinG, carbsG, fatG, fiberG, cookMinutes, servings, ingredients, steps, tags)

    /** Same row, new dish: keeps id, day, position and the note. */
    fun replacedWith(m: Meal): MealEntity = copy(
        slot = m.slot, name = m.name, cuisine = m.cuisine, kcal = m.kcal, proteinG = m.proteinG, carbsG = m.carbsG,
        fatG = m.fatG, fiberG = m.fiberG, cookMinutes = m.cookMinutes, servings = m.servings, ingredients = m.ingredients,
        steps = m.steps, tags = m.tags, eatenAt = null,
    )

    /** This row with a different set of nutritionist items; totals and the name follow. */
    fun withItems(items: List<Ingredient>): MealEntity = copy(
        ingredients = items,
        name = nutritionistName(items),
        kcal = items.sumOf { it.kcal ?: 0.0 }.roundToInt(),
        proteinG = items.sumOf { it.proteinG ?: 0.0 },
        carbsG = items.sumOf { it.carbsG ?: 0.0 },
        fatG = items.sumOf { it.fatG ?: 0.0 },
    )

    companion object {
        fun nutritionistName(items: List<Ingredient>): String =
            items.joinToString(", ") { it.displayName }.let { if (it.length > 120) it.take(117) + "…" else it }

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

/** A nutritionist's plan for one profile: the items for each section of the day. */
@Entity(
    tableName = "diet_templates",
    foreignKeys = [ForeignKey(entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["profileId"], unique = true)],
)
data class DietTemplate(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val name: String = "Nutritionist plan",
    /** When on, Meals and Today follow this plan instead of AI plans. */
    val active: Boolean = true,
    /** The nutritionist's own goals; null means "use the profile's targets". */
    val kcalGoal: Int? = null,
    val proteinGoalG: Int? = null,
    val carbsGoalG: Int? = null,
    val fatGoalG: Int? = null,
    val updatedAt: Instant,
) {
    fun applyGoals(t: Targets): Targets = t.copy(
        kcal = kcalGoal ?: t.kcal,
        proteinG = proteinGoalG ?: t.proteinG,
        carbsG = carbsGoalG ?: t.carbsG,
        fatG = fatGoalG ?: t.fatG,
    )
}

/** One line of the plan, e.g. "Paneer, 100 g, 282 kcal" or a choice "Rice / oats / ragi, 60 g". */
@Entity(
    tableName = "template_items",
    foreignKeys = [ForeignKey(entity = DietTemplate::class, parentColumns = ["id"], childColumns = ["templateId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("templateId")],
)
data class TemplateItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val templateId: Long,
    val section: PlanSection,
    val position: Int,
    val name: String,
    val quantity: Double,
    val unit: QuantityUnit,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val aisle: Aisle,
    val options: List<String> = emptyList(),
) {
    fun toIngredient(chosen: Int = 0) = Ingredient(
        name = name, quantity = quantity, unit = unit, aisle = aisle, kcal = kcal, proteinG = proteinG, carbsG = carbsG,
        fatG = fatG, options = options, chosen = chosen.coerceIn(0, (options.size - 1).coerceAtLeast(0)),
    )
}

/** A food someone added that isn't in the built-in list. Values per 100 g / ml. */
@Entity(tableName = "custom_foods")
data class CustomFood(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val aisle: Aisle,
    val unit: QuantityUnit,
)
