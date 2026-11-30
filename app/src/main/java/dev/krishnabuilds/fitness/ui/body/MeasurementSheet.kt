package dev.krishnabuilds.fitness.ui.body

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.krishnabuilds.fitness.data.db.BodyMeasurement
import dev.krishnabuilds.fitness.data.db.Measure
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.domain.units.BodyUnits
import dev.krishnabuilds.fitness.domain.units.LengthUnit
import dev.krishnabuilds.fitness.ui.components.LocalBodyDisplay
import java.time.LocalDate

/**
 * Parses "81,5" or "81.5" typed in [units], to cm (body fat stays %); null when empty
 * or outside [Measure.range]. Inches keep two decimals of cm, so they show back the same.
 */
internal fun parseMeasure(text: String, m: Measure, units: BodyUnits = BodyUnits()): Double? {
    val typed = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
    val inches = m.isTape && units.length == LengthUnit.IN
    val v = if (m.isTape) units.cmOf(typed) else typed
    if (v !in m.range) return null
    return if (inches) Math.round(v * 100) / 100.0 else Math.round(v * 10) / 10.0
}

/** The value as typed in the sheet: tape in the chosen length unit. */
internal fun shownMeasure(v: Double, m: Measure, units: BodyUnits): Double = if (m.isTape) units.lengthOf(v) else v

internal fun unitOf(m: Measure, units: BodyUnits): String = if (m.isTape) units.length.label else m.unit

/** Every measurement for one day. Fields left empty aren't saved. New when id is 0. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeasurementSheet(
    entry: BodyMeasurement,
    today: LocalDate,
    last: Map<Measure, Pair<LocalDate, Double>>,
    onSave: (BodyMeasurement) -> Unit,
    onDelete: (BodyMeasurement) -> Unit,
    onDismiss: () -> Unit,
) {
    val isNew = entry.id == 0L
    var day by rememberSaveable { mutableStateOf(entry.day.toEpochDay()) }
    var showHow by rememberSaveable { mutableStateOf(isNew && last.isEmpty()) }
    val display = LocalBodyDisplay.current
    val units = display.units
    val text = remember { mutableStateMapOf<Measure, String>().apply { Measure.entries.forEach { m -> m.of(entry)?.let { put(m, num(shownMeasure(it, m, units))) } } } }
    val invalid = Measure.entries.filter { m -> text[m].orEmpty().isNotBlank() && parseMeasure(text[m]!!, m, units) == null }
    val result = Measure.entries.fold(entry.copy(day = LocalDate.ofEpochDay(day))) { acc, m -> m.set(acc, text[m]?.let { parseMeasure(it, m, units) }) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (isNew) "Measurements" else "Edit measurements", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Fill in any you like: the waist matters most. Use a soft tape, snug but not pressing in, in the morning before eating.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val chosen = LocalDate.ofEpochDay(day)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(today to "Today", today.minusDays(1) to "Yesterday").forEach { (d, label) ->
                    FilterChip(selected = chosen == d, onClick = { day = d.toEpochDay() }, label = { Text(label) }, modifier = Modifier.heightIn(min = 44.dp))
                }
                if (chosen != today && chosen != today.minusDays(1)) {
                    FilterChip(selected = true, onClick = {}, label = { Text(chosen.toString()) }, modifier = Modifier.heightIn(min = 44.dp))
                }
            }
            TextButton(onClick = { showHow = !showHow }) { Text(if (showHow) "Hide how to measure" else "How to measure") }
            Measure.entries.forEach { m ->
                val bad = m in invalid
                OutlinedTextField(
                    value = text[m].orEmpty(),
                    onValueChange = { v -> text[m] = v.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(5) },
                    label = { Text(m.label) },
                    placeholder = { last[m]?.takeIf { display.showNumbers }?.let { (_, v) -> Text("Last: ${num(shownMeasure(v, m, units))}") } },
                    suffix = { Text(unitOf(m, units)) },
                    isError = bad,
                    supportingText = when {
                        bad -> ({ Text("Between ${num(shownMeasure(m.range.start, m, units))} and ${num(shownMeasure(m.range.endInclusive, m, units))} ${unitOf(m, units)}") })
                        showHow -> ({ Text(m.how) })
                        else -> null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Button(
                onClick = { onSave(result) },
                enabled = invalid.isEmpty() && (!result.isEmpty || !isNew),
                modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget),
            ) { Text("Save") }
            if (!isNew) {
                TextButton(onClick = { onDelete(entry) }, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                    Text("Delete this day", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
