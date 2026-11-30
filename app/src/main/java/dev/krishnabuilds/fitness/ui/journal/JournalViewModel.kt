package dev.krishnabuilds.fitness.ui.journal

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.db.BodyMeasurement
import dev.krishnabuilds.fitness.data.db.JournalEntry
import dev.krishnabuilds.fitness.data.db.Measure
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.ProgressPhoto
import dev.krishnabuilds.fitness.data.db.CheckInStatus
import dev.krishnabuilds.fitness.data.photos.PhotoStore
import dev.krishnabuilds.fitness.data.repo.BodyRepository
import dev.krishnabuilds.fitness.data.repo.CheckInRepository
import dev.krishnabuilds.fitness.data.repo.CycleRepository
import dev.krishnabuilds.fitness.domain.cycle.Cycles
import dev.krishnabuilds.fitness.domain.health.InsightKind
import dev.krishnabuilds.fitness.data.repo.JournalRepository
import dev.krishnabuilds.fitness.data.repo.MealRepository
import dev.krishnabuilds.fitness.data.repo.NutritionistPlanRepository
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.data.repo.StreakInfo
import dev.krishnabuilds.fitness.data.repo.TapeReading
import dev.krishnabuilds.fitness.data.repo.WaterRepository
import dev.krishnabuilds.fitness.data.repo.WorkoutRepository
import dev.krishnabuilds.fitness.domain.progress.Adherence
import dev.krishnabuilds.fitness.domain.progress.DailyValue
import dev.krishnabuilds.fitness.domain.progress.DayMarks
import dev.krishnabuilds.fitness.domain.progress.MealTally
import dev.krishnabuilds.fitness.domain.progress.PhotoSchedule
import dev.krishnabuilds.fitness.domain.progress.Reading
import dev.krishnabuilds.fitness.domain.progress.Summary
import dev.krishnabuilds.fitness.domain.progress.TrendPoint
import dev.krishnabuilds.fitness.domain.progress.WeightTrend
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

/** How far back the trend charts look. */
enum class ChartRange(val days: Long, val label: String) { MONTH(30, "30 days"), QUARTER(90, "90 days"), YEAR(365, "1 year") }

data class WeightCard(
    /** Readings and trend inside the chosen range, oldest first. */
    val points: List<TrendPoint>,
    val latest: TrendPoint?,
    val change: WeightTrend.Change?,
)

data class PhotoCard(
    /** The newest photo of each pose, newest set first. */
    val latest: List<ProgressPhoto>,
    val count: Int,
    /** Null when no photo was ever taken. */
    val daysUntilDue: Long?,
)

/** The weekly check-in for last week, as the Journal's top card shows it. */
data class CheckInBanner(
    val weekStart: LocalDate,
    /** Null until it was opened and something was saved. */
    val status: CheckInStatus?,
    val kcalChange: Int,
) {
    val pending: Boolean get() = status == null || status == CheckInStatus.OPEN
}

/** The Journal's link to the Body screen: the headline numbers. */
data class BodyBanner(
    val bmi: Double,
    val bmiLabel: String,
    val waistToHeight: Double?,
    val insightCount: Int,
    /** Null when nothing was ever measured; 0 or less means due now. */
    val daysUntilDue: Long?,
    /** Waist and chest, when logged, for the card's headline numbers. */
    val tape: List<TapeReading> = emptyList(),
    /** Today's row, so Measure edits it rather than starting a second one. */
    val todayEntry: BodyMeasurement? = null,
    /** Newest value of every measure, for the sheet's "Last:" hints. */
    val latest: Map<Measure, Pair<LocalDate, Double>> = emptyMap(),
)

/** The Journal's link to cycle tracking, for profiles that track. */
data class CycleBanner(val cycleDay: Int?, val phase: String?, val nextStart: LocalDate?, val daysLate: Int)

sealed interface JournalUiState {
    data object Loading : JournalUiState
    data object NoProfile : JournalUiState
    data class Ready(
        val profile: Profile,
        val today: LocalDate,
        val range: ChartRange,
        val weight: WeightCard,
        val mood: List<DailyValue>,
        val energy: List<DailyValue>,
        val sleep: List<DailyValue>,
        val weekStart: LocalDate,
        val week: List<DayMarks>,
        val summary: Summary,
        val streak: StreakInfo,
        val photos: PhotoCard,
        val entries: List<JournalEntry>,
        /** Null when the profile is newer than last week. */
        val checkIn: CheckInBanner? = null,
        val body: BodyBanner? = null,
        val cycle: CycleBanner? = null,
    ) : JournalUiState {
        val isThisWeek: Boolean get() = !weekStart.plusDays(6).isBefore(today)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class JournalViewModel @Inject constructor(
    profiles: ProfileRepository,
    private val journal: JournalRepository,
    private val water: WaterRepository,
    private val meals: MealRepository,
    private val nutritionist: NutritionistPlanRepository,
    private val workouts: WorkoutRepository,
    private val photos: PhotoStore,
    private val checkIns: CheckInRepository,
    private val body: BodyRepository,
    private val cycle: CycleRepository,
    private val clock: Clock,
) : ViewModel() {
    private val range = MutableStateFlow(ChartRange.MONTH)
    /** 0 is this week, -1 last week, and so on. */
    private val weekOffset = MutableStateFlow(0L)

    val state: StateFlow<JournalUiState> = combine(profiles.activeProfile, range, weekOffset) { p, r, w -> Triple(p, r, w) }
        .flatMapLatest { (profile, range, offset) ->
            if (profile == null) flowOf(JournalUiState.NoProfile) else ready(profile, range, offset)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), JournalUiState.Loading)

    private fun ready(profile: Profile, range: ChartRange, offset: Long): Flow<JournalUiState> {
        val today = LocalDate.now(clock)
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(offset)
        val weekEnd = weekStart.plusDays(6)
        val chartFrom = today.minusDays(range.days)
        val readFrom = minOf(chartFrom, weekStart)
        val week = combine(
            meals.mealsBetween(profile.id, weekStart, weekEnd),
            water.dailyTotals(profile.id, weekStart, weekEnd),
            workouts.sessionsBetween(profile.id, weekStart, weekEnd),
            nutritionist.template(profile.id),
        ) { m, w, s, template ->
            val targets = profile.targets(today).let { base -> template?.takeIf { it.active }?.applyGoals(base) ?: base }
            Triple(
                m.groupBy { it.day }.mapValues { (_, ms) -> MealTally(ms.size, ms.count { it.eaten }, ms.filter { it.eaten }.sumOf { it.kcal }) },
                w.associate { it.day to it.totalMl },
                s.groupBy { it.day }.mapValues { (_, ss) -> ss.any { it.completedAt != null } },
            ) to targets
        }
        val reviewed = CheckInRepository.reviewedWeek(today)
        val profileStart = profile.createdAt.atZone(clock.zone).toLocalDate()
        val cycleLogs = if (profile.tracksCycle) cycle.logs(profile.id) else flowOf(null)
        val weekAndCheckIn = combine(week, checkIns.observe(profile.id, reviewed), body.measurements(profile.id), cycleLogs) { w, row, measured, logs ->
            val banner = if (profileStart.isAfter(reviewed.plusDays(6))) null else CheckInBanner(reviewed, row?.status, row?.kcalChange ?: 0)
            val report = BodyRepository.report(profile, measured, today)
            val bodyBanner = BodyBanner(
                bmi = report.bmi.bmi,
                bmiLabel = report.bmi.category.label,
                waistToHeight = report.waistToHeight?.value,
                insightCount = report.insights.count { it.kind != InsightKind.INFO },
                daysUntilDue = PhotoSchedule.daysUntilDue(measured.firstOrNull()?.day, today),
                tape = BodyRepository.tape(measured, HEADLINE_MEASURES),
                todayEntry = measured.firstOrNull { it.day == today },
                latest = BodyRepository.latest(measured),
            )
            val cycleBanner = logs?.let { l ->
                val st = Cycles.status(l.map { it.toDay() }, today)
                CycleBanner(st.cycleDay, st.phase?.label, st.nextStart, st.daysLate)
            }
            w to Triple(banner, bodyBanner, cycleBanner)
        }
        return combine(
            journal.entriesSince(profile.id, readFrom),
            journal.weights(profile.id),
            journal.streaks(profile.id, today),
            photos.observe(profile.id),
            weekAndCheckIn,
        ) { entries, weights, streak, allPhotos, (weekAndTargets, banners) ->
            val (banner, bodyBanner, cycleBanner) = banners
            val (weekData, targets) = weekAndTargets
            val (mealTally, waterByDay, sessions) = weekData
            val readings = entries.map { Reading(it.day, it.mood, it.energy, it.sleepHours) }
            val trend = WeightTrend.of(weights)
            val marks = Adherence.days(weekStart, weekEnd, today, mealTally, waterByDay, sessions, readings, targets.kcal, targets.waterMl)
            val inRange = readings.filter { !it.day.isBefore(chartFrom) }
            val newestPerPose = allPhotos.groupBy { it.pose }.values.map { it.first() }.sortedWith(compareByDescending<ProgressPhoto> { it.day }.thenBy { it.pose })
            JournalUiState.Ready(
                profile = profile,
                today = today,
                range = range,
                weight = WeightCard(
                    points = trend.filter { !it.day.isBefore(chartFrom) },
                    latest = trend.lastOrNull(),
                    change = WeightTrend.change(trend, today, ChartRange.MONTH.days),
                ),
                mood = Adherence.daily(inRange) { it.mood },
                energy = Adherence.daily(inRange) { it.energy },
                sleep = Adherence.daily(inRange) { it.sleepHours },
                weekStart = weekStart,
                week = marks,
                summary = Adherence.summary(marks),
                streak = streak,
                photos = PhotoCard(newestPerPose, allPhotos.size, PhotoSchedule.daysUntilDue(allPhotos.maxOfOrNull { it.day }, today)),
                entries = entries.filter { !it.day.isBefore(today.minusDays(RECENT_DAYS)) },
                checkIn = banner,
                body = bodyBanner,
                cycle = cycleBanner,
            )
        }
    }

    fun setRange(r: ChartRange) { range.value = r }

    fun shiftWeek(by: Long) { weekOffset.value = (weekOffset.value + by).coerceAtMost(0) }

    fun save(entry: JournalEntry) = viewModelScope.launch { journal.save(entry) }

    fun delete(entry: JournalEntry) = viewModelScope.launch { journal.delete(entry) }

    fun saveMeasurement(m: BodyMeasurement) = viewModelScope.launch { body.save(m) }

    fun deleteMeasurement(m: BodyMeasurement) = viewModelScope.launch { body.delete(m) }

    suspend fun loadPhoto(fileName: String, maxPx: Int): ImageBitmap? = photos.load(fileName, maxPx)

    companion object {
        private const val RECENT_DAYS = 30L
        /** The tape measures the Journal shows up front. */
        val HEADLINE_MEASURES = listOf(Measure.WAIST, Measure.CHEST)
    }
}
