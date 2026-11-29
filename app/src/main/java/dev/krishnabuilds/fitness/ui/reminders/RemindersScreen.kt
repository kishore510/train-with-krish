package dev.krishnabuilds.fitness.ui.reminders

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.krishnabuilds.fitness.domain.reminders.QuietHours
import dev.krishnabuilds.fitness.domain.reminders.ReminderConfig
import dev.krishnabuilds.fitness.domain.reminders.ReminderTimes
import dev.krishnabuilds.fitness.domain.reminders.ReminderType
import dev.krishnabuilds.fitness.domain.reminders.WeekDays
import dev.krishnabuilds.fitness.domain.reminders.minuteOfDay
import dev.krishnabuilds.fitness.ui.components.ChoiceChips
import dev.krishnabuilds.fitness.ui.components.EmptyState
import dev.krishnabuilds.fitness.ui.components.MultiChips
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** What the screen can ask for. Defaults do nothing, for previews and render tests. */
data class RemindersActions(
    val save: (ReminderConfig) -> Unit = {},
    val setQuiet: (QuietHours) -> Unit = {},
    val allowNotifications: () -> Unit = {},
    val allowExactAlarms: () -> Unit = {},
    val openBatteryGuide: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersScreen(onBack: () -> Unit, onOpenBatteryGuide: () -> Unit, viewModel: RemindersViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.refreshStatus()
        onPauseOrDispose { }
    }
    // The first tap asks; once Android stops showing the dialog, open the app's notification settings.
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.refreshStatus() }
    val actions = RemindersActions(
        save = { cfg ->
            viewModel.save(cfg)
            if (cfg.enabled && state.let { it is RemindersUiState.Ready && !it.status.notificationsAllowed } && !askedOnce) {
                askedOnce = true
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        },
        setQuiet = viewModel::setQuietHours,
        allowNotifications = {
            if (!askedOnce) {
                askedOnce = true
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                context.startSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
        },
        allowExactAlarms = {
            context.startSettings(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
        },
        openBatteryGuide = onOpenBatteryGuide,
    )
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Reminders", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            when (val s = state) {
                RemindersUiState.Loading -> Unit
                RemindersUiState.NoProfile -> EmptyState("🔔", "No profile yet", "Add a profile first, then set its reminders here.")
                is RemindersUiState.Ready -> RemindersContent(s, actions)
            }
        }
    }
}

/** Opens a settings screen; some phones lack the exact one, so fall back to the app's details. */
internal fun Context.startSettings(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure {
        runCatching {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

@Composable
fun RemindersContent(state: RemindersUiState.Ready, actions: RemindersActions) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(
                "For ${state.profile.name}. Reminders skip themselves when they're not needed: water if you drank in the last 45 minutes " +
                    "or hit your target, a meal once it's ticked eaten, a workout on rest days or once done, the journal once you've written.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.anyOn) {
            if (!state.status.notificationsAllowed) {
                item {
                    Banner(Icons.Outlined.NotificationsOff, "Notifications are off", "Android won't show any reminder until you allow notifications.", "Allow", actions.allowNotifications)
                }
            }
            if (!state.status.exactAlarmsAllowed) {
                item {
                    Banner(Icons.Outlined.Schedule, "Reminders may be a few minutes late", "Allow alarms & reminders so they ring on the minute.", "Allow", actions.allowExactAlarms)
                }
            }
            if (!state.status.batteryUnrestricted) {
                item {
                    Banner(Icons.Outlined.BatteryAlert, "Battery saving can hold reminders back", "Some phones delay or drop them. Two minutes to fix.", "How to fix", actions.openBatteryGuide)
                }
            }
        }
        item { WaterCard(state.row(ReminderType.WATER), state.quiet, state.now, actions.save) }
        item { MealCard(state, actions.save) }
        item { FixedTimeCard(state.row(ReminderType.WORKOUT), "Workout", "On training days only, at:", state.quiet, state.now, actions.save) }
        item { FixedTimeCard(state.row(ReminderType.JOURNAL), "Journal", "Each evening, with one-tap mood buttons, at:", state.quiet, state.now, actions.save) }
        item { FixedTimeCard(state.row(ReminderType.WEEKLY_REVIEW), "Weekly review", "How the week went and next week's focus, at:", state.quiet, state.now, actions.save) }
        item { QuietCard(state.quiet, actions.setQuiet) }
        item {
            OutlinedButton(onClick = actions.openBatteryGuide, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                Icon(Icons.Outlined.BatteryAlert, null)
                Text("  Reminders not arriving?")
            }
        }
    }
}

@Composable
private fun Banner(icon: ImageVector, title: String, body: String, button: String, onClick: () -> Unit) {
    SectionCard(container = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
        }
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
        FilledTonalButton(onClick = onClick, modifier = Modifier.heightIn(min = TapTarget)) { Text(button) }
    }
}

@Composable
private fun ReminderHeader(title: String, row: ReminderRow, now: LocalDateTime, onToggle: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = TapTarget), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(
                when {
                    !row.config.enabled -> "Off"
                    row.next == null -> "On · nothing coming up in the next week"
                    else -> "Next: ${describe(row.next, now)}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (row.config.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = row.config.enabled, onCheckedChange = onToggle)
    }
}

@Composable
private fun WaterCard(row: ReminderRow, quiet: QuietHours, now: LocalDateTime, save: (ReminderConfig) -> Unit) {
    val cfg = row.config
    SectionCard {
        ReminderHeader("Water", row, now) { save(cfg.copy(enabled = it)) }
        if (cfg.enabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("From", style = MaterialTheme.typography.bodyLarge)
                TimeButton(cfg.at) { save(cfg.copy(atMinute = it.minuteOfDay())) }
                Text("to", style = MaterialTheme.typography.bodyLarge)
                TimeButton(cfg.until) { save(cfg.copy(untilMinute = it.minuteOfDay())) }
            }
            Text("Every", style = MaterialTheme.typography.titleMedium)
            ChoiceChips(ReminderConfig.WATER_INTERVALS, cfg.everyMinutes, { everyLabel(it) }, { save(cfg.copy(everyMinutes = it)) })
            DaysRow(cfg, save)
            val inQuiet = ReminderTimes.waterSlots(cfg).count { quiet.contains(it) }
            if (inQuiet > 0) QuietNote("$inQuiet of these fall in quiet hours and are skipped.")
        }
    }
}

@Composable
private fun MealCard(state: RemindersUiState.Ready, save: (ReminderConfig) -> Unit) {
    val row = state.row(ReminderType.MEAL)
    val cfg = row.config
    SectionCard {
        ReminderHeader("Meals", row, state.now) { save(cfg.copy(enabled = it)) }
        if (cfg.enabled) {
            Text("Remind me", style = MaterialTheme.typography.titleMedium)
            ChoiceChips(ReminderConfig.MEAL_LEADS, cfg.leadMinutes, { if (it == 0) "At meal time" else "$it min before" }, { save(cfg.copy(leadMinutes = it)) })
            if (state.mealTimes.isNotEmpty()) {
                Text(
                    "Today: " + state.mealTimes.joinToString(" · ") { "${it.label} ${it.at.format(HM)}" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Times follow your plan: a nutritionist's sections keep their own times; otherwise the usual times for your number of meals.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DaysRow(cfg, save)
            val inQuiet = state.mealTimes.count { state.quiet.contains(it.at.minusMinutes(cfg.leadMinutes.toLong())) }
            if (inQuiet > 0) QuietNote("$inQuiet of today's meals fall in quiet hours and won't ring.")
        }
    }
}

@Composable
private fun FixedTimeCard(row: ReminderRow, title: String, hint: String, quiet: QuietHours, now: LocalDateTime, save: (ReminderConfig) -> Unit) {
    val cfg = row.config
    SectionCard {
        ReminderHeader(title, row, now) { save(cfg.copy(enabled = it)) }
        if (cfg.enabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(hint, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                TimeButton(cfg.at) { save(cfg.copy(atMinute = it.minuteOfDay())) }
            }
            DaysRow(cfg, save)
            if (quiet.contains(cfg.at)) QuietNote("That's inside quiet hours, so it won't ring. Pick another time or change quiet hours.")
        }
    }
}

@Composable
private fun QuietCard(quiet: QuietHours, setQuiet: (QuietHours) -> Unit) {
    SectionCard {
        Row(Modifier.fillMaxWidth().heightIn(min = TapTarget), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Quiet hours", style = MaterialTheme.typography.titleLarge)
                Text("No reminders in this window, for both profiles on this phone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = quiet.enabled, onCheckedChange = { setQuiet(quiet.copy(enabled = it)) })
        }
        if (quiet.enabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("From", style = MaterialTheme.typography.bodyLarge)
                TimeButton(quiet.start) { setQuiet(quiet.copy(start = it)) }
                Text("to", style = MaterialTheme.typography.bodyLarge)
                TimeButton(quiet.end) { setQuiet(quiet.copy(end = it)) }
            }
        }
    }
}

@Composable
private fun DaysRow(cfg: ReminderConfig, save: (ReminderConfig) -> Unit) {
    val selected = DayOfWeek.entries.filter { WeekDays.has(cfg.days, it) }.toSet()
    MultiChips(
        options = DayOfWeek.entries,
        selected = selected,
        label = { it.getDisplayName(TextStyle.SHORT, Locale.UK) },
        onToggle = { save(cfg.copy(days = WeekDays.toggle(cfg.days, it))) },
    )
    if (selected.isEmpty()) QuietNote("No days picked, so this won't ring.")
}

@Composable
private fun QuietNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeButton(time: LocalTime, onPick: (LocalTime) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(time.format(HM), style = MaterialTheme.typography.titleMedium) }
    if (open) {
        val picker = rememberTimePickerState(initialHour = time.hour, initialMinute = time.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    open = false
                    onPick(LocalTime.of(picker.hour, picker.minute))
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
            text = { TimePicker(state = picker) },
        )
    }
}

private val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private fun everyLabel(minutes: Int): String = when {
    minutes % 60 == 0 -> "${minutes / 60} h"
    minutes > 60 -> "${minutes / 60} h ${minutes % 60}"
    else -> "$minutes min"
}

/** "today 13:50", "tomorrow 09:00" or "Thu 18:00". */
internal fun describe(at: LocalDateTime, now: LocalDateTime): String {
    val days = java.time.temporal.ChronoUnit.DAYS.between(now.toLocalDate(), at.toLocalDate())
    val day = when (days) {
        0L -> "today"
        1L -> "tomorrow"
        else -> at.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.UK)
    }
    return "$day ${at.format(HM)}"
}
