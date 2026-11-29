package dev.krishnabuilds.fitness.domain.guides

import kotlin.math.ceil

enum class GuideCategory(val label: String, val emoji: String) {
    NUTRITION("Nutrition", "🥗"),
    TRAINING("Training", "🏋️"),
    RECOVERY("Recovery", "😴"),
    BODY("Body", "📏"),
    WOMENS_HEALTH("Women's health", "🌸"),
    HABITS("Habits", "✅"),
}

/** A run of text, bold or not. */
data class Span(val text: String, val bold: Boolean = false)

sealed interface Block {
    data class Heading(val text: String) : Block
    data class Paragraph(val spans: List<Span>) : Block
    data class Bullets(val items: List<List<Span>>) : Block
}

data class Guide(
    val id: String,
    val title: String,
    val category: GuideCategory,
    val summary: String,
    val sources: List<String>,
    val blocks: List<Block>,
    val words: Int,
) {
    /** At 200 words a minute, rounded up. */
    val minutes: Int get() = maxOf(1, ceil(words / 200.0).toInt())
}

class GuideFormatException(message: String) : Exception(message)

/**
 * Reads the guides' small Markdown subset: a front-matter block between `---` lines
 * (id, title, category, summary, sources separated by " | "), then `## ` headings,
 * paragraphs, `- ` bullets and `**bold**`. Anything else is plain text.
 */
object GuideParser {
    private val REQUIRED = listOf("id", "title", "category", "summary", "sources")

    fun parse(text: String): Guide {
        val lines = text.replace("\r\n", "\n").lines()
        if (lines.firstOrNull()?.trim() != "---") throw GuideFormatException("missing front matter")
        val end = lines.drop(1).indexOfFirst { it.trim() == "---" }.takeIf { it >= 0 }?.plus(1) ?: throw GuideFormatException("unclosed front matter")
        val meta = lines.subList(1, end).mapNotNull { l -> l.indexOf(':').takeIf { it > 0 }?.let { l.substring(0, it).trim() to l.substring(it + 1).trim() } }.toMap()
        REQUIRED.forEach { if (meta[it].isNullOrBlank()) throw GuideFormatException("missing $it") }
        val category = GuideCategory.entries.firstOrNull { it.name == meta["category"] } ?: throw GuideFormatException("unknown category ${meta["category"]}")
        val body = lines.drop(end + 1)
        return Guide(
            id = meta.getValue("id"),
            title = meta.getValue("title"),
            category = category,
            summary = meta.getValue("summary"),
            sources = meta.getValue("sources").split("|").map { it.trim() }.filter { it.isNotEmpty() },
            blocks = blocks(body),
            words = body.joinToString(" ").split(Regex("\\s+")).count { it.any(Char::isLetterOrDigit) },
        )
    }

    private fun blocks(lines: List<String>): List<Block> {
        val out = mutableListOf<Block>()
        val para = StringBuilder()
        val bullets = mutableListOf<List<Span>>()
        fun flush() {
            if (para.isNotBlank()) out += Block.Paragraph(spans(para.toString().trim()))
            para.clear()
            if (bullets.isNotEmpty()) out += Block.Bullets(bullets.toList())
            bullets.clear()
        }
        for (raw in lines) {
            val l = raw.trim()
            when {
                l.isEmpty() -> flush()
                l.startsWith("## ") -> { flush(); out += Block.Heading(l.removePrefix("## ").trim()) }
                l.startsWith("- ") -> {
                    if (para.isNotBlank()) { out += Block.Paragraph(spans(para.toString().trim())); para.clear() }
                    bullets += spans(l.removePrefix("- ").trim())
                }
                else -> {
                    if (bullets.isNotEmpty()) { out += Block.Bullets(bullets.toList()); bullets.clear() }
                    if (para.isNotEmpty()) para.append(' ')
                    para.append(l)
                }
            }
        }
        flush()
        return out
    }

    /** Splits on `**`: odd pieces are bold. An unmatched `**` stays as text. */
    fun spans(text: String): List<Span> {
        val parts = text.split("**")
        if (parts.size % 2 == 0) return listOf(Span(text))
        return parts.mapIndexedNotNull { i, p -> if (p.isEmpty()) null else Span(p, bold = i % 2 == 1) }
    }
}

/** What the "Guide for you" pick looks at. Everything is optional. */
data class GuideSignals(
    /** Ids of body insights that are suggestions or GP checks (see HealthInsights). */
    val insightIds: Set<String> = emptySet(),
    /** Ids of all body insights, including "good to know". */
    val allInsightIds: Set<String> = emptySet(),
    val avgSleepHours: Double? = null,
    val neverMeasured: Boolean = false,
    val tracksCycle: Boolean = false,
    val plantBased: Boolean = false,
    /** Last weekly review: protein on target on under 70 % of plan days. */
    val proteinShort: Boolean = false,
    val newToTraining: Boolean = false,
    val noEthnicity: Boolean = false,
)

/**
 * Picks guides for the person, most relevant first, from their own data. Today shows
 * the first one they haven't read; the rest come later.
 */
object GuideRecommender {
    fun ranked(s: GuideSignals): List<String> = buildList {
        if ("diabetes" in s.insightIds) add("diabetes-risk")
        if ("whtr" in s.insightIds || "bmi_high" in s.insightIds) add("waist")
        if (s.proteinShort) add("protein-vegetarian")
        s.avgSleepHours?.let { if (it < 6.5) add("sleep") }
        if ("iron" in s.insightIds) add("iron")
        if ("vitamin_d" in s.insightIds) add("vitamin-d")
        if ("b12" in s.allInsightIds) add("b12")
        if (s.noEthnicity || "bmi" in s.allInsightIds) add("bmi")
        if (s.neverMeasured) add("measure")
        if (s.tracksCycle) add("cycle-training")
        if ("bones" in s.insightIds) add("menopause-strength")
        if (s.newToTraining) { add("progressive-overload"); add("rpe"); add("warm-up") }
        if ("strength" in s.insightIds || "muscle" in s.allInsightIds) add("progressive-overload")
        if (s.plantBased) add("protein-vegetarian")
        // Always useful, for when nothing above applies.
        addAll(listOf("scales", "habits", "rpe", "soreness", "warm-up", "food-labels", "stress", "deload"))
    }.distinct()

    fun pick(s: GuideSignals, read: Set<String>, available: Set<String>): String? =
        ranked(s).firstOrNull { it in available && it !in read }
}
