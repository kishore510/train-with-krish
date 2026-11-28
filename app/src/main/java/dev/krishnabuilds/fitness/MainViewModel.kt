package dev.krishnabuilds.fitness

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import dev.krishnabuilds.fitness.data.prefs.ThemeMode
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class AppUiState(
    val ready: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accentIndex: Int = 0,
    val fullScreen: Boolean = true,
)

@HiltViewModel
class MainViewModel @Inject constructor(settings: SettingsStore, profiles: ProfileRepository) : ViewModel() {
    val state: StateFlow<AppUiState> = combine(settings.settings, profiles.activeProfile) { s, p ->
        AppUiState(ready = true, themeMode = s.themeMode, accentIndex = p?.colorIndex ?: 0, fullScreen = s.fullScreen)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppUiState())
}
