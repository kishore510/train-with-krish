package dev.krishnabuilds.fitness.ui.workout

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.db.SetLog
import dev.krishnabuilds.fitness.data.db.WorkoutSessionEntity
import dev.krishnabuilds.fitness.data.repo.WorkoutRepository
import dev.krishnabuilds.fitness.domain.exercise.Exercise
import dev.krishnabuilds.fitness.domain.exercise.ExerciseKind
import dev.krishnabuilds.fitness.domain.workout.SessionFlow
import dev.krishnabuilds.fitness.domain.workout.Step
import dev.krishnabuilds.fitness.notify.RestTimerNotifier
import dev.krishnabuilds.fitness.ui.nav.WorkoutSessionRoute
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import java.time.Clock
import javax.inject.Inject

/** A rest between sets, by wall clock so it survives the screen turning off. */
data class Rest(val endsAtMillis: Long, val totalSec: Int)

sealed interface PlayerUiState {
    data object Loading : PlayerUiState
    data object Missing : PlayerUiState
    data class Ready(
        val session: WorkoutSessionEntity,
        val steps: List<Step>,
        val library: Map<String, Exercise>,
        val logs: List<SetLog>,
        /** The step on screen; equals steps.size once everything is done or skipped. */
        val index: Int,
        val rest: Rest?,
        /** Weight to prefill per move: this session's last set, else the last time it was done. */
        val weights: Map<String, Double>,
    ) : PlayerUiState {
        val step: Step? get() = steps.getOrNull(index)
        val exercise: Exercise? get() = step?.let { library[it.item.exerciseId] }
        val doneKeys: Set<String> get() = logs.map { Step.key(it.block, it.itemIndex, it.setIndex) }.toSet()
        val finishedAll: Boolean get() = index >= steps.size
        val nextStep: Step? get() = steps.drop(index + 1).firstOrNull { it.key !in doneKeys }
        val mainSets: List<SetLog> get() = logs.filter { it.block == ExerciseKind.MAIN }
        val volumeKg: Double get() = SessionFlow.volumeKg(mainSets.map { it.reps to it.weightKg })
        fun logsFor(step: Step): List<SetLog> = logs.filter { it.block == step.block && it.itemIndex == step.itemIndex }
    }
}

sealed interface PlayerEvent {
    data object RestOver : PlayerEvent
    data object Finished : PlayerEvent
}

@HiltViewModel
class SessionPlayerViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val workouts: WorkoutRepository,
    private val restNotifier: RestTimerNotifier,
    private val settings: SettingsStore,
    private val clock: Clock,
) : ViewModel() {

    /** When the player was opened: the session clock runs from here until a set stamps the start. */
    val openedAtMillis: Long = clock.millis()

    /** Whether the voice coach reads the workout out loud (a phone-wide setting). */
    val voiceOn: StateFlow<Boolean> = settings.settings.map { it.voiceCoach }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setVoice(on: Boolean) = viewModelScope.launch { settings.setVoiceCoach(on) }

    private val sessionId = savedState.toRoute<WorkoutSessionRoute>().id

    /** Steps the person skipped this time; they don't count as done. */
    private val skipped = MutableStateFlow<Set<String>>(emptySet())
    /** Where the person moved to by hand (back to an earlier set); null follows the flow. */
    private val cursor = MutableStateFlow<Int?>(null)
    private val rest = MutableStateFlow<Rest?>(null)
    private val history = MutableStateFlow<Map<String, Double>>(emptyMap())

    private val _events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<PlayerEvent> = _events

    val state: StateFlow<PlayerUiState> = combine(
        workouts.session(sessionId), workouts.sets(sessionId), combine(skipped, cursor, rest, history) { s, c, r, h -> Extras(s, c, r, h) },
    ) { session, logs, x ->
        if (session == null) return@combine PlayerUiState.Missing
        val steps = SessionFlow.steps(session.toSession())
        val done = logs.map { Step.key(it.block, it.itemIndex, it.setIndex) }.toSet()
        val index = x.cursor?.coerceIn(0, steps.size) ?: SessionFlow.resumeIndex(steps, done + x.skipped)
        val inSession = logs.filter { it.weightKg != null }.groupBy { it.exerciseId }.mapValues { (_, l) -> l.last().weightKg!! }
        PlayerUiState.Ready(session, steps, workouts.library.byId, logs, index, x.rest, x.history + inSession)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlayerUiState.Loading)

    private data class Extras(val skipped: Set<String>, val cursor: Int?, val rest: Rest?, val history: Map<String, Double>)

    init {
        viewModelScope.launch {
            val session = workouts.sessionNow(sessionId) ?: return@launch
            history.value = workouts.lastWeights(session.profileId, session.main.map { it.exerciseId })
        }
    }

    fun complete(step: Step, reps: Int?, weightKg: Double?, rpe: Int?, durationSec: Int?) = viewModelScope.launch {
        val s = state.value as? PlayerUiState.Ready ?: return@launch
        workouts.start(sessionId, java.time.Instant.ofEpochMilli(openedAtMillis))
        // Redoing a set replaces what was logged for it.
        s.logs.filter { Step.key(it.block, it.itemIndex, it.setIndex) == step.key }.forEach { workouts.undoSet(it.id) }
        workouts.logSet(
            SetLog(
                profileId = s.session.profileId, sessionId = sessionId, day = s.session.day, exerciseId = step.item.exerciseId,
                block = step.block, itemIndex = step.itemIndex, setIndex = step.setIndex,
                reps = reps, durationSec = durationSec, weightKg = weightKg?.takeIf { it > 0 }, rpe = rpe, doneAt = clock.instant(),
            ),
        )
        cursor.value = null
        val i = s.steps.indexOf(step)
        val restSec = SessionFlow.restAfter(s.steps, i)
        if (restSec > 0) startRest(restSec, s.steps.getOrNull(i + 1)?.let { s.library[it.item.exerciseId]?.name } ?: "next set")
    }

    fun skip(step: Step) {
        skipped.update { it + step.key }
        cursor.value = null
        endRest()
    }

    /** Back to the set before the one on screen, e.g. to redo it. */
    fun previous() {
        val s = state.value as? PlayerUiState.Ready ?: return
        cursor.value = (s.index - 1).coerceAtLeast(0)
        endRest()
    }

    fun undo(log: SetLog) = viewModelScope.launch {
        workouts.undoSet(log.id)
        skipped.update { it - Step.key(log.block, log.itemIndex, log.setIndex) }
        cursor.value = null
        endRest()
    }

    fun addRest(seconds: Int) {
        val r = rest.value ?: return
        val updated = r.copy(endsAtMillis = r.endsAtMillis + seconds * 1000L, totalSec = r.totalSec + seconds)
        rest.value = updated
        restNotifier.show(updated.endsAtMillis, clock.millis(), "next set")
    }

    fun endRest() {
        rest.value = null
        restNotifier.cancel()
    }

    /** Called by the screen's ticker when the countdown reaches zero. */
    fun restFinished() {
        if (rest.value == null) return
        endRest()
        _events.tryEmit(PlayerEvent.RestOver)
    }

    fun finish(note: String) = viewModelScope.launch {
        endRest()
        workouts.start(sessionId, java.time.Instant.ofEpochMilli(openedAtMillis))
        workouts.finish(sessionId, note)
        _events.emit(PlayerEvent.Finished)
    }

    fun now(): Long = clock.millis()

    private fun startRest(seconds: Int, next: String) {
        val r = Rest(clock.millis() + seconds * 1000L, seconds)
        rest.value = r
        restNotifier.show(r.endsAtMillis, clock.millis(), next)
    }

    override fun onCleared() {
        restNotifier.cancel()
    }
}
