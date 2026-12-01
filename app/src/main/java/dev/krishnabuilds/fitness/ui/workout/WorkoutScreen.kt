package dev.krishnabuilds.fitness.ui.workout

import dev.krishnabuilds.fitness.ui.components.keepUnits
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.krishnabuilds.fitness.ai.SessionHint
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.WorkoutSessionEntity
import dev.krishnabuilds.fitness.domain.exercise.Exercise
import dev.krishnabuilds.fitness.domain.exercise.ExerciseKind
import dev.krishnabuilds.fitness.domain.plan.ExerciseItem
import dev.krishnabuilds.fitness.domain.workout.SessionCompressor
import dev.krishnabuilds.fitness.domain.workout.SessionTiming
import dev.krishnabuilds.fitness.ui.components.HelpButton
import dev.krishnabuilds.fitness.ui.components.EmptyState
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.SettingsAvatar
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.theme.AppTheme
import dev.krishnabuilds.fitness.ui.yoga.YogaEntryCard
import dev.krishnabuilds.fitness.work.PlanJob
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Everything the Workout tab can do, so [WorkoutContent] stays stateless and renderable in tests. */
class WorkoutActions(
    val select: (LocalDate) -> Unit = {},
    val planWeek: () -> Unit = {},
    val planNextWeek: () -> Unit = {},
    val repeatLastWeek: () -> Unit = {},
    val cancel: () -> Unit = {},
    val dismiss: () -> Unit = {},
    val start: (WorkoutSessionEntity) -> Unit = {},
    val fitInto: (WorkoutSessionEntity, Int) -> Unit = { _, _ -> },
    val rewrite: (WorkoutSessionEntity, SessionHint) -> Unit = { _, _ -> },
    val backToPlan: (WorkoutSessionEntity) -> Unit = {},
    val reopen: (WorkoutSessionEntity) -> Unit = {},
    val openSettings: () -> Unit = {},
    val openHelp: () -> Unit = {},
    val openYoga: () -> Unit = {},
    val breathe: () -> Unit = {},
)

@Composable
fun WorkoutScreen(
    onStartSession: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit = {},
    onOpenYoga: () -> Unit = {},
    onBreathe: () -> Unit = {},
    viewModel: WorkoutViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    // Planning and the rest timer post notifications; ask once, carry on either way.
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pending?.invoke()
        pending = null
    }
    fun withNotifications(action: () -> Unit) {
        val needs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needs) {
            pending = action
            notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { e -> if (e is WorkoutEvent.Message) snackbar.showSnackbar(e.text) }
    }

    Box(Modifier.fillMaxSize()) {
        when (val s = state) {
            WorkoutUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            WorkoutUiState.NoProfile -> Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.Center) {
                EmptyState("🏋️", "No profile yet", "Create a profile on Today first. Workouts are built from its equipment, days and limits.")
            }
            is WorkoutUiState.Ready -> WorkoutContent(
                s,
                WorkoutActions(
                    select = viewModel::select,
                    planWeek = { withNotifications(viewModel::planWeek) },
                    planNextWeek = { withNotifications(viewModel::planNextWeek) },
                    repeatLastWeek = { withNotifications(viewModel::repeatLastWeek) },
                    cancel = viewModel::cancel,
                    dismiss = viewModel::dismissJob,
                    start = { session -> withNotifications { onStartSession(session.id) } },
                    fitInto = viewModel::fitInto,
                    rewrite = viewModel::rewrite,
                    backToPlan = viewModel::backToPlan,
                    reopen = viewModel::reopen,
                    openSettings = onOpenSettings,
                    openHelp = onOpenHelp,
                    openYoga = onOpenYoga,
                    breathe = onBreathe,
                ),
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
}

@Composable
internal fun WorkoutContent(s: WorkoutUiState.Ready, actions: WorkoutActions) {
    var changeTarget by remember { mutableStateOf<WorkoutSessionEntity?>(null) }
    val running = s.job is PlanJob.Running

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { Header(s.profile, actions.openSettings, actions.openHelp) }
        if (s.profile.needsCaution) item { CautionCard() }
        item { YogaEntryCard(actions.openYoga, actions.breathe) }
        if (!s.aiReady && !s.hasPlan) item { SetupCard(actions.openSettings) }
        when (val job = s.job) {
            is PlanJob.Running -> item { ProgressCard(job, actions.cancel) }
            is PlanJob.Failed -> item { ProblemCard(job.message, onRetry = actions.planWeek.takeIf { !s.hasPlan }, onDismiss = actions.dismiss) }
            is PlanJob.Partial -> item {
                ProblemCard(
                    "${job.failedDays} session${if (job.failedDays == 1) "" else "s"} didn't pass the checks after three tries, so those days are rest days. Plan the week again to retry.",
                    onRetry = null,
                    onDismiss = actions.dismiss,
                )
            }
            PlanJob.Idle -> Unit
        }
        if (!s.hasPlan) {
            if (!running) item { NoPlan(s.profile, aiReady = s.aiReady, onPlan = actions.planWeek) }
            return@LazyColumn
        }
        item { DayStrip(s.days, s.selected, s.today, s.sessions, actions.select) }
        val session = s.session
        if (session == null) {
            item { RestDayCard(s.selected ?: s.today, s.nextSession) { actions.select(it.day) } }
        } else {
            item {
                SessionCard(
                    session = session,
                    library = s.library,
                    isPast = session.day.isBefore(s.today),
                    rewriting = session.id in s.rewriting,
                    canRewrite = s.aiReady,
                    actions = actions,
                    onChange = { changeTarget = session },
                )
            }
            blockItems("Warm-up", ExerciseKind.WARMUP, session.warmup, s.library)
            blockItems("Main", ExerciseKind.MAIN, session.main, s.library)
            blockItems("Cool-down", ExerciseKind.COOLDOWN, session.cooldown, s.library)
        }
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (s.offerNextWeek) {
                    Button(onClick = actions.planNextWeek, enabled = !running, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                        Icon(Icons.Outlined.AutoAwesome, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Plan the next 7 days", style = MaterialTheme.typography.titleMedium)
                    }
                    OutlinedButton(onClick = actions.repeatLastWeek, enabled = !running, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                        Icon(Icons.Outlined.Repeat, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Repeat these 7 days", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "Same sessions, a step harder where you hit every rep, checked against your equipment and days.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = actions.planWeek, enabled = !running, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Start a fresh week from today")
                }
            }
        }
    }

    changeTarget?.let { session ->
        ChangeSheet(onDismiss = { changeTarget = null }) { hint ->
            actions.rewrite(session, hint)
            changeTarget = null
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.blockItems(title: String, kind: ExerciseKind, moves: List<ExerciseItem>, library: Map<String, Exercise>) {
    if (moves.isEmpty()) return
    item(key = "h-$kind") {
        Text(title.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
    moves.forEachIndexed { i, move -> item(key = "$kind-$i") { ExerciseCard(move, library[move.exerciseId]) } }
}

@Composable
private fun Header(profile: Profile, onOpenSettings: () -> Unit, onOpenHelp: () -> Unit) {
    Row(Modifier.fillMaxWidth().statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Workout", style = MaterialTheme.typography.headlineLarge)
            Text(
                "${profile.workoutDaysPerWeek} days a week · ${profile.workoutMinutes} min · " +
                    (if (profile.equipment.isEmpty()) "Bodyweight" else profile.equipment.joinToString { it.label }),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HelpButton(onOpenHelp)
        SettingsAvatar(profile, AppTheme.isDark, onOpenSettings)
    }
}

@Composable
private fun CautionCard() {
    SectionCard(container = AppTheme.colors.cautionContainer) {
        Text(
            "Your profile lists areas to protect or health notes, so plans stay gentle and skip moves that load those areas. " +
                "Check with a doctor or physio before starting, and stop if anything hurts.",
            style = MaterialTheme.typography.bodyMedium,
            color = AppTheme.colors.onCautionContainer,
        )
    }
}

@Composable
private fun SetupCard(onOpenSettings: () -> Unit) {
    SectionCard {
        Text("AI is optional", style = MaterialTheme.typography.titleLarge)
        Text(
            "Without it you get a built-in week: a classic split for your days, equipment and protected areas. " +
                "With AI, Claude shapes sessions around your goal and logged sets, and can rewrite one on request.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = onOpenSettings, modifier = Modifier.heightIn(min = TapTarget)) { Text("Set up AI") }
    }
}

@Composable
private fun NoPlan(profile: Profile, aiReady: Boolean, onPlan: () -> Unit) {
    EmptyState(
        emoji = "🏋️",
        title = "Plan your training week",
        body = "${profile.workoutDaysPerWeek} sessions of about ${profile.workoutMinutes} minutes, each with a warm-up, main sets and a cool-down, " +
            "using only moves your equipment and body allow.",
    ) {
        Button(onClick = onPlan, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
            Icon(Icons.Outlined.AutoAwesome, null)
            Spacer(Modifier.width(8.dp))
            Text("Plan my workouts", style = MaterialTheme.typography.titleMedium)
        }
        if (!aiReady) {
            Text(
                "A built-in week, made on this phone straight away.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProgressCard(job: PlanJob.Running, onCancel: () -> Unit) {
    SectionCard {
        Text("Planning your workouts", style = MaterialTheme.typography.titleLarge)
        val detail = when {
            job.total == 0 -> "Waiting for a connection…"
            job.attempt > 1 -> "Fixing ${job.total} session${if (job.total == 1) "" else "s"} that missed a rule (try ${job.attempt} of 3)…"
            job.done == 0 -> "Choosing moves for your equipment and goal…"
            else -> "Writing session ${job.done} of ${job.total}…"
        }
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (job.total > 0 && job.done > 0) LinearProgressIndicator(progress = { job.done / job.total.toFloat() }, modifier = Modifier.fillMaxWidth())
        else LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Every move is checked against your equipment and limits before it's saved.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
private fun ProblemCard(message: String, onRetry: (() -> Unit)?, onDismiss: () -> Unit) {
    SectionCard(container = MaterialTheme.colorScheme.errorContainer) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onRetry != null) Button(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) { Text("Try again") }
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Dismiss") }
        }
    }
}

@Composable
private fun DayStrip(days: List<LocalDate>, selected: LocalDate?, today: LocalDate, sessions: Map<LocalDate, WorkoutSessionEntity>, onSelect: (LocalDate) -> Unit) {
    val haptics = LocalHapticFeedback.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(days) { d ->
            val isSelected = d == selected
            val session = sessions[d]
            Surface(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onSelect(d)
                },
                shape = MaterialTheme.shapes.medium,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                border = if (isSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.widthIn(min = 60.dp).heightIn(min = 72.dp),
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (d == today) "Today" else d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = MaterialTheme.typography.labelMedium)
                    Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleLarge)
                    Text(
                        when {
                            session == null -> "rest"
                            session.done -> "✓"
                            else -> "●"
                        },
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun RestDayCard(day: LocalDate, next: WorkoutSessionEntity?, onOpenNext: (WorkoutSessionEntity) -> Unit) {
    SectionCard {
        Text("REST DAY", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Recover on ${day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())}", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Muscles grow between sessions. A walk, some stretching, water and sleep are the work today.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (next != null && next.day != day) {
            OutlinedButton(onClick = { onOpenNext(next) }, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                Text("Next: ${next.title}, ${next.day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())}", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** "Workouts included: warm-up, chest, shoulders…" */
internal fun includedSummary(session: WorkoutSessionEntity, library: Map<String, Exercise>): String {
    val muscles = session.main.flatMap { library[it.exerciseId]?.muscleGroups.orEmpty() }.distinct().take(5)
    return (listOf("warm-up") + muscles + "cool-down").joinToString(", ")
}

@Composable
private fun SessionCard(
    session: WorkoutSessionEntity,
    library: Map<String, Exercise>,
    isPast: Boolean,
    rewriting: Boolean,
    canRewrite: Boolean,
    actions: WorkoutActions,
    onChange: () -> Unit,
) {
    val accent = AppTheme.accent
    Surface(shape = MaterialTheme.shapes.large, color = accent.container, contentColor = accent.onContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                (listOf(session.day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()), "${SessionTiming.minutes(session.toSession())} min") +
                    listOfNotNull(session.adjusted)).joinToString(" · ").uppercase(),
                style = MaterialTheme.typography.labelMedium,
            )
            Text(session.title, style = MaterialTheme.typography.headlineMedium)
            Text("Includes: ${includedSummary(session, library)}", style = MaterialTheme.typography.bodyMedium)
            if (rewriting) {
                Text("Writing a new session that fits your rules…", style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(Modifier.fillMaxWidth())
                return@Column
            }
            when {
                session.done -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CheckCircle, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Done" + if (session.note.isNotBlank()) " · ${session.note}" else "", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = { actions.start(session) }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("See sets") }
                        TextButton(onClick = { actions.reopen(session) }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Not done yet") }
                    }
                }
                else -> {
                    Button(onClick = { actions.start(session) }, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                        Icon(Icons.Outlined.PlayArrow, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (session.started) "Resume workout" else "Start workout", style = MaterialTheme.typography.titleMedium)
                    }
                    if (!isPast && !session.started) {
                        val choices = SessionCompressor.CHOICES.filter { it < SessionTiming.minutes(session.toSession()) }
                        if (choices.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Timer, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Short on time? Fit it into", style = MaterialTheme.typography.labelLarge)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                choices.forEach { m ->
                                    FilledTonalButton(onClick = { actions.fitInto(session, m) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("$m min") }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = onChange, enabled = canRewrite, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) {
                                Icon(Icons.Outlined.SwapHoriz, null, Modifier.size(20.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Change")
                            }
                            if (session.adjusted != null) {
                                TextButton(onClick = { actions.backToPlan(session) }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Back to plan") }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "3 sets · 8-12 reps · 75 s rest" */
internal fun dose(item: ExerciseItem): String = listOfNotNull(
    "${item.sets} set${if (item.sets == 1) "" else "s"}",
    item.reps?.let { "${it.replace("/side", " each side")} reps" },
    item.durationSec?.let { "$it s" },
    item.restSec.takeIf { it > 0 }?.let { "$it s rest" },
    item.targetRpe?.let { "RPE $it" },
).joinToString(" · ").keepUnits()

@Composable
private fun ExerciseCard(item: ExerciseItem, exercise: Exercise?) {
    var open by remember { mutableStateOf(false) }
    Surface(
        onClick = { open = !open },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (exercise != null && !open) {
                    FigureTile(exercise.motion, animate = false, modifier = Modifier.size(56.dp))
                    Spacer(Modifier.width(14.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(exercise?.name ?: item.exerciseId, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        exercise?.muscleGroups?.firstOrNull()?.let { MuscleTag(it) }
                    }
                    Text(
                        dose(item) + " · ~${(SessionTiming.itemSeconds(item) + 30) / 60}\u00A0min",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            exercise?.benefit?.takeIf { it.isNotBlank() }?.let { BenefitLine(it) }
            if (open) {
                exercise?.let { FigureTile(it.motion, animate = true, modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp), label = "${it.name}, animated") }
                exercise?.cue?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                if (item.notes.isNotBlank()) Text(item.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The figure on a soft tinted tile. */
@Composable
internal fun FigureTile(motion: dev.krishnabuilds.fitness.domain.exercise.Motion, animate: Boolean, modifier: Modifier = Modifier, label: String? = null) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant, modifier = modifier) {
        Box(Modifier.padding(6.dp), contentAlignment = Alignment.Center) { ExerciseFigure(motion, animate = animate, label = label) }
    }
}

@Composable
internal fun MuscleTag(text: String) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChangeSheet(onDismiss: () -> Unit, onChoose: (SessionHint) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Change this session", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Claude rewrites this day only. The new session is checked against your equipment and limits; \"Back to plan\" restores the original.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SessionHint.entries.forEach { hint ->
                OutlinedButton(onClick = { onChoose(hint) }, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                    Text(hint.label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
