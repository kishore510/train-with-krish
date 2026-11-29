package dev.krishnabuilds.fitness.domain.profile

import kotlinx.serialization.Serializable

enum class Sex(val label: String) { MALE("Male"), FEMALE("Female") }

enum class Goal(val label: String, val blurb: String) {
    LOSE_FAT("Lose fat", "Steady deficit, keep muscle"),
    BUILD_MUSCLE("Build muscle", "Small surplus, progressive training"),
    MAINTAIN("Maintain", "Stay where you are, get fitter"),
}

enum class ActivityLevel(val label: String, val blurb: String, val multiplier: Double) {
    SEDENTARY("Sedentary", "Desk job, little walking", 1.2),
    LIGHT("Light", "Some walking, 1–3 light sessions", 1.375),
    MODERATE("Moderate", "On your feet or 3–5 sessions", 1.55),
    ACTIVE("Active", "Hard training most days", 1.725),
    VERY_ACTIVE("Very active", "Physical job plus training", 1.9),
}

@Serializable
enum class Equipment(val label: String) {
    DUMBBELLS("Dumbbells"),
    RESISTANCE_BANDS("Bands"),
    KETTLEBELL("Kettlebell"),
    BARBELL("Barbell"),
    PULLUP_BAR("Pull-up bar"),
    BENCH("Bench"),
    YOGA_MAT("Yoga mat"),
    SKIPPING_ROPE("Skipping rope"),
    FULL_GYM("Full gym"),
}

/** Body areas to protect. Any selected area makes workout generation conservative
 *  and filters exercises that load that area (see [dev.krishnabuilds.fitness.domain.exercise.Exercise.stresses]). */
@Serializable
enum class BodyArea(val label: String) {
    NECK("Neck"),
    SHOULDER("Shoulder"),
    ELBOW("Elbow"),
    WRIST("Wrist"),
    LOWER_BACK("Lower back"),
    HIP("Hip"),
    KNEE("Knee"),
    ANKLE("Ankle"),
}

/**
 * Family background, optional. It matters because the same BMI or waist carries more
 * health risk for some groups, so the body insights use lower cut-offs for them
 * (see [dev.krishnabuilds.fitness.domain.health.HealthInsights]). Stored by name.
 */
enum class Ethnicity(
    val label: String,
    /** NICE: overweight from BMI 23 and obesity from 27.5, instead of 25 and 30. */
    val lowerBmiBands: Boolean,
    /** IDF: men's waist risk starts at 90 cm instead of 94 cm. */
    val asianWaist: Boolean,
    /** Diabetes UK: type 2 risk starts from age 25, not 40. */
    val earlierDiabetesRisk: Boolean,
    /** NHS: darker skin makes less vitamin D from sunlight, so take it all year. */
    val darkerSkin: Boolean,
) {
    ASIAN_INDIAN("Asian – Indian", true, true, true, true),
    ASIAN_PAKISTANI("Asian – Pakistani", true, true, true, true),
    ASIAN_BANGLADESHI("Asian – Bangladeshi", true, true, true, true),
    ASIAN_SRI_LANKAN("Asian – Sri Lankan", true, true, true, true),
    ASIAN_CHINESE("Asian – Chinese", true, true, false, false),
    ASIAN_OTHER("Asian – other", true, true, false, false),
    BLACK_AFRICAN("Black – African", true, false, true, true),
    BLACK_CARIBBEAN("Black – Caribbean", true, false, true, true),
    MIDDLE_EASTERN("Middle Eastern", true, false, false, false),
    WHITE("White", false, false, false, false),
    HISPANIC("Hispanic / Latino", false, false, false, false),
    MIXED("Mixed", false, false, false, false),
    OTHER("Other", false, false, false, false),
}
