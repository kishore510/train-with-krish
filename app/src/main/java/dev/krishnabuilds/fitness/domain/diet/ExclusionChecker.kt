package dev.krishnabuilds.fitness.domain.diet

import java.text.Normalizer

/** One forbidden term found in a piece of text. [where] says which part of the meal
 *  it was in (e.g. "ingredient 3"), so a retry can tell the model exactly what to fix. */
data class ExclusionHit(
    val group: FoodGroup?,
    val customTerm: String?,
    val term: String,
    val where: String,
    /** Set when the hit is a food the person marked Avoid (or, for [ExclusionChecker.forItems], just found). */
    val item: FoodItem? = null,
) {
    val reason: String get() = item?.let { "${it.label}, marked Avoid" } ?: group?.label ?: "your exclusion \"$customTerm\""

    override fun toString(): String = "$where contains \"$term\" ($reason)"
}

/**
 * Checks text against a profile's effective exclusions. Pure Kotlin, so it runs as
 * a JVM unit test and is applied to every generated item before it's saved.
 *
 * Text is normalised (lower-case, accents stripped, punctuation to spaces) and terms
 * match as whole words with an optional plural, so:
 *  - "Eggs", "omelettes", "Mayonnaise" all hit EGG,
 *  - "eggplant" and "eggless" don't (different words),
 *  - "egg-free" doesn't, because the safe phrase "egg free" is removed first.
 */
class ExclusionChecker(
    groups: Set<FoodGroup>,
    customExclusions: List<String> = emptyList(),
    /** Foods marked Avoid; checked like groups, with their own safe phrases. */
    avoid: List<FoodItem> = emptyList(),
    /** Extra named term lists, for checks that aren't exclusions (see [forTerms]). */
    lists: List<TermList> = emptyList(),
) {
    /** A named list of terms with its own safe phrases. */
    data class TermList(val label: String, val terms: List<String>, val safePhrases: List<String> = emptyList())

    private class Matcher(
        val group: FoodGroup?,
        val custom: String?,
        val terms: List<Pair<String, Regex>>,
        val safe: List<Regex>,
        val item: FoodItem? = null,
        val label: String? = null,
    )

    private val matchers: List<Matcher> = buildList {
        groups.sortedBy { it.ordinal }.forEach { group ->
            val entry = ExclusionCatalog.entries.getValue(group)
            add(Matcher(group, null, entry.terms.map { it to termRegex(it) }, entry.safePhrases.sortedByDescending { it.length }.map { phraseRegex(it) }))
        }
        customExclusions.map { it.trim() }.filter { normalize(it).isNotBlank() }.distinct().forEach { term ->
            add(Matcher(null, term, listOf(term to termRegex(term)), emptyList()))
        }
        avoid.distinct().sortedBy { it.ordinal }.forEach { item ->
            add(Matcher(null, null, item.terms.map { it to termRegex(it) }, item.safePhrases.sortedByDescending { it.length }.map { phraseRegex(it) }, item = item))
        }
        lists.forEach { list ->
            add(Matcher(null, null, list.terms.map { it to termRegex(it) }, list.safePhrases.sortedByDescending { it.length }.map { phraseRegex(it) }, label = list.label))
        }
    }

    val isEmpty: Boolean get() = matchers.isEmpty()

    /** All hits in [text]. [where] labels the hits, e.g. "dish name". */
    fun check(text: String, where: String): List<ExclusionHit> {
        val normalized = " ${normalize(text)} "
        if (normalized.isBlank()) return emptyList()
        val hits = mutableListOf<ExclusionHit>()
        for (m in matchers) {
            // Longest safe phrases go first, so "eggless mayonnaise" is cleared whole
            // before "eggless" alone could leave "mayonnaise" behind.
            var t = normalized
            for (safe in m.safe) t = safe.replace(t, " ")
            for ((term, regex) in m.terms) {
                if (regex.containsMatchIn(t)) {
                    hits += ExclusionHit(m.group, m.custom ?: m.label, term, where, m.item)
                    break // one hit per group per field is enough to reject
                }
            }
        }
        return hits
    }

    /** Checks a whole dish: its name, every ingredient and every step. */
    fun checkDish(name: String, ingredients: List<String>, steps: List<String>): List<ExclusionHit> = buildList {
        addAll(check(name, "dish name"))
        ingredients.forEachIndexed { i, ing -> addAll(check(ing, "ingredient ${i + 1} (\"$ing\")")) }
        steps.forEachIndexed { i, step -> addAll(check(step, "step ${i + 1}")) }
    }

    /** Sentence for a prompt listing every forbidden term, so the model sees the
     *  same synonyms the code checks for. */
    fun promptList(): String = matchers.joinToString("\n") { m ->
        val name = m.item?.let { "${it.label} (they marked it Avoid)" } ?: m.group?.label ?: m.label ?: "Custom"
        "- $name: " + m.terms.joinToString(", ") { it.first }
    }

    /** Which of [items] a dish uses, by its name and ingredients (not the steps). */
    fun itemsIn(name: String, ingredients: List<String>): Set<FoodItem> =
        (check(name, "dish name") + ingredients.flatMap { check(it, "ingredient") }).mapNotNull { it.item }.toSet()

    companion object {
        /** A checker that only finds [items]: for counting, not for rejecting. */
        fun forItems(items: List<FoodItem>): ExclusionChecker = ExclusionChecker(emptySet(), avoid = items)

        fun forTerms(list: TermList): ExclusionChecker = ExclusionChecker(emptySet(), lists = listOf(list))

        fun normalize(text: String): String =
            Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
                .replace(Regex("\\p{Mn}+"), "")
                .replace(Regex("[^a-z0-9]+"), " ")
                .trim()

        private fun words(term: String): List<String> = normalize(term).split(' ').filter { it.isNotEmpty() }

        /** Whole words, last word may take "s" or "es". */
        private fun termRegex(term: String): Regex {
            val w = words(term)
            val body = w.dropLast(1).joinToString("") { Regex.escape(it) + " " } + Regex.escape(w.last()) + "(?:s|es)?"
            return Regex(" $body(?= )")
        }

        private fun phraseRegex(phrase: String): Regex {
            val w = words(phrase)
            return Regex(" " + w.joinToString(" ") { Regex.escape(it) } + "(?:s|es)?(?= )")
        }
    }
}

fun DietRules.checker(): ExclusionChecker = ExclusionChecker(effectiveGroups, customExclusions, marked(Liking.AVOID))
