package dev.krishnabuilds.fitness.ui.meals

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.krishnabuilds.fitness.data.prefs.PlanInstructionsStore
import dev.krishnabuilds.fitness.ui.components.TapTarget

/** Starters for the box; tapping one fills it in to edit. */
private val EXAMPLES = listOf(
    "Same breakfast every day: 2 shredded wheat biscuits with 250 ml milk, 1 tbsp chia seeds, 1 tbsp flax seeds and a banana",
    "Add a whey protein shake in the evening",
    "Lighter dinners",
    "No rice on weekdays",
)

/** The way into "tell the AI what to change" on the Meals tab. */
@Composable
internal fun AskAiCard(instructions: List<String>, hasPlan: Boolean, enabled: Boolean, onOpen: () -> Unit) {
    Surface(
        onClick = onOpen,
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(if (hasPlan) "Tell the AI what to change" else "Tell the AI what you want", style = MaterialTheme.typography.titleMedium)
                Text(
                    when (instructions.size) {
                        0 -> "e.g. \"same breakfast every day\" or \"add a whey shake in the evening\""
                        1 -> "1 instruction your plans follow"
                        else -> "${instructions.size} instructions your plans follow"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun InstructionsSheet(
    instructions: List<String>,
    hasPlan: Boolean,
    onDismiss: () -> Unit,
    onRemove: (String) -> Unit,
    onApply: (text: String, remember: Boolean) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var remember by rememberSaveable { mutableStateOf(true) }
    val canApply = text.isNotBlank() || (hasPlan && instructions.isNotEmpty())
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(if (hasPlan) "Change your plan" else "Before you plan", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Say it in your own words. The AI rewrites the plan to follow it and keeps each day on your calories and protein. " +
                    "Your diet, allergies and foods you never eat still apply.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(PlanInstructionsStore.MAX_CHARS) },
                label = { Text("What should change?") },
                placeholder = { Text("e.g. Same breakfast every day: shredded wheat with milk, chia, flax and a banana") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = MaterialTheme.shapes.medium,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EXAMPLES.forEach { ex ->
                    SuggestionChip(onClick = { text = ex }, label = { Text(ex, maxLines = 1) }, modifier = Modifier.heightIn(min = 40.dp))
                }
            }
            Text(
                "Amounts help: \"40 g shredded wheat, 250 ml milk\" gives truer calories than \"a bowl\".",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Keep for future plans", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (remember) "Next week's plan, new days and swaps follow it too." else "Only this change; later plans won't follow it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = remember, onCheckedChange = { remember = it })
            }
            if (instructions.isNotEmpty()) {
                Text("Your plans follow", style = MaterialTheme.typography.titleMedium)
                instructions.forEach { line ->
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
                            IconButton(onClick = { onRemove(line) }) { Icon(Icons.Outlined.Close, contentDescription = "Remove \"$line\"") }
                        }
                    }
                }
            }
            Button(onClick = { onApply(text, remember) }, enabled = canApply, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                Icon(Icons.Outlined.AutoAwesome, null)
                Spacer(Modifier.width(8.dp))
                Text(if (hasPlan) "Update my plan" else "Plan my week", style = MaterialTheme.typography.titleMedium)
            }
            if (hasPlan) {
                Text(
                    "Changes today and the rest of this plan. If you've already ticked a meal today, today stays as it is. Takes a few minutes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
