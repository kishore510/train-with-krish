package dev.krishnabuilds.fitness.ui.components

/**
 * Joins numbers to their units and labels with non-breaking spaces ("12 kg", "P 28",
 * "RPE 7", "10 × 12"), so a wrapped line never leaves "kg" or "7" stranded on the next
 * line. For text on screen only: stored and AI-bound strings keep plain spaces.
 */
fun String.keepUnits(): String = KEEP_UNITS.replace(this, " ")

private val KEEP_UNITS = Regex(
    listOf(
        // 12 kg · 1.5 cm · 10 % · 75 s · 8-12 reps · 4 pieces
        """(?<=\d) (?=(?:kg|lb|g|ml|L|cm|in|kcal|%|s|min|h|reps?|pieces?|tbsp|tsp)(?!\p{L}))""",
        // P 28 · C 45 · F 12 · RPE 7
        """(?<=(?<!\p{L})(?:P|C|F|RPE)) (?=[−+\-]?\d)""",
        // 10 × 12
        """(?<=\d) (?=×)""",
        """(?<=×) (?=\d)""",
    ).joinToString("|"),
)
