package dev.krishnabuilds.fitness.ui.profiles

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.health.HealthConnectSteps
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.data.repo.StepsRepository
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class StepsSettingsState(
    /** Health Connect is on this phone. Without it the card isn't shown at all. */
    val available: Boolean = false,
    val allowed: Boolean = false,
    val active: Profile? = null,
    /** Who shows this phone's steps now, if anyone. */
    val owner: Profile? = null,
    /** The last permission request came back without steps. */
    val refused: Boolean = false,
) {
    val onForActive: Boolean get() = allowed && active != null && owner?.id == active.id
    val shown: Boolean get() = available && active != null
}

@HiltViewModel
class StepsSettingsViewModel @Inject constructor(
    private val steps: StepsRepository,
    profiles: ProfileRepository,
) : ViewModel() {
    private val access = MutableStateFlow(Access())

    val state: StateFlow<StepsSettingsState> = combine(access, profiles.activeProfile, profiles.profiles, steps.owner) { a, active, all, ownerId ->
        StepsSettingsState(a.available, a.allowed, active, all.firstOrNull { it.id == ownerId }, a.refused)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StepsSettingsState())

    /** Health Connect can be installed, updated or changed while the app is in the background. */
    fun refresh() = viewModelScope.launch {
        access.update { it.copy(available = steps.isAvailable(), allowed = steps.isAllowed()) }
    }

    /** Turned on with permission granted: this profile now shows steps (moved from anyone else). */
    fun turnOn() = viewModelScope.launch {
        state.value.active?.let { steps.setOwner(it.id) }
        access.update { it.copy(allowed = true, refused = false) }
    }

    fun permissionResult(granted: Set<String>) = viewModelScope.launch {
        if (granted.containsAll(HealthConnectSteps.PERMISSIONS)) {
            turnOn()
        } else {
            access.update { it.copy(allowed = steps.isAllowed(), refused = true) }
        }
    }

    fun turnOff() = viewModelScope.launch { steps.setOwner(null) }

    private data class Access(val available: Boolean = false, val allowed: Boolean = false, val refused: Boolean = false)
}

/**
 * Settings → Steps. Settings adds it only when [StepsSettingsState.shown], so on phones
 * without Health Connect nothing changes; it calls [StepsSettingsViewModel.refresh] on resume.
 */
@Composable
fun StepsSettingsCard(viewModel: StepsSettingsViewModel) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        viewModel.permissionResult(it)
    }
    if (!s.shown) return
    val context = LocalContext.current
    StepsSettingsContent(
        s,
        onToggle = { on ->
            when {
                !on -> viewModel.turnOff()
                s.allowed -> viewModel.turnOn()
                else -> launcher.launch(HealthConnectSteps.PERMISSIONS)
            }
        },
        onOpenHealthConnect = {
            try {
                context.startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
            } catch (e: ActivityNotFoundException) {
                // Nothing to open; the note already says what to do.
            }
        },
    )
}

@Composable
internal fun StepsSettingsContent(s: StepsSettingsState, onToggle: (Boolean) -> Unit, onOpenHealthConnect: () -> Unit) {
    val active = s.active ?: return
    SectionCard(title = "Steps") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Show daily steps on Today, from Health Connect. Samsung Health, Fitbit, Google Fit and your watch can share theirs there.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth().heightIn(min = TapTarget), verticalAlignment = Alignment.CenterVertically) {
                Text("Steps for ${active.name}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(12.dp))
                Switch(checked = s.onForActive, onCheckedChange = onToggle)
            }
            val note = when {
                s.refused -> "Health Connect didn't allow steps. You can allow them in Health Connect's app permissions."
                s.owner != null && s.owner.id != active.id -> "Shown for ${s.owner.name} now. Steps on this phone are one person's, so turning this on moves them to ${active.name}."
                s.owner != null && !s.allowed -> "Health Connect no longer allows steps, so they're hidden. Turn this off and on to ask again."
                s.onForActive -> "Read only while the app is open, never stored or changed. When you ask AI to write a check-in, last week's average goes with it."
                else -> "Steps on this phone are one person's, so only one profile shows them."
            }
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (s.refused) {
                TextButton(onClick = onOpenHealthConnect, modifier = Modifier.heightIn(min = TapTarget)) { Text("Open Health Connect") }
            }
        }
    }
}
