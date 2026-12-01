package dev.krishnabuilds.fitness.domain.plan

import dev.krishnabuilds.fitness.domain.diet.Cuisine
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.LocalDate
import kotlin.math.roundToInt

/** One built-in dish (assets/dishes.json): a single serving. Calories are worked out
 *  from the macros, so they always agree with them. */
@Serializable
data class StarterDish(
    val id: String,
    val name: String,
    val slots: List<MealSlot>,
    val cuisine: Cuisine,
    val cookMinutes: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double? = null,
    val ingredients: List<Ingredient>,
    val steps: List<String>,
) {
    val kcal: Double get() = 4 * proteinG + 4 * carbsG + 9 * fatG
    val proteinDensity: Double get() = proteinG / kcal

    fun toMeal(slot: MealSlot): Meal = Meal(
        slot = slot, name = name, cuisine = cuisine.label, kcal = kcal.roundToInt(),
        proteinG = proteinG, carbsG = carbsG, fatG = fatG, fiberG = fiberG,
        cookMinutes = cookMinutes, servings = 1, ingredients = ingredients, steps = steps,
        tags = listOf(StarterMeals.TAG),
    )
}

class StarterDishes(val all: List<StarterDish>) {
    init {
        require(all.map { it.id }.toSet().size == all.size) { "Duplicate dish ids" }
    }

    companion object {
        const val ASSET = "dishes.json"
        private val json = Json { ignoreUnknownKeys = false }

        fun parse(text: String): StarterDishes = StarterDishes(json.decodeFromString(ListSerializer(StarterDish.serializer()), text))
    }
}

/**
 * Meal plans made on the phone, with no AI and no network: dishes from the built-in
 * list that pass this profile's rules, rotated through the week and scaled to each
 * meal's share of the day's calories. When protein comes up short, calories move
 * towards the more protein-dense dishes, then the weakest dish is swapped. Every day
 * goes through [MealPlanValidator], exactly as an AI day does.
 */
object StarterMeals {

    const val TAG = "built-in"

    /** Portions stay recognisable: half to two and a half servings. */
    private const val MIN_FACTOR = 0.5
    private const val MAX_FACTOR = 2.5
    private const val SHARE_STEP = 0.03
    /** Aim a little above the validator's floor, so rounding never tips a day under. */
    private const val PROTEIN_AIM = MealPlanValidator.MIN_PROTEIN_FRACTION + 0.03

    /** Days that passed, by date. A date is missing when no mix of dishes could pass. */
    fun days(dishes: StarterDishes, rules: MealRules, cuisines: Set<Cuisine>, dates: List<LocalDate>): Map<LocalDate, MealDay> {
        val allowed = allowedBySlot(dishes, rules, cuisines)
        // Every dish the rules allow, for a day the person's own cuisines can't fill.
        val anything by lazy { allowedBySlot(dishes, rules, cuisines = emptySet()) }
        return dates.mapIndexedNotNull { i, date ->
            // If a day's mix can't pass, try the next few rotations before giving up on it.
            val base = date.toEpochDay().toInt() + i
            val day = (0 until ROTATIONS).firstNotNullOfOrNull { day(allowed, rules, date, offset = base + it) }
                ?: (0 until ROTATIONS).firstNotNullOfOrNull { day(anything, rules, date, offset = base + it) }
            day?.let { date to it }
        }.toMap()
    }

    /** A different dish for the same slot, scaled to [meal]'s calories; null if there's none. */
    fun swap(dishes: StarterDishes, rules: MealRules, cuisines: Set<Cuisine>, meal: Meal, avoid: Set<String>): Meal? {
        val candidates = allowedBySlot(dishes, rules, cuisines)[meal.slot].orEmpty().filter { it.name != meal.name && it.name !in avoid }
        return candidates.firstNotNullOfOrNull { dish ->
            val factor = (meal.kcal / dish.kcal).coerceIn(MIN_FACTOR, MAX_FACTOR)
            val swapped = MealRepeat.scale(dish.toMeal(meal.slot), factor)
            swapped.takeIf { MealPlanValidator.validateMeal(it, rules, meal.slot) is Validated.Valid }
        }
    }

    /**
     * Per slot: dishes this profile can have, its cuisines first. Someone who picked no
     * Indian cuisine is topped up from the other non-Indian dishes before any Indian
     * one, so a British profile gets a traybake rather than dal. Empty [cuisines] means
     * no preference: everything, in list order.
     */
    private fun allowedBySlot(dishes: StarterDishes, rules: MealRules, cuisines: Set<Cuisine>): Map<MealSlot, List<StarterDish>> =
        MealSlot.entries.associateWith { slot ->
            val ok = dishes.all.filter { d ->
                slot in d.slots &&
                    MealPlanValidator.validateMeal(d.toMeal(slot), rules) is Validated.Valid
            }
            if (cuisines.isEmpty()) return@associateWith ok
            val (preferred, others) = ok.partition { it.cuisine in cuisines }
            val familiar = if (cuisines.any { it.indian }) others else others.filter { !it.cuisine.indian }
            // Four or more in their cuisines is enough variety; otherwise top up from
            // familiar food, and only use everything when even that is too few.
            val pool = if (preferred.size >= 4) preferred else preferred + familiar
            if (pool.size >= 2) pool else ok
        }

    private fun slotsFor(rules: MealRules): List<MealSlot> =
        listOf(MealSlot.BREAKFAST, MealSlot.LUNCH, MealSlot.DINNER) + List((rules.mealsPerDay - 3).coerceAtLeast(0)) { MealSlot.SNACK }

    /** Starting shares of the day's calories, and how far each may move. */
    private fun weight(slot: MealSlot) = when (slot) {
        MealSlot.BREAKFAST -> 25.0
        MealSlot.LUNCH, MealSlot.DINNER -> 32.0
        MealSlot.SNACK -> 11.0
    }

    private fun bounds(slot: MealSlot) = when (slot) {
        MealSlot.SNACK -> 0.05..0.25
        else -> 0.15..0.45
    }

    private fun day(allowed: Map<MealSlot, List<StarterDish>>, rules: MealRules, date: LocalDate, offset: Int): MealDay? {
        val slots = slotsFor(rules)
        val picks = mutableListOf<StarterDish>()
        slots.forEachIndexed { s, slot ->
            val options = allowed[slot].orEmpty()
            if (options.isEmpty()) return null
            // Rotate through the list by day, and skip a dish already on today's menu.
            val start = (offset + s * 3).mod(options.size)
            val pick = (options.indices).map { options[(start + it) % options.size] }.firstOrNull { it !in picks } ?: options[start]
            picks += pick
        }
        val total = slots.sumOf(::weight)
        val shares = slots.map { weight(it) / total }.toMutableList()

        fun protein() = picks.indices.sumOf { i -> picks[i].proteinG * factor(picks[i], shares[i], rules) }
        val target = rules.dailyProteinG * PROTEIN_AIM

        repeat(MAX_TRIES) {
            if (protein() >= target) return@repeat
            if (!shiftShare(slots, picks, shares, rules)) swapWeakest(slots, picks, allowed)
        }
        val meals = slots.indices.map { i -> MealRepeat.scale(picks[i].toMeal(slots[i]), factor(picks[i], shares[i], rules)) }
        val day = MealDay(date.toString(), meals)
        val checked = MealPlanValidator.validateDay(day, date, rules)
        return if (checked is Validated.Valid) checked.value else null
    }

    private fun factor(dish: StarterDish, share: Double, rules: MealRules): Double =
        (share * rules.dailyKcal / dish.kcal).coerceIn(MIN_FACTOR, MAX_FACTOR)

    /** Moves a step of the day's calories from the least to the most protein-dense dish,
     *  never past a dish's portion limits (or the day would fall short of its calories). */
    private fun shiftShare(slots: List<MealSlot>, picks: List<StarterDish>, shares: MutableList<Double>, rules: MealRules): Boolean {
        val order = picks.indices.sortedBy { picks[it].proteinDensity }
        for (from in order) for (to in order.reversed()) {
            if (from == to || picks[to].proteinDensity <= picks[from].proteinDensity) continue
            val step = SHARE_STEP
            if (shares[from] - step < bounds(slots[from]).start || shares[to] + step > bounds(slots[to]).endInclusive) continue
            if ((shares[to] + step) * rules.dailyKcal / picks[to].kcal > MAX_FACTOR) continue
            if ((shares[from] - step) * rules.dailyKcal / picks[from].kcal < MIN_FACTOR) continue
            shares[from] -= step
            shares[to] += step
            return true
        }
        return false
    }

    /** Swaps the least protein-dense dish for the densest one its slot allows. */
    private fun swapWeakest(slots: List<MealSlot>, picks: MutableList<StarterDish>, allowed: Map<MealSlot, List<StarterDish>>): Boolean {
        for (i in picks.indices.sortedBy { picks[it].proteinDensity }) {
            val better = allowed[slots[i]].orEmpty()
                .filter { it !in picks && it.proteinDensity > picks[i].proteinDensity }
                .maxByOrNull { it.proteinDensity } ?: continue
            picks[i] = better
            return true
        }
        return false
    }

    private const val MAX_TRIES = 40
    private const val ROTATIONS = 7
}
