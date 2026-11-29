package dev.krishnabuilds.fitness.data.repo

import dev.krishnabuilds.fitness.ai.AiException
import dev.krishnabuilds.fitness.ai.InvalidPlanException
import dev.krishnabuilds.fitness.ai.MealPlanGenerator
import dev.krishnabuilds.fitness.ai.SwapHint
import dev.krishnabuilds.fitness.data.prefs.AiSettingsStore
import dev.krishnabuilds.fitness.data.prefs.PlanInstructionsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SwapEvent {
    data class Done(val mealId: Long, val newName: String) : SwapEvent
    data class Failed(val mealId: Long, val message: String) : SwapEvent
}

/** Runs "swap this meal" outside any one screen, so it finishes even if you move
 *  on, and both the Meals list and the recipe view see it in progress. */
@Singleton
class MealSwapper @Inject constructor(
    private val meals: MealRepository,
    private val profiles: ProfileRepository,
    private val generator: MealPlanGenerator,
    private val instructions: PlanInstructionsStore,
    private val aiSettings: AiSettingsStore,
    private val starter: StarterMealPlanner,
    private val clock: Clock,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _inProgress = MutableStateFlow<Set<Long>>(emptySet())
    val inProgress: StateFlow<Set<Long>> = _inProgress

    private val _events = MutableSharedFlow<SwapEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<SwapEvent> = _events

    fun swap(mealId: Long, hint: SwapHint?, fridge: String) {
        if (mealId in _inProgress.value) return
        _inProgress.update { it + mealId }
        scope.launch {
            val event = try {
                swapNow(mealId, hint, fridge)
            } catch (e: AiException) {
                SwapEvent.Failed(mealId, e.message ?: "Swap failed")
            } catch (e: InvalidPlanException) {
                SwapEvent.Failed(mealId, e.message ?: "Swap failed")
            } catch (e: IllegalStateException) {
                SwapEvent.Failed(mealId, e.message ?: "Swap failed")
            } finally {
                _inProgress.update { it - mealId }
            }
            _events.emit(event)
        }
    }

    private suspend fun swapNow(mealId: Long, hint: SwapHint?, fridge: String): SwapEvent {
        val row = meals.mealNow(mealId) ?: error("That meal is gone")
        // A nutritionist's section is swapped by NutritionistAiService, which keeps its numbers.
        check(!row.fromNutritionist) { "This meal is from your nutritionist's plan; swap it from Meals." }
        val profile = profiles.get(row.profileId) ?: error("That profile is gone")
        val others = meals.dayNow(row.profileId, row.day).filter { it.id != mealId }.map { it.toMeal() }
        val meal = if (aiSettings.config.first().ready) {
            generator.swapMeal(profile.mealPlanInput(LocalDate.now(clock)).withInstructions(instructions.get(profile.id)), row.day, row.toMeal(), others, hint, fridge)
        } else {
            // No AI: another built-in dish for the same slot and calories.
            starter.swap(profile, row.toMeal(), others) ?: error("No other built-in dish fits this meal. Set up AI for more choice.")
        }
        meals.replaceMeal(row, meal)
        return SwapEvent.Done(mealId, meal.name)
    }
}
