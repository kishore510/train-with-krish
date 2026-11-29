package dev.krishnabuilds.fitness.ui.yoga

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.domain.profile.BodyArea
import dev.krishnabuilds.fitness.domain.yoga.Yoga
import dev.krishnabuilds.fitness.domain.yoga.YogaSession
import dev.krishnabuilds.fitness.domain.yoga.YogaStep
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.nav.YogaSessionRoute
import dev.krishnabuilds.fitness.ui.theme.AppTheme
import dev.krishnabuilds.fitness.ui.workout.ExerciseFigure
import dev.krishnabuilds.fitness.ui.workout.VoiceCoach
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** What the active profile protects, and whether it has health notes (for the caution line). */
data class YogaProfile(val protect: Set<BodyArea> = emptySet(), val caution: Boolean = false)

@HiltViewModel
class YogaViewModel @Inject constructor(
    profiles: ProfileRepository,
    settings: SettingsStore,
    saved: SavedStateHandle,
) : ViewModel() {
    val profile: StateFlow<YogaProfile> = profiles.activeProfile
        .map { p -> YogaProfile(p?.limitations.orEmpty(), p?.needsCaution == true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), YogaProfile())

    val voice: StateFlow<Boolean> = settings.settings.map { it.voiceCoach }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** The session this screen plays, when it's the player. */
    val session: YogaSession? = runCatching { saved.toRoute<YogaSessionRoute>().id }.getOrNull()?.let(Yoga::session)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YogaHubScreen(onBack: () -> Unit, onOpenSession: (String) -> Unit, onBreathe: () -> Unit, viewModel: YogaViewModel = hiltViewModel()) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Yoga & breathe", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Anytime sessions, separate from your training plan. A figure shows each pose, and a timer and voice guide you through.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                SectionCard(Modifier.clickable(onClickLabel = "Open the breathing timer", onClick = onBreathe)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Air, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Breathing timer", style = MaterialTheme.typography.titleMedium)
                            Text("Box, slow, 4-7-8 and the quick reset sigh. 1–10 minutes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, null)
                    }
                }
            }
            item { Text("Yoga sessions", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp)) }
            items(Yoga.SESSIONS, key = { it.id }) { s -> SessionCard(s, profile.protect) { onOpenSession(s.id) } }
            item {
                Text(
                    "Move gently and never into pain. Bend the knees whenever you like. " +
                        if (profile.caution) "Your profile lists areas to protect or health notes: poses that load them are swapped, but check with a doctor or physio first." else "If you have an injury, check with a doctor or physio first.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SessionCard(s: YogaSession, protect: Set<BodyArea>, onOpen: () -> Unit) {
    val steps = remember(s, protect) { Yoga.steps(s, protect) }
    val changed = remember(s, protect) { Yoga.changed(s, protect) }
    SectionCard(Modifier.clickable(onClickLabel = "Start ${s.title}", onClick = onOpen)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.emoji, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title, style = MaterialTheme.typography.titleMedium)
                Text("About ${Yoga.minutes(steps)} min · ${steps.map { it.pose.id }.distinct().size} poses", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(s.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (changed > 0) {
                    Text(
                        "$changed pose${if (changed == 1) "" else "s"} swapped or left out for your protected areas",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.onCautionContainer,
                    )
                }
            }
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null)
        }
    }
}

private enum class Phase { READY, HOLD, DONE }

/**
 * Plays a session: a short "get ready" showing the next pose, then the hold with a big
 * countdown, the figure, the cue and what's next. Voice (if on) names each pose and
 * reads its cue; a tap on the wrist marks each start and end.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YogaPlayerScreen(onBack: () -> Unit, viewModel: YogaViewModel = hiltViewModel()) {
    val session = viewModel.session ?: run {
        LaunchedEffect(Unit) { onBack() } // an unknown session id: nothing to play
        return
    }
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val voiceOn by viewModel.voice.collectAsStateWithLifecycle()
    val steps = remember(session, profile.protect) { Yoga.steps(session, profile.protect) }
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val view = LocalView.current
    val coach = remember(voiceOn) { if (voiceOn) VoiceCoach(context) else null }
    DisposableEffect(coach) { onDispose { coach?.shutdown() } }
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    var index by rememberSaveable { mutableIntStateOf(0) }
    var phase by rememberSaveable { mutableStateOf(Phase.READY) }
    var paused by rememberSaveable { mutableStateOf(false) }
    var elapsed by remember { mutableFloatStateOf(0f) }

    val step: YogaStep? = steps.getOrNull(index)
    val length = when (phase) {
        Phase.READY -> Yoga.GET_READY_SEC.toFloat()
        Phase.HOLD -> step?.seconds?.toFloat() ?: 0f
        Phase.DONE -> 0f
    }
    fun advance() {
        elapsed = 0f
        when (phase) {
            Phase.READY -> phase = Phase.HOLD
            Phase.HOLD -> if (index + 1 < steps.size) { index++; phase = Phase.READY } else phase = Phase.DONE
            Phase.DONE -> Unit
        }
    }

    LaunchedEffect(paused, phase, index) {
        if (paused || phase == Phase.DONE) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (elapsed < length) {
            val now = withFrameNanos { it }
            elapsed += (now - last) / 1_000_000_000f
            last = now
        }
        advance()
    }
    LaunchedEffect(phase, index) {
        when (phase) {
            Phase.READY -> step?.let {
                val sideSwitch = it.side == "Left" && index > 0 && steps[index - 1].pose.id == it.pose.id
                coach?.say(if (sideSwitch) "Switch sides." else "Next, ${it.pose.name}${it.side?.let { s -> ", $s side" } ?: ""}.", interrupt = true)
            }
            Phase.HOLD -> {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                step?.let { if (it.side != "Left" || index == 0 || steps[index - 1].pose.id != it.pose.id) coach?.say(it.pose.cue) }
            }
            Phase.DONE -> {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                coach?.say("Session complete. Well done.", interrupt = true)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(session.title, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (phase == Phase.DONE || step == null) {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                Text("🙏", style = MaterialTheme.typography.displayMedium)
                Text("Session complete", style = MaterialTheme.typography.headlineMedium)
                Text("Notice how you feel. Get up slowly.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) { Text("Done", style = MaterialTheme.typography.titleMedium) }
            }
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val done = steps.take(index).sumOf { it.seconds } + if (phase == Phase.HOLD) elapsed.toInt() else 0
            LinearProgressIndicator(progress = { done / steps.sumOf { it.seconds }.toFloat() }, modifier = Modifier.fillMaxWidth())
            Text(
                "Pose ${index + 1} of ${steps.size}" + if (phase == Phase.READY) " · get ready" else "",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // The figure: big and moving, so the pose can be learnt by watching.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                SectionCard(Modifier.widthIn(max = 420.dp)) {
                    ExerciseFigure(step.pose.motion, Modifier.fillMaxWidth(), label = step.pose.name)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(step.title, style = MaterialTheme.typography.headlineSmall)
                    Text(step.pose.benefit, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "${(length - elapsed).toInt().coerceAtLeast(0) + if (elapsed < length) 1 else 0}",
                    style = MaterialTheme.typography.displayMedium,
                    color = if (phase == Phase.READY) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                )
            }
            Text(step.pose.cue, style = MaterialTheme.typography.bodyLarge)
            steps.getOrNull(index + 1)?.let { next ->
                Text("Next: ${next.title}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { if (index > 0) { index--; phase = Phase.READY; elapsed = 0f } },
                    enabled = index > 0,
                    modifier = Modifier.weight(1f).heightIn(min = TapTarget),
                ) { Text("Back") }
                Button(onClick = { paused = !paused }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text(if (paused) "Resume" else "Pause") }
                OutlinedButton(onClick = { advance() }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) {
                    Text(if (phase == Phase.READY) "Start" else "Skip", textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** The way in from Today and Workout: a breath now, or a yoga session. */
@Composable
fun YogaEntryCard(onOpenYoga: () -> Unit, onBreathe: () -> Unit) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🧘", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Yoga & breathe", style = MaterialTheme.typography.titleMedium)
                Text("Anytime sessions and a breathing timer, apart from your plan.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onBreathe, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) {
                Icon(Icons.Outlined.Air, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Take a breath")
            }
            Button(onClick = onOpenYoga, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Yoga") }
        }
    }
}
