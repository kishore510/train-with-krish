package dev.krishnabuilds.fitness.data.repo

import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.prefs.AiSettingsStore
import dev.krishnabuilds.fitness.work.MealPlanScheduler
import dev.krishnabuilds.fitness.work.WorkoutPlanScheduler
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Plan my week", the one place that decides how: by AI in the background when it's
 * set up, otherwise built-in plans made on the phone at once. Used by the Meals and
 * Workout tabs and by the welcome tour.
 */
@Singleton
class WeekPlanner @Inject constructor(
    private val ai: AiSettingsStore,
    private val mealScheduler: MealPlanScheduler,
    private val workoutScheduler: WorkoutPlanScheduler,
    private val starterMeals: StarterMealPlanner,
    private val workouts: WorkoutRepository,
) {
    suspend fun aiReady(): Boolean = ai.config.first().ready

    /** Returns a line to show when the plan was made on the phone; null when the AI is on it. */
    suspend fun meals(profile: Profile, start: LocalDate, days: Int): String? {
        if (aiReady()) {
            mealScheduler.planDays(profile.id, start, days)
            return null
        }
        val planned = starterMeals.planDays(profile, start, days)
        return when {
            planned == days -> "Built-in week ready. Set up AI for dishes shaped around you."
            planned > 0 -> "Planned $planned of $days days from built-in dishes; the rest need AI or looser rules."
            else -> "No built-in dishes fit these diet rules. Set up AI, or check exclusions and cooking time."
        }
    }

    /** As [meals], for a training week. */
    suspend fun workouts(profile: Profile, start: LocalDate): String? {
        if (aiReady()) {
            workoutScheduler.planWeek(profile.id, start)
            return null
        }
        val saved = workouts.planStarterWeek(profile, start)
        return if (saved > 0) "Built-in week ready: $saved sessions. Set up AI for plans shaped around you."
        else "Couldn't make sessions with this profile's equipment and protected areas. Check them in your profile."
    }
}
