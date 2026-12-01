package dev.krishnabuilds.fitness.ui.journal

import dev.krishnabuilds.fitness.ui.components.keepUnits
import dev.krishnabuilds.fitness.ui.components.ButtonRow
import dev.krishnabuilds.fitness.ui.components.TextWithAction
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.LocalLibrary
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.SentimentSatisfied
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.krishnabuilds.fitness.ui.components.HelpButton
import dev.krishnabuilds.fitness.ui.components.ProgressRing
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.krishnabuilds.fitness.data.db.BodyMeasurement
import dev.krishnabuilds.fitness.data.db.JournalEntry
import dev.krishnabuilds.fitness.data.repo.TapeReading
import dev.krishnabuilds.fitness.ui.body.MeasurementSheet
import dev.krishnabuilds.fitness.domain.progress.Adherence
import dev.krishnabuilds.fitness.domain.progress.DailyValue
import dev.krishnabuilds.fitness.domain.progress.DayMarks
import dev.krishnabuilds.fitness.domain.progress.Pose
import dev.krishnabuilds.fitness.domain.progress.Summary
import dev.krishnabuilds.fitness.domain.progress.WorkoutMark
import dev.krishnabuilds.fitness.ui.components.ChoiceChips
import dev.krishnabuilds.fitness.ui.components.EmptyState
import dev.krishnabuilds.fitness.ui.components.Moods
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.SettingsAvatar
import dev.krishnabuilds.fitness.ui.components.LocalBodyDisplay
import dev.krishnabuilds.fitness.ui.components.NumbersToggle
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.photos.LocalPhotoLoader
import dev.krishnabuilds.fitness.ui.photos.PhotoThumb
import dev.krishnabuilds.fitness.ui.theme.AppTheme
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the Journal screen can ask for; defaults do nothing, for previews and tests. */
data class JournalActions(
    val setRange: (ChartRange) -> Unit = {},
    val shiftWeek: (Long) -> Unit = {},
    val newEntry: (weightFirst: Boolean) -> Unit = {},
    val editEntry: (JournalEntry) -> Unit = {},
    val openPhotos: () -> Unit = {},
    val takePhotos: () -> Unit = {},
    val compare: () -> Unit = {},
    val openCheckIn: () -> Unit = {},
    val openBody: () -> Unit = {},
    val measure: () -> Unit = {},
    val openCycle: () -> Unit = {},
    val openGuides: () -> Unit = {},
    val openSettings: () -> Unit = {},
    val openHelp: () -> Unit = {},
)

@Composable
fun JournalScreen(
    onOpenPhotos: () -> Unit,
    onTakePhotos: () -> Unit,
    onCompare: () -> Unit,
    onOpenCheckIn: () -> Unit,
    onOpenBody: () -> Unit,
    onOpenCycle: () -> Unit = {},
    onOpenGuides: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    viewModel: JournalViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<EditorRequest?>(null) }
    var measuring by remember { mutableStateOf<BodyMeasurement?>(null) }
    val s = state
    CompositionLocalProvider(LocalPhotoLoader provides viewModel::loadPhoto) {
        JournalContent(
            s,
            JournalActions(
                setRange = viewModel::setRange,
                shiftWeek = viewModel::shiftWeek,
                newEntry = { weightFirst -> (s as? JournalUiState.Ready)?.let { editing = EditorRequest(JournalEntry(profileId = it.profile.id, day = it.today, loggedAt = java.time.Instant.EPOCH), weightFirst) } },
                editEntry = { editing = EditorRequest(it, false) },
                openPhotos = onOpenPhotos,
                takePhotos = onTakePhotos,
                compare = onCompare,
                openCheckIn = onOpenCheckIn,
                openBody = onOpenBody,
                measure = {
                    (s as? JournalUiState.Ready)?.let { r ->
                        measuring = r.body?.todayEntry ?: BodyMeasurement(profileId = r.profile.id, day = r.today, loggedAt = java.time.Instant.EPOCH)
                    }
                },
                openCycle = onOpenCycle,
                openGuides = onOpenGuides,
                openSettings = onOpenSettings,
                openHelp = onOpenHelp,
            ),
        )
    }
    val request = editing
    if (request != null && s is JournalUiState.Ready) {
        EntryEditorSheet(
            entry = request.entry,
            today = s.today,
            focusWeight = request.weightFirst,
            lastWeightKg = s.weight.latest?.kg ?: s.profile.weightKg,
            onSave = { viewModel.save(it); editing = null },
            onDelete = { viewModel.delete(it); editing = null },
            onDismiss = { editing = null },
        )
    }
    val m = measuring
    if (m != null && s is JournalUiState.Ready) {
        MeasurementSheet(
            entry = m,
            today = s.today,
            last = s.body?.latest.orEmpty(),
            onSave = { viewModel.saveMeasurement(it); measuring = null },
            onDelete = { viewModel.deleteMeasurement(it); measuring = null },
            onDismiss = { measuring = null },
        )
    }
}

private data class EditorRequest(val entry: JournalEntry, val weightFirst: Boolean)

@Composable
fun JournalContent(state: JournalUiState, actions: JournalActions) {
    when (state) {
        JournalUiState.Loading -> Box(Modifier.fillMaxSize())
        JournalUiState.NoProfile -> EmptyState(
            emoji = "📓",
            title = "Your journal",
            body = "Add a profile first. Your weight trend, how you've felt, and progress photos will show up here.",
            modifier = Modifier.statusBarsPadding(),
        )
        is JournalUiState.Ready -> Ready(state, actions)
    }
}

@Composable
private fun Ready(s: JournalUiState.Ready, actions: JournalActions) {
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            // Title and icons on one row, like the other tabs; "New entry" gets its own
            // row so it never squeezes the title into wrapping ("Journa / l").
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Journal", style = MaterialTheme.typography.headlineLarge, maxLines = 1, modifier = Modifier.weight(1f))
                    HelpButton(actions.openHelp)
                    SettingsAvatar(s.profile, AppTheme.isDark, actions.openSettings)
                }
                FilledTonalButton(onClick = { actions.newEntry(false) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New entry")
                }
            }
        }
        s.checkIn?.let { c -> item { CheckInCard(c, actions) } }
        item { WeekCard(s, actions) }
        item { StreakCard(s) }
        item { ChoiceChips(ChartRange.entries, s.range, { it.label }, actions.setRange) }
        item { WeightCard(s, actions) }
        s.body?.let { b -> item { BodyCard(b, actions) } }
        s.cycle?.let { c -> item { CycleCard(c, actions) } }
        item { FeelCard(s) }
        item { PhotosCard(s, actions) }
        item { GuidesCard(actions.openGuides) }
        item { Text("Recent entries", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp)) }
        if (s.entries.isEmpty()) {
            item {
                Text(
                    "Nothing in the last 30 days. Check-ins from Today and new entries show up here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(s.entries, key = { it.id }) { Box(Modifier.animateItem()) { EntryCard(it, onClick = { actions.editEntry(it) }) } }
    }
}

// ── Weekly check-in ─────────────────────────────────────────────────────────────

@Composable
private fun CheckInCard(c: CheckInBanner, actions: JournalActions) {
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }
    // Non-breaking spaces keep "23 Nov" together when the line wraps.
    val week = "${c.weekStart.format(fmt).replace(' ', '\u00A0')} – ${c.weekStart.plusDays(6).format(fmt).replace(' ', '\u00A0')}"
    SectionCard(container = if (c.pending) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
        TextWithAction(action = {
            if (c.pending) {
                Button(onClick = actions.openCheckIn, modifier = Modifier.heightIn(min = 48.dp)) { Text("Open") }
            } else {
                OutlinedButton(onClick = actions.openCheckIn, modifier = Modifier.heightIn(min = 48.dp)) { Text("View") }
            }
        }) {
            Column {
                Text(
                    if (c.pending) "Your weekly check-in is ready" else "Weekly check-in done",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (c.pending) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    when {
                        c.pending -> "How $week went, and whether your calories should change"
                        c.kcalChange != 0 -> "$week · ${if (c.kcalChange > 0) "+" else "−"}${abs(c.kcalChange)} kcal a day"
                        else -> "$week · target unchanged"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (c.pending) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ── Weight ──────────────────────────────────────────────────────────────────────

@Composable
private fun WeightCard(s: JournalUiState.Ready, actions: JournalActions) {
    val w = s.weight
    val d = LocalBodyDisplay.current
    val u = d.units
    val accent = MaterialTheme.colorScheme.primary
    SectionCard {
        TextWithAction(action = {
            Button(onClick = { actions.newEntry(true) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Log weight") }
        }) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Weight trend", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (w.latest != null) NumbersToggle()
                }
                val c = w.change
                val arrow = c?.let { if (abs(it.kg) < 0.05) "→" else if (it.kg < 0) "↓" else "↑" }
                when {
                    w.latest == null -> Text("No weight yet", style = MaterialTheme.typography.headlineMedium)
                    d.showNumbers -> {
                        Text(u.weight(w.latest.trendKg), style = MaterialTheme.typography.headlineMedium)
                        if (c != null) Text("$arrow ${u.weightChange(c.kg)} in ${c.overDays} days".keepUnits(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    c != null -> {
                        Text("$arrow ${u.weightChange(c.kg)}".keepUnits(), style = MaterialTheme.typography.headlineMedium)
                        Text("${gainedOrLost(c.kg)} in ${c.overDays} days", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    else -> {
                        Text("Trend building", style = MaterialTheme.typography.headlineMedium)
                        Text("A few more weigh-ins and the change shows here", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (w.points.isEmpty()) {
            Text(
                "Log your weight a few mornings a week. The trend line smooths out day-to-day swings from water and salt.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val fmt = remember { DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()) }
            val shortFmt = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }
            // Hidden numbers: everything is plotted as the change since the range's first trend point.
            val first = w.points.first()
            val base = if (d.showNumbers) 0.0 else first.trendKg
            TrendChart(
                line = w.points.map { ChartPoint(it.day, u.weightOf(it.trendKg - base)) },
                scatter = w.points.map { ChartPoint(it.day, u.weightOf(it.kg - base)) },
                from = s.today.minusDays(s.range.days),
                to = s.today,
                color = accent,
                format = if (d.showNumbers) ::axisNumber else ::signedAxis,
                describe = { i ->
                    w.points[i].let {
                        if (d.showNumbers) "${it.day.format(fmt)} · trend ${u.weight(it.trendKg)} · logged ${u.weight(it.kg)}"
                        else "${it.day.format(fmt)} · ${u.weightChange(it.trendKg - base)} since ${first.day.format(shortFmt)}"
                    }
                },
                summary = if (d.showNumbers) "Weight trend over ${s.range.label}: ${w.latest?.let { u.weight(it.trendKg) }} now"
                else "Weight trend over ${s.range.label}: ${w.latest?.let { u.weightChange(it.trendKg - base) }} since ${first.day.format(shortFmt)}",
                showMarkers = false,
                height = 180.dp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                LegendKey(accent.copy(alpha = 0.35f), dot = true, label = "Logged")
                LegendKey(accent, dot = false, label = "Trend")
                if (!d.showNumbers) Text("Change since ${first.day.format(shortFmt)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

internal fun gainedOrLost(change: Double): String = when {
    abs(change) < 0.05 -> "Steady"
    change < 0 -> "Lost"
    else -> "Gained"
}

@Composable
private fun LegendKey(color: Color, dot: Boolean, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            color = color,
            shape = if (dot) CircleShape else MaterialTheme.shapes.extraSmall,
            modifier = if (dot) Modifier.size(8.dp) else Modifier.width(16.dp).height(2.dp),
        ) {}
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ── Body ────────────────────────────────────────────────────────────────────────

@Composable
private fun BodyCard(b: BodyBanner, actions: JournalActions) {
    val cs = MaterialTheme.colorScheme
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Measurements", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
            if (b.tape.isNotEmpty()) NumbersToggle()
            Spacer(Modifier.weight(1f))
            val due = b.daysUntilDue
            when {
                due == null -> null
                due <= 0 -> "Due now"
                due == 1L -> "Due tomorrow"
                else -> "Due in $due days"
            }?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = if (due!! <= 0) cs.primary else cs.onSurfaceVariant) }
        }
        if (b.tape.isEmpty()) {
            Text(
                "Your waist says more about fat loss than the scales do. Measure waist and chest every 2 weeks, in the morning before eating.",
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                JournalViewModel.HEADLINE_MEASURES.forEach { m ->
                    TapeTile(m.label, b.tape.firstOrNull { it.measure == m }, fmt, Modifier.weight(1f))
                }
            }
        }
        Text(
            listOfNotNull(
                "BMI ${"%.1f".format(b.bmi)} (${b.bmiLabel.lowercase()})",
                b.waistToHeight?.let { "waist ÷ height ${"%.2f".format(it)}" },
                if (b.insightCount > 0) "${b.insightCount} ${if (b.insightCount == 1) "suggestion" else "suggestions"}" else null,
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
        )
        ButtonRow(spacing = 8.dp) {
            FilledTonalButton(onClick = actions.measure, modifier = Modifier.heightIn(min = TapTarget)) {
                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Measure")
            }
            OutlinedButton(onClick = actions.openBody, modifier = Modifier.heightIn(min = TapTarget)) { Text("All & trends") }
        }
    }
}

@Composable
private fun TapeTile(label: String, t: TapeReading?, fmt: DateTimeFormatter, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val d = LocalBodyDisplay.current
    val u = d.units
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = cs.surfaceVariant) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
            val c = t?.change
            val arrow = c?.let { if (abs(it) < 0.05) "→" else if (it < 0) "↓" else "↑" }
            Text(
                when {
                    t == null -> "–"
                    d.showNumbers -> u.length(t.value)
                    c != null -> "$arrow ${u.lengthChange(c)}".keepUnits()
                    else -> "Logged"
                },
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                when {
                    t == null -> "Not logged yet"
                    c == null -> "First reading ${t.day.format(fmt)}"
                    d.showNumbers -> "$arrow ${u.lengthChange(c)} since ${t.sinceDay.format(fmt)}".keepUnits()
                    else -> "since ${t.sinceDay.format(fmt)}"
                },
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
            )
        }
    }
}


// ── Cycle ───────────────────────────────────────────────────────────────────────

@Composable
private fun CycleCard(c: CycleBanner, actions: JournalActions) {
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }
    SectionCard {
        TextWithAction(action = {
            OutlinedButton(onClick = actions.openCycle, modifier = Modifier.heightIn(min = 48.dp)) { Text("Open") }
        }) {
            Column {
                Text("Cycle", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(c.cycleDay?.let { "Day $it" + (c.phase?.let { p -> " · ${p.lowercase()}" } ?: "") } ?: "Log your next period", style = MaterialTheme.typography.titleLarge)
                val next = c.nextStart
                if (next != null) {
                    Text(
                        if (c.daysLate > 0) "${c.daysLate} ${if (c.daysLate == 1) "day" else "days"} past the estimate" else "Next period around ${next.format(fmt)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ── Mood, energy, sleep ─────────────────────────────────────────────────────────

@Composable
private fun FeelCard(s: JournalUiState.Ready) {
    SectionCard(title = "How you've felt") {
        if (s.mood.isEmpty() && s.energy.isEmpty() && s.sleep.isEmpty()) {
            Text(
                "Mood, energy and sleep from your check-ins will chart here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }
        SmallTrend("Mood", s.mood, s, 1.0..5.0) { v -> "${Moods[Adherence.moodIndex(v)]} ${"%.1f".format(v)}" }
        SmallTrend("Energy", s.energy, s, 1.0..5.0) { v -> "${"%.1f".format(v)} / 5" }
        SmallTrend("Sleep", s.sleep, s, null) { v -> "${"%.1f".format(v)} h" }
    }
}

@Composable
private fun SmallTrend(title: String, values: List<DailyValue>, s: JournalUiState.Ready, range: ClosedFloatingPointRange<Double>?, label: (Double) -> String) {
    val fmt = remember { DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()) }
    val avg = values.takeIf { it.isNotEmpty() }?.map { it.value }?.average()
    Row(verticalAlignment = Alignment.Bottom) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text(
            avg?.let { "average ${label(it)}" } ?: "nothing logged",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (values.isNotEmpty()) {
        TrendChart(
            line = values.map { ChartPoint(it.day, it.value) },
            from = s.today.minusDays(s.range.days),
            to = s.today,
            color = MaterialTheme.colorScheme.primary,
            format = ::axisNumber,
            describe = { i -> "${values[i].day.format(fmt)} · ${label(values[i].value)}" },
            summary = "$title over ${s.range.label}" + (avg?.let { ", average ${label(it)}" } ?: ""),
            yRange = range,
            showMarkers = values.size <= 40,
            height = 120.dp,
        )
    }
}

// ── This week ───────────────────────────────────────────────────────────────────

@Composable
private fun WeekCard(s: JournalUiState.Ready, actions: JournalActions) {
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { actions.shiftWeek(-1) }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous week")
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (s.isThisWeek) "This week" else "Week of ${s.weekStart.format(fmt)}", style = MaterialTheme.typography.titleLarge)
                Text("${s.weekStart.format(fmt)} – ${s.weekStart.plusDays(6).format(fmt)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { actions.shiftWeek(1) }, enabled = !s.isThisWeek, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next week")
            }
        }
        StatTiles(s.summary)
        AdherenceGrid(s.week, s.today)
    }
}

@Composable
private fun StatTiles(sum: Summary) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Workouts", if (sum.workoutsDue == 0) "–" else "${sum.workoutsDone}/${sum.workoutsDue}", "done", Modifier.weight(1f))
            StatTile("Water", "${sum.waterDaysMet}/${sum.days}", "days on target", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Calories", if (sum.planDays == 0) "–" else "${sum.kcalOnTargetDays}/${sum.planDays}", "days within 10\u00A0%", Modifier.weight(1f))
            StatTile("Sleep", sum.avgSleepHours?.let { "%.1f h".format(it) } ?: "–", "average", Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, caption: String, modifier: Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall)
            Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Days across, measures down. Rows are labelled with icons (named for screen readers) so
 * nothing wraps at large font sizes, and cells size to the column. Every mark is a
 * shape, icon or emoji, never colour alone: ✓ done, ✕ missed, an open ring for later,
 * a moon for rest, and a small filling ring for partly done meals and water.
 */
@Composable
private fun AdherenceGrid(days: List<DayMarks>, today: LocalDate) {
    val fmt = remember { DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        GridRow(null, null, days) { d ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(d.day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                val isToday = d.day == today
                Box(
                    Modifier.size(28.dp).then(if (isToday) Modifier.background(MaterialTheme.colorScheme.primary, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${d.day.dayOfMonth}",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
        GridRow(Icons.Outlined.FitnessCenter, "Workout", days) { d ->
            val say = d.day.format(fmt)
            when (d.workout) {
                WorkoutMark.DONE -> MarkCell(Mark.Done, "$say: workout done")
                WorkoutMark.MISSED -> MarkCell(Mark.Missed, "$say: workout missed")
                WorkoutMark.UPCOMING -> MarkCell(Mark.Later, "$say: workout to do")
                WorkoutMark.NONE -> MarkCell(if (d.future) Mark.Blank else Mark.Rest, "$say: rest day")
            }
        }
        GridRow(Icons.Outlined.Restaurant, "Meals", days) { d ->
            val m = d.meals
            val say = d.day.format(fmt)
            when {
                m == null -> MarkCell(Mark.None, "$say: no meal plan")
                m.eaten >= m.planned -> MarkCell(Mark.Done, "$say: all meals eaten")
                d.future -> MarkCell(Mark.Blank, say)
                else -> MarkCell(Mark.Part(m.eaten / m.planned.toFloat()), "$say: ${m.eaten} of ${m.planned} meals eaten")
            }
        }
        GridRow(Icons.Outlined.WaterDrop, "Water", days) { d ->
            val say = d.day.format(fmt)
            val litres = "%.1f".format(d.waterMl / 1000.0)
            when {
                d.waterMet -> MarkCell(Mark.Done, "$say: water target met")
                d.future -> MarkCell(Mark.Blank, say)
                d.waterMl == 0 -> MarkCell(Mark.None, "$say: no water logged")
                else -> MarkCell(Mark.Part(d.waterFraction), "$say: $litres litres")
            }
        }
        GridRow(Icons.Outlined.SentimentSatisfied, "Mood", days) { d ->
            val say = d.day.format(fmt)
            val mood = d.mood
            MarkCell(if (mood != null) Mark.Emoji(Moods[Adherence.moodIndex(mood)]) else if (d.future) Mark.Blank else Mark.None, "$say: " + (mood?.let { "mood %.1f of 5".format(it) } ?: "no mood logged"))
        }
    }
}

private sealed interface Mark {
    data object Done : Mark
    data object Missed : Mark
    data object Later : Mark
    data object Rest : Mark
    data object None : Mark
    data object Blank : Mark
    data class Part(val fraction: Float) : Mark
    data class Emoji(val text: String) : Mark
}

@Composable
private fun GridRow(icon: androidx.compose.ui.graphics.vector.ImageVector?, label: String?, days: List<DayMarks>, cell: @Composable (DayMarks) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(32.dp), contentAlignment = Alignment.CenterStart) {
            if (icon != null) Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        days.forEach { d -> Box(Modifier.weight(1f).padding(2.dp), contentAlignment = Alignment.Center) { cell(d) } }
    }
}

@Composable
private fun MarkCell(m: Mark, description: String) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.widthIn(max = 36.dp).fillMaxWidth().aspectRatio(1f).semantics(mergeDescendants = true) { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        when (m) {
            Mark.Done -> Surface(shape = CircleShape, color = cs.primary, modifier = Modifier.fillMaxSize()) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Check, null, tint = cs.onPrimary, modifier = Modifier.fillMaxSize(0.55f)) }
            }
            Mark.Missed -> Surface(shape = CircleShape, color = cs.errorContainer, modifier = Modifier.fillMaxSize()) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Close, null, tint = cs.onErrorContainer, modifier = Modifier.fillMaxSize(0.5f)) }
            }
            Mark.Later -> Surface(shape = CircleShape, color = Color.Transparent, border = BorderStroke(2.dp, cs.primary), modifier = Modifier.fillMaxSize(0.7f)) {}
            Mark.Rest -> Icon(Icons.Outlined.Bedtime, null, tint = cs.outline, modifier = Modifier.fillMaxSize(0.5f))
            Mark.None -> Box(Modifier.size(4.dp).background(cs.outlineVariant, CircleShape))
            Mark.Blank -> Unit
            is Mark.Part -> ProgressRing(m.fraction, cs.primary, cs.outlineVariant, modifier = Modifier.fillMaxSize(0.8f), size = 28.dp, stroke = 3.dp)
            is Mark.Emoji -> Text(m.text, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
}

// ── Streak ──────────────────────────────────────────────────────────────────────

@Composable
private fun StreakCard(s: JournalUiState.Ready) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🔥", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when (s.streak.current) {
                        0 -> "Start a streak today"
                        1 -> "1 day in a row"
                        else -> "${s.streak.current} days in a row"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = if (s.streak.current > 0) AppTheme.colors.streak else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    "Any water or journal entry counts. Best so far: ${s.streak.best} ${if (s.streak.best == 1) "day" else "days"}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ── Progress photos ─────────────────────────────────────────────────────────────

@Composable
private fun GuidesCard(onOpen: () -> Unit) {
    SectionCard(title = "Health guides") {
        Text(
            "Short reads on protein, iron, sleep, strength, your waist and more, with sources. They work offline.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = onOpen, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
            Icon(Icons.Outlined.LocalLibrary, null)
            Text("  Browse guides")
        }
    }
}

@Composable
private fun PhotosCard(s: JournalUiState.Ready, actions: JournalActions) {
    val p = s.photos
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }
    SectionCard(title = "Progress photos") {
        val due = p.daysUntilDue
        Text(
            when {
                due == null -> "Front, side and back, every 2 weeks, in the same spot and light. They stay on this phone and are never uploaded."
                due <= 0 -> "A new set is due today."
                due == 1L -> "Next set due tomorrow."
                else -> "Next set due in $due days."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (due != null && due <= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (p.latest.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pose.entries.forEach { pose ->
                    val photo = p.latest.firstOrNull { it.pose == pose }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        PhotoThumb(photo, pose, Modifier.fillMaxWidth(), onClick = actions.openPhotos)
                        Text(
                            "${pose.label}${photo?.let { " · " + it.day.format(fmt) } ?: ""}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = actions.takePhotos, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) {
                Icon(Icons.Outlined.CameraAlt, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Take photos")
            }
            if (p.count > 0) {
                OutlinedButton(onClick = if (p.count >= 2) actions.compare else actions.openPhotos, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) {
                    Text(if (p.count >= 2) "Compare" else "View")
                }
            }
        }
    }
}

// ── Entries ─────────────────────────────────────────────────────────────────────

@Composable
private fun EntryCard(e: JournalEntry, onClick: () -> Unit) {
    val dayFmt = remember { DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()) }
    val timeFmt = remember { DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()) }
    val loggedDay = e.loggedAt.atZone(ZoneId.systemDefault())
    val display = LocalBodyDisplay.current
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                e.day.format(dayFmt) + if (loggedDay.toLocalDate() == e.day) " · ${loggedDay.format(timeFmt)}" else "",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val line = listOfNotNull(
                e.mood?.let { "Mood ${Moods[it - 1]}" },
                e.energy?.let { "Energy $it/5" },
                e.sleepHours?.let { "Sleep ${hours(it)} h" },
                e.weightKg?.let { if (display.showNumbers) display.units.weight(it) else "Weight logged" },
            ).joinToString("   ")
            if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.titleMedium)
            if (e.note.isNotBlank()) Text(e.note, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

internal fun kg(v: Double): String = "%.1f".format(v)
internal fun hours(v: Double): String = if (abs(v - v.roundToInt()) < 0.01) "${v.roundToInt()}" else "%.1f".format(v)
