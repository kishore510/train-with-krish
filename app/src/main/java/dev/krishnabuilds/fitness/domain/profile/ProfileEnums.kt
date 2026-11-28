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
