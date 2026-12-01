package dev.krishnabuilds.fitness.ui.meals

import dev.krishnabuilds.fitness.ui.components.keepUnits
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.krishnabuilds.fitness.ai.NutritionistPrompts
import dev.krishnabuilds.fitness.data.repo.NutriAiState
import dev.krishnabuilds.fitness.data.repo.NutriProposal
import dev.krishnabuilds.fitness.data.repo.SectionChange
import dev.krishnabuilds.fitness.domain.nutritionist.Budget
import dev.krishnabuilds.fitness.domain.plan.Ingredient
import dev.krishnabuilds.fitness.domain.plan.formatQuantity
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.theme.AppTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val DAY_EXAMPLES = listOf("Higher protein today", "Eating out tonight", "No cooking today", "Something lighter for dinner")

/** The way into AI on a nutritionist's day. Nothing changes until the person saves. */
@Composable
internal fun NutriAiCard(enabled: Boolean, onOpen: () -> Unit) {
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
                Text("Ask AI about this day", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Dishes and recipes from your items, or a one-off change. Your plan's numbers stay; you see every change first.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun NutriDaySheet(day: LocalDate, today: LocalDate, onDismiss: () -> Unit, onDishes: () -> Unit, onAdjust: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val dayName = if (day == today) "today" else day.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Ask AI about $dayName", style = MaterialTheme.typography.headlineMedium)
            SectionCard {
                Text("Make it into dishes", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Turns each meal's items into a real dish with a short recipe, using exactly the amounts your nutritionist wrote.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onDishes, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                    Icon(Icons.Outlined.RestaurantMenu, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Dishes and recipes for $dayName", style = MaterialTheme.typography.titleMedium)
                }
            }
            Text("Or change $dayName only", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(300) },
                label = { Text("What should be different?") },
                placeholder = { Text("e.g. Eating out tonight, I'll probably have paneer tikka") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = MaterialTheme.shapes.medium,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DAY_EXAMPLES.forEach { SuggestionChip(onClick = { text = it }, label = { Text(it) }, modifier = Modifier.heightIn(min = 40.dp)) }
            }
            Text(
                "The day stays within 5 % of your plan's calories and protein (protein can go up), and your diet and allergies still apply. Your plan itself doesn't change.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = { onAdjust(text) }, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                Icon(Icons.Outlined.AutoAwesome, null)
                Spacer(Modifier.width(8.dp))
                Text("Show me the change", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** Progress or a problem from the AI, shown where its result will land. */
@Composable
internal fun NutriAiStatusCard(state: NutriAiState, onCancel: () -> Unit, onDismiss: () -> Unit) {
    when (state) {
        is NutriAiState.Working -> SectionCard {
            Text(state.task.working, style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Checked against your plan's numbers and your rules before you see it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onCancel) { Text("Cancel") }
            }
        }
        is NutriAiState.Failed -> SectionCard(container = MaterialTheme.colorScheme.errorContainer) {
            Text(state.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Dismiss") }
        }
        else -> Unit
    }
}

/** Review a swap, a day change or dishes before anything is saved. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProposalSheet(proposal: NutriProposal, onSave: (everyDay: Boolean) -> Unit, onDiscard: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDiscard, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp).navigationBarsPadding()) {
            ProposalContent(proposal, onSave, onDiscard)
        }
    }
}

@Composable
internal fun ProposalContent(proposal: NutriProposal, onSave: (everyDay: Boolean) -> Unit, onDiscard: () -> Unit) {
    var everyDay by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        when (proposal) {
            is NutriProposal.Sections -> {
                Text(if (proposal.swapped != null) "Swap ${proposal.swapped.label.lowercase()}?" else "Change ${dayLabel(proposal.day)}?", style = MaterialTheme.typography.headlineMedium)
                Text("\"${proposal.label}\"", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                proposal.changes.forEach { ChangeCard(it) }
                if (proposal.swapped == null && proposal.changes.size > 1) TotalsLine(proposal.changes)
                if (proposal.swapped != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Use it every day", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (everyDay) "Replaces this meal in your nutritionist plan, from today on." else "Only ${dayLabel(proposal.day)}; your plan stays as written.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = everyDay, onCheckedChange = { everyDay = it })
                    }
                }
            }
            is NutriProposal.Dishes -> {
                Text("Dishes for ${dayLabel(proposal.day)}", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Made from your items in exactly their amounts, so the calories and macros don't change.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                proposal.dishes.forEach { d ->
                    SectionCard {
                        Text(d.section.label.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(d.name, style = MaterialTheme.typography.titleLarge)
                        Text(
                            listOfNotNull("${d.cookMinutes} min".takeIf { d.cookMinutes > 0 }, d.extras.takeIf { it.isNotEmpty() }?.joinToString(prefix = "with ")).joinToString(" · ").ifEmpty { "No cooking" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        d.steps.forEachIndexed { i, step -> Text("${i + 1}. $step", style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
            is NutriProposal.Import -> Unit // reviewed on the plan editor (ImportReviewContent)
        }
        Button(onClick = { onSave(everyDay) }, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
            Text(
                when {
                    proposal is NutriProposal.Dishes -> "Save dishes"
                    everyDay -> "Save to my plan"
                    else -> "Save for ${dayLabel((proposal as? NutriProposal.Sections)?.day)}"
                },
                style = MaterialTheme.typography.titleMedium,
            )
        }
        TextButton(onClick = onDiscard, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Discard") }
    }
}

@Composable
private fun ChangeCard(c: SectionChange) {
    SectionCard {
        // Stacked, so a long budget change can't squeeze the section name ("Evenin / g").
        Column {
            Text(c.section.label, style = MaterialTheme.typography.titleLarge)
            Text(delta(c.beforeBudget, c.afterBudget), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("NOW", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        c.before.forEach { ItemLine(it, struck = true) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text("NEW", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        c.after.forEach { ItemLine(it, struck = false) }
    }
}

@Composable
private fun ItemLine(i: Ingredient, struck: Boolean) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            "${i.displayName}, ${formatQuantity(i.quantity, i.unit)}",
            style = MaterialTheme.typography.bodyMedium,
            color = if (struck) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "${(i.kcal ?: 0.0).roundToInt()} kcal · P ${oneDecimal(i.proteinG ?: 0.0)}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TotalsLine(changes: List<SectionChange>) {
    val before = Budget(changes.sumOf { it.beforeBudget.kcal }, changes.sumOf { it.beforeBudget.proteinG })
    val after = Budget(changes.sumOf { it.afterBudget.kcal }, changes.sumOf { it.afterBudget.proteinG })
    Text("Changed meals together: ${delta(before, after)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun delta(before: Budget, after: Budget): String {
    val k = (after.kcal - before.kcal).roundToInt()
    val p = after.proteinG - before.proteinG
    return "${after.kcal.roundToInt()} kcal (${if (k >= 0) "+" else ""}$k) · P ${oneDecimal(after.proteinG)} g (${if (p >= 0) "+" else ""}${oneDecimal(p)})".keepUnits()
}

private fun dayLabel(day: LocalDate?): String = when (day) {
    null -> "this day"
    LocalDate.now() -> "today"
    else -> day.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
}

/** On the plan editor: read a plan pasted from the nutritionist's sheet or chat. */
@Composable
internal fun PastePlanCard(enabled: Boolean, onOpen: () -> Unit) {
    Surface(
        onClick = onOpen,
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ContentPaste, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Paste your plan", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (enabled) "Copy the plan from your nutritionist's message or PDF; AI reads it into items for you to check."
                    else "Set up AI in Settings → AI to read a pasted plan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PastePlanSheet(onDismiss: () -> Unit, onRead: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Paste your plan", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Paste the whole plan. Numbers on the sheet are copied as written; anything without numbers gets an estimate you can see and change.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(NutritionistPrompts.MAX_PASTE_CHARS) },
                label = { Text("Your plan") },
                placeholder = { Text("Early morning: 5 soaked almonds\nBreakfast: 2 besan chilla (40 g besan)…") },
                minLines = 8,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
            )
            Button(onClick = { onRead(text) }, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                Icon(Icons.Outlined.AutoAwesome, null)
                Spacer(Modifier.width(8.dp))
                Text("Read my plan", style = MaterialTheme.typography.titleMedium)
            }
            Text("The text is sent to Claude through your proxy and isn't stored there.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImportReviewSheet(proposal: NutriProposal.Import, hasItems: Boolean, onSave: (Set<Int>, Boolean, Boolean) -> Unit, onDiscard: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDiscard, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp).navigationBarsPadding()) {
            ImportReviewContent(proposal, hasItems, onSave, onDiscard)
        }
    }
}

/** Every line read from the paste, ticked unless it has a food the profile never eats. */
@Composable
internal fun ImportReviewContent(proposal: NutriProposal.Import, hasItems: Boolean, onSave: (Set<Int>, Boolean, Boolean) -> Unit, onDiscard: () -> Unit) {
    var picked by remember(proposal) { mutableStateOf(proposal.lines.indices.filterNot { proposal.lines[it].forbidden }.toSet()) }
    var replace by rememberSaveable { mutableStateOf(false) }
    val g = proposal.goals
    val hasGoals = listOf(g.kcal, g.proteinG, g.carbsG, g.fatG).any { it > 0 }
    var useGoals by rememberSaveable { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Check what was read", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Untick anything that's wrong. You can edit any item afterwards.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        proposal.lines.groupBy { it.section }.forEach { (section, lines) ->
            SectionCard(title = section.label) {
                lines.forEach { line ->
                    val i = proposal.lines.indexOf(line)
                    Row(verticalAlignment = Alignment.Top) {
                        Checkbox(checked = i in picked, onCheckedChange = { picked = if (it) picked + i else picked - i })
                        Column(Modifier.weight(1f).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val it = line.item
                            Text(if (it.options.size > 1) "${it.name}: ${it.options.joinToString(" / ")}" else it.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${formatQuantity(it.quantity, it.unit)} · ${it.kcal.roundToInt()} kcal · P ${oneDecimal(it.proteinG)} · C ${oneDecimal(it.carbsG)} · F ${oneDecimal(it.fatG)}".keepUnits(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            line.warnings.forEach { w ->
                                Text(w, style = MaterialTheme.typography.bodySmall, color = if (line.forbidden) MaterialTheme.colorScheme.error else AppTheme.colors.onCautionContainer)
                            }
                        }
                    }
                }
            }
        }
        if (hasGoals) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Use the sheet's goals", style = MaterialTheme.typography.titleSmall)
                    Text(
                        listOfNotNull(
                            "${g.kcal} kcal".takeIf { g.kcal > 0 }, "protein ${g.proteinG} g".takeIf { g.proteinG > 0 },
                            "carbs ${g.carbsG} g".takeIf { g.carbsG > 0 }, "fat ${g.fatG} g".takeIf { g.fatG > 0 },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = useGoals, onCheckedChange = { useGoals = it })
            }
        }
        if (hasItems) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Replace my current plan", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (replace) "Your current items are removed first." else "Added after the items you already have.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = replace, onCheckedChange = { replace = it })
            }
        }
        Button(onClick = { onSave(picked, replace, useGoals && hasGoals) }, enabled = picked.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
            Text("Add ${picked.size} item${if (picked.size == 1) "" else "s"} to my plan", style = MaterialTheme.typography.titleMedium)
        }
        TextButton(onClick = onDiscard, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Discard") }
    }
}

/** Shown on a section the AI changed for this one day. */
@Composable
internal fun AiChangeBadge(label: String, onBackToPlan: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.width(8.dp))
            Text(
                "Changed for this day: $label",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = onBackToPlan, modifier = Modifier.heightIn(min = 48.dp)) { Text("Back to plan") }
        }
    }
}
