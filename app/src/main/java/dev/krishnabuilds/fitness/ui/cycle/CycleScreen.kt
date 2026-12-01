package dev.krishnabuilds.fitness.ui.cycle

import dev.krishnabuilds.fitness.ui.components.WrapRow
import dev.krishnabuilds.fitness.ui.components.ButtonRow
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.krishnabuilds.fitness.domain.cycle.CycleNote
import dev.krishnabuilds.fitness.domain.cycle.Flow
import dev.krishnabuilds.fitness.domain.cycle.Symptom
import dev.krishnabuilds.fitness.ui.components.ChoiceChips
import dev.krishnabuilds.fitness.ui.components.EmptyState
import dev.krishnabuilds.fitness.ui.components.FieldLabel
import dev.krishnabuilds.fitness.ui.components.MultiChips
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.guides.GuideLinks
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** What the Cycle screen can ask for; defaults do nothing, for previews and tests. */
data class CycleActions(
    val back: () -> Unit = {},
    val shiftMonth: (Long) -> Unit = {},
    val set: (LocalDate, Flow, Set<Symptom>) -> Unit = { _, _, _ -> },
    val openGuide: (String) -> Unit = {},
    val logPeriod: (start: LocalDate, days: Int) -> Unit = { _, _ -> },
)

@Composable
fun CycleScreen(onBack: () -> Unit, onOpenGuide: (String) -> Unit = {}, viewModel: CycleViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CycleContent(state, CycleActions(back = onBack, shiftMonth = viewModel::shiftMonth, set = viewModel::set, openGuide = onOpenGuide, logPeriod = viewModel::logPeriod))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CycleContent(state: CycleUiState, actions: CycleActions) {
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var addingPast by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Cycle", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClick = actions.back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        when (state) {
            CycleUiState.Loading -> Box(Modifier.fillMaxSize())
            CycleUiState.Off -> EmptyState(
                "🌸", "Cycle tracking is off",
                "Turn it on in your profile (Injuries & health) to log periods and symptoms. It stays on this phone.",
                Modifier.padding(padding),
            )
            is CycleUiState.Ready -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { Summary(state, onLogToday = { editing = state.today.toEpochDay() }, onAddPast = { addingPast = true }, actions) }
                item { Calendar(state, actions, onDay = { editing = it.toEpochDay() }) }
                items(state.notes, key = { it.id }) { NoteCard(it, actions.openGuide) }
                if (state.status.cycleLengths.isNotEmpty()) item { History(state) }
                item {
                    Text(
                        "Phases and dates are estimates from your own logs. This isn't a contraception or fertility tool. " +
                            "Cycle logs stay on this phone and are never sent to Claude.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    val s = state as? CycleUiState.Ready
    if (s != null && addingPast) {
        PastPeriodSheet(
            today = s.today,
            defaultDays = s.status.avgPeriod,
            onSave = { start, days -> actions.logPeriod(start, days); addingPast = false },
            onDismiss = { addingPast = false },
        )
    }
    val day = editing?.let(LocalDate::ofEpochDay)
    if (s != null && day != null) {
        val log = s.logs[day]
        DaySheet(
            day = day,
            flow = log?.flow ?: Flow.NONE,
            symptoms = log?.symptoms ?: emptySet(),
            onSave = { f, sy -> actions.set(day, f, sy); editing = null },
            onDismiss = { editing = null },
        )
    }
}

private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())

@Composable
private fun Summary(s: CycleUiState.Ready, onLogToday: () -> Unit, onAddPast: () -> Unit, actions: CycleActions) {
    val st = s.status
    SectionCard(container = MaterialTheme.colorScheme.primaryContainer) {
        val on = MaterialTheme.colorScheme.onPrimaryContainer
        if (st.cycleDay == null) {
            Text("Log your next period to start", style = MaterialTheme.typography.headlineSmall, color = on)
            Text(
                "Add your last period or two with \"Add a past period\" (or tap days on the calendar), or tap the button when it starts. Predictions improve after two cycles.",
                style = MaterialTheme.typography.bodyLarge,
                color = on,
            )
        } else {
            Text("Day ${st.cycleDay}", style = MaterialTheme.typography.displaySmall, color = on)
            st.phase?.let { p ->
                Text("${p.label} (estimate)", style = MaterialTheme.typography.titleMedium, color = on)
                Text(p.blurb, style = MaterialTheme.typography.bodyLarge, color = on)
            }
            val next = st.nextStart
            if (next != null) {
                val inDays = ChronoUnit.DAYS.between(s.today, next)
                Text(
                    when {
                        st.daysLate > 0 -> "Next period was expected ${next.format(dayFmt)}, ${st.daysLate} ${if (st.daysLate == 1) "day" else "days"} ago."
                        inDays == 0L -> "Next period expected around today."
                        else -> "Next period around ${next.format(dayFmt)} (in $inDays ${if (inDays == 1L) "day" else "days"})."
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = on,
                )
            }
            Text(
                if (st.fromData) "Average cycle ${st.avgCycle} days, period ${st.avgPeriod} days, from your last ${minOf(st.cycleLengths.size, 6)} cycles."
                else "Using a 28-day cycle until two cycles are logged.",
                style = MaterialTheme.typography.labelLarge,
                color = on,
            )
        }
        ButtonRow(spacing = 8.dp) {
            if (!st.onPeriod) {
                Button(onClick = { actions.set(s.today, Flow.MEDIUM, s.logs[s.today]?.symptoms ?: emptySet()) }, modifier = Modifier.heightIn(min = TapTarget)) {
                    Text("Period started today")
                }
            }
            OutlinedButton(onClick = onLogToday, modifier = Modifier.heightIn(min = TapTarget)) { Text("Log today") }
        }
        androidx.compose.material3.TextButton(onClick = onAddPast, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Add a past period", color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

/** A past period in one go: the day it started and how many days it lasted. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PastPeriodSheet(today: LocalDate, defaultDays: Int, onSave: (LocalDate, Int) -> Unit, onDismiss: () -> Unit) {
    var start by rememberSaveable { mutableStateOf<Long?>(null) }
    var days by rememberSaveable { mutableStateOf(defaultDays.coerceIn(2, MAX_PERIOD_DAYS)) }
    var picking by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Add a past period", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Pick the day it started and how long it lasted. You can fine-tune flow and symptoms on any day afterwards.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FieldLabel("Started on")
            OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                Text(start?.let { LocalDate.ofEpochDay(it).format(dayFmt) } ?: "Choose a date")
            }
            FieldLabel("Lasted")
            dev.krishnabuilds.fitness.ui.components.Stepper(days, 1..MAX_PERIOD_DAYS, { days = it }, if (days == 1) "day" else "days")
            Button(
                onClick = { start?.let { onSave(LocalDate.ofEpochDay(it), days) } },
                enabled = start != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget),
            ) { Text("Save period") }
        }
    }
    if (picking) {
        val limit = today.atStartOfDay().toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
        val state = androidx.compose.material3.rememberDatePickerState(
            initialSelectedDateMillis = start?.let { LocalDate.ofEpochDay(it).atStartOfDay().toInstant(java.time.ZoneOffset.UTC).toEpochMilli() },
            selectableDates = object : androidx.compose.material3.SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= limit
            },
        )
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    state.selectedDateMillis?.let { start = java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate().toEpochDay() }
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) { androidx.compose.material3.DatePicker(state) }
    }
}

@Composable
private fun Calendar(s: CycleUiState.Ready, actions: CycleActions, onDay: (LocalDate) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val monthFmt = remember { DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()) }
    val first = s.month.atDay(1)
    val lead = first.dayOfWeek.value - 1 // Monday first
    val cells = (0 until lead).map { null } + (1..s.month.lengthOfMonth()).map { s.month.atDay(it) }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { actions.shiftMonth(-1) }, modifier = Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous month") }
            Text(s.month.atDay(1).format(monthFmt), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            IconButton(onClick = { actions.shiftMonth(1) }, enabled = s.month.isBefore(java.time.YearMonth.from(s.today)), modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next month")
            }
        }
        Row {
            DayOfWeek.entries.forEach {
                Text(
                    it.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
            }
        }
        cells.chunked(7).forEach { week ->
            Row {
                (0 until 7).forEach { i ->
                    val d = week.getOrNull(i)
                    Box(Modifier.weight(1f).padding(2.dp).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        if (d != null) DayCell(s, d, onDay)
                    }
                }
            }
        }
        WrapRow(spacing = 16.dp) {
            Legend(filled = true, "Period")
            Legend(filled = false, "Predicted")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).background(cs.tertiary, CircleShape))
                Spacer(Modifier.width(6.dp))
                Text("Symptoms", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Legend(filled: Boolean, label: String) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(14.dp).then(if (filled) Modifier.background(cs.primary, CircleShape) else Modifier.border(2.dp, cs.primary, CircleShape)))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun DayCell(s: CycleUiState.Ready, d: LocalDate, onDay: (LocalDate) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val log = s.logs[d]
    val period = log?.flow?.isPeriod == true
    val spotting = log?.flow == Flow.SPOTTING
    val predicted = d in s.predicted
    val future = d.isAfter(s.today)
    val description = buildString {
        append(d.format(dayFmt))
        if (log != null && log.flow != Flow.NONE) append(", ${log.flow.label.lowercase()} flow")
        if (!log?.symptoms.isNullOrEmpty()) append(", ${log!!.symptoms.joinToString { it.label.lowercase() }}")
        if (predicted) append(", predicted period")
        if (d == s.today) append(", today")
    }
    Box(
        Modifier.fillMaxSize()
            .then(if (!future) Modifier.clickable { onDay(d) } else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.fillMaxSize(0.86f).then(
                when {
                    period -> Modifier.background(cs.primary, CircleShape)
                    spotting -> Modifier.background(cs.primaryContainer, CircleShape)
                    predicted -> Modifier.border(2.dp, cs.primary, CircleShape)
                    d == s.today -> Modifier.border(BorderStroke(1.5.dp, cs.onSurface), CircleShape)
                    else -> Modifier
                },
            ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "${d.dayOfMonth}",
                style = MaterialTheme.typography.labelLarge,
                color = when {
                    period -> cs.onPrimary
                    future -> cs.onSurfaceVariant
                    else -> cs.onSurface
                },
            )
        }
        if (!log?.symptoms.isNullOrEmpty()) {
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 1.dp).size(5.dp).background(cs.tertiary, CircleShape))
        }
    }
}

@Composable
private fun NoteCard(n: CycleNote, openGuide: (String) -> Unit) {
    val tint = if (n.check) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (n.check) Icons.Outlined.LocalHospital else Icons.Outlined.Info, null, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (n.check) "Worth a check with your GP" else "Good to know", style = MaterialTheme.typography.labelLarge, color = tint)
        }
        Text(n.title, style = MaterialTheme.typography.titleMedium)
        Text(n.body, style = MaterialTheme.typography.bodyMedium)
        GuideLinks.forCycleNote[n.id]?.let { g -> androidx.compose.material3.TextButton(onClick = { openGuide(g) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Read the guide") } }
    }
}

@Composable
private fun History(s: CycleUiState.Ready) {
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }
    val periods = s.status.periods
    SectionCard(title = "Recent cycles") {
        periods.zipWithNext().takeLast(6).reversed().forEach { (a, b) ->
            val len = ChronoUnit.DAYS.between(a.start, b.start)
            Row {
                Text("From ${a.start.format(fmt)}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(end = 12.dp))
                Text("$len days · period ${a.days}", style = MaterialTheme.typography.bodyLarge, color = if (len < 21 || len > 35) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DaySheet(day: LocalDate, flow: Flow, symptoms: Set<Symptom>, onSave: (Flow, Set<Symptom>) -> Unit, onDismiss: () -> Unit) {
    var f by remember(day) { mutableStateOf(flow) }
    var sy by remember(day) { mutableStateOf(symptoms) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(day.format(dayFmt), style = MaterialTheme.typography.headlineSmall)
            FieldLabel("Bleeding", hint = "Spotting is noted but doesn't start a period")
            ChoiceChips(Flow.entries, f, { it.label }, { f = it })
            FieldLabel("How you feel")
            MultiChips(Symptom.entries, sy, { "${it.emoji} ${it.label}" }, { s -> sy = if (s in sy) sy - s else sy + s })
            Button(onClick = { onSave(f, sy) }, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                Text(if (f == Flow.NONE && sy.isEmpty()) "Clear this day" else "Save")
            }
        }
    }
}
