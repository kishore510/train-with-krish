package dev.krishnabuilds.fitness.ui.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.ai.AiException
import dev.krishnabuilds.fitness.ai.InvalidWorkoutException
import dev.krishnabuilds.fitness.ai.SessionHint
import dev.krishnabuilds.fitness.ai.WorkoutPlanGenerator
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.WorkoutSessionEntity
import dev.krishnabuilds.fitness.data.prefs.AiSettingsStore
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.data.repo.WeekPlanner
import dev.krishnabuilds.fitness.data.repo.WeekRepeater
import dev.krishnabuilds.fitness.data.repo.WorkoutRepeatOutcome
import dev.krishnabuilds.fitness.data.repo.WorkoutRepository
import dev.krishnabuilds.fitness.data.repo.workoutPlanInput
import dev.krishnabuilds.fitness.domain.exercise.Exercise
import dev.krishnabuilds.fitness.domain.workout.SessionCompressor
import dev.krishnabuilds.fitness.work.PlanJob
import dev.krishnabuilds.fitness.work.WorkoutPlanScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

sealed interface WorkoutUiState {
    data object Loading : WorkoutUiState
    data object NoProfile : WorkoutUiState
    data class Ready(
        val profile: Profile,
        val today: LocalDate,
        val aiReady: Boolean,
        val job: PlanJob,
        /** Every date covered by the current and upcoming plans (rest days included). */
        val days: List<LocalDate>,
        val selected: LocalDate?,
        val sessions: Map<LocalDate, WorkoutSessionEntity>,
        val library: Map<String, Exercise>,
        /** Session ids the AI is rewriting right now. */
        val rewriting: Set<Long> = emptySet(),
    ) : WorkoutUiState {
        val hasPlan: Boolean get() = days.isNotEmpty()
        val session: WorkoutSessionEntity? get() = selected?.let { sessions[it] }
        val lastDay: LocalDate? get() = days.lastOrNull()
        val offerNextWeek: Boolean get() = lastDay?.let { !it.isAfter(today.plusDays(2)) } ?: false
        val nextSession: WorkoutSessionEntity? get() = sessions.values.filter { !it.day.isBefore(today) && !it.done }.minByOrNull { it.day }
    }
}

sealed interface WorkoutEvent {
    data class Message(val text: String) : WorkoutEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WorkoutViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val workouts: WorkoutRepository,
    private val aiSettings: AiSettingsStore,
    private val scheduler: WorkoutPlanScheduler,
    private val generator: WorkoutPlanGenerator,
    private val repeater: WeekRepeater,
    private val planner: WeekPlanner,
    private val clock: Clock,
) : ViewModel() {

    private val selected = MutableStateFlow<LocalDate?>(null)
    private val rewriting = MutableStateFlow<Set<Long>>(emptySet())
    private val _events = MutableSharedFlow<WorkoutEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<WorkoutEvent> = _events

    val state: StateFlow<WorkoutUiState> = profiles.activeProfile.flatMapLatest { profile ->
        if (profile == null) return@flatMapLatest flowOf(WorkoutUiState.NoProfile)
        val today = LocalDate.now(clock)
        workouts.plansFrom(profile.id, today).flatMapLatest { plans ->
            val days = plans.flatMap { it.dates }.filter { !it.isBefore(today) }.distinct().sorted()
            val sessionsFlow = if (days.isEmpty()) flowOf(emptyList()) else workouts.sessionsBetween(profile.id, days.first(), days.last())
            combine(sessionsFlow, aiSettings.config, scheduler.observe(profile.id), selected, rewriting) { rows, ai, job, sel, busy ->
                val byDay = rows.associateBy { it.day }
                val day = sel?.takeIf { it in days } ?: days.firstOrNull { it == today } ?: days.firstOrNull()
                WorkoutUiState.Ready(profile, today, ai.ready, job, days, day, byDay, workouts.library.byId, busy)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WorkoutUiState.Loading)

    fun select(day: LocalDate) {
        selected.value = day
    }

    /** A fresh week from today; from tomorrow if today's session is already under way. */
    fun planWeek() = withProfile { p ->
        val today = LocalDate.now(clock)
        val start = if (workouts.sessionOnNow(p.id, today)?.started == true) today.plusDays(1) else today
        plan(p, start)
    }

    fun planNextWeek() = withProfile { p ->
        val s = state.value as? WorkoutUiState.Ready
        plan(p, s?.lastDay?.plusDays(1) ?: LocalDate.now(clock))
    }

    /** By AI when it's set up; otherwise the built-in week, made on the phone at once. */
    private suspend fun plan(p: Profile, start: LocalDate) {
        planner.workouts(p, start)?.let { _events.emit(WorkoutEvent.Message(it)) }
    }

    /** Last week's sessions again, a step harder where the logs say so. Falls back to a
     *  fresh AI week when the profile's days, equipment or protected areas changed. */
    fun repeatLastWeek() = withProfile { p ->
        val s = state.value as? WorkoutUiState.Ready ?: return@withProfile
        val last = s.lastDay ?: return@withProfile
        when (val out = repeater.repeatWorkouts(p, last)) {
            is WorkoutRepeatOutcome.Repeated -> _events.emit(WorkoutEvent.Message(out.message))
            is WorkoutRepeatOutcome.NeedsFreshPlan -> {
                _events.emit(WorkoutEvent.Message("Can't repeat as it was (${out.reason}), so planning a fresh week"))
                plan(p, last.plusDays(1))
            }
            WorkoutRepeatOutcome.NothingToRepeat -> _events.emit(WorkoutEvent.Message("No sessions last week to repeat"))
        }
    }

    fun cancel() = withProfile { scheduler.cancel(it.id) }

    fun dismissJob() = scheduler.dismiss()

    /** "I have 20 minutes": done on the phone, no network needed. */
    fun fitInto(session: WorkoutSessionEntity, minutes: Int) = viewModelScope.launch {
        val fitted = SessionCompressor.fit(session.toSession(), minutes)
        workouts.adjust(session, fitted, "$minutes-minute version")
        _events.emit(WorkoutEvent.Message("Fitted into $minutes minutes"))
    }

    fun rewrite(session: WorkoutSessionEntity, hint: SessionHint) = withProfile { p ->
        if (session.id in rewriting.value) return@withProfile
        rewriting.update { it + session.id }
        try {
            val input = p.workoutPlanInput(workouts.library, workouts.history(p.id, LocalDate.now(clock)))
            val out = generator.rewriteSession(input, session.toSession(), hint)
            workouts.adjust(session, out, hint.label)
            _events.emit(WorkoutEvent.Message("New session: ${out.title}"))
        } catch (e: AiException) {
            _events.emit(WorkoutEvent.Message(e.message ?: "Couldn't change the session."))
        } catch (e: InvalidWorkoutException) {
            _events.emit(WorkoutEvent.Message(e.message ?: "Couldn't change the session."))
        } finally {
            rewriting.update { it - session.id }
        }
    }

    fun backToPlan(session: WorkoutSessionEntity) = viewModelScope.launch { workouts.backToPlan(session) }

    fun reopen(session: WorkoutSessionEntity) = viewModelScope.launch { workouts.reopen(session.id) }

    private fun withProfile(block: suspend (Profile) -> Unit) = viewModelScope.launch {
        profiles.activeProfile.first()?.let { block(it) }
    }
}
