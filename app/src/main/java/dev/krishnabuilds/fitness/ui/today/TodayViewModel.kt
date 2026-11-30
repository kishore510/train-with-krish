package dev.krishnabuilds.fitness.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.db.JournalEntry
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.repo.JournalRepository
import dev.krishnabuilds.fitness.data.repo.MealRepository
import dev.krishnabuilds.fitness.data.repo.NutritionistPlanRepository
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.data.repo.WaterRepository
import dev.krishnabuilds.fitness.data.repo.StepsRepository
import dev.krishnabuilds.fitness.domain.steps.StepsSummary
import dev.krishnabuilds.fitness.data.repo.WorkoutRepository
import dev.krishnabuilds.fitness.data.repo.CycleRepository
import dev.krishnabuilds.fitness.domain.cycle.Cycles
import dev.krishnabuilds.fitness.data.db.WorkoutSessionEntity
import dev.krishnabuilds.fitness.domain.nutrition.Targets
import dev.krishnabuilds.fitness.domain.today.NextUp
import dev.krishnabuilds.fitness.domain.today.NextUpRules
import dev.krishnabuilds.fitness.domain.today.PlannedMeal
import dev.krishnabuilds.fitness.data.db.MealEntity
import dev.krishnabuilds.fitness.data.db.DietTemplate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject
import kotlin.math.roundToInt

sealed interface TodayUiState {
    data object Loading : TodayUiState
    data object NoProfile : TodayUiState
    data class Ready(
        val profile: Profile,
        val profiles: List<Profile>,
        val now: LocalDateTime,
        val targets: Targets,
        val waterMl: Int,
        val nextUp: NextUp,
        val streakDays: Int,
        val todayEntries: List<JournalEntry>,
        val eaten: Eaten = Eaten(),
        val hasPlanToday: Boolean = false,
        /** Today's training session; null on a rest day or with no workout plan. */
        val workout: WorkoutSessionEntity? = null,
        /** Cycle tracking logged a rough day today (strong cramps, or several symptoms). */
        val roughDay: Boolean = false,
        /** Steps from Health Connect; null (no card) unless this profile has them on and allowed. */
        val steps: StepsSummary? = null,
    ) : TodayUiState
}

sealed interface TodayEvent {
    data class WaterAdded(val logId: Long, val amountMl: Int) : TodayEvent
    data object JournalSaved : TodayEvent
    data class MealEaten(val mealId: Long) : TodayEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val water: WaterRepository,
    private val journal: JournalRepository,
    private val meals: MealRepository,
    private val nutritionist: NutritionistPlanRepository,
    private val workouts: WorkoutRepository,
    private val cycle: CycleRepository,
    private val steps: StepsRepository,
    private val clock: Clock,
) : ViewModel() {

    /** Ticks every minute so "next up" and the day roll over while the screen is open. */
    private val nowFlow: Flow<LocalDateTime> = flow {
        while (true) {
            emit(LocalDateTime.now(clock).withSecond(0).withNano(0))
            delay(30_000)
        }
    }.distinctUntilChanged()

    /** Bumped when Today comes back to the screen, so steps walked meanwhile show up. */
    private val stepsRefresh = MutableStateFlow(0)

    /**
     * Null at once, then the totals when they can be read, re-read every few minutes and
     * on [refreshSteps]. Starting with null means Today never waits on Health Connect.
     */
    private fun stepsFor(profileId: Long, day: LocalDate): Flow<StepsSummary?> =
        combine(steps.enabledFor(profileId), stepsRefresh, nowFlow.map { it.minute / STEPS_EVERY_MINUTES }.distinctUntilChanged()) { on, _, _ -> on }
            .mapLatest { on -> if (on) steps.summary(day) else null }
            .onStart { emit(null) }
            .distinctUntilChanged()

    fun refreshSteps() { stepsRefresh.update { it + 1 } }

    private val _events = MutableSharedFlow<TodayEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<TodayEvent> = _events

    val state: StateFlow<TodayUiState> = combine(profiles.activeProfile, profiles.profiles, nowFlow.map { it.toLocalDate() }.distinctUntilChanged()) { p, all, day ->
        Triple(p, all, day)
    }.flatMapLatest { (profile, all, day) ->
        if (profile == null) return@flatMapLatest flowOf(TodayUiState.NoProfile)
        viewModelScope.launch { nutritionist.ensureWindow(profile) }
        combine(
            water.totalFor(profile.id, day),
            journal.entriesFor(profile.id, day),
            journal.streak(profile.id, day),
            nowFlow,
            combine(
                meals.mealsOn(profile.id, day), nutritionist.template(profile.id), workouts.sessionOn(profile.id, day),
                if (profile.tracksCycle) cycle.day(profile.id, day) else flowOf(null),
                stepsFor(profile.id, day),
            ) { m, t, w, c, st -> DayExtras(m, t, w, Cycles.roughDay(c?.toDay()), st) },
        ) { waterMl, entries, streak, now, extras ->
            val todayMeals = extras.meals
            val template = extras.template
            val workout = extras.workout
            val base = profile.targets(day)
            val targets = template?.takeIf { it.active }?.applyGoals(base) ?: base
            val planned = todayMeals.map { it.toPlanned() }
            TodayUiState.Ready(
                profile = profile,
                profiles = all,
                now = now,
                targets = targets,
                waterMl = waterMl,
                nextUp = NextUpRules.compute(now.toLocalTime(), waterMl, targets.waterMl, entries.isNotEmpty(), profile.diet.mealsPerDay, planned),
                streakDays = streak,
                todayEntries = entries,
                eaten = Eaten.of(todayMeals.filter { it.eaten }),
                hasPlanToday = todayMeals.isNotEmpty(),
                workout = workout,
                roughDay = extras.roughDay,
                steps = extras.steps,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState.Loading)

    fun addWater(amountMl: Int = GLASS_ML) = withProfile { p ->
        val id = water.add(p.id, amountMl)
        _events.emit(TodayEvent.WaterAdded(id, amountMl))
    }

    fun undoWater(logId: Long) = viewModelScope.launch { water.undo(logId) }

    fun saveQuickJournal(mood: Int?, energy: Int?, note: String) = withProfile { p ->
        if (mood == null && energy == null && note.isBlank()) return@withProfile
        journal.add(
            JournalEntry(profileId = p.id, day = LocalDate.now(clock), loggedAt = clock.instant(), mood = mood, energy = energy, note = note.trim()),
        )
        _events.emit(TodayEvent.JournalSaved)
    }

    fun markEaten(mealId: Long) = viewModelScope.launch {
        meals.setEaten(mealId, true)
        _events.emit(TodayEvent.MealEaten(mealId))
    }

    fun undoEaten(mealId: Long) = viewModelScope.launch { meals.setEaten(mealId, false) }

    fun switchProfile(id: Long) = viewModelScope.launch { profiles.setActive(id) }

    private fun withProfile(block: suspend (Profile) -> Unit) = viewModelScope.launch {
        profiles.activeProfile.first()?.let { block(it) }
    }

    private data class DayExtras(
        val meals: List<MealEntity>,
        val template: DietTemplate?,
        val workout: WorkoutSessionEntity?,
        val roughDay: Boolean,
        val steps: StepsSummary?,
    )

    companion object {
        const val GLASS_ML = 250
        private const val STEPS_EVERY_MINUTES = 5
    }
}

/** What Today and the Meals list need to schedule a meal. */
fun MealEntity.toPlanned() = PlannedMeal(id, slot, displayName, kcal, proteinG.roundToInt(), eaten, section?.at, section?.label)
