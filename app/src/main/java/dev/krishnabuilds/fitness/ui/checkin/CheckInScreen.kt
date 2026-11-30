package dev.krishnabuilds.fitness.ui.checkin

import dev.krishnabuilds.fitness.ui.components.LocalBodyDisplay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.krishnabuilds.fitness.data.db.CheckInStatus
import dev.krishnabuilds.fitness.data.repo.CheckIn
import dev.krishnabuilds.fitness.domain.checkin.CheckInFacts
import dev.krishnabuilds.fitness.domain.checkin.Decision
import dev.krishnabuilds.fitness.domain.checkin.FallbackAdvice
import dev.krishnabuilds.fitness.domain.checkin.Focus
import dev.krishnabuilds.fitness.domain.checkin.FocusAction
import dev.krishnabuilds.fitness.domain.checkin.SuggestionArea
import dev.krishnabuilds.fitness.domain.progress.Adherence
import dev.krishnabuilds.fitness.ui.components.EmptyState
import dev.krishnabuilds.fitness.ui.components.Moods
import dev.krishnabuilds.fitness.ui.components.SectionCard
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class CheckInActions(
    val askClaude: () -> Unit = {},
    val apply: () -> Unit = {},
    val keep: () -> Unit = {},
    val dismissError: () -> Unit = {},
    val focus: (FocusAction) -> Unit = {},
    val openGuide: (String) -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckInScreen(onBack: () -> Unit, onFocus: (FocusAction) -> Unit = {}, onOpenGuide: (String) -> Unit = {}, viewModel: CheckInViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Weekly check-in", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            CheckInContent(
                s,
                CheckInActions(
                    askClaude = viewModel::askClaude,
                    apply = { viewModel.decide(apply = true) },
                    keep = { viewModel.decide(apply = false) },
                    dismissError = viewModel::dismissError,
                    focus = onFocus,
                    openGuide = onOpenGuide,
                ),
            )
        }
    }
}

@Composable
fun CheckInContent(state: CheckInUiState, actions: CheckInActions) {
    when (state) {
        CheckInUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        CheckInUiState.NoProfile -> EmptyState("📋", "Weekly check-in", "Add a profile first.")
        is CheckInUiState.Ready -> Ready(state, actions)
    }
}

private val weekFmt = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

private fun weekLabel(f: CheckInFacts): String {
    val start = f.weekStartDate
    return "${start.format(weekFmt)} – ${start.plusDays(6).format(weekFmt)}"
}

@Composable
private fun Ready(s: CheckInUiState.Ready, actions: CheckInActions) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Week of ${weekLabel(s.facts)}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item { DecisionCard(s, actions) }
        item { FactsCard(s.facts) }
        if (s.focus.isNotEmpty()) item { FocusCard(s.focus, actions) }
        if (s.source == AdviceSource.CLAUDE) item { SuggestionsCard(s) }
        item { DecisionButtons(s, actions) }
        if (s.history.isNotEmpty()) {
            item { Text("Earlier check-ins", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp).semantics { heading() }) }
            items(s.history, key = { it.entity.id }) { HistoryRow(it, Modifier.animateItem()) }
        }
    }
}

@Composable
private fun DecisionCard(s: CheckInUiState.Ready, actions: CheckInActions) {
    val f = s.facts
    SectionCard(container = MaterialTheme.colorScheme.primaryContainer) {
        Text(s.advice.headline, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.semantics { heading() })
        val target = if (f.kcalChange != 0) "${FallbackAdvice.fmt(f.kcalBefore)} → ${FallbackAdvice.fmt(f.kcalAfter)} kcal" else "${FallbackAdvice.fmt(f.kcalBefore)} kcal"
        Text(target, style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(
            if (f.kcalChange != 0) "daily target, ${if (f.kcalChange > 0) "+" else "−"}${kotlin.math.abs(f.kcalChange)} kcal" else "daily target, unchanged",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(s.advice.explanation, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (s.source) {
                    AdviceSource.CLAUDE -> "Written by Claude. The numbers come from the app's rules."
                    AdviceSource.BUILT_IN -> "The numbers come from the app's rules."
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
        }
        if (!s.decided && s.source == AdviceSource.BUILT_IN) {
            OutlinedButton(onClick = actions.askClaude, enabled = !s.writing, modifier = Modifier.heightIn(min = 48.dp)) {
                if (s.writing) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Claude is writing…")
                } else {
                    Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Ask Claude to explain")
                }
            }
        }
        s.error?.let { e ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(e, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                TextButton(onClick = actions.dismissError) { Text("OK") }
            }
        }
    }
}

@Composable
private fun FactsCard(f: CheckInFacts) {
    val units = LocalBodyDisplay.current.units
    SectionCard(title = "What the week showed") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("Trend", f.kgPerWeek?.let { units.weightChange(it) } ?: "–", if (f.kgPerWeek != null) "a week" else "${f.weighIns} weigh-ins", Modifier.weight(1f))
            Tile("Plan followed", f.adherencePct?.let { "$it %" } ?: "–", "meals and workouts", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("Workouts", if (f.workoutsDue == 0) "–" else "${f.workoutsDone}/${f.workoutsDue}", "done", Modifier.weight(1f))
            Tile("Calories", if (f.planDays == 0) "–" else "${f.kcalOnTargetDays}/${f.planDays}", "days within 10 %", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("Protein", if (f.proteinPlanDays == 0) "–" else "${f.proteinOnTargetDays}/${f.proteinPlanDays}", if (f.proteinTargetG > 0) "days at ${f.proteinTargetG} g" else "days on target", Modifier.weight(1f))
            Tile("Lifted", if (f.setsDone == 0) "–" else "${"%,d".format(Locale.UK, f.volumeKg.roundToInt())} kg", volumeCaption(f), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("Sleep", f.avgSleepHours?.let { "%.1f h".format(it) } ?: "–", "average", Modifier.weight(1f))
            Tile("Mood", f.avgMood?.let { "${Moods[Adherence.moodIndex(it)]} ${"%.1f".format(it)}" } ?: "–", "average", Modifier.weight(1f))
        }
        f.waistChangeCm?.let { w ->
            Text(
                "Waist ${if (w < 0) "down" else if (w > 0) "up" else "unchanged"}${if (w != 0.0) " ${units.length(abs(w))}" else ""} over ${f.waistChangeDays} days." +
                    if (f.recomposition) " With your weight flat, that's fat lost and muscle kept." else "",
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (f.personalBests.isNotEmpty()) {
            Text("🏆 Personal ${if (f.personalBests.size == 1) "best" else "bests"}: ${f.personalBests.joinToString(", ")}", style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private fun volumeCaption(f: CheckInFacts): String {
    if (f.setsDone == 0) return "no sets logged"
    if (f.lastWeekVolumeKg <= 0) return "${f.setsDone} sets"
    val pct = ((f.volumeKg / f.lastWeekVolumeKg - 1) * 100).roundToInt()
    return "${f.setsDone} sets, ${if (pct >= 0) "+" else "−"}${abs(pct)} % on last week"
}

@Composable
private fun FocusCard(items: List<Focus>, actions: CheckInActions) {
    SectionCard(title = "Next week's focus") {
        items.forEachIndexed { i, item ->
            Row(verticalAlignment = Alignment.Top) {
                Text(item.area.emoji(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(32.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${i + 1}. ${item.title}", style = MaterialTheme.typography.titleMedium)
                    Text(item.text, style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        item.action?.let { a ->
                            OutlinedButton(onClick = { actions.focus(a) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(a.label) }
                        }
                        item.guideId?.let { g -> TextButton(onClick = { actions.openGuide(g) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Read why") } }
                    }
                }
            }
        }
    }
}

@Composable
private fun Tile(label: String, value: String, caption: String, modifier: Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall)
            Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun SuggestionArea.emoji() = when (this) {
    SuggestionArea.MEALS -> "🍽️"
    SuggestionArea.TRAINING -> "🏋️"
    SuggestionArea.WATER -> "💧"
    SuggestionArea.SLEEP -> "😴"
    SuggestionArea.RECOVERY -> "🧘"
    SuggestionArea.HABITS -> "✅"
}

@Composable
private fun SuggestionsCard(s: CheckInUiState.Ready) {
    SectionCard(title = "Coach's notes") {
        s.advice.suggestions.forEach { sug ->
            Row(verticalAlignment = Alignment.Top) {
                Text(sug.area.emoji(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(32.dp))
                Text(sug.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DecisionButtons(s: CheckInUiState.Ready, actions: CheckInActions) {
    val f = s.facts
    val haptics = LocalHapticFeedback.current
    val apply = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); actions.apply() }
    val keep = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); actions.keep() }
    when {
        s.decided -> Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
            Text(
                when {
                    s.status == CheckInStatus.APPLIED -> "Applied. Your daily target is now ${FallbackAdvice.fmt(f.kcalAfter)} kcal; the next meal plan you make uses it."
                    f.kcalChange != 0 && !f.advisoryOnly -> "Kept your target at ${FallbackAdvice.fmt(f.kcalBefore)} kcal."
                    else -> "Done. See you next week."
                },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(16.dp),
            )
        }
        s.canApply -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = apply, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Apply new target: ${FallbackAdvice.fmt(f.kcalAfter)} kcal")
            }
            OutlinedButton(onClick = keep, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Keep ${FallbackAdvice.fmt(f.kcalBefore)} kcal")
            }
        }
        else -> Button(onClick = keep, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Done") }
    }
}

@Composable
private fun HistoryRow(c: CheckIn, modifier: Modifier = Modifier) {
    val f = c.facts
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(weekLabel(f), style = MaterialTheme.typography.titleMedium)
                Text(
                    f.kgPerWeek?.let { "Trend ${LocalBodyDisplay.current.units.weightChange(it)} a week" } ?: "Not enough weigh-ins",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                when {
                    c.entity.status == CheckInStatus.APPLIED -> "${if (f.kcalChange > 0) "+" else "−"}${kotlin.math.abs(f.kcalChange)} kcal"
                    f.decision == Decision.NOT_ENOUGH_DATA -> "–"
                    else -> "no change"
                },
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
