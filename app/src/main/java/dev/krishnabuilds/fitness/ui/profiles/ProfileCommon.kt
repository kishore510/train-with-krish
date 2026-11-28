package dev.krishnabuilds.fitness.ui.profiles

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.ui.components.ProfileAvatar
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.theme.AppTheme

/** Shown wherever plans are shown when a profile lists injuries or health notes. */
@Composable
fun CautionNote(modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = AppTheme.colors.cautionContainer) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Outlined.HealthAndSafety, contentDescription = null, tint = AppTheme.colors.onCautionContainer)
            Spacer(Modifier.width(12.dp))
            Text(
                "You've noted an injury or health condition, so plans stay conservative. Check with a doctor or physio before starting anything new.",
                style = MaterialTheme.typography.bodyMedium,
                color = AppTheme.colors.onCautionContainer,
            )
        }
    }
}

fun Profile.summary(): String = listOf(goal.label, diet.dietType.label, "${workoutDaysPerWeek}×/week").joinToString(" · ")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSwitcherSheet(
    profiles: List<Profile>,
    activeId: Long,
    onSelect: (Long) -> Unit,
    onAdd: () -> Unit,
    onManage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val dark = AppTheme.isDark
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Who's training?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            profiles.forEach { p ->
                ListItem(
                    headlineContent = { Text(p.name, style = MaterialTheme.typography.titleMedium) },
                    supportingContent = { Text(p.summary()) },
                    leadingContent = { ProfileAvatar(p, dark) },
                    trailingContent = { if (p.id == activeId) Icon(Icons.Filled.CheckCircle, "Active", tint = MaterialTheme.colorScheme.primary) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.heightIn(min = 72.dp).clickableRow { onSelect(p.id) },
                )
            }
            ListItem(
                headlineContent = { Text("Add a profile") },
                leadingContent = { Icon(Icons.Outlined.PersonAdd, null) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.heightIn(min = TapTarget).clickableRow(onAdd),
            )
            ListItem(
                headlineContent = { Text("Profiles & settings") },
                leadingContent = { Icon(Icons.Outlined.Settings, null) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.heightIn(min = TapTarget).clickableRow(onManage),
            )
        }
    }
}

internal fun Modifier.clickableRow(onClick: () -> Unit): Modifier = this.clickable(onClick = onClick)
