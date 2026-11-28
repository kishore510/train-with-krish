package dev.krishnabuilds.fitness.domain.nutritionist

import dev.krishnabuilds.fitness.domain.diet.ExclusionChecker
import dev.krishnabuilds.fitness.domain.plan.Aisle
import dev.krishnabuilds.fitness.domain.plan.Ingredient
import dev.krishnabuilds.fitness.domain.plan.QuantityUnit
import dev.krishnabuilds.fitness.domain.plan.Validated
import dev.krishnabuilds.fitness.domain.plan.Violation
import kotlinx.serialization.Serializable
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.roundToInt

// What the AI returns when it works on a nutritionist's plan (schemas v1). The JSON
// Schemas are assets/schemas/nutritionist_*.v1.json; SchemaSyncTest keeps them in step.

/** One item of a section, with its own calories and macros for that amount. */
@Serializable
data class NutriItem(
    val name: String,
    val quantity: Double,
    val unit: QuantityUnit,
    val aisle: Aisle,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
) {
    fun toIngredient() = Ingredient(name.trim(), quantity, unit, aisle, kcal, proteinG, carbsG, fatG)
}

@Serializable
data class NutriSection(val section: PlanSection, val items: List<NutriItem>)

/** A swapped section, or a day changed on request ("higher protein today"). */
@Serializable
data class NutriSectionsAnswer(val sections: List<NutriSection>)

/** A section's items made into one dish. It uses the items exactly as written;
 *  [extras] are only free seasonings (spices, herbs, salt, lemon, water). */
@Serializable
data class Dish(
    val section: PlanSection,
    val name: String,
    val cookMinutes: Int,
    val extras: List<String>,
    val steps: List<String>,
)

@Serializable
data class DishesAnswer(val dishes: List<Dish>)

/** One line read from a pasted plan. [estimated] is true when the paste gave no
 *  numbers for it and the AI worked them out. */
@Serializable
data class ImportItem(
    val name: String,
    val quantity: Double,
    val unit: QuantityUnit,
    val aisle: Aisle,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val options: List<String>,
    val estimated: Boolean,
)

@Serializable
data class ImportSection(val section: PlanSection, val items: List<ImportItem>)

/** The nutritionist's daily goals if the paste states them; 0 means "not given". */
@Serializable
data class ImportGoals(val kcal: Int, val proteinG: Int, val carbsG: Int, val fatG: Int)

@Serializable
data class ImportAnswer(val sections: List<ImportSection>, val goals: ImportGoals)

/** Calories and protein a change must keep (within [NutriRules.TOLERANCE]). */
data class Budget(val kcal: Double, val proteinG: Double) {
    companion object {
        fun of(items: Collection<Ingredient>) = Budget(items.sumOf { it.kcal ?: 0.0 }, items.sumOf { it.proteinG ?: 0.0 })
    }
}

/** How protein may move: stay where it is, or go up (a "higher protein" request). */
enum class ProteinRule { KEEP, AT_LEAST }

/**
 * Checks everything the AI does to a nutritionist's plan, in code, before anyone is
 * shown it: forbidden foods and allergies, macros that add up, and the section's (or
 * day's) calories and protein within ±5 %. A small floor stops ±5 % of a 60 kcal
 * snack meaning "exactly the same".
 */
object NutriRules {
    const val TOLERANCE = 0.05
    const val MIN_KCAL_SLACK = 15.0
    const val MIN_PROTEIN_SLACK = 1.5
    const val ITEM_MACRO_TOLERANCE = 0.15
    const val ITEM_MACRO_SLACK = 15.0
    val ITEMS_PER_SECTION = 1..15
    val STEP_COUNT = 1..12
    const val MAX_EXTRAS = 12

    fun kcalRange(b: Budget): ClosedFloatingPointRange<Double> {
        val slack = maxOf(b.kcal * TOLERANCE, MIN_KCAL_SLACK)
        return (b.kcal - slack).coerceAtLeast(0.0)..(b.kcal + slack)
    }

    fun proteinRange(b: Budget, rule: ProteinRule): ClosedFloatingPointRange<Double> {
        val slack = maxOf(b.proteinG * TOLERANCE, MIN_PROTEIN_SLACK)
        return when (rule) {
            ProteinRule.KEEP -> (b.proteinG - slack).coerceAtLeast(0.0)..(b.proteinG + slack)
            ProteinRule.AT_LEAST -> (b.proteinG - slack).coerceAtLeast(0.0)..Double.MAX_VALUE
        }
    }

    /**
     * [wanted] is every section the answer must contain, exactly once, and nothing
     * else. Their totals together must stay within [budget]. [before] is what the
     * sections held, so "something different" can't hand back the same items.
     */
    fun validateSections(
        answer: NutriSectionsAnswer,
        wanted: List<PlanSection>,
        budget: Budget,
        checker: ExclusionChecker,
        protein: ProteinRule = ProteinRule.KEEP,
        before: Map<PlanSection, List<Ingredient>> = emptyMap(),
        mustDiffer: Boolean = false,
    ): Validated<NutriSectionsAnswer> {
        val v = mutableListOf<Violation>()
        val got = answer.sections.map { it.section }
        wanted.filter { w -> got.count { it == w } != 1 }.forEach { v += Violation("sections", "must have exactly one ${it.name}, has ${got.count { g -> g == it }}") }
        got.filter { it !in wanted }.distinct().forEach { v += Violation("sections", "${it.name} wasn't asked for; return only ${wanted.joinToString { w -> w.name }}") }
        answer.sections.forEach { s ->
            val p = s.section.name
            if (s.items.size !in ITEMS_PER_SECTION) v += Violation(p, "must have ${ITEMS_PER_SECTION.first}–${ITEMS_PER_SECTION.last} items, has ${s.items.size}")
            s.items.forEachIndexed { i, item -> checkItem(item.name, item.quantity, item.kcal, item.proteinG, item.carbsG, item.fatG, "$p.items[$i]", checker, v) }
            if (mustDiffer) {
                val old = before[s.section].orEmpty().map { key(it.displayName) }.toSet()
                if (old.isNotEmpty() && s.items.map { key(it.name) }.toSet() == old) v += Violation(p, "is the same food as before; suggest something different")
            }
        }
        val kcal = answer.sections.sumOf { s -> s.items.sumOf { it.kcal } }
        val prot = answer.sections.sumOf { s -> s.items.sumOf { it.proteinG } }
        val kr = kcalRange(budget)
        if (kcal !in kr) v += Violation("total", "is ${kcal.roundToInt()} kcal, must be ${kr.start.roundToInt()}–${kr.endInclusive.roundToInt()} (the plan has ${budget.kcal.roundToInt()})")
        val pr = proteinRange(budget, protein)
        if (prot !in pr) {
            v += Violation(
                "total",
                if (protein == ProteinRule.AT_LEAST) "protein is ${one(prot)} g, must be at least ${one(pr.start)} g"
                else "protein is ${one(prot)} g, must be ${one(pr.start)}–${one(pr.endInclusive)} g (the plan has ${one(budget.proteinG)} g)",
            )
        }
        return if (v.isEmpty()) Validated.Valid(answer) else Validated.Invalid(v)
    }

    /**
     * Dishes must use each section's items exactly as written: one dish per section
     * in [sections], and no food that brings calories unless it's one of the items
     * (a step can't add "1 tsp ghee" the plan doesn't have).
     */
    fun validateDishes(
        answer: DishesAnswer,
        sections: Map<PlanSection, List<Ingredient>>,
        checker: ExclusionChecker,
        maxCookMinutes: Int,
    ): Validated<DishesAnswer> {
        val v = mutableListOf<Violation>()
        val got = answer.dishes.map { it.section }
        sections.keys.filter { w -> got.count { it == w } != 1 }.forEach { v += Violation("dishes", "must have exactly one dish for ${it.name}, has ${got.count { g -> g == it }}") }
        got.filter { it !in sections }.distinct().forEach { v += Violation("dishes", "${it.name} wasn't asked for") }
        answer.dishes.forEach { d ->
            val p = "dish ${d.section.name}"
            if (d.name.isBlank()) v += Violation("$p.name", "is empty")
            if (d.cookMinutes !in 0..maxCookMinutes) v += Violation("$p.cookMinutes", "${d.cookMinutes} min is over the $maxCookMinutes min limit")
            if (d.steps.size !in STEP_COUNT || d.steps.any { it.isBlank() }) v += Violation("$p.steps", "must have ${STEP_COUNT.first}–${STEP_COUNT.last} non-empty steps")
            if (d.extras.size > MAX_EXTRAS) v += Violation("$p.extras", "at most $MAX_EXTRAS")
            checker.checkDish(d.name, d.extras, d.steps).forEach { v += Violation(p, "\"${d.name}\": $it, which this profile never eats") }
            val items = sections[d.section].orEmpty()
            addedFoods(d, items).forEach { food ->
                v += Violation(p, "uses \"$food\", which isn't one of this meal's items. Use only the items, in their amounts; spices, herbs, salt, lemon and water are fine")
            }
        }
        return if (v.isEmpty()) Validated.Valid(answer) else Validated.Invalid(v)
    }

    /** Structure only. Exclusions and odd macros in a pasted plan are the
     *  nutritionist's, so they become [importWarnings] for the person to decide. */
    fun validateImport(answer: ImportAnswer): Validated<ImportAnswer> {
        val v = mutableListOf<Violation>()
        if (answer.sections.sumOf { it.items.size } == 0) v += Violation("sections", "no items found; read every food line of the plan")
        answer.sections.forEach { s ->
            s.items.forEachIndexed { i, it ->
                val p = "${s.section.name}.items[$i]"
                if (it.name.isBlank()) v += Violation("$p.name", "is empty")
                if (it.quantity <= 0) v += Violation("$p.quantity", "must be greater than 0")
                if (it.kcal !in 0.0..3000.0) v += Violation("$p.kcal", "${it.kcal} is outside 0–3000")
                if (it.proteinG < 0 || it.carbsG < 0 || it.fatG < 0) v += Violation(p, "macros must not be negative")
                if (it.options.size == 1) v += Violation("$p.options", "list two or more interchangeable foods, or none")
            }
        }
        val g = answer.goals
        if (listOf(g.kcal, g.proteinG, g.carbsG, g.fatG).any { it < 0 }) v += Violation("goals", "must not be negative")
        return if (v.isEmpty()) Validated.Valid(answer) else Validated.Invalid(v)
    }

    /** Reasons to look twice at one imported item, for the review screen. */
    fun importWarnings(item: ImportItem, checker: ExclusionChecker): List<String> = buildList {
        (listOf(item.name) + item.options).flatMap { checker.check(it, "item") }.distinctBy { it.term }.forEach { add("Has ${it.term}, which this profile never eats") }
        if (!macrosAddUp(item.kcal, item.proteinG, item.carbsG, item.fatG)) add("Calories don't match the macros; check the sheet")
        if (item.estimated) add("Numbers estimated by AI; the sheet didn't give them")
    }

    fun macrosAddUp(kcal: Double, p: Double, c: Double, f: Double): Boolean =
        abs(4 * p + 4 * c + 9 * f - kcal) <= maxOf(kcal * ITEM_MACRO_TOLERANCE, ITEM_MACRO_SLACK)

    private fun checkItem(name: String, qty: Double, kcal: Double, p: Double, c: Double, f: Double, path: String, checker: ExclusionChecker, v: MutableList<Violation>) {
        if (name.isBlank()) v += Violation("$path.name", "is empty")
        if (qty <= 0) v += Violation("$path.quantity", "must be greater than 0")
        if (kcal !in 0.0..1500.0) v += Violation("$path.kcal", "${kcal.roundToInt()} is outside 0–1500")
        if (p < 0 || c < 0 || f < 0) v += Violation(path, "macros must not be negative")
        else if (!macrosAddUp(kcal, p, c, f)) v += Violation("$path.kcal", "${kcal.roundToInt()} kcal doesn't match its macros (4×P + 4×C + 9×F = ${(4 * p + 4 * c + 9 * f).roundToInt()})")
        checker.check(name, "item").forEach { v += Violation(path, "\"$name\": $it, which this profile never eats. Replace it.") }
    }

    /** Calorie-bearing foods named in a dish that none of its items are. */
    internal fun addedFoods(dish: Dish, items: List<Ingredient>): List<String> {
        val itemText = " " + items.flatMap { listOf(it.name, it.displayName) + it.options }.joinToString(" ") { normalize(it) } + " "
        val dishText = " " + (listOf(dish.name) + dish.extras + dish.steps).joinToString(" ") { normalize(it) } + " "
        return CALORIE_FOODS.mapNotNull { group ->
            val used = group.firstOrNull { wordIn(it, dishText) } ?: return@mapNotNull null
            if (group.any { wordIn(it, itemText) }) null else used
        }
    }

    private fun wordIn(term: String, text: String) = Regex("(?<![a-z])${Regex.escape(term)}(?:s|es)?(?![a-z])").containsMatchIn(text)

    private fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").replace(Regex("[^a-z0-9]+"), " ")

    private fun key(s: String) = normalize(s).trim()
    private fun one(d: Double) = ((d * 10).roundToInt() / 10.0).toString().removeSuffix(".0")

    /** Foods that bring real calories, each with its everyday synonyms. Spices,
     *  herbs, salt, lemon, vinegar, tea and water are deliberately not here. */
    private val CALORIE_FOODS: List<List<String>> = listOf(
        listOf("oil"), listOf("ghee"), listOf("butter"), listOf("sugar"), listOf("jaggery", "gur"), listOf("honey"),
        listOf("cream", "malai"), listOf("cheese"), listOf("paneer"), listOf("milk"), listOf("curd", "dahi", "yogurt", "yoghurt"),
        listOf("tofu"), listOf("rice"), listOf("roti", "chapati", "phulka"), listOf("paratha"), listOf("bread", "toast"),
        listOf("oats"), listOf("poha"), listOf("rava", "suji", "sooji", "semolina"), listOf("atta", "wheat flour"),
        listOf("besan", "gram flour"), listOf("potato", "aloo"), listOf("banana"), listOf("dates"), listOf("raisin"),
        listOf("almond", "badam"), listOf("cashew", "kaju"), listOf("walnut"), listOf("peanut", "groundnut"),
        listOf("coconut"), listOf("chia"), listOf("flax", "flaxseed", "alsi"), listOf("egg", "anda"),
        listOf("chicken"), listOf("fish"), listOf("mutton"), listOf("whey", "protein powder"), listOf("mayonnaise", "mayo"),
    )
}
