package dev.krishnabuilds.fitness.ui.body

import dev.krishnabuilds.fitness.ui.components.keepUnits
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.krishnabuilds.fitness.data.db.BodyMeasurement
import dev.krishnabuilds.fitness.data.db.Measure
import dev.krishnabuilds.fitness.domain.health.Insight
import dev.krishnabuilds.fitness.domain.health.InsightKind
import dev.krishnabuilds.fitness.domain.health.Level
import dev.krishnabuilds.fitness.ui.components.ChoiceChips
import dev.krishnabuilds.fitness.ui.components.EmptyState
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.journal.TrendChart
import dev.krishnabuilds.fitness.ui.guides.GuideLinks
import androidx.compose.material3.TextButton
import dev.krishnabuilds.fitness.ui.theme.AppTheme
import dev.krishnabuilds.fitness.ui.journal.axisNumber
import dev.krishnabuilds.fitness.ui.journal.signedAxis
import dev.krishnabuilds.fitness.ui.journal.ChartPoint
import dev.krishnabuilds.fitness.domain.units.BodyUnits
import dev.krishnabuilds.fitness.ui.components.BodyDisplay
import dev.krishnabuilds.fitness.ui.components.LocalBodyDisplay
import dev.krishnabuilds.fitness.ui.components.NumbersToggle
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the Body screen can ask for; defaults do nothing, for previews and tests. */
data class BodyActions(
    val back: () -> Unit = {},
    val select: (Measure) -> Unit = {},
    val log: () -> Unit = {},
    val edit: (BodyMeasurement) -> Unit = {},
    val openGuide: (String) -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BodyScreen(onBack: () -> Unit, onOpenGuide: (String) -> Unit = {}, viewModel: BodyViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<BodyMeasurement?>(null) }
    val s = state
    BodyContent(
        s,
        BodyActions(
            back = onBack,
            select = viewModel::select,
            log = {
                (s as? BodyUiState.Ready)?.let { r ->
                    editing = r.entries.firstOrNull { it.day == r.today } ?: BodyMeasurement(profileId = r.profile.id, day = r.today, loggedAt = Instant.EPOCH)
                }
            },
            edit = { editing = it },
            openGuide = onOpenGuide,
        ),
    )
    val e = editing
    if (e != null && s is BodyUiState.Ready) {
        MeasurementSheet(
            entry = e,
            today = s.today,
            last = s.latest,
            onSave = { viewModel.save(it); editing = null },
            onDelete = { viewModel.delete(it); editing = null },
            onDismiss = { editing = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BodyContent(state: BodyUiState, actions: BodyActions) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Body", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClick = actions.back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        when (state) {
            BodyUiState.Loading -> Box(Modifier.fillMaxSize())
            BodyUiState.NoProfile -> EmptyState("📏", "Your body", "Add a profile first.", Modifier.padding(padding))
            is BodyUiState.Ready -> Ready(state, actions, PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 16.dp))
        }
    }
}

@Composable
private fun Ready(s: BodyUiState.Ready, actions: BodyActions, padding: PaddingValues) {
    val display = LocalBodyDisplay.current
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Summary(s) }
        item { LogRow(s, actions) }
        if (s.series.isNotEmpty()) item { Trends(s, actions) }
        item { Text("For you", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp)) }
        items(s.report.insights, key = { it.id }) { InsightCard(it, actions.openGuide) }
        if (s.entries.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Text("Logged", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    NumbersToggle()
                }
            }
            items(s.entries, key = { it.id }) { e ->
                Surface(
                    onClick = { actions.edit(e) },
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(e.day.format(fmt), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            Measure.entries.mapNotNull { m ->
                                m.of(e)?.let { if (display.showNumbers) "${m.label} ${display.value(m, it)}" else m.label }
                            }.joinToString(" · "),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        }
        item {
            Text(
                "General health information from public guidance, not medical advice. Ethnicity, measurements and these notes stay on this phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun Summary(s: BodyUiState.Ready) {
    val r = s.report
    val u = LocalBodyDisplay.current.units
    SectionCard {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("BMI", num(r.bmi.bmi), r.bmi.category.label, r.bmi.category.level, Modifier.weight(1f))
            Tile(
                "Waist ÷ height",
                r.waistToHeight?.let { "%.2f".format(it.value) } ?: "–",
                r.waistToHeight?.level?.label ?: "Log your waist",
                r.waistToHeight?.level,
                Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(
                "Waist ÷ hips",
                r.waistToHip?.let { "%.2f".format(it.value) } ?: "–",
                r.waistToHip?.level?.label ?: "Log waist and hips",
                r.waistToHip?.level,
                Modifier.weight(1f),
            )
            val logged = s.latest[Measure.BODY_FAT]?.second
            Tile(
                "Body fat",
                (logged ?: r.bodyFatEstimate)?.let { "${num(it)} %" } ?: "–",
                when {
                    logged != null -> "Logged"
                    r.bodyFatEstimate != null -> "Estimate from tape"
                    else -> if (s.profile.sex == dev.krishnabuilds.fitness.domain.profile.Sex.FEMALE) "Log neck, waist, hips" else "Log neck and waist"
                },
                null,
                Modifier.weight(1f),
            )
        }
        Text(
            "Healthy weight for ${u.height(s.profile.heightCm)}: ${u.weightOf(r.bmi.healthyKg.start.toDouble()).roundToInt()}–${u.weightOf(r.bmi.healthyKg.endInclusive.toDouble()).roundToInt()} ${u.weight.label}" +
                (if (r.bmi.lowerBands) ", using the bands for your background." else ".") +
                " Keep your waist under ${u.length(r.waistTargetCm.toDouble())}.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (s.profile.ethnicity == null) {
            Text(
                "Add your ethnicity in your profile: for some backgrounds, risk starts at a lower BMI and waist.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun Tile(label: String, value: String, caption: String, level: Level?, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val container = when (level) {
        Level.HIGH -> cs.errorContainer
        Level.INCREASED -> AppTheme.colors.cautionContainer
        else -> cs.surfaceVariant
    }
    val onContainer = when (level) {
        Level.HIGH -> cs.onErrorContainer
        Level.INCREASED -> AppTheme.colors.onCautionContainer
        else -> cs.onSurfaceVariant
    }
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = container) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = onContainer)
            Text(value, style = MaterialTheme.typography.headlineSmall, color = if (level == null || level == Level.HEALTHY) cs.onSurface else onContainer)
            Text(caption, style = MaterialTheme.typography.labelSmall, color = onContainer)
        }
    }
}

@Composable
private fun LogRow(s: BodyUiState.Ready, actions: BodyActions) {
    TextWithAction(action = {
        Button(onClick = actions.log, modifier = Modifier.heightIn(min = TapTarget)) {
            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Measure")
        }
    }) {
        val due = s.daysUntilDue
        Text(
            when {
                due == null -> "Measure every 2 weeks, in the morning, before eating."
                due <= 0 -> "New measurements are due."
                due == 1L -> "Next measurements due tomorrow."
                else -> "Next measurements due in $due days."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (due != null && due <= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InsightCard(i: Insight, openGuide: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val (icon, tag, tint) = when (i.kind) {
        InsightKind.CHECK -> Triple(Icons.Outlined.LocalHospital, "Worth a check with your GP", cs.error)
        InsightKind.SUGGESTION -> Triple(Icons.Outlined.Lightbulb, "Suggestion", cs.primary)
        InsightKind.INFO -> Triple(Icons.Outlined.Info, "Good to know", cs.onSurfaceVariant)
    }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(tag, style = MaterialTheme.typography.labelLarge, color = tint)
        }
        Text(i.title, style = MaterialTheme.typography.titleMedium)
        Text(i.body, style = MaterialTheme.typography.bodyMedium)
        Text("Source: ${i.source}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        GuideLinks.forInsight[i.id]?.let { g -> TextButton(onClick = { openGuide(g) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Read the guide") } }
    }
}

@Composable
private fun Trends(s: BodyUiState.Ready, actions: BodyActions) {
    val fmt = remember { DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()) }
    val shortFmt = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }
    val display = LocalBodyDisplay.current
    val series = s.series.firstOrNull { it.measure == s.selected } ?: return
    val m = series.measure
    val since = series.points.first().day
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Trends", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            NumbersToggle()
        }
        ChoiceChips(s.series.map { it.measure }, s.selected, { it.label }, actions.select)
        val c = series.change
        val arrow = c?.let { if (abs(it) < 0.05) "→" else if (it < 0) "↓" else "↑" }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                when {
                    display.showNumbers -> display.value(m, series.latest)
                    c != null -> "$arrow ${display.change(m, c)}"
                    else -> "Logged"
                },
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                when {
                    c == null -> "First reading ${since.format(shortFmt)}"
                    display.showNumbers -> "$arrow ${display.change(m, c)} since ${since.format(fmt)}"
                    else -> "${gainedOrLost(c, m)} since ${since.format(fmt)}"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (series.points.size >= 2) {
            // Hidden numbers: the chart shows the change since the first reading.
            val base = if (display.showNumbers) 0.0 else series.points.first().value
            TrendChart(
                line = series.points.map { ChartPoint(it.day, display.shown(m, it.value - base)) },
                from = since,
                to = s.today,
                color = MaterialTheme.colorScheme.primary,
                format = if (display.showNumbers) ::axisNumber else ::signedAxis,
                describe = { idx ->
                    series.points[idx].let {
                        if (display.showNumbers) "${it.day.format(fmt)} · ${display.value(m, it.value)}"
                        else "${it.day.format(fmt)} · ${display.change(m, it.value - base)} since ${since.format(shortFmt)}"
                    }
                },
                summary = if (display.showNumbers) "${m.label}: ${display.value(m, series.latest)} now"
                else "${m.label}: ${c?.let { display.change(m, it) } ?: "no change yet"} since ${since.format(shortFmt)}",
                height = 160.dp,
            )
        } else {
            Text("One more reading and a chart appears here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "Lost", "Gained" or "Steady"; for body fat, "Down" and "Up" read better. */
private fun gainedOrLost(change: Double, m: Measure): String = when {
    abs(change) < 0.05 -> "Steady"
    m == Measure.BODY_FAT -> if (change < 0) "Down" else "Up"
    change < 0 -> "Lost"
    else -> "Gained"
}

/** A measure in the chosen units: tape in cm or in, body fat in %. */
internal fun BodyDisplay.shown(m: Measure, v: Double): Double = if (m.isTape) units.lengthOf(v) else v
internal fun BodyDisplay.value(m: Measure, v: Double): String = if (m.isTape) units.length(v) else "${num(v)} ${m.unit}"
internal fun BodyDisplay.change(m: Measure, v: Double): String = (if (m.isTape) units.lengthChange(v) else "${BodyUnits.signed(v, trimmed = true)} ${m.unit}").keepUnits()

internal fun num(v: Double): String = if (abs(v - Math.round(v)) < 0.05) "${Math.round(v)}" else "%.1f".format(v)
