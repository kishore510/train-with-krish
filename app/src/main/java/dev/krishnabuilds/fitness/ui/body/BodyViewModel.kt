package dev.krishnabuilds.fitness.ui.body

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.db.BodyMeasurement
import dev.krishnabuilds.fitness.data.db.Measure
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.repo.BodyRepository
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.domain.health.BodyReport
import dev.krishnabuilds.fitness.domain.progress.PhotoSchedule
import dev.krishnabuilds.fitness.ui.journal.ChartPoint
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
import javax.inject.Inject

/** One measure over time, oldest first, for the trend chart. */
data class MeasureSeries(val measure: Measure, val points: List<ChartPoint>) {
    val latest: Double get() = points.last().value
    /** Change from the first reading, once there are two. */
    val change: Double? get() = if (points.size >= 2) points.last().value - points.first().value else null
}

sealed interface BodyUiState {
    data object Loading : BodyUiState
    data object NoProfile : BodyUiState
    data class Ready(
        val profile: Profile,
        val today: LocalDate,
        val report: BodyReport,
        val latest: Map<Measure, Pair<LocalDate, Double>>,
        /** Measures with at least one reading, in screen order. */
        val series: List<MeasureSeries>,
        val selected: Measure?,
        /** Newest first. */
        val entries: List<BodyMeasurement>,
        /** Null when nothing was ever logged; 0 or less means due now. */
        val daysUntilDue: Long?,
    ) : BodyUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BodyViewModel @Inject constructor(
    profiles: ProfileRepository,
    private val body: BodyRepository,
    private val clock: Clock,
) : ViewModel() {
    private val selected = MutableStateFlow<Measure?>(null)

    val state: StateFlow<BodyUiState> = profiles.activeProfile.flatMapLatest { profile ->
        if (profile == null) {
            flowOf(BodyUiState.NoProfile)
        } else {
            combine(body.measurements(profile.id), selected) { all, pick -> build(profile, all, pick) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BodyUiState.Loading)

    private fun build(profile: Profile, all: List<BodyMeasurement>, pick: Measure?): BodyUiState.Ready {
        val today = LocalDate.now(clock)
        val series = Measure.entries.mapNotNull { m ->
            all.mapNotNull { e -> m.of(e)?.let { ChartPoint(e.day, it) } }.reversed().takeIf { it.isNotEmpty() }?.let { MeasureSeries(m, it) }
        }
        return BodyUiState.Ready(
            profile = profile,
            today = today,
            report = BodyRepository.report(profile, all, today),
            latest = BodyRepository.latest(all),
            series = series,
            selected = pick?.takeIf { p -> series.any { it.measure == p } } ?: series.firstOrNull()?.measure,
            entries = all,
            daysUntilDue = PhotoSchedule.daysUntilDue(all.firstOrNull()?.day, today),
        )
    }

    fun select(m: Measure) { selected.value = m }

    fun save(m: BodyMeasurement) = viewModelScope.launch { body.save(m) }

    fun delete(m: BodyMeasurement) = viewModelScope.launch { body.delete(m) }
}
