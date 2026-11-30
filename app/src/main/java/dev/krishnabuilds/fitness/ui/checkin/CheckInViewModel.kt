package dev.krishnabuilds.fitness.ui.checkin

import dev.krishnabuilds.fitness.domain.steps.StepsAverage
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.ai.AiException
import dev.krishnabuilds.fitness.ai.CheckInContext
import dev.krishnabuilds.fitness.ai.CheckInWriter
import dev.krishnabuilds.fitness.ai.InvalidCheckInException
import dev.krishnabuilds.fitness.data.db.CheckInStatus
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.ReminderDao
import dev.krishnabuilds.fitness.data.db.configs
import dev.krishnabuilds.fitness.data.repo.BodyRepository
import dev.krishnabuilds.fitness.data.repo.CheckIn
import dev.krishnabuilds.fitness.domain.checkin.Focus
import dev.krishnabuilds.fitness.domain.checkin.WeekFocus
import dev.krishnabuilds.fitness.domain.progress.PhotoSchedule
import dev.krishnabuilds.fitness.domain.reminders.ReminderType
import dev.krishnabuilds.fitness.data.repo.CheckInRepository
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.domain.checkin.CheckInAdvice
import dev.krishnabuilds.fitness.domain.checkin.CheckInFacts
import dev.krishnabuilds.fitness.domain.checkin.FallbackAdvice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/** Who wrote the words on screen. */
enum class AdviceSource { BUILT_IN, CLAUDE }

sealed interface CheckInUiState {
    data object Loading : CheckInUiState
    data object NoProfile : CheckInUiState
    data class Ready(
        val profile: Profile,
        val facts: CheckInFacts,
        val advice: CheckInAdvice,
        val source: AdviceSource,
        /** Null while undecided. */
        val status: CheckInStatus?,
        val history: List<CheckIn> = emptyList(),
        /** Next week's focus, picked by rules from the facts. */
        val focus: List<Focus> = emptyList(),
        val writing: Boolean = false,
        val error: String? = null,
    ) : CheckInUiState {
        val decided: Boolean get() = status != null && status != CheckInStatus.OPEN
        /** Whether Apply does anything: a change the app is allowed to make. */
        val canApply: Boolean get() = !facts.advisoryOnly && facts.kcalChange != 0
    }
}

@HiltViewModel
class CheckInViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val repo: CheckInRepository,
    private val writer: CheckInWriter,
    private val body: BodyRepository,
    private val reminders: ReminderDao,
    private val clock: Clock,
) : ViewModel() {
    private val _state = MutableStateFlow<CheckInUiState>(CheckInUiState.Loading)
    val state: StateFlow<CheckInUiState> = _state.asStateFlow()
    private var notes: List<String> = emptyList()
    private var healthNotes: String = ""
    private var steps: StepsAverage? = null
    private var writeJob: Job? = null

    init { viewModelScope.launch { load() } }

    private suspend fun load() {
        val profile = profiles.activeProfile.first() ?: run { _state.value = CheckInUiState.NoProfile; return }
        val week = CheckInRepository.reviewedWeek(LocalDate.now(clock))
        val stored = repo.observe(profile.id, week).first()?.let(repo::decode)
        val history = repo.history(profile.id).first().map(repo::decode).filter { it.facts.weekStart != week.toString() }
        if (stored != null && stored.entity.status != CheckInStatus.OPEN) {
            // Decided: show it as it was, not as today's logs would have it.
            _state.value = ready(profile, stored.facts, stored.advice, stored.entity.status, history)
            return
        }
        val live = repo.compute(profile, week)
        notes = live.notes
        healthNotes = live.healthNotes
        steps = live.steps
        // A write-up only fits the facts it was written for; a late weigh-in makes it stale.
        val advice = stored?.advice?.takeIf { stored.facts == live.facts }
        _state.value = ready(profile, live.facts, advice, stored?.entity?.status, history)
    }

    private suspend fun ready(profile: Profile, facts: CheckInFacts, advice: CheckInAdvice?, status: CheckInStatus?, history: List<CheckIn>) =
        CheckInUiState.Ready(
            focus = WeekFocus.of(
                facts,
                measurementsDue = PhotoSchedule.daysUntilDue(body.measurements(profile.id).first().firstOrNull()?.day, LocalDate.now(clock))?.let { it <= 0 } ?: true,
                waterRemindersOn = reminders.forProfile(profile.id).configs().getValue(ReminderType.WATER).enabled,
            ),
            profile = profile,
            facts = facts,
            advice = advice ?: FallbackAdvice.of(facts),
            source = if (advice != null) AdviceSource.CLAUDE else AdviceSource.BUILT_IN,
            status = status,
            history = history,
        )

    /** Asks Claude for the write-up. On any failure the built-in one stays, with the reason. */
    fun askClaude() {
        val s = _state.value as? CheckInUiState.Ready ?: return
        if (s.writing || s.decided) return
        _state.value = s.copy(writing = true, error = null)
        writeJob = viewModelScope.launch {
            try {
                val context = CheckInContext(s.facts, healthNotes, notes, steps)
                val advice = writer.write(context)
                repo.saveAdvice(s.profile.id, s.facts, advice)
                _state.update { (it as? CheckInUiState.Ready)?.copy(advice = advice, source = AdviceSource.CLAUDE, status = CheckInStatus.OPEN, writing = false) ?: it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiException) {
                fail(e.message)
            } catch (e: InvalidCheckInException) {
                fail(e.message)
            }
        }
    }

    private fun fail(message: String?) = _state.update {
        (it as? CheckInUiState.Ready)?.copy(writing = false, error = message ?: "Something went wrong. Try again.") ?: it
    }

    fun decide(apply: Boolean) {
        val s = _state.value as? CheckInUiState.Ready ?: return
        if (s.decided) return
        writeJob?.cancel()
        viewModelScope.launch {
            val advice = s.advice.takeIf { s.source == AdviceSource.CLAUDE }
            val profile = repo.decide(s.profile.id, s.facts, advice, apply) ?: return@launch
            val status = if (apply && s.canApply) CheckInStatus.APPLIED else CheckInStatus.KEPT
            _state.value = s.copy(profile = profile, status = status, writing = false, error = null)
        }
    }

    fun dismissError() = _state.update { (it as? CheckInUiState.Ready)?.copy(error = null) ?: it }
}
