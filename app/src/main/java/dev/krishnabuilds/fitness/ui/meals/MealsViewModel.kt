package dev.krishnabuilds.fitness.ui.meals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.ai.SwapHint
import dev.krishnabuilds.fitness.data.db.DietTemplate
import dev.krishnabuilds.fitness.data.db.MealEntity
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.prefs.AiSettingsStore
import dev.krishnabuilds.fitness.data.repo.MealRepository
import dev.krishnabuilds.fitness.data.repo.MealSwapper
import dev.krishnabuilds.fitness.data.repo.NutritionistPlanRepository
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.data.repo.SwapEvent
import dev.krishnabuilds.fitness.domain.nutrition.Targets
import dev.krishnabuilds.fitness.domain.today.NextUpRules
import dev.krishnabuilds.fitness.ui.today.toPlanned
import dev.krishnabuilds.fitness.work.MealPlanScheduler
import dev.krishnabuilds.fitness.work.PlanJob
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject
import kotlin.math.roundToInt

/** Totals for a set of meals. */
data class Totals(val kcal: Int = 0, val proteinG: Int = 0, val carbsG: Int = 0, val fatG: Int = 0) {
    companion object {
        fun of(meals: List<MealEntity>) = Totals(
            meals.sumOf { it.kcal },
            meals.sumOf { it.proteinG }.roundToInt(),
            meals.sumOf { it.carbsG }.roundToInt(),
            meals.sumOf { it.fatG }.roundToInt(),
        )
    }
}

sealed interface MealsUiState {
    data object Loading : MealsUiState
    data object NoProfile : MealsUiState
    data class Ready(
        val profile: Profile,
        val targets: Targets,
        val today: LocalDate,
        val aiReady: Boolean,
        val job: PlanJob,
        /** Every date covered by current or upcoming plans. */
        val days: List<LocalDate>,
        val selected: LocalDate?,
        val dayMeals: List<MealEntity>,
        /** Days in [days] that have no meals (they failed the checks). */
        val emptyDays: Set<LocalDate>,
        val swapping: Set<Long>,
        val mealTimes: Map<Long, LocalTime>,
        /** Set when this profile follows a nutritionist's plan. */
        val nutritionist: DietTemplate? = null,
    ) : MealsUiState {
        val followsNutritionist: Boolean get() = nutritionist?.active == true
        val hasPlan: Boolean get() = days.isNotEmpty()
        val planned: Totals get() = Totals.of(dayMeals)
        val eaten: Totals get() = Totals.of(dayMeals.filter { it.eaten })
        val lastDay: LocalDate? get() = days.lastOrNull()
        /** Offer the next week once the current plan is nearly used up. */
        val offerNextWeek: Boolean get() = !followsNutritionist && lastDay?.let { !it.isAfter(today.plusDays(2)) } ?: false
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MealsViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val meals: MealRepository,
    private val aiSettings: AiSettingsStore,
    private val scheduler: MealPlanScheduler,
    private val swapper: MealSwapper,
    private val nutritionist: NutritionistPlanRepository,
    private val clock: Clock,
) : ViewModel() {

    private val selected = MutableStateFlow<LocalDate?>(null)

    val swapEvents: SharedFlow<SwapEvent> = swapper.events

    val state: StateFlow<MealsUiState> = profiles.activeProfile.flatMapLatest { profile ->
        if (profile == null) return@flatMapLatest flowOf(MealsUiState.NoProfile)
        val today = LocalDate.now(clock)
        viewModelScope.launch { nutritionist.ensureWindow(profile) }
        combine(
            combine(meals.plansFrom(profile.id, today), nutritionist.template(profile.id)) { p, t -> p to t },
            aiSettings.config,
            scheduler.observe(profile.id),
            selected,
            swapper.inProgress,
        ) { (plans, template), ai, job, sel, swapping ->
            Inputs(plans.flatMap { it.dates }.filter { !it.isBefore(today) }.distinct().sorted(), ai.ready, job, sel, swapping, template)
        }
            .flatMapLatest { i -> withMeals(profile, today, i) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MealsUiState.Loading)

    private data class Inputs(
        val days: List<LocalDate>,
        val aiReady: Boolean,
        val job: PlanJob,
        val selected: LocalDate?,
        val swapping: Set<Long>,
        val template: DietTemplate?,
    )

    private fun withMeals(profile: Profile, today: LocalDate, i: Inputs): Flow<MealsUiState> {
        val range: Flow<List<MealEntity>> = if (i.days.isEmpty()) flowOf(emptyList()) else meals.mealsBetween(profile.id, i.days.first(), i.days.last())
        val inputs = i
        return range.map { all ->
            val day = inputs.selected?.takeIf { it in inputs.days } ?: inputs.days.firstOrNull { it == today } ?: inputs.days.firstOrNull()
            val dayMeals = all.filter { it.day == day }
            val times = NextUpRules.schedule(profile.diet.mealsPerDay, dayMeals.map { it.toPlanned() })
                .mapNotNull { (_, at, m) -> m?.let { it.id to at } }.toMap()
            MealsUiState.Ready(
                profile = profile,
                targets = inputs.template?.takeIf { it.active }?.applyGoals(profile.targets(today)) ?: profile.targets(today),
                today = today,
                aiReady = inputs.aiReady,
                job = inputs.job,
                days = inputs.days,
                selected = day,
                dayMeals = dayMeals,
                emptyDays = inputs.days.toSet() - all.map { it.day }.toSet(),
                swapping = inputs.swapping,
                mealTimes = times,
                nutritionist = inputs.template?.takeIf { it.active },
            )
        }
    }

    fun select(day: LocalDate) {
        selected.value = day
    }

    /** A fresh 7 days from today, replacing anything planned from today on. */
    fun planWeekFromToday() = withProfile { scheduler.planDays(it.id, LocalDate.now(clock), DAYS) }

    fun planNextWeek() = withProfile { p ->
        val s = state.value as? MealsUiState.Ready
        val start = s?.lastDay?.plusDays(1) ?: LocalDate.now(clock)
        scheduler.planDays(p.id, start, DAYS)
    }

    fun generateDay(day: LocalDate) = withProfile { scheduler.planDays(it.id, day, 1, singleDay = true) }

    fun cancelPlanning() = withProfile { scheduler.cancel(it.id) }

    fun dismissJob() = scheduler.dismiss()

    fun toggleEaten(meal: MealEntity) = viewModelScope.launch { meals.setEaten(meal.id, !meal.eaten) }

    fun choose(meal: MealEntity, itemIndex: Int, optionIndex: Int) = viewModelScope.launch { nutritionist.choose(meal.id, itemIndex, optionIndex) }

    fun swap(meal: MealEntity, hint: SwapHint?, fridge: String) = swapper.swap(meal.id, hint, fridge)

    private fun withProfile(block: suspend (Profile) -> Unit) = viewModelScope.launch {
        profiles.activeProfile.first()?.let { block(it) }
    }

    companion object {
        const val DAYS = 7
    }
}
