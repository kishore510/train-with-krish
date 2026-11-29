package dev.krishnabuilds.fitness.ui.reminders

import android.content.Context
import android.os.PowerManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.ReminderDao
import dev.krishnabuilds.fitness.data.db.ReminderEntity
import dev.krishnabuilds.fitness.data.db.configs
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.domain.reminders.QuietHours
import dev.krishnabuilds.fitness.domain.reminders.ReminderConfig
import dev.krishnabuilds.fitness.domain.reminders.ReminderType
import dev.krishnabuilds.fitness.notify.MealTime
import dev.krishnabuilds.fitness.notify.ReminderNotifier
import dev.krishnabuilds.fitness.notify.ReminderPlanner
import dev.krishnabuilds.fitness.notify.ReminderScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/** What Android currently allows. Re-read whenever the screen comes back into view,
 *  since each is changed in system settings. */
data class DeviceStatus(
    val notificationsAllowed: Boolean = true,
    val exactAlarmsAllowed: Boolean = true,
    val batteryUnrestricted: Boolean = true,
)

@Singleton
class DeviceStatusReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notifier: ReminderNotifier,
    private val scheduler: ReminderScheduler,
) {
    fun read() = DeviceStatus(
        notificationsAllowed = notifier.canPost(),
        exactAlarmsAllowed = scheduler.canScheduleExact(),
        batteryUnrestricted = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
    )
}

data class ReminderRow(val config: ReminderConfig, val next: LocalDateTime?)

sealed interface RemindersUiState {
    data object Loading : RemindersUiState
    data object NoProfile : RemindersUiState
    data class Ready(
        val profile: Profile,
        val rows: List<ReminderRow>,
        val quiet: QuietHours,
        /** Today's meal times, so the meal card shows what it reminds about. */
        val mealTimes: List<MealTime>,
        val status: DeviceStatus,
        val now: LocalDateTime,
    ) : RemindersUiState {
        fun row(type: ReminderType): ReminderRow = rows.first { it.config.type == type }
        val anyOn: Boolean get() = rows.any { it.config.enabled }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RemindersViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val dao: ReminderDao,
    private val settings: SettingsStore,
    private val planner: ReminderPlanner,
    private val scheduler: ReminderScheduler,
    private val statusReader: DeviceStatusReader,
    private val clock: Clock,
) : ViewModel() {

    private val status = MutableStateFlow(statusReader.read())

    val state: StateFlow<RemindersUiState> = profiles.activeProfile.flatMapLatest { profile ->
        if (profile == null) return@flatMapLatest flowOf(RemindersUiState.NoProfile)
        combine(dao.observe(profile.id), settings.settings.map { it.quietHours }, status) { rows, quiet, st -> Triple(rows, quiet, st) }
            .map { (rows, quiet, st) ->
                val now = LocalDateTime.now(clock)
                val configs = rows.configs()
                RemindersUiState.Ready(
                    profile = profile,
                    rows = ReminderType.entries.map { t -> configs.getValue(t).let { ReminderRow(it, planner.next(profile, it, quiet, now)) } },
                    quiet = quiet,
                    mealTimes = planner.mealTimes(profile, LocalDate.now(clock)),
                    status = st,
                    now = now,
                )
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RemindersUiState.Loading)

    fun refreshStatus() {
        val before = status.value
        status.value = statusReader.read()
        // Exact alarms just allowed: re-arm so pending ones become exact.
        if (!before.exactAlarmsAllowed && status.value.exactAlarmsAllowed) viewModelScope.launch { scheduler.rescheduleAll() }
    }

    fun save(config: ReminderConfig) = viewModelScope.launch {
        val profile = profiles.activeProfile.first() ?: return@launch
        val existing = dao.get(profile.id, config.type)
        dao.upsert(ReminderEntity.from(profile.id, config, id = existing?.id ?: 0))
        scheduler.reschedule(profile.id)
    }

    fun setQuietHours(q: QuietHours) = viewModelScope.launch {
        settings.setQuietHours(q)
        scheduler.rescheduleAll()
    }
}
