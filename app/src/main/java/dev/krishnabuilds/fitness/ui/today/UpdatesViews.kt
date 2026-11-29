package dev.krishnabuilds.fitness.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.krishnabuilds.fitness.domain.updates.UpdateItem
import dev.krishnabuilds.fitness.ui.components.SectionCard

/** The bell on Today, with a count when something is waiting. */
@Composable
internal fun UpdatesBell(count: Int, onClick: () -> Unit) {
    val label = when (count) {
        0 -> "Updates: nothing waiting"
        1 -> "Updates: 1 waiting"
        else -> "Updates: $count waiting"
    }
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp).semantics { contentDescription = label }) {
        BadgedBox(badge = { if (count > 0) Badge { Text("$count") } }) {
            Icon(Icons.Outlined.Notifications, contentDescription = null)
        }
    }
}

/** Everything waiting, each with a way to deal with it or put it away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UpdatesSheet(items: List<UpdateItem>, onOpen: (UpdateItem) -> Unit, onDismissItem: (UpdateItem) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Updates", style = MaterialTheme.typography.headlineSmall)
            if (items.isEmpty()) {
                Text(
                    "You're all caught up. Weekly reviews, measurements and photos that are due show up here.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items.forEach { item ->
                SectionCard {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(item.emoji, style = MaterialTheme.typography.titleLarge, modifier = Modifier.width(36.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.title, style = MaterialTheme.typography.titleMedium)
                            Text(item.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { onDismissItem(item) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Not now") }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { onOpen(item) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(item.action) }
                    }
                }
            }
        }
    }
}
