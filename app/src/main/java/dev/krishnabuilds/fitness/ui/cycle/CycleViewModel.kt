package dev.krishnabuilds.fitness.ui.cycle

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.db.CycleLog
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.repo.CycleRepository
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.domain.cycle.CycleNote
import dev.krishnabuilds.fitness.domain.cycle.CycleNotes
import dev.krishnabuilds.fitness.domain.cycle.CycleStatus
import dev.krishnabuilds.fitness.domain.cycle.Cycles
import dev.krishnabuilds.fitness.domain.cycle.Flow
import dev.krishnabuilds.fitness.domain.cycle.Symptom
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

sealed interface CycleUiState {
    data object Loading : CycleUiState
    /** No profile, or one that doesn't track (or isn't female). */
    data object Off : CycleUiState
    data class Ready(
        val profile: Profile,
        val today: LocalDate,
        val month: YearMonth,
        val status: CycleStatus,
        val logs: Map<LocalDate, CycleLog>,
        val notes: List<CycleNote>,
    ) : CycleUiState {
        /** Predicted period days still to come, for the calendar. */
        val predicted: Set<LocalDate> get() {
            val start = status.nextStart ?: return emptySet()
            return (0 until status.avgPeriod).map { start.plusDays(it.toLong()) }.filter { it.isAfter(today) && it !in logs }.toSet()
        }
    }
}

const val MAX_PERIOD_DAYS = 10

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CycleViewModel @Inject constructor(
    profiles: ProfileRepository,
    private val repo: CycleRepository,
    private val clock: Clock,
) : ViewModel() {
    private val month = MutableStateFlow(YearMonth.now(clock))
    private var profileId: Long? = null

    val state: StateFlow<CycleUiState> = profiles.activeProfile.flatMapLatest { p ->
        if (p == null || !p.tracksCycle) return@flatMapLatest flowOf(CycleUiState.Off)
        profileId = p.id
        combine(repo.logs(p.id), month) { logs, m ->
            val today = LocalDate.now(clock)
            val status = Cycles.status(logs.map { it.toDay() }, today)
            val byDay = logs.associateBy { it.day }
            CycleUiState.Ready(p, today, m, status, byDay, CycleNotes.of(status, byDay[today]?.toDay()))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CycleUiState.Loading)

    fun shiftMonth(by: Long) {
        val next = month.value.plusMonths(by)
        if (!next.isAfter(YearMonth.now(clock))) month.value = next
    }

    fun logPeriod(start: LocalDate, days: Int) {
        val id = profileId ?: return
        val today = LocalDate.now(clock)
        if (start.isAfter(today)) return
        viewModelScope.launch { repo.logPeriod(id, start, days.coerceIn(1, MAX_PERIOD_DAYS), today) }
    }

    fun set(day: LocalDate, flow: Flow, symptoms: Set<Symptom>) {
        val id = profileId ?: return
        if (day.isAfter(LocalDate.now(clock))) return
        viewModelScope.launch { repo.set(id, day, flow, symptoms) }
    }
}
