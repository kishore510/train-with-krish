package dev.krishnabuilds.fitness

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import dev.krishnabuilds.fitness.data.prefs.ThemeMode
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.domain.reminders.ReminderType
import dev.krishnabuilds.fitness.domain.units.BodyUnits
import dev.krishnabuilds.fitness.notify.ReminderScheduler
import dev.krishnabuilds.fitness.work.ReminderRearmWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AppUiState(
    val ready: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accentIndex: Int = 0,
    val fullScreen: Boolean = true,
    val units: BodyUnits = BodyUnits(),
    val showBodyNumbers: Boolean = false,
    /** First run: no profile yet and the welcome tour not done. Read once at launch. */
    val onboarding: Boolean = false,
)

/** Where a tapped reminder should land. */
data class ReminderLink(val type: ReminderType, val mealId: Long? = null, val sessionId: Long? = null)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val settings: SettingsStore,
    private val profiles: ProfileRepository,
    scheduler: ReminderScheduler,
    workManager: WorkManager,
) : ViewModel() {
    val state: StateFlow<AppUiState> = combine(settings.settings, profiles.activeProfile) { s, p ->
        AppUiState(
            ready = true,
            themeMode = s.themeMode,
            accentIndex = p?.colorIndex ?: 0,
            fullScreen = s.fullScreen,
            units = s.units,
            showBodyNumbers = s.showBodyNumbers,
            onboarding = !s.onboardingDone && p == null,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppUiState())

    private val _link = MutableStateFlow<ReminderLink?>(null)
    val link: StateFlow<ReminderLink?> = _link

    init {
        // Opening the app re-arms reminders (meal times may have changed with a new
        // plan), and makes sure the daily safety net is queued.
        viewModelScope.launch { scheduler.rescheduleAll() }
        // Phones that had profiles before the tour existed never see it.
        viewModelScope.launch {
            if (!settings.settings.first().onboardingDone && profiles.activeProfile.first() != null) settings.setOnboardingDone(true)
        }
        ReminderRearmWorker.enqueue(workManager)
    }

    /** A reminder was tapped: switch to its profile, then open the right screen. */
    fun openReminder(profileId: Long, link: ReminderLink) = viewModelScope.launch {
        if (profiles.get(profileId) != null) profiles.setActive(profileId)
        _link.value = link
    }

    fun setShowBodyNumbers(show: Boolean) = viewModelScope.launch { settings.setShowBodyNumbers(show) }

    fun linkHandled() {
        _link.value = null
    }
}
