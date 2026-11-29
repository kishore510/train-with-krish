package dev.krishnabuilds.fitness.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.db.CheckInStatus
import dev.krishnabuilds.fitness.data.db.ReminderDao
import dev.krishnabuilds.fitness.data.db.configs
import dev.krishnabuilds.fitness.data.photos.PhotoStore
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import dev.krishnabuilds.fitness.data.repo.BodyRepository
import dev.krishnabuilds.fitness.data.repo.CheckInRepository
import dev.krishnabuilds.fitness.data.repo.CycleRepository
import dev.krishnabuilds.fitness.domain.cycle.CycleNotes
import dev.krishnabuilds.fitness.domain.cycle.Cycles
import java.time.temporal.ChronoUnit
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.domain.health.InsightKind
import dev.krishnabuilds.fitness.domain.progress.PhotoSchedule
import dev.krishnabuilds.fitness.domain.updates.UpdateInput
import dev.krishnabuilds.fitness.domain.updates.UpdateItem
import dev.krishnabuilds.fitness.domain.updates.Updates
import dev.krishnabuilds.fitness.notify.ReminderNotifier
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

/** The bell on Today: what's waiting for the active profile, worked out from its data. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class UpdatesViewModel @Inject constructor(
    profiles: ProfileRepository,
    checkIns: CheckInRepository,
    body: BodyRepository,
    photos: PhotoStore,
    reminders: ReminderDao,
    cycle: CycleRepository,
    private val settings: SettingsStore,
    private val notifier: ReminderNotifier,
    private val clock: Clock,
) : ViewModel() {
    /** Notification permission is changed in system settings, so it's re-read on resume. */
    private val canPost = MutableStateFlow(notifier.canPost())
    private var profileId: Long? = null
    private var live: Set<String> = emptySet()

    val items: StateFlow<List<UpdateItem>> = profiles.activeProfile.flatMapLatest { profile ->
        if (profile == null) return@flatMapLatest flowOf(emptyList())
        profileId = profile.id
        val today = LocalDate.now(clock)
        val week = CheckInRepository.reviewedWeek(today)
        val started = profile.createdAt.atZone(clock.zone).toLocalDate()
        val review = combine(checkIns.observe(profile.id, week), reminders.observe(profile.id), canPost) { row, rows, allowed ->
            val pending = !started.isAfter(week.plusDays(6)) && (row == null || row.status == CheckInStatus.OPEN)
            val anyOn = rows.configs().values.any { it.enabled }
            (if (pending) week else null) to (anyOn && !allowed)
        }
        val cycleLogs = if (profile.tracksCycle) cycle.logs(profile.id) else flowOf(null)
        val reviewAndCycle = combine(review, cycleLogs) { r, logs -> r to logs }
        combine(reviewAndCycle, body.measurements(profile.id), photos.observe(profile.id), settings.settings) { (r, logs), measured, pics, s ->
            val (pendingWeek, blocked) = r
            val cycleStatus = logs?.let { l -> Cycles.status(l.map { it.toDay() }, today) }
            val lastMeasured = measured.firstOrNull()?.day
            val lastPhotos = pics.maxOfOrNull { it.day }
            val input = UpdateInput(
                today = today,
                pendingReviewWeek = pendingWeek,
                lastMeasured = lastMeasured,
                measurementsDueInDays = PhotoSchedule.daysUntilDue(lastMeasured, today),
                lastPhotos = lastPhotos,
                photosDueInDays = PhotoSchedule.daysUntilDue(lastPhotos, today),
                gpCheckIds = BodyRepository.report(profile, measured, today).insights.filter { it.kind == InsightKind.CHECK }.map { it.id },
                notificationsBlocked = blocked,
                periodExpected = cycleStatus?.nextStart?.takeIf { !cycleStatus.onPeriod && ChronoUnit.DAYS.between(today, it) <= 2 },
                cycleCheckIds = cycleStatus?.let { st -> CycleNotes.of(st, null).filter { it.check }.map { it.id } }.orEmpty(),
                lastPeriodStart = cycleStatus?.periods?.lastOrNull()?.start,
            )
            val prefix = "${profile.id}|"
            val all = Updates.of(input, emptySet())
            live = all.map { it.key }.toSet()
            all.filter { prefix + it.key !in s.dismissedUpdates }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun refresh() { canPost.value = notifier.canPost() }

    fun dismiss(item: UpdateItem) {
        val id = profileId ?: return
        viewModelScope.launch { settings.dismissUpdate(id, item.key, live) }
    }
}
