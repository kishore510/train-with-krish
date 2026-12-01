package dev.krishnabuilds.fitness.ui.workout

import androidx.compose.ui.text.style.TextOverflow
import dev.krishnabuilds.fitness.ui.components.TextWithAction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.krishnabuilds.fitness.data.db.SetLog
import dev.krishnabuilds.fitness.domain.exercise.ExerciseKind
import dev.krishnabuilds.fitness.domain.exercise.logsWeight
import dev.krishnabuilds.fitness.domain.profile.Equipment
import dev.krishnabuilds.fitness.domain.workout.Progress
import dev.krishnabuilds.fitness.domain.workout.SessionTiming
import dev.krishnabuilds.fitness.domain.workout.Step
import dev.krishnabuilds.fitness.ui.components.ChoiceChips
import dev.krishnabuilds.fitness.ui.components.EmptyState
import dev.krishnabuilds.fitness.ui.components.ProgressRing
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.theme.AppTheme
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import dev.krishnabuilds.fitness.domain.workout.Announcer
import kotlinx.coroutines.delay
import java.time.Duration
import kotlin.math.roundToInt

/** Everything the player can do, so [PlayerContent] stays stateless and renderable in tests. */
class PlayerActions(
    val back: () -> Unit = {},
    val complete: (Step, Int?, Double?, Int?, Int?) -> Unit = { _, _, _, _, _ -> },
    val skip: (Step) -> Unit = {},
    val previous: () -> Unit = {},
    val undo: (SetLog) -> Unit = {},
    val addRest: (Int) -> Unit = {},
    val endRest: () -> Unit = {},
    val restFinished: () -> Unit = {},
    val finish: (String) -> Unit = {},
    val now: () -> Long = System::currentTimeMillis,
    /** When the session clock started (the session's start, else when the player opened). */
    val openedAtMillis: Long = 0,
    val voiceOn: Boolean = false,
    val setVoice: (Boolean) -> Unit = {},
)

@Composable
fun SessionPlayerScreen(onBack: () -> Unit, viewModel: SessionPlayerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val voiceOn by viewModel.voiceOn.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    // One text-to-speech engine while the voice is on; released when it's off or the player closes.
    val coach = remember(voiceOn) { if (voiceOn) VoiceCoach(context) else null }
    DisposableEffect(coach) { onDispose { coach?.shutdown() } }

    // The phone stays awake while a workout is on screen.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { e ->
            when (e) {
                PlayerEvent.RestOver -> haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                PlayerEvent.Finished -> onBack()
            }
        }
    }

    when (val s = state) {
        PlayerUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        PlayerUiState.Missing -> Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.Center) {
            EmptyState("🤷", "This session is gone", "The week was planned again. Open Workout to see the new sessions.") {
                Button(onClick = onBack) { Text("Back") }
            }
        }
        is PlayerUiState.Ready -> CompositionLocalProvider(LocalVoiceCoach provides coach) { PlayerContent(
            s,
            PlayerActions(
                back = onBack,
                complete = viewModel::complete,
                skip = viewModel::skip,
                previous = viewModel::previous,
                undo = viewModel::undo,
                addRest = viewModel::addRest,
                endRest = viewModel::endRest,
                restFinished = viewModel::restFinished,
                finish = viewModel::finish,
                now = viewModel::now,
                openedAtMillis = s.session.startedAt?.toEpochMilli() ?: viewModel.openedAtMillis,
                voiceOn = voiceOn,
                setVoice = viewModel::setVoice,
            ),
        ) }
    }
}

@Composable
internal fun PlayerContent(s: PlayerUiState.Ready, actions: PlayerActions) {
    val coach = LocalVoiceCoach.current
    val resting = s.rest != null
    val summary = s.session.done || s.step == null
    // A new set (or the end of a rest) announces the move; a new rest says how long and what's next.
    LaunchedEffect(coach, s.step?.key, resting, summary) {
        if (coach == null || summary) return@LaunchedEffect
        val step = s.step ?: return@LaunchedEffect
        if (resting) coach.say(Announcer.rest(s.rest!!.totalSec, step, s.library[step.item.exerciseId]), interrupt = true)
        else coach.say(Announcer.step(step, s.exercise), interrupt = true)
    }
    LaunchedEffect(coach, summary) {
        if (coach != null && summary && !s.session.done) coach.say(Announcer.FINISHED, interrupt = true)
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBar(s, actions)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val step = s.step
            when {
                s.session.done || step == null -> Summary(s, actions)
                s.rest != null -> RestPanel(s, actions)
                else -> SetPanel(s, step, actions)
            }
        }
    }
}

@Composable
private fun TopBar(s: PlayerUiState.Ready, actions: PlayerActions) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        // Title gets the row's width; progress and the clock share a line under it,
        // so neither is squeezed on narrow phones or with large text.
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = actions.back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
            Text(s.session.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton(onClick = { actions.setVoice(!actions.voiceOn) }) {
                Icon(
                    if (actions.voiceOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff,
                    contentDescription = if (actions.voiceOn) "Voice coach on. Turn off" else "Voice coach off. Turn on",
                    tint = if (actions.voiceOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!s.session.done && !s.finishedAll) TextButton(onClick = { actions.skipToSummary(s) }) { Text("End") }
        }
        Row(Modifier.padding(start = 48.dp, end = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${s.doneKeys.size} of ${s.steps.size} sets done", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).padding(end = 8.dp))
            if (!s.session.done && !s.finishedAll) SessionClock(s, actions)
        }
        LinearProgressIndicator(
            progress = { if (s.steps.isEmpty()) 1f else s.doneKeys.size / s.steps.size.toFloat() },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        )
    }
}

/** Time in the session so far, and about how long is left. */
@Composable
private fun SessionClock(s: PlayerUiState.Ready, actions: PlayerActions) {
    var now by remember { mutableLongStateOf(actions.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = actions.now()
            delay(1_000)
        }
    }
    val elapsed = if (actions.openedAtMillis > 0) ((now - actions.openedAtMillis) / 1000).toInt().coerceAtLeast(0) else null
    val leftMin = (SessionTiming.remainingSeconds(s.steps, s.doneKeys) + 59) / 60
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        if (elapsed != null) {
            Text(clock(elapsed), style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"))
            Spacer(Modifier.width(8.dp))
        }
        Text("~$leftMin\u00A0min left", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "End" jumps to the summary by skipping what's left. */
private fun PlayerActions.skipToSummary(s: PlayerUiState.Ready) {
    endRest()
    s.steps.drop(s.index).filter { it.key !in s.doneKeys }.forEach(skip)
}

private fun blockLabel(kind: ExerciseKind) = when (kind) {
    ExerciseKind.WARMUP -> "WARM-UP"
    ExerciseKind.MAIN -> "MAIN"
    ExerciseKind.COOLDOWN -> "COOL-DOWN"
}

@Composable
private fun SetPanel(s: PlayerUiState.Ready, step: Step, actions: PlayerActions) {
    val exercise = s.exercise
    val item = step.item
    Text(
        "${blockLabel(step.block)} · SET ${step.setIndex + 1} OF ${item.sets}",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
    Text(exercise?.name ?: item.exerciseId, style = MaterialTheme.typography.headlineLarge)
    exercise?.let { FigureTile(it.motion, animate = true, modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp), label = "${it.name}, animated") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { exercise?.muscleGroups?.take(3)?.forEach { MuscleTag(it) } }
    Text(dose(item), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    exercise?.benefit?.takeIf { it.isNotBlank() }?.let { BenefitLine(it) }
    exercise?.cue?.let { SectionCard { Text(it, style = MaterialTheme.typography.bodyLarge) } }
    if (item.notes.isNotBlank()) Text(item.notes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

    if (step.timed) {
        TimedSet(key = step.key, seconds = item.durationSec!!) { actions.complete(step, null, null, null, item.durationSec) }
    } else {
        RepsSet(s, step, actions)
    }

    val logged = s.logsFor(step)
    if (logged.isNotEmpty()) {
        Text("LOGGED", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        logged.forEach { log -> LoggedRow(log, onUndo = { actions.undo(log) }) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = actions.previous, enabled = s.index > 0, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Previous") }
        OutlinedButton(onClick = { actions.skip(step) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Skip") }
    }
}

@Composable
private fun RepsSet(s: PlayerUiState.Ready, step: Step, actions: PlayerActions) {
    val haptics = LocalHapticFeedback.current
    val item = step.item
    val exercise = s.exercise
    val weighted = exercise?.logsWeight == true
    val target = SessionTiming.repsUpper(item.reps) ?: 10
    var reps by rememberSaveable(step.key) { mutableIntStateOf(target) }
    val increment = if (exercise?.equipment?.contains(Equipment.BARBELL) == true) 2.5 else 1.0
    var weight by rememberSaveable(step.key, s.weights[item.exerciseId]) { mutableStateOf(s.weights[item.exerciseId] ?: 0.0) }
    var rpe by rememberSaveable(step.key) { mutableStateOf(item.targetRpe) }

    SectionCard {
        NumberRow("Reps" + if (SessionTiming.perSide(item.reps)) " (each side)" else "", reps.toString(), onMinus = { reps = (reps - 1).coerceAtLeast(0) }, onPlus = { reps += 1 })
        if (weighted) {
            NumberRow("Weight", "${Progress.fmt(weight)} kg", onMinus = { weight = (weight - increment).coerceAtLeast(0.0) }, onPlus = { weight += increment })
        }
        if (step.block == ExerciseKind.MAIN) {
            Text("How hard was it? (RPE, optional)", style = MaterialTheme.typography.labelLarge)
            ChoiceChips(RPE_CHOICES, rpe, { if (it == 10) "10 max" else "$it" }, { rpe = if (rpe == it) null else it })
        }
    }
    Button(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            actions.complete(step, reps, weight.takeIf { weighted }, rpe.takeIf { step.block == ExerciseKind.MAIN }, null)
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
    ) {
        Icon(Icons.Outlined.Check, null)
        Spacer(Modifier.width(8.dp))
        Text("Done set", style = MaterialTheme.typography.titleLarge)
    }
}

private val RPE_CHOICES = listOf(6, 7, 8, 9, 10)

@Composable
private fun NumberRow(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    // The label moves above the controls when there's too little room beside them,
    // rather than breaking mid-word ("Weigh / t").
    TextWithAction(minTextWidth = 80.dp, action = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClick = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onMinus() }, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Outlined.Remove, contentDescription = "Less $label")
            }
            Text(value, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(110.dp))
            FilledTonalIconButton(onClick = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onPlus() }, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Outlined.Add, contentDescription = "More $label")
            }
        }
    }) {
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

/** A hold or interval: a countdown that logs the set when it reaches zero. */
@Composable
private fun TimedSet(key: String, seconds: Int, onDone: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val coach = LocalVoiceCoach.current
    var left by rememberSaveable(key) { mutableIntStateOf(seconds) }
    var running by rememberSaveable(key) { mutableStateOf(false) }
    LaunchedEffect(left, running) {
        if (!running || coach == null) return@LaunchedEffect
        if (left == seconds) coach.say(Announcer.GO, interrupt = true)
        else if (left == 0) coach.say(Announcer.HOLD_DONE, interrupt = true)
        else Announcer.tick(left, seconds)?.let { coach.say(it, interrupt = true) }
    }
    LaunchedEffect(key, running) {
        while (running && left > 0) {
            delay(1_000)
            left -= 1
        }
        if (running && left == 0) {
            running = false
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onDone()
        }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        ProgressRing(left / seconds.toFloat(), AppTheme.accent.accent, AppTheme.colors.track, size = 200.dp, stroke = 14.dp) {
            Text(clock(left), style = MaterialTheme.typography.displayMedium)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalButton(onClick = { running = !running }, modifier = Modifier.weight(1f).heightIn(min = 64.dp)) {
            Icon(if (running) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null)
            Spacer(Modifier.width(8.dp))
            Text(if (running) "Pause" else if (left < seconds) "Resume" else "Start", style = MaterialTheme.typography.titleMedium)
        }
        Button(onClick = { running = false; onDone() }, modifier = Modifier.weight(1f).heightIn(min = 64.dp)) {
            Text("Done", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun RestPanel(s: PlayerUiState.Ready, actions: PlayerActions) {
    val rest = s.rest ?: return
    var now by remember { mutableLongStateOf(actions.now()) }
    LaunchedEffect(rest) {
        while (true) {
            now = actions.now()
            if (now >= rest.endsAtMillis) {
                actions.restFinished()
                break
            }
            delay(250)
        }
    }
    val left = ((rest.endsAtMillis - now + 999) / 1000).toInt().coerceAtLeast(0)
    val coach = LocalVoiceCoach.current
    LaunchedEffect(left) {
        if (coach == null || left == rest.totalSec) return@LaunchedEffect
        if (left == 0) coach.say(Announcer.REST_OVER, interrupt = true)
        else Announcer.tick(left, rest.totalSec)?.let { coach.say(it, interrupt = true) }
    }
    Text("REST", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        ProgressRing(left / rest.totalSec.toFloat(), AppTheme.colors.water, AppTheme.colors.waterTrack, size = 220.dp, stroke = 14.dp) {
            Text(clock(left), style = MaterialTheme.typography.displayLarge)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalButton(onClick = { actions.addRest(15) }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("+15 s", style = MaterialTheme.typography.titleMedium) }
        Button(onClick = actions.endRest, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Skip rest", style = MaterialTheme.typography.titleMedium) }
    }
    s.step?.let { next ->
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                s.library[next.item.exerciseId]?.let { FigureTile(it.motion, animate = true, modifier = Modifier.size(80.dp)) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("UP NEXT", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(s.library[next.item.exerciseId]?.name ?: next.item.exerciseId, style = MaterialTheme.typography.titleLarge)
                    Text("Set ${next.setIndex + 1} of ${next.item.sets} · ${dose(next.item)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Summary(s: PlayerUiState.Ready, actions: PlayerActions) {
    var note by rememberSaveable { mutableStateOf(s.session.note) }
    val minutes = s.session.startedAt?.let { start -> (s.logs.lastOrNull()?.doneAt ?: start).let { Duration.between(start, it).toMinutes().toInt() } }
    Text(if (s.session.done) "Workout done" else "Nice work", style = MaterialTheme.typography.headlineLarge)
    SectionCard {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Stat("${s.doneKeys.size}", "sets", Modifier.weight(1f))
            Stat(if (s.volumeKg > 0) "${s.volumeKg.roundToInt()}" else "–", "kg lifted", Modifier.weight(1f))
            Stat(minutes?.takeIf { it > 0 }?.toString() ?: "–", "minutes", Modifier.weight(1f))
        }
    }
    val skippedCount = s.steps.size - s.doneKeys.size
    if (skippedCount > 0 && !s.session.done) {
        Text("$skippedCount set${if (skippedCount == 1) "" else "s"} skipped. That's fine: the next plan builds from what you did.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (s.mainSets.isNotEmpty()) {
        SectionCard(title = "Your sets") {
            s.mainSets.groupBy { it.exerciseId }.forEach { (id, sets) ->
                Text(s.library[id]?.name ?: id, style = MaterialTheme.typography.titleMedium)
                Text(sets.joinToString("  ·  ") { setText(it) }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (!s.session.done) {
        OutlinedTextField(
            value = note,
            onValueChange = { note = it.take(300) },
            label = { Text("How did it feel? (optional)") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            shape = MaterialTheme.shapes.medium,
        )
        Button(onClick = { actions.finish(note) }, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
            Text("Finish workout", style = MaterialTheme.typography.titleLarge)
        }
        if (s.index > 0) TextButton(onClick = actions.previous, modifier = Modifier.fillMaxWidth()) { Text("Back to the last set") }
    } else {
        if (s.session.note.isNotBlank()) Text("“${s.session.note}”", style = MaterialTheme.typography.bodyLarge)
        Button(onClick = actions.back, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) { Text("Close") }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineLarge)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LoggedRow(log: SetLog, onUndo: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Set ${log.setIndex + 1}: ${setText(log)}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = onUndo) { Text("Undo") }
    }
}

internal fun setText(log: SetLog): String = listOfNotNull(
    log.reps?.let { "$it" + (log.weightKg?.let { kg -> "\u00A0×\u00A0${Progress.fmt(kg)}\u00A0kg" } ?: "\u00A0reps") },
    log.durationSec?.let { "$it\u00A0s" },
    log.rpe?.let { "RPE\u00A0$it" },
).joinToString(" · ")

/** Why the move is in the plan, one line, under its dose. */
@Composable
internal fun BenefitLine(text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.Top) {
        Icon(Icons.Outlined.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp).size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

private fun clock(seconds: Int): String =
    if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)
