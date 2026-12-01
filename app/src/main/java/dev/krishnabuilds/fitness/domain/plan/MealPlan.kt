package dev.krishnabuilds.fitness.domain.plan

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What the LLM must return for a weekly meal plan (schema v1). The matching JSON
 *  Schema is `assets/schemas/meal_plan.v1.json`; field names and enums must stay in
 *  step with it. */
@Serializable
data class MealPlan(
    val schemaVersion: Int,
    val weekStart: String,
    val dailyTargets: DailyTargets,
    val days: List<MealDay>,
)

@Serializable
data class DailyTargets(val kcal: Int, val proteinG: Int)

@Serializable
data class MealDay(val date: String, val meals: List<Meal>)

@Serializable
enum class MealSlot(val label: String) { BREAKFAST("Breakfast"), LUNCH("Lunch"), DINNER("Dinner"), SNACK("Snack") }

@Serializable
data class Meal(
    val slot: MealSlot,
    val name: String,
    val cuisine: String? = null,
    val kcal: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double? = null,
    val cookMinutes: Int,
    val servings: Int = 1,
    val ingredients: List<Ingredient>,
    val steps: List<String>,
    val tags: List<String> = emptyList(),
)

@Serializable
data class Ingredient(
    val name: String,
    val quantity: Double,
    val unit: QuantityUnit,
    val aisle: Aisle = Aisle.OTHER,
    // The fields below are not in the AI schema: they carry a nutritionist's plan,
    // which gives calories and macros per item and "any one of" choices.
    val kcal: Double? = null,
    val proteinG: Double? = null,
    val carbsG: Double? = null,
    val fatG: Double? = null,
    /** Interchangeable foods for this item, e.g. rice / wheat / oats. Empty for a single food. */
    val options: List<String> = emptyList(),
    /** Index into [options] picked for this day. */
    val chosen: Int = 0,
) {
    /** What to buy and show: the picked option, or the item itself. */
    val displayName: String get() = options.getOrNull(chosen) ?: name
}

@Serializable
enum class QuantityUnit {
    @SerialName("g") G,
    @SerialName("ml") ML,
    @SerialName("piece") PIECE,
    @SerialName("tbsp") TBSP,
    @SerialName("tsp") TSP,
    @SerialName("cup") CUP,
}

/** Grocery list grouping, roughly how a supermarket (or an Indian kirana) is laid out. */
@Serializable
enum class Aisle(val label: String) {
    VEGETABLES("Vegetables"),
    FRUITS("Fruits"),
    PULSES("Dals, pulses & beans"),
    GRAINS("Rice, flour & grains"),
    DAIRY("Dairy"),
    SOY_TOFU("Soy & tofu"),
    SPICES("Spices & seasonings"),
    OILS("Oils, butter & ghee"),
    NUTS_SEEDS("Nuts & seeds"),
    BAKERY("Bakery"),
    FROZEN("Frozen"),
    OTHER("Other"),
}
