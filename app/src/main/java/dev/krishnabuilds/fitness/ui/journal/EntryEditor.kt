package dev.krishnabuilds.fitness.ui.journal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.krishnabuilds.fitness.data.db.JournalEntry
import dev.krishnabuilds.fitness.ui.components.Moods
import dev.krishnabuilds.fitness.ui.components.ScalePill
import dev.krishnabuilds.fitness.ui.components.TapTarget
import java.time.Instant
import dev.krishnabuilds.fitness.domain.units.BodyUnits
import dev.krishnabuilds.fitness.domain.units.WeightUnit
import dev.krishnabuilds.fitness.ui.components.LocalBodyDisplay
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Weights outside this range are typos, not readings. */
internal val WEIGHT_RANGE_KG = 25.0..300.0

/**
 * Parses "72,4" or "72.4" typed in [units], to kg; null when empty or out of range.
 * Pounds keep two decimals of kg, so a reading shows back as the same pounds.
 */
internal fun parseWeight(text: String, units: BodyUnits = BodyUnits()): Double? {
    val typed = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
    val kg = units.kgOf(typed)
    if (kg !in WEIGHT_RANGE_KG) return null
    return if (units.weight == WeightUnit.LB) Math.round(kg * 100) / 100.0 else Math.round(kg * 10) / 10.0
}

/** A whole journal entry: day, mood, energy, sleep, weight and a note. New when id is 0. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryEditorSheet(
    entry: JournalEntry,
    today: LocalDate,
    focusWeight: Boolean,
    lastWeightKg: Double?,
    onSave: (JournalEntry) -> Unit,
    onDelete: (JournalEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val isNew = entry.id == 0L
    var day by rememberSaveable { mutableStateOf(entry.day.toEpochDay()) }
    var mood by rememberSaveable { mutableStateOf(entry.mood) }
    var energy by rememberSaveable { mutableStateOf(entry.energy) }
    var sleep by rememberSaveable { mutableStateOf(entry.sleepHours) }
    val display = LocalBodyDisplay.current
    val units = display.units
    var weightText by rememberSaveable { mutableStateOf(entry.weightKg?.let { BodyUnits.one(units.weightOf(it)) } ?: "") }
    var note by rememberSaveable { mutableStateOf(entry.note) }
    var pickDate by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val weightFocus = remember { FocusRequester() }
    val weight = parseWeight(weightText, units)
    val weightInvalid = weightText.isNotBlank() && weight == null
    val hasAnything = mood != null || energy != null || sleep != null || weight != null || note.isNotBlank()
    val fmt = remember { DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (isNew) "New entry" else "Edit entry", style = MaterialTheme.typography.headlineSmall)

            val chosen = LocalDate.ofEpochDay(day)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(today to "Today", today.minusDays(1) to "Yesterday").forEach { (d, label) ->
                    FilterChip(selected = chosen == d, onClick = { day = d.toEpochDay() }, label = { Text(label) }, modifier = Modifier.heightIn(min = 44.dp))
                }
                val other = chosen != today && chosen != today.minusDays(1)
                FilterChip(selected = other, onClick = { pickDate = true }, label = { Text(if (other) chosen.format(fmt) else "Other day…") }, modifier = Modifier.heightIn(min = 44.dp))
            }

            Text("Weight", style = MaterialTheme.typography.labelLarge)
            OutlinedTextField(
                value = weightText,
                onValueChange = { weightText = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(6) },
                placeholder = { Text(lastWeightKg?.takeIf { display.showNumbers }?.let { "Last: ${BodyUnits.one(units.weightOf(it))}" } ?: if (units.weight == WeightUnit.LB) "e.g. 159.6" else "e.g. 72.4") },
                suffix = { Text(units.weight.label) },
                isError = weightInvalid,
                supportingText = if (weightInvalid) ({ Text("Between ${units.weightOf(WEIGHT_RANGE_KG.start).toInt()} and ${units.weightOf(WEIGHT_RANGE_KG.endInclusive).toInt()} ${units.weight.label}") }) else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth().focusRequester(weightFocus),
                shape = MaterialTheme.shapes.medium,
            )

            Text("Mood", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Moods.forEachIndexed { i, emoji ->
                    ScalePill(emoji, mood == i + 1) { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); mood = if (mood == i + 1) null else i + 1 }
                }
            }
            Text("Energy", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                (1..5).forEach { level ->
                    ScalePill("$level", energy == level) { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); energy = if (energy == level) null else level }
                }
            }

            Text("Sleep last night", style = MaterialTheme.typography.labelLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(
                    onClick = { sleep = ((sleep ?: DEFAULT_SLEEP + SLEEP_STEP) - SLEEP_STEP).coerceAtLeast(0.0) },
                    modifier = Modifier.size(48.dp),
                ) { Icon(Icons.Outlined.Remove, contentDescription = "Less sleep") }
                Text(sleep?.let { "${hours(it)} h" } ?: "Not logged", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.width(120.dp))
                FilledTonalIconButton(
                    onClick = { sleep = ((sleep ?: DEFAULT_SLEEP - SLEEP_STEP) + SLEEP_STEP).coerceAtMost(MAX_SLEEP) },
                    modifier = Modifier.size(48.dp),
                ) { Icon(Icons.Outlined.Add, contentDescription = "More sleep") }
                if (sleep != null) TextButton(onClick = { sleep = null }) { Text("Clear") }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Note") },
                placeholder = { Text("How did today go?") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = MaterialTheme.shapes.medium,
            )

            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onSave(entry.copy(day = LocalDate.ofEpochDay(day), mood = mood, energy = energy, sleepHours = sleep, weightKg = weight, note = note.trim()))
                },
                enabled = hasAnything && !weightInvalid,
                modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget),
            ) { Text("Save", style = MaterialTheme.typography.titleMedium) }
            if (!isNew) {
                TextButton(onClick = { onDelete(entry) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Delete entry", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    LaunchedEffect(Unit) { if (focusWeight) runCatching { weightFocus.requestFocus() } }

    if (pickDate) {
        val limit = today.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = LocalDate.ofEpochDay(day).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= limit
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { day = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay() }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

private const val DEFAULT_SLEEP = 7.0
private const val SLEEP_STEP = 0.5
private const val MAX_SLEEP = 16.0
