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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.BuildConfig
import dev.krishnabuilds.fitness.R
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.prefs.Settings
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import dev.krishnabuilds.fitness.data.prefs.ThemeMode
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilesScreen(onEdit: (Long) -> Unit, onOpenReminders: () -> Unit = {}, onOpenGuides: () -> Unit = {}, viewModel: ProfilesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Profiles & settings", style = MaterialTheme.typography.titleLarge) },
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
                                headlineContent = { Text(p.name + if (p.id == state.activeId) "  · active" else "", style = MaterialTheme.typography.titleMedium) },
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
            item {
                SectionCard(title = "Health guides") {
                    Text(
                        "Short reads on protein, iron, sleep, strength, your waist and more, with sources. They work offline.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = onOpenGuides, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) { Text("Browse guides") }
                }
            }
            item { AiSettingsCard() }
            item { BackupCard() }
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
