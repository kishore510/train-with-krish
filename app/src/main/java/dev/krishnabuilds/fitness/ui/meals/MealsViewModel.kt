package dev.krishnabuilds.fitness.ui.meals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.ai.SwapHint
import dev.krishnabuilds.fitness.data.db.DietTemplate
import dev.krishnabuilds.fitness.data.db.MealEntity
import dev.krishnabuilds.fitness.data.db.MealPlanEntity
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.prefs.AiSettingsStore
import dev.krishnabuilds.fitness.data.prefs.PlanInstructionsStore
import dev.krishnabuilds.fitness.data.repo.MealRepository
import dev.krishnabuilds.fitness.data.repo.MealSwapper
import dev.krishnabuilds.fitness.data.repo.NutriAiState
import dev.krishnabuilds.fitness.data.repo.NutritionistAiService
import dev.krishnabuilds.fitness.data.repo.profileId
import dev.krishnabuilds.fitness.data.repo.NutritionistPlanRepository
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.data.repo.SwapEvent
import dev.krishnabuilds.fitness.data.repo.StarterMealPlanner
import dev.krishnabuilds.fitness.data.repo.WeekPlanner
import dev.krishnabuilds.fitness.data.repo.WeekRepeater
import dev.krishnabuilds.fitness.domain.nutrition.Targets
import dev.krishnabuilds.fitness.domain.today.NextUpRules
import dev.krishnabuilds.fitness.ui.today.toPlanned
import dev.krishnabuilds.fitness.work.MealPlanScheduler
import dev.krishnabuilds.fitness.work.PlanJob
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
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
        /** The person's own instructions every AI plan for this profile follows. */
        val instructions: List<String> = emptyList(),
        /** AI on the nutritionist's plan: working, a change to review, or a problem. */
        val nutriAi: NutriAiState = NutriAiState.Idle,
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
    private val instructionStore: PlanInstructionsStore,
    private val nutriAi: NutritionistAiService,
    private val repeater: WeekRepeater,
    private val starter: StarterMealPlanner,
    private val planner: WeekPlanner,
    private val clock: Clock,
) : ViewModel() {

    private val selected = MutableStateFlow<LocalDate?>(null)
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** One-line results, e.g. what repeating last week changed. */
    val messages: SharedFlow<String> = _messages

    val swapEvents: SharedFlow<SwapEvent> = swapper.events

    val state: StateFlow<MealsUiState> = profiles.activeProfile.flatMapLatest { profile ->
        if (profile == null) return@flatMapLatest flowOf(MealsUiState.NoProfile)
        val today = LocalDate.now(clock)
        viewModelScope.launch { nutritionist.ensureWindow(profile) }
        combine(
            combine(meals.plansFrom(profile.id, today), nutritionist.template(profile.id), instructionStore.observe(profile.id), nutriAi.state) { p, t, n, a ->
                PlanInputs(p, t, n, a.takeIf { it.profileId == profile.id } ?: NutriAiState.Idle)
            },
            aiSettings.config,
            scheduler.observe(profile.id),
            selected,
            swapper.inProgress,
        ) { pi, ai, job, sel, swapping ->
            Inputs(pi.plans.flatMap { it.dates }.filter { !it.isBefore(today) }.distinct().sorted(), ai.ready, job, sel, swapping, pi.template, pi.instructions, pi.nutriAi)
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
        val instructions: List<String>,
        val nutriAi: NutriAiState,
    )

    private data class PlanInputs(val plans: List<MealPlanEntity>, val template: DietTemplate?, val instructions: List<String>, val nutriAi: NutriAiState)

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
                instructions = inputs.instructions,
                nutriAi = inputs.nutriAi,
            )
        }
    }

    fun select(day: LocalDate) {
        selected.value = day
    }

    /** A fresh 7 days from today, replacing anything planned from today on. */
    fun planWeekFromToday() = withProfile { plan(it, LocalDate.now(clock), DAYS) }

    fun planNextWeek() = withProfile { p ->
        val s = state.value as? MealsUiState.Ready
        val start = s?.lastDay?.plusDays(1) ?: LocalDate.now(clock)
        plan(p, start, DAYS)
    }

    /**
     * The last 7 planned days again from the day after, with portions scaled to
     * today's targets and every day re-checked. Days that no longer pass are planned
     * afresh: by the AI when it's set up, otherwise from the built-in dishes.
     */
    fun repeatLastWeek() = withProfile { p ->
        val s = state.value as? MealsUiState.Ready ?: return@withProfile
        val last = s.lastDay ?: return@withProfile
        val out = repeater.repeatMeals(p, last)
        val ai = aiReady()
        when {
            out.copiedDays > 0 && out.toPlan.isNotEmpty() ->
                if (ai) scheduler.fillDays(p.id, out.toPlan) else starter.fillDays(p, out.toPlan)
            out.copiedDays == 0 -> if (ai) scheduler.planDays(p.id, out.start, DAYS) else starter.planDays(p, out.start, DAYS)
        }
        _messages.emit(out.message + if (out.copiedDays == 0) " · planning a fresh week" else "")
    }

    fun generateDay(day: LocalDate) = withProfile { p ->
        if (aiReady()) scheduler.planDays(p.id, day, 1, singleDay = true)
        else if (starter.fillDays(p, listOf(day)) == 0) _messages.emit("No built-in dishes fit this day's rules. Set up AI for more choice.")
    }

    /** By AI when it's set up; otherwise built-in dishes, planned on the phone at once. */
    private suspend fun plan(p: Profile, start: LocalDate, days: Int) {
        planner.meals(p, start, days)?.let { _messages.emit(it) }
    }

    private suspend fun aiReady(): Boolean = planner.aiReady()

    /**
     * The "tell the AI what to change" box. Saves [text] (when [remember]) so every
     * later plan follows it, then has the AI amend the plan from today to its last
     * day. A day with meals already ticked as eaten isn't rewritten, so the plan is
     * amended from tomorrow then. With no plan yet, plans a fresh week.
     */
    fun applyInstruction(text: String, remember: Boolean) = withProfile { p ->
        val clean = text.trim()
        if (remember && clean.isNotEmpty()) instructionStore.add(p.id, clean)
        val oneOff = if (remember) "" else clean
        val today = LocalDate.now(clock)
        val s = state.value as? MealsUiState.Ready
        val last = s?.lastDay
        if (last == null) {
            scheduler.planDays(p.id, today, DAYS, oneOff = oneOff)
            return@withProfile
        }
        val start = amendStart(today, meals.dayNow(p.id, today).any { it.eaten })
        val days = if (last.isBefore(start)) DAYS else (last.toEpochDay() - start.toEpochDay() + 1).toInt()
        scheduler.planDays(p.id, start, days, amend = true, oneOff = oneOff)
    }

    fun removeInstruction(text: String) = withProfile { instructionStore.remove(it.id, text) }

    fun cancelPlanning() = withProfile { scheduler.cancel(it.id) }

    fun dismissJob() = scheduler.dismiss()

    fun toggleEaten(meal: MealEntity) = viewModelScope.launch { meals.setEaten(meal.id, !meal.eaten) }

    fun choose(meal: MealEntity, itemIndex: Int, optionIndex: Int) = viewModelScope.launch { nutritionist.choose(meal.id, itemIndex, optionIndex) }

    fun swap(meal: MealEntity, hint: SwapHint?, fridge: String) =
        if (meal.fromNutritionist) nutriAi.swapSection(meal, hint, fridge) else swapper.swap(meal.id, hint, fridge)

    fun adjustDay(day: LocalDate, request: String) = withProfile { nutriAi.adjustDay(it.id, day, request) }
    fun makeDishes(day: LocalDate) = withProfile { nutriAi.makeDishes(it.id, day) }
    fun saveProposal(everyDay: Boolean) = nutriAi.acceptSectionsOrDishes(everyDay)
    fun discardProposal() = nutriAi.dismiss()
    fun cancelNutriAi() = nutriAi.cancel()
    fun backToPlan(meal: MealEntity) = viewModelScope.launch { nutritionist.backToPlan(meal.id) }

    private fun withProfile(block: suspend (Profile) -> Unit) = viewModelScope.launch {
        profiles.activeProfile.first()?.let { block(it) }
    }

    companion object {
        const val DAYS = 7

        /** Where an amended plan starts: today, unless something today is already eaten. */
        fun amendStart(today: LocalDate, todayHasEaten: Boolean): LocalDate = if (todayHasEaten) today.plusDays(1) else today
    }
}
