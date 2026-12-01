package dev.krishnabuilds.fitness.ui.profiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.BuildConfig
import dev.krishnabuilds.fitness.R
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.prefs.Settings
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import dev.krishnabuilds.fitness.data.prefs.ThemeMode
import dev.krishnabuilds.fitness.domain.help.ChangeLog
import dev.krishnabuilds.fitness.domain.units.BodyUnits
import dev.krishnabuilds.fitness.domain.units.HeightUnit
import dev.krishnabuilds.fitness.domain.units.LengthUnit
import dev.krishnabuilds.fitness.domain.units.WeightUnit
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.ui.components.ProfileAvatar
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.theme.AppTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfilesUiState(val profiles: List<Profile> = emptyList(), val activeId: Long? = null, val settings: Settings = Settings())

@HiltViewModel
class ProfilesViewModel @Inject constructor(private val repo: ProfileRepository, private val settings: SettingsStore) : ViewModel() {
    val state: StateFlow<ProfilesUiState> = combine(repo.profiles, repo.activeProfile, settings.settings) { list, active, s ->
        ProfilesUiState(list, active?.id, s)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfilesUiState())

    fun setActive(id: Long) = viewModelScope.launch { repo.setActive(id) }
    fun setTheme(mode: ThemeMode) = viewModelScope.launch { settings.setThemeMode(mode) }
    fun setFullScreen(enabled: Boolean) = viewModelScope.launch { settings.setFullScreen(enabled) }
    fun setUnits(units: BodyUnits) = viewModelScope.launch { settings.setUnits(units) }
    fun setShowBodyNumbers(show: Boolean) = viewModelScope.launch { settings.setShowBodyNumbers(show) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilesScreen(
    onEdit: (Long) -> Unit,
    onBack: () -> Unit,
    onOpenReminders: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onOpenTour: () -> Unit = {},
    viewModel: ProfilesViewModel = hiltViewModel(),
    stepsViewModel: StepsSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val steps by stepsViewModel.state.collectAsStateWithLifecycle()
    // Health Connect can be installed or changed while the app is in the background.
    LifecycleResumeEffect(stepsViewModel) {
        stepsViewModel.refresh()
        onPauseOrDispose { }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Settings", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                SectionCard(title = "Profiles") {
                    Column {
                        state.profiles.forEach { p ->
                            ListItem(
                                headlineContent = { Text(p.name + if (p.id == state.activeId) "  ·\u00A0active" else "", style = MaterialTheme.typography.titleMedium) },
                                supportingContent = { Text(p.summary()) },
                                leadingContent = { ProfileAvatar(p, AppTheme.isDark) },
                                trailingContent = { IconButton(onClick = { onEdit(p.id) }) { Icon(Icons.Outlined.Edit, "Edit ${p.name}") } },
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.clickableRow { viewModel.setActive(p.id) },
                            )
                        }
                    }
                    OutlinedButton(onClick = { onEdit(0L) }, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                        Icon(Icons.Outlined.PersonAdd, null)
                        Text("  Add a profile")
                    }
                }
            }
            item {
                SectionCard(title = "Reminders") {
                    Text(
                        "Water, meals, workout and journal nudges for ${state.profiles.firstOrNull { it.id == state.activeId }?.name ?: "this profile"}, with quiet hours.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = onOpenReminders, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                        Icon(Icons.Outlined.NotificationsActive, null)
                        Text("  Set up reminders")
                    }
                }
            }
            if (steps.shown) item(key = "steps") { StepsSettingsCard(stepsViewModel) }
            item { AiSettingsCard() }
            item { BackupCard() }
            item {
                SectionCard(title = "Help") {
                    Text(
                        "Answers on weight, measurements, units, meals, workouts and more, and what's new in the latest update: ${ChangeLog.entries.first().title.lowercase()}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = onOpenHelp, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                        Text("Help, guides & what's new")
                    }
                    OutlinedButton(onClick = onOpenTour, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                        Text("Replay the welcome tour")
                    }
                }
            }
            item {
                SectionCard(title = "Appearance") {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        ThemeMode.entries.forEachIndexed { i, mode ->
                            SegmentedButton(
                                selected = state.settings.themeMode == mode,
                                onClick = { viewModel.setTheme(mode) },
                                shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text(mode.label) }
                        }
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = TapTarget), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Full screen", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Hides Android's navigation buttons. Swipe up from the bottom edge to bring them back.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = state.settings.fullScreen, onCheckedChange = viewModel::setFullScreen)
                    }
                }
            }
            item { UnitsCard(state.settings, viewModel::setUnits, viewModel::setShowBodyNumbers) }
            item {
                SectionCard(title = "About") {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Version ${BuildConfig.VERSION_NAME} · build ${BuildConfig.BUILD_NUMBER}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Everything is stored on this phone. Only plan generation uses the internet, through your private proxy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnitsCard(s: Settings, setUnits: (BodyUnits) -> Unit, setShowNumbers: (Boolean) -> Unit) {
    val u = s.units
    SectionCard(title = "Units & privacy") {
        UnitRow("Weight", WeightUnit.entries, u.weight, { it.label }) { setUnits(u.copy(weight = it)) }
        UnitRow("Measurements", LengthUnit.entries, u.length, { it.label }) { setUnits(u.copy(length = it)) }
        UnitRow("Height", HeightUnit.entries, u.height, { it.label }) { setUnits(u.copy(height = it)) }
        Text(
            "Everything is stored the same way underneath, so switching never changes what you logged.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth().heightIn(min = TapTarget), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Show actual numbers", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Off: weight and measurements show only what you've gained or lost, so nobody glancing at your phone sees the numbers. The eye on each chart switches it too.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = s.showBodyNumbers, onCheckedChange = setShowNumbers)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> UnitRow(label: String, options: List<T>, selected: T, name: (T) -> String, onPick: (T) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        SingleChoiceSegmentedButtonRow {
            options.forEachIndexed { i, o ->
                SegmentedButton(
                    selected = o == selected,
                    onClick = { onPick(o) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(name(o)) }
            }
        }
    }
}
