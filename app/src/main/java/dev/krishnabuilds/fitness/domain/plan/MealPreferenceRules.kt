package dev.krishnabuilds.fitness.domain.plan

import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.diet.ExclusionChecker
import dev.krishnabuilds.fitness.domain.diet.FoodCategory
import dev.krishnabuilds.fitness.domain.diet.FoodItem
import dev.krishnabuilds.fitness.domain.diet.Liking
import dev.krishnabuilds.fitness.domain.diet.allows
import dev.krishnabuilds.fitness.domain.diet.marked
import java.time.LocalDate
import kotlin.math.ceil

/** The tastes a meal plan follows, beyond the hard exclusions in [MealRules.checker]. */
data class MealPreferences(
    /** Foods marked Love that this diet allows. */
    val loved: List<FoodItem> = emptyList(),
    /** Some meat or fish this diet allows is marked Avoid, so dishes must name their meat. */
    val avoidsSomeMeat: Boolean = false,
) {
    val lovedMeat: List<FoodItem> get() = loved.filter { it.isMeatOrFish }

    companion object {
        val NONE = MealPreferences()
    }
}

fun DietRules.mealPreferences(): MealPreferences = MealPreferences(
    loved = marked(Liking.LOVE),
    avoidsSomeMeat = marked(Liking.AVOID).any { it.isMeatOrFish } && FoodItem.meatAndFish.any { allows(it) },
)

/**
 * Taste rules checked in code:
 *  - With some meat marked Avoid, a dish can't say just "keema" or "sausage": it must
 *    name the meat, or the Avoid check can't see what it is.
 *  - With meat or fish marked Love, most of the week's meat and fish meals must use
 *    it ([LOVED_SHARE]). This is a week-level rule, so the generator asks for the
 *    fewest days needed to be redone.
 */
object MealPreferenceRules {

    const val LOVED_SHARE = 0.6
    /** Below this many meat or fish meals in a week, the share isn't checked. */
    const val MIN_MEAT_MEALS = 3
    /** Plans shorter than this aren't balanced across the week. */
    const val MIN_DAYS_FOR_BALANCE = 5

    private val meatFinder = ExclusionChecker.forItems(FoodItem.meatAndFish)

    private val unnamed = ExclusionChecker.forTerms(
        ExclusionChecker.TermList(
            label = "unnamed meat",
            terms = listOf(
                "meat", "keema", "kheema", "qeema", "gosht", "boti", "mince", "minced meat", "meatball", "bone broth",
                "meat stock", "sausage", "salami", "pepperoni", "nihari", "haleem", "seekh kebab", "shami kebab",
                "galouti", "steak", "cold cuts",
            ),
            safePhrases = listOf(
                "soya keema", "soy keema", "veg keema", "paneer keema", "vegetable keema", "mushroom keema", "soya mince",
                "soy mince", "meat-free", "meat free", "meatless", "mock meat", "plant based meat", "vegan meat",
                "veg sausage", "vegan sausage", "veg seekh kebab", "soya seekh kebab", "cauliflower steak", "paneer steak",
                "tofu steak", "coconut meat", "jackfruit keema",
            ),
        ),
    )

    /** The meat and fish a dish uses, from its name and ingredients. */
    fun meatIn(meal: Meal): Set<FoodItem> = meatFinder.itemsIn(meal.name, meal.ingredients.map { it.name })

    /** Why [meal] must name its meat, or null when it's fine. */
    fun unnamedMeat(meal: Meal, prefs: MealPreferences): String? {
        if (!prefs.avoidsSomeMeat) return null
        val texts = listOf(meal.name) + meal.ingredients.map { it.name }
        val hit = texts.firstNotNullOfOrNull { t -> unnamed.check(t, "dish").firstOrNull() } ?: return null
        if (meatIn(meal).isNotEmpty()) return null
        return "\"${meal.name}\" uses \"${hit.term}\" without saying which meat. Name it in the dish and its ingredients " +
            "(e.g. \"chicken ${hit.term}\"), because this profile avoids some meats."
    }

    data class Balance(val meatMeals: Int, val lovedMeals: Int) {
        val needed: Int get() = maxOf(0, ceil(LOVED_SHARE * meatMeals - 1e-9).toInt() - lovedMeals)
    }

    fun balance(days: Collection<MealDay>, prefs: MealPreferences): Balance {
        val loved = prefs.lovedMeat.toSet()
        val meat = days.flatMap { it.meals }.map { meatIn(it) }.filter { it.isNotEmpty() }
        return Balance(meat.size, meat.count { (it intersect loved).isNotEmpty() })
    }

    /**
     * The days to redo so loved meat makes up at least [LOVED_SHARE] of the meat and
     * fish meals: the days with the most other meat first, as few as will do. Empty
     * when the week is fine or nothing is loved.
     */
    fun rebalance(days: Map<LocalDate, MealDay>, prefs: MealPreferences): Map<LocalDate, List<Violation>> {
        val loved = prefs.lovedMeat.toSet()
        if (loved.isEmpty() || days.size < MIN_DAYS_FOR_BALANCE) return emptyMap()
        val b = balance(days.values, prefs)
        if (b.meatMeals < MIN_MEAT_MEALS || b.needed == 0) return emptyMap()

        val others = days.mapValues { (_, day) -> day.meals.filter { m -> meatIn(m).let { it.isNotEmpty() && (it intersect loved).isEmpty() } } }
        val lovedNames = loved.joinToString(" or ") { it.label.lowercase() }
        var toFix = b.needed
        val out = linkedMapOf<LocalDate, List<Violation>>()
        for ((date, meals) in others.entries.filter { it.value.isNotEmpty() }.sortedByDescending { it.value.size }) {
            if (toFix <= 0) break
            val names = meals.joinToString { "\"${it.name}\"" }
            out[date] = listOf(
                Violation(
                    "day $date",
                    "$names use${if (meals.size == 1) "s" else ""} other meat or fish. This person loves $lovedNames: " +
                        "at least ${(LOVED_SHARE * 100).toInt()} % of the week's meat and fish meals must use it " +
                        "(now ${b.lovedMeals} of ${b.meatMeals}). Use $lovedNames in this day's meat and fish meals instead.",
                ),
            )
            toFix -= meals.size
        }
        return out.toSortedMap()
    }

    /** A line for the prompt about the person's tastes, or empty. */
    fun promptLines(prefs: MealPreferences): List<String> = buildList {
        val byCategory = prefs.loved.groupBy { it.category }
        if (byCategory.isEmpty() && !prefs.avoidsSomeMeat) return@buildList
        add("TASTES (what this person enjoys; foods they avoid are in the hard rules above):")
        byCategory[FoodCategory.MEAT_FISH]?.let { items ->
            val meat = items.filter { it.isMeatOrFish }
            if (meat.isNotEmpty()) {
                val names = meat.joinToString(" or ") { it.label.lowercase() }
                add("- Loves $names. At least ${(LOVED_SHARE * 100).toInt()} % of the week's meat and fish meals must use $names; other allowed meat or fish only now and then.")
            }
            if (FoodItem.EGG in items) add("- Loves eggs: use them often, e.g. at breakfast.")
        }
        byCategory[FoodCategory.VEG_PROTEIN]?.let { add("- Loves ${it.joinToString { i -> i.label.lowercase() }}: use them often for protein.") }
        byCategory[FoodCategory.VEGETABLE]?.let { add("- Favourite vegetables, use often: ${it.joinToString { i -> i.label.lowercase() }}.") }
        byCategory[FoodCategory.FRUIT]?.let { add("- Favourite fruit, use in snacks and breakfasts: ${it.joinToString { i -> i.label.lowercase() }}.") }
        if (prefs.avoidsSomeMeat) add("- Always name the meat or fish in the dish name and ingredients (e.g. \"chicken keema\", not \"keema\").")
    }
}
