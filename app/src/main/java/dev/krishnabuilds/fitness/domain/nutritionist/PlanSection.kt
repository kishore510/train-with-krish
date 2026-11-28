package dev.krishnabuilds.fitness.domain.nutritionist

import dev.krishnabuilds.fitness.domain.plan.MealSlot
import kotlinx.serialization.Serializable
import java.time.LocalTime

/** The meal times a nutritionist's plan is written in. Each has a default time so
 *  Today knows what's next; reminders (phase 4) will make the times editable. */
@Serializable
enum class PlanSection(val label: String, val slot: MealSlot, val at: LocalTime) {
    EARLY_MORNING("Early morning", MealSlot.SNACK, LocalTime.of(6, 30)),
    BREAKFAST("Breakfast", MealSlot.BREAKFAST, LocalTime.of(8, 0)),
    MID_MORNING("Mid-morning", MealSlot.SNACK, LocalTime.of(11, 0)),
    LUNCH("Lunch", MealSlot.LUNCH, LocalTime.of(13, 0)),
    EVENING_SNACK("Evening snacks", MealSlot.SNACK, LocalTime.of(16, 30)),
    DINNER("Dinner", MealSlot.DINNER, LocalTime.of(20, 0)),
    BEDTIME("Bedtime", MealSlot.SNACK, LocalTime.of(22, 0)),
    ;

    companion object {
        fun of(name: String?): PlanSection? = entries.firstOrNull { it.name == name }
    }
}
