package dev.krishnabuilds.fitness.ui.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import java.util.Locale
import dev.krishnabuilds.fitness.domain.units.BodyUnits
import dev.krishnabuilds.fitness.domain.units.HeightUnit
import dev.krishnabuilds.fitness.domain.units.WeightUnit
import dev.krishnabuilds.fitness.ui.components.LocalBodyDisplay
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.krishnabuilds.fitness.domain.diet.Allergen
import dev.krishnabuilds.fitness.domain.diet.Cuisine
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.diet.DietType
import dev.krishnabuilds.fitness.domain.diet.SelectableExclusions
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.BodyArea
import dev.krishnabuilds.fitness.domain.profile.Equipment
import dev.krishnabuilds.fitness.domain.profile.Ethnicity
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import dev.krishnabuilds.fitness.ui.components.ChoiceChips
import dev.krishnabuilds.fitness.ui.components.FieldLabel
import dev.krishnabuilds.fitness.ui.components.MultiChips
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.Stepper
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.theme.AccentNames
import dev.krishnabuilds.fitness.ui.theme.AppTheme
import dev.krishnabuilds.fitness.ui.theme.accentFor

private val EMOJIS = listOf("🙂", "😎", "🧘", "🏃", "🏋️", "🚴", "🌸", "🌿", "🔥", "⚡", "🦁", "🐯")
private val MINUTE_CHOICES = listOf(20, 30, 40, 45, 60, 75, 90)

private fun <T> Set<T>.toggle(item: T): Set<T> = if (item in this) this - item else this + item

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileEditScreen(onDone: () -> Unit, viewModel: ProfileEditViewModel = hiltViewModel()) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val draft = viewModel.draft
    val numbers = viewModel.numbers
    val errors = viewModel.errors

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(if (viewModel.isNew) "New profile" else "Edit profile", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (viewModel.canDelete) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Delete profile") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Button(
                    onClick = { viewModel.save(onDone) },
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp).heightIn(min = TapTarget),
                ) { Text(if (viewModel.isNew) "Create profile" else "Save", style = MaterialTheme.typography.titleMedium) }
            }
        },
    ) { padding ->
        if (!viewModel.loaded) return@Scaffold
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (errors.isNotEmpty()) item {
                Text("Check the highlighted fields.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            item { AboutYou(viewModel) }
            item { GoalSection(viewModel) }
            item { TrainingSection(viewModel) }
            item { DietSection(viewModel) }
            item { FoodLikesSection(viewModel.draft.diet, viewModel::updateDiet) }
            item { HealthSection(viewModel) }
            item { TargetsPreview(viewModel) }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${draft.name}?") },
            text = { Text("Their water logs and journal are deleted too. This can't be undone.") },
            confirmButton = { TextButton(onClick = { viewModel.delete(onDone) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AboutYou(vm: ProfileEditViewModel) {
    val d = vm.draft
    val n = vm.numbers
    SectionCard(title = "About you") {
        OutlinedTextField(
            value = d.name,
            onValueChange = { v -> vm.update { it.copy(name = v) } },
            label = { Text("Name") },
            isError = "name" in vm.errors,
            supportingText = vm.errors["name"]?.let { { Text(it) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        FieldLabel("Avatar & colour")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            EMOJIS.forEach { e ->
                val selected = e == d.avatarEmoji
                Surface(
                    onClick = { vm.update { it.copy(avatarEmoji = e) } },
                    shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(48.dp),
                ) { Box(contentAlignment = Alignment.Center) { Text(e, style = MaterialTheme.typography.titleLarge) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AccentNames.forEachIndexed { i, _ ->
                val accent = accentFor(i, AppTheme.isDark)
                Surface(
                    onClick = { vm.update { it.copy(colorIndex = i) } },
                    shape = CircleShape,
                    color = accent.accent,
                    border = if (d.colorIndex == i) androidx.compose.foundation.BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else null,
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(
                        Modifier.fillMaxSize().background(Brush.linearGradient(accent.gradient)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(16.dp).background(accent.accent, CircleShape))
                    }
                }
            }
        }
        FieldLabel("Sex", hint = "Used for calorie estimates")
        ChoiceChips(Sex.entries, d.sex, { it.label }, { s -> vm.update { it.copy(sex = s) } })
        FieldLabel(
            "Ethnicity (optional)",
            hint = "For some backgrounds, health risks start at a lower BMI and waist size, so this picks the right cut-offs. " +
                (if (vm.isNew) "It also suggests cuisines under Food, which you can change. " else "") + "Stays on this phone.",
        )
        ChoiceChips(listOf<Ethnicity?>(null) + Ethnicity.entries, d.ethnicity, { it?.label ?: "Prefer not to say" }, vm::setEthnicity)
        val units = LocalBodyDisplay.current.units
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(n.birthYear, { v -> vm.updateNumbers { it.copy(birthYear = v) } }, "Birth year", vm.errors["birthYear"], Modifier.weight(1f), decimal = false)
            if (units.height == HeightUnit.CM) {
                NumberField(n.heightCm, { v -> vm.updateNumbers { it.copy(heightCm = v) } }, "Height cm", vm.errors["heightCm"], Modifier.weight(1f))
            }
            if (units.weight == WeightUnit.KG) {
                NumberField(n.weightKg, { v -> vm.updateNumbers { it.copy(weightKg = v) } }, "Weight kg", vm.errors["weightKg"], Modifier.weight(1f))
            } else {
                // Typed in pounds, kept in kg for the profile.
                var lb by rememberSaveable { mutableStateOf(n.weightKg.toDoubleOrNull()?.let { BodyUnits.trim(units.weightOf(it)) } ?: "") }
                NumberField(
                    lb,
                    { v -> lb = v; vm.updateNumbers { it.copy(weightKg = v.toDoubleOrNull()?.let { p -> "%.1f".format(Locale.US, units.kgOf(p)) } ?: "") } },
                    "Weight lb",
                    vm.errors["weightKg"]?.let { "66–551 lb" },
                    Modifier.weight(1f),
                )
            }
        }
        if (units.height == HeightUnit.FT_IN) {
            // Typed in feet and inches, kept in cm for the profile.
            val start = n.heightCm.toDoubleOrNull()?.let { BodyUnits.feetInches(it) }
            var ft by rememberSaveable { mutableStateOf(start?.first?.toString() ?: "") }
            var inch by rememberSaveable { mutableStateOf(start?.second?.toString() ?: "") }
            fun push() {
                val f = ft.toIntOrNull()
                val cm = f?.let { BodyUnits.cmOfFeetInches(it, inch.toDoubleOrNull() ?: 0.0) }
                vm.updateNumbers { it.copy(heightCm = cm?.let { c -> "%.1f".format(Locale.US, c) } ?: "") }
            }
            val err = vm.errors["heightCm"]?.let { "3 ft 11 in – 7 ft 6 in" }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(ft, { v -> ft = v.take(1); push() }, "Height ft", err, Modifier.weight(1f), decimal = false)
                NumberField(inch, { v -> inch = v.take(4); push() }, "in", null, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, error: String?, modifier: Modifier = Modifier, decimal: Boolean = true) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() || (decimal && it == '.') }.take(6)) },
        label = { Text(label) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number, imeAction = ImeAction.Next),
        modifier = modifier,
    )
}

@Composable
private fun GoalSection(vm: ProfileEditViewModel) {
    val d = vm.draft
    SectionCard(title = "Goal") {
        ChoiceChips(Goal.entries, d.goal, { it.label }, { g -> vm.update { it.copy(goal = g) } })
        Text(d.goal.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FieldLabel("Day-to-day activity")
        ChoiceChips(ActivityLevel.entries, d.activityLevel, { it.label }, { a -> vm.update { it.copy(activityLevel = a) } })
        Text(d.activityLevel.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TrainingSection(vm: ProfileEditViewModel) {
    val d = vm.draft
    SectionCard(title = "Training") {
        FieldLabel("Days per week")
        Stepper(d.workoutDaysPerWeek, 1..7, { v -> vm.update { it.copy(workoutDaysPerWeek = v) } }, "days")
        FieldLabel("Session length")
        ChoiceChips(MINUTE_CHOICES, d.workoutMinutes, { "$it min" }, { m -> vm.update { it.copy(workoutMinutes = m) } })
        FieldLabel("Equipment you have", hint = "Nothing selected means bodyweight only")
        MultiChips(Equipment.entries, d.equipment, { it.label }, { e -> vm.update { it.copy(equipment = it.equipment.toggle(e)) } })
    }
}

@Composable
private fun DietSection(vm: ProfileEditViewModel) {
    val diet = vm.draft.diet
    var custom by rememberSaveable { mutableStateOf("") }
    val implied = diet.dietType.implied

    SectionCard(title = "Food") {
        FieldLabel("Diet")
        ChoiceChips(DietType.entries, diet.dietType, { it.label }, vm::setDietType)
        Text(diet.dietType.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        FieldLabel("Never include", hint = "Locked ones come with your diet. Every plan is checked against these, including synonyms (egg → omelette, mayo…).")
        MultiChips(
            options = SelectableExclusions,
            selected = diet.exclusions,
            label = { it.label },
            onToggle = { g -> vm.updateDiet { it.copy(exclusions = it.exclusions.toggle(g)) } },
            locked = implied,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = custom,
                onValueChange = { custom = it.take(40) },
                label = { Text("Other food to avoid") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    addCustom(vm, custom); custom = ""
                }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { addCustom(vm, custom); custom = "" }, enabled = custom.isNotBlank(), modifier = Modifier.heightIn(min = TapTarget)) { Text("Add") }
        }
        if (diet.customExclusions.isNotEmpty()) CustomExclusionChips(diet, vm)

        FieldLabel("Allergies", hint = "Treated as strictly as your diet")
        MultiChips(Allergen.entries, diet.allergies, { it.label }, { a -> vm.updateDiet { it.copy(allergies = it.allergies.toggle(a)) } })

        FieldLabel("Cuisines you enjoy", hint = "Plans are built from these, and the foods under Likes & dislikes follow them")
        MultiChips(Cuisine.entries, diet.cuisines, { it.label }, vm::toggleCuisine)

        FieldLabel("Max cooking time per meal")
        ChoiceChips(DietRules.COOK_MINUTE_CHOICES, diet.maxCookMinutes, { "$it min" }, { m -> vm.updateDiet { it.copy(maxCookMinutes = m) } })

        FieldLabel("Meals per day", hint = "Breakfast, lunch, dinner, plus snacks")
        Stepper(diet.mealsPerDay, DietRules.MEALS_PER_DAY_RANGE, { v -> vm.updateDiet { it.copy(mealsPerDay = v) } }, "meals")

        NumberField(
            vm.numbers.proteinG, { v -> vm.updateNumbers { it.copy(proteinG = v) } },
            "Protein target g/day (empty = auto)", vm.errors["proteinG"], Modifier.fillMaxWidth(), decimal = false,
        )
        NumberField(
            vm.numbers.waterMl, { v -> vm.updateNumbers { it.copy(waterMl = v) } },
            "Water target ml/day (empty = auto)", vm.errors["waterMl"], Modifier.fillMaxWidth(), decimal = false,
        )
    }
}

private fun addCustom(vm: ProfileEditViewModel, text: String) {
    val t = text.trim().lowercase()
    if (t.isNotEmpty()) vm.updateDiet { if (t in it.customExclusions) it else it.copy(customExclusions = it.customExclusions + t) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomExclusionChips(diet: DietRules, vm: ProfileEditViewModel) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        diet.customExclusions.forEach { term ->
            InputChip(
                selected = true,
                onClick = { vm.updateDiet { it.copy(customExclusions = it.customExclusions - term) } },
                label = { Text(term) },
                trailingIcon = { Icon(Icons.Outlined.Close, "Remove $term", Modifier.size(18.dp)) },
                modifier = Modifier.heightIn(min = 40.dp),
            )
        }
    }
}

@Composable
private fun HealthSection(vm: ProfileEditViewModel) {
    val d = vm.draft
    SectionCard(title = "Injuries & health") {
        FieldLabel("Areas to protect", hint = "Workouts avoid exercises that load these")
        MultiChips(BodyArea.entries, d.limitations, { it.label }, { a -> vm.update { it.copy(limitations = it.limitations.toggle(a)) } })
        OutlinedTextField(
            value = d.healthNotes,
            onValueChange = { v -> vm.update { it.copy(healthNotes = v.take(300)) } },
            label = { Text("Conditions or notes (optional)") },
            placeholder = { Text("e.g. mild asthma, recovering from ankle sprain") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
        )
        if (d.needsCaution) CautionNote()
        if (d.sex == Sex.FEMALE) {
            Row(Modifier.fillMaxWidth().heightIn(min = TapTarget), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Track my cycle", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Log periods and symptoms in Journal. The weekly review won't cut calories for water before a period. Stays on this phone; never sent to Claude.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = d.cycleTracking, onCheckedChange = { on -> vm.update { it.copy(cycleTracking = on) } })
            }
        }
    }
}

@Composable
private fun TargetsPreview(vm: ProfileEditViewModel) {
    val t = vm.previewTargets() ?: return
    SectionCard(title = "Your daily targets", container = MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column { Text("${t.kcal}", style = MaterialTheme.typography.headlineMedium); Text("kcal", style = MaterialTheme.typography.labelMedium) }
            Column { Text("${t.proteinG} g", style = MaterialTheme.typography.headlineMedium); Text("protein", style = MaterialTheme.typography.labelMedium) }
            Column {
                val water = vm.numbers.waterMl.toIntOrNull() ?: t.waterMl
                Text("%.1f L".format(water / 1000.0), style = MaterialTheme.typography.headlineMedium)
                Text("water", style = MaterialTheme.typography.labelMedium)
            }
        }
        Text(
            "Maintenance is about ${t.tdee} kcal. The weekly check-in in Journal can adjust calories from your weight trend.",
            style = MaterialTheme.typography.bodySmall,
        )
        val adj = vm.kcalAdjustment
        if (adj != 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Includes ${if (adj > 0) "+" else "−"}${kotlin.math.abs(adj)} kcal from weekly check-ins.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = vm::resetAdjustment) { Text("Reset") }
            }
        }
    }
}
