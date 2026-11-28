package dev.krishnabuilds.fitness.domain.plan

import dev.krishnabuilds.fitness.domain.diet.ExclusionChecker
import java.util.Locale
import kotlin.math.roundToInt

/** One line of the shopping list: the same ingredient merged across meals. A line
 *  can carry several units ("200 g + 2 tbsp") because they can't be added up. */
data class GroceryItem(
    /** Stable across regenerations of the same list, used to remember ticks. */
    val key: String,
    val name: String,
    val aisle: Aisle,
    val amounts: Map<QuantityUnit, Double>,
    val mealCount: Int,
) {
    val amountText: String get() = amounts.entries.joinToString(" + ") { (unit, q) -> formatQuantity(q, unit) }
}

data class GroceryAisle(val aisle: Aisle, val items: List<GroceryItem>)

object GroceryList {

    /** Things every kitchen has; listing "water, 900 ml" helps nobody. */
    private val IGNORED = setOf("water", "hot water", "warm water", "cold water", "ice", "ice cubes")

    /** Words that describe preparation, not what to buy. */
    private val PREP_WORDS = setOf(
        "chopped", "finely", "roughly", "sliced", "diced", "grated", "minced", "soaked", "boiled", "cooked", "crushed",
        "fresh", "large", "small", "medium", "ripe", "optional", "to", "taste", "for", "garnish", "split", "whole",
        "peeled", "cubed", "mashed", "roasted", "toasted", "thinly", "and", "or", "a", "pinch", "of",
    )

    fun build(meals: List<Meal>): List<GroceryAisle> {
        data class Acc(val name: String, val aisle: Aisle, val amounts: MutableMap<QuantityUnit, Double>, var meals: Int)
        val byKey = linkedMapOf<String, Acc>()
        for (meal in meals) {
            for (key in meal.ingredients.map { keyFor(it.displayName) }.toSet()) {
                byKey[key]?.let { it.meals++ }
            }
            for (ing in meal.ingredients) {
                val key = keyFor(ing.displayName)
                if (key.isEmpty() || key in IGNORED) continue
                val acc = byKey.getOrPut(key) { Acc(displayName(ing.displayName), ing.aisle, sortedMapOf(), 1) }
                acc.amounts.merge(ing.unit, ing.quantity, Double::plus)
            }
        }
        return byKey.map { (key, a) -> GroceryItem(key, a.name, a.aisle, a.amounts.toMap(), a.meals) }
            .groupBy { it.aisle }
            .toSortedMap(compareBy { it.ordinal })
            .map { (aisle, items) -> GroceryAisle(aisle, items.sortedBy { it.name.lowercase() }) }
    }

    /** "Moong dal (split, soaked)" and "moong dal" are the same thing to buy. */
    fun keyFor(name: String): String {
        val base = name.substringBefore('(').substringBefore(',')
        val words = ExclusionChecker.normalize(base).split(' ').filter { it.isNotEmpty() && it !in PREP_WORDS }
        return words.joinToString(" ") { singular(it) }
    }

    private fun singular(word: String): String = when {
        word.length > 4 && word.endsWith("oes") -> word.dropLast(2) // tomatoes → tomato
        word.length > 3 && word.endsWith("ies") -> word.dropLast(3) + "y"
        word.length > 3 && word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
        else -> word
    }

    private fun displayName(name: String): String =
        name.substringBefore('(').substringBefore(',').trim().replaceFirstChar { it.titlecase(Locale.getDefault()) }

    /** Plain text for sharing to a chat or notes app. */
    fun asText(aisles: List<GroceryAisle>, checked: Set<String>): String = buildString {
        for (a in aisles) {
            val open = a.items.filter { it.key !in checked }
            if (open.isEmpty()) continue
            appendLine("${a.aisle.label}:")
            open.forEach { appendLine("• ${it.name}, ${it.amountText}") }
            appendLine()
        }
    }.trim()
}

fun formatQuantity(q: Double, unit: QuantityUnit): String {
    val rounded = when {
        unit == QuantityUnit.G && q >= 1000 -> return String.format(Locale.getDefault(), "%.1f kg", q / 1000).replace(".0 kg", " kg")
        unit == QuantityUnit.ML && q >= 1000 -> return String.format(Locale.getDefault(), "%.1f L", q / 1000).replace(".0 L", " L")
        unit == QuantityUnit.G || unit == QuantityUnit.ML -> ((q / 5).roundToInt() * 5).coerceAtLeast(1).toString()
        q % 1.0 == 0.0 -> q.toInt().toString()
        else -> String.format(Locale.getDefault(), "%.1f", q).removeSuffix(".0")
    }
    val label = when (unit) {
        QuantityUnit.G -> "g"
        QuantityUnit.ML -> "ml"
        QuantityUnit.PIECE -> if (q == 1.0) "piece" else "pieces"
        QuantityUnit.TBSP -> "tbsp"
        QuantityUnit.TSP -> "tsp"
        QuantityUnit.CUP -> if (q == 1.0) "cup" else "cups"
    }
    return "$rounded $label"
}
