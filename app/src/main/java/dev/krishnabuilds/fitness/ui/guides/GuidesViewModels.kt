package dev.krishnabuilds.fitness.ui.guides

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import dev.krishnabuilds.fitness.data.repo.BodyRepository
import dev.krishnabuilds.fitness.data.repo.CheckInRepository
import dev.krishnabuilds.fitness.data.repo.GuideRepository
import dev.krishnabuilds.fitness.data.repo.JournalRepository
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.domain.diet.DietType
import dev.krishnabuilds.fitness.domain.guides.Guide
import dev.krishnabuilds.fitness.domain.guides.GuideRecommender
import dev.krishnabuilds.fitness.domain.guides.GuideSignals
import dev.krishnabuilds.fitness.domain.health.InsightKind
import dev.krishnabuilds.fitness.ui.nav.GuideRoute
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

private val PLANT_BASED = setOf(DietType.VEGETARIAN, DietType.EGGETARIAN, DietType.VEGAN, DietType.JAIN)

/** Guide ids the active profile has opened. */
private fun SettingsStore.readFor(profiles: ProfileRepository) =
    combine(profiles.activeProfile, settings) { p, s ->
        val prefix = "${p?.id}|"
        s.readGuides.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }.toSet()
    }

data class LibraryState(val guides: List<Guide>, val read: Set<String>)

@HiltViewModel
class GuideLibraryViewModel @Inject constructor(guides: GuideRepository, profiles: ProfileRepository, settings: SettingsStore) : ViewModel() {
    val state: StateFlow<LibraryState> = settings.readFor(profiles)
        .combine(flowOf(guides.all)) { read, all -> LibraryState(all, read) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState(guides.all, emptySet()))
}

@HiltViewModel
class GuideViewModel @Inject constructor(
    savedState: SavedStateHandle,
    guides: GuideRepository,
    profiles: ProfileRepository,
    settings: SettingsStore,
) : ViewModel() {
    val guide: Guide? = guides.get(savedState.toRoute<GuideRoute>().id)

    init {
        // Opening a guide counts as reading it, so Today moves on to the next one.
        guide?.let { g -> viewModelScope.launch { profiles.activeProfile.first()?.let { settings.markGuideRead(it.id, g.id) } } }
    }
}

/** The "Guide for you" card on Today: one unread guide picked from the person's data. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GuideForYouViewModel @Inject constructor(
    private val guides: GuideRepository,
    private val profiles: ProfileRepository,
    journal: JournalRepository,
    body: BodyRepository,
    checkIns: CheckInRepository,
    private val settings: SettingsStore,
    private val clock: Clock,
) : ViewModel() {
    val guide: StateFlow<Guide?> = profiles.activeProfile.flatMapLatest { p ->
        if (p == null) return@flatMapLatest flowOf(null)
        val today = LocalDate.now(clock)
        combine(
            journal.entriesSince(p.id, today.minusDays(14)),
            body.measurements(p.id),
            checkIns.history(p.id),
            settings.readFor(profiles),
        ) { entries, measured, history, read ->
            val report = BodyRepository.report(p, measured, today)
            val lastReview = history.firstOrNull()?.let(checkIns::decode)?.facts
            val signals = GuideSignals(
                insightIds = report.insights.filter { it.kind != InsightKind.INFO }.map { it.id }.toSet(),
                allInsightIds = report.insights.map { it.id }.toSet(),
                avgSleepHours = entries.mapNotNull { it.sleepHours }.takeIf { it.size >= 4 }?.average(),
                neverMeasured = measured.isEmpty(),
                tracksCycle = p.tracksCycle,
                plantBased = p.diet.dietType in PLANT_BASED,
                proteinShort = lastReview != null && lastReview.proteinPlanDays > 0 && lastReview.proteinOnTargetDays * 10 < lastReview.proteinPlanDays * 7,
                newToTraining = ChronoUnit.DAYS.between(p.createdAt.atZone(clock.zone).toLocalDate(), today) < 21,
                noEthnicity = p.ethnicity == null,
            )
            GuideRecommender.pick(signals, read, guides.all.map { it.id }.toSet())?.let(guides::get)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** "Not now": put this one aside so the next suggestion shows. */
    fun skip(g: Guide) = viewModelScope.launch { profiles.activeProfile.first()?.let { settings.markGuideRead(it.id, g.id) } }
}
