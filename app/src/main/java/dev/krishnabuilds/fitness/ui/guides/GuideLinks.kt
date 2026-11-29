package dev.krishnabuilds.fitness.ui.guides

/** Which guide explains a body insight or cycle note, by its id. */
object GuideLinks {
    val forInsight: Map<String, String> = mapOf(
        "bmi" to "bmi", "bmi_low" to "bmi", "bmi_high" to "waist", "whtr" to "waist", "diabetes" to "diabetes-risk",
        "vitamin_d" to "vitamin-d", "b12" to "b12", "iron" to "iron", "strength" to "progressive-overload",
        "muscle" to "progressive-overload", "bones" to "menopause-strength",
    )
    val forCycleNote: Map<String, String> = mapOf(
        "cycle_irregular" to "cycle-training", "period_heavy" to "cycle-training", "late" to "cycle-training",
        "iron" to "iron", "rough_day" to "cycle-training", "water" to "scales",
    )
}
