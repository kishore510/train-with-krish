package dev.krishnabuilds.fitness.ui.breathe

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import dev.krishnabuilds.fitness.domain.breath.BreathPattern
import dev.krishnabuilds.fitness.domain.breath.BreathTimer
import dev.krishnabuilds.fitness.ui.components.ChoiceChips
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.theme.AppTheme
import dev.krishnabuilds.fitness.ui.workout.VoiceCoach
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The voice setting is shared with the workout player. */
@HiltViewModel
class BreathViewModel @Inject constructor(private val settings: SettingsStore) : ViewModel() {
    val voice: StateFlow<Boolean> = settings.settings.map { it.voiceCoach }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    fun setVoice(on: Boolean) = viewModelScope.launch { settings.setVoiceCoach(on) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BreathScreen(onBack: () -> Unit, viewModel: BreathViewModel = hiltViewModel()) {
    val voice by viewModel.voice.collectAsStateWithLifecycle()
    var pattern by rememberSaveable { mutableStateOf(BreathPattern.BOX) }
    var minutes by rememberSaveable { mutableStateOf(3) }
    var running by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(if (running) pattern.title else "Breathe", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = { if (running) running = false else onBack() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (running) {
            BreathSession(pattern, minutes, voice, Modifier.padding(padding), onDone = { running = false })
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        "Follow the circle: it grows as you breathe in and shrinks as you breathe out. Sit or lie comfortably.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(BreathPattern.entries) { p -> PatternCard(p, selected = p == pattern) { pattern = p } }
                item {
                    SectionCard {
                        Text("How long", style = MaterialTheme.typography.titleMedium)
                        ChoiceChips(BreathPattern.MINUTES, minutes, { "$it min" }, { minutes = it })
                        Row(Modifier.fillMaxWidth().heightIn(min = TapTarget), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Voice cues", style = MaterialTheme.typography.titleMedium)
                                Text("Says “in”, “hold” and “out”. Gentle vibrations either way.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = voice, onCheckedChange = viewModel::setVoice)
                        }
                    }
                }
                item {
                    Text(BreathPattern.SAFETY, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                item {
                    Button(onClick = { running = true }, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                        Text("Start · ${pattern.rounds(minutes)} breaths", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun PatternCard(p: BreathPattern, selected: Boolean, onSelect: () -> Unit) {
    SectionCard(
        Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        container = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surface,
    ) {
        Row(verticalAlignment = Alignment.Top) {
            RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(p.title, style = MaterialTheme.typography.titleMedium)
                Text(p.purpose, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(p.how, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                p.caution?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.onCautionContainer) }
            }
        }
    }
}

/** The session itself: a circle that breathes, the cue, the count, and the round. */
@Composable
private fun BreathSession(pattern: BreathPattern, minutes: Int, voiceOn: Boolean, modifier: Modifier, onDone: () -> Unit) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val view = LocalView.current
    val coach = remember(voiceOn) { if (voiceOn) VoiceCoach(context) else null }
    DisposableEffect(coach) { onDispose { coach?.shutdown() } }
    // The screen stays on for the whole session.
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    var elapsed by remember { mutableFloatStateOf(0f) }
    var paused by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(paused) {
        if (paused) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            elapsed += (now - last) / 1_000_000_000f
            last = now
        }
    }
    val state = BreathTimer.at(pattern, minutes, elapsed)

    // A cue and a light tap at each change of step; a firmer one at the end.
    LaunchedEffect(state.round, state.stepIndex, state.finished) {
        if (state.finished) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            coach?.say("Done. Breathe normally for a moment.", interrupt = true)
        } else if (!paused) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            coach?.say(state.step.cue.lowercase().removePrefix("breathe ").replaceFirstChar { it.uppercase() }, interrupt = true)
        }
    }

    Column(
        modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            if (state.finished) "Done" else "Breath ${state.round} of ${state.rounds}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            BreathCircle(state.size, Modifier.fillMaxSize())
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite; contentDescription = if (state.finished) "Done" else state.step.cue },
            ) {
                Text(
                    if (state.finished) "Well done" else state.step.cue,
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                )
                if (!state.finished) Text("${state.count}", style = MaterialTheme.typography.displayMedium)
            }
        }
        if (state.finished) {
            Text("Take a moment before you get up.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) { Text("Done", style = MaterialTheme.typography.titleMedium) }
        } else {
            Text(pattern.how, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onDone, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Stop") }
                Button(onClick = { paused = !paused }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text(if (paused) "Resume" else "Pause") }
            }
        }
    }
}

/** A soft circle between a small and a full size; a faint ring marks "full". */
@Composable
private fun BreathCircle(size: Float, modifier: Modifier) {
    val accent = AppTheme.accent.accent
    val ring = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val maxR = this.size.minDimension / 2 * 0.92f
        val minR = maxR * 0.34f
        val r = minR + (maxR - minR) * size.coerceIn(0f, 1f)
        drawCircle(ring, maxR, style = Stroke(width = 2.dp.toPx()))
        drawCircle(
            Brush.radialGradient(listOf(accent.copy(alpha = 0.55f), accent.copy(alpha = 0.18f)), center = center, radius = r.coerceAtLeast(1f)),
            r,
        )
        drawCircle(accent.copy(alpha = 0.8f), r, style = Stroke(width = 3.dp.toPx()))
    }
}
