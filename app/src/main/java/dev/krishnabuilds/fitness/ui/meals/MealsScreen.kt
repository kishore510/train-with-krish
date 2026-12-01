package dev.krishnabuilds.fitness.ui.meals

import dev.krishnabuilds.fitness.ui.components.ButtonRow
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.krishnabuilds.fitness.ai.SwapHint
import dev.krishnabuilds.fitness.data.db.MealEntity
import dev.krishnabuilds.fitness.data.repo.NutriAiState
import dev.krishnabuilds.fitness.data.repo.NutriProposal
import dev.krishnabuilds.fitness.data.repo.SwapEvent
import dev.krishnabuilds.fitness.ui.components.HelpButton
import dev.krishnabuilds.fitness.ui.components.ChoiceChips
import dev.krishnabuilds.fitness.ui.components.EmptyState
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.SettingsAvatar
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.theme.AppTheme
import dev.krishnabuilds.fitness.work.PlanJob
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Everything the Meals tab can do, so [MealsContent] stays stateless and renderable in tests. */
class MealsActions(
    val select: (LocalDate) -> Unit = {},
    val planWeek: () -> Unit = {},
    val planNextWeek: () -> Unit = {},
    val repeatLastWeek: () -> Unit = {},
    val generateDay: (LocalDate) -> Unit = {},
    val cancel: () -> Unit = {},
    val dismiss: () -> Unit = {},
    val toggleEaten: (MealEntity) -> Unit = {},
    val swap: (MealEntity, SwapHint?, String) -> Unit = { _, _, _ -> },
    val openMeal: (Long) -> Unit = {},
    val openGroceries: () -> Unit = {},
    val openSettings: () -> Unit = {},
    val openHelp: () -> Unit = {},
    val openNutritionistPlan: () -> Unit = {},
    val choose: (MealEntity, Int, Int) -> Unit = { _, _, _ -> },
    val applyInstruction: (String, Boolean) -> Unit = { _, _ -> },
    val removeInstruction: (String) -> Unit = {},
    val adjustDay: (LocalDate, String) -> Unit = { _, _ -> },
    val makeDishes: (LocalDate) -> Unit = {},
    val saveProposal: (Boolean) -> Unit = {},
    val discardProposal: () -> Unit = {},
    val cancelNutriAi: () -> Unit = {},
    val backToPlan: (MealEntity) -> Unit = {},
)

@Composable
fun MealsScreen(
    onOpenMeal: (Long) -> Unit,
    onOpenGroceries: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit = {},
    onOpenNutritionistPlan: () -> Unit,
    viewModel: MealsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    // The plan job shows a progress notification; ask once, and plan either way.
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
        viewModel.messages.collect { snackbar.showSnackbar(it, duration = SnackbarDuration.Long) }
    }
    LaunchedEffect(viewModel) {
        viewModel.swapEvents.collect { e ->
            when (e) {
                is SwapEvent.Done -> snackbar.showSnackbar("Swapped in ${e.newName}", duration = SnackbarDuration.Short)
                is SwapEvent.Failed -> snackbar.showSnackbar(e.message, duration = SnackbarDuration.Long)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        when (val s = state) {
            MealsUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            MealsUiState.NoProfile -> Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.Center) {
                EmptyState("🍛", "No profile yet", "Create a profile on Today first. Meal plans are built from its diet rules.")
            }
            is MealsUiState.Ready -> MealsContent(
                s,
                MealsActions(
                    select = viewModel::select,
                    planWeek = { withNotifications(viewModel::planWeekFromToday) },
                    planNextWeek = { withNotifications(viewModel::planNextWeek) },
                    repeatLastWeek = { withNotifications(viewModel::repeatLastWeek) },
                    generateDay = { d -> withNotifications { viewModel.generateDay(d) } },
                    cancel = viewModel::cancelPlanning,
                    dismiss = viewModel::dismissJob,
                    toggleEaten = viewModel::toggleEaten,
                    swap = viewModel::swap,
                    openMeal = onOpenMeal,
                    openGroceries = onOpenGroceries,
                    openSettings = onOpenSettings,
                    openHelp = onOpenHelp,
                    openNutritionistPlan = onOpenNutritionistPlan,
                    choose = viewModel::choose,
                    applyInstruction = { text, keep -> withNotifications { viewModel.applyInstruction(text, keep) } },
                    removeInstruction = viewModel::removeInstruction,
                    adjustDay = viewModel::adjustDay,
                    makeDishes = viewModel::makeDishes,
                    saveProposal = viewModel::saveProposal,
                    discardProposal = viewModel::discardProposal,
                    cancelNutriAi = viewModel::cancelNutriAi,
                    backToPlan = viewModel::backToPlan,
                ),
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MealsContent(s: MealsUiState.Ready, actions: MealsActions) {
    var swapTarget by remember { mutableStateOf<MealEntity?>(null) }
    var askAi by rememberSaveable { mutableStateOf(false) }
    var askNutriAi by rememberSaveable { mutableStateOf(false) }
    var dayView by rememberSaveable { mutableStateOf(DayView.FOOD) }
    val running = s.job is PlanJob.Running

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { Header(s, actions.openSettings, actions.openHelp) }
            if (s.followsNutritionist) {
                nutritionistDay(s, actions, view = dayView, onView = { dayView = it }, onAskAi = { askNutriAi = true }, onSwap = { swapTarget = it })
                return@LazyColumn
            }
            if (!s.aiReady && !s.hasPlan) item { SetupCard(actions.openSettings) }
            when (val job = s.job) {
                is PlanJob.Running -> item { ProgressCard(job, actions.cancel) }
                is PlanJob.Failed -> item { ProblemCard(job.message, onRetry = actions.planWeek.takeIf { !s.hasPlan }, onDismiss = actions.dismiss) }
                is PlanJob.Partial -> item {
                    ProblemCard(
                        "${job.failedDays} day${if (job.failedDays == 1) "" else "s"} didn't pass the checks after three tries. Generate them one at a time below.",
                        onRetry = null,
                        onDismiss = actions.dismiss,
                    )
                }
                PlanJob.Idle -> Unit
            }
            if (!s.hasPlan) {
                if (!running) {
                    item { NoPlan(aiReady = s.aiReady, onPlan = actions.planWeek) }
                    if (s.aiReady) item { AskAiCard(s.instructions, hasPlan = false, enabled = true) { askAi = true } }
                    item { NutritionistPrompt(actions.openNutritionistPlan) }
                }
            } else {
                item { DayStrip(s.days, s.selected, s.today, s.emptyDays, actions.select) }
                if (s.aiReady) item { AskAiCard(s.instructions, hasPlan = true, enabled = !running) { askAi = true } }
                val day = s.selected
                if (day != null && day in s.emptyDays) {
                    item { EmptyDayCard(day, enabled = !running) { actions.generateDay(day) } }
                } else {
                    item { DayTotalsCard(s) }
                    items(s.dayMeals, key = { it.id }) { meal ->
                        MealCard(
                            meal = meal,
                            time = s.mealTimes[meal.id]?.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())),
                            swapping = meal.id in s.swapping,
                            canSwap = true,
                            onOpen = { actions.openMeal(meal.id) },
                            onToggleEaten = { actions.toggleEaten(meal) },
                            onSwap = { if (s.aiReady) swapTarget = meal else actions.swap(meal, null, "") },
                        )
                    }
                }
                item { PlanMoreCard(s, enabled = !running, canRepeat = !running, onNext = actions.planNextWeek, onRepeat = actions.repeatLastWeek, onRedo = actions.planWeek) }
                item { NutritionistPrompt(actions.openNutritionistPlan) }
            }
        }
        AnimatedVisibility(s.hasPlan, Modifier.align(Alignment.BottomEnd).padding(20.dp)) {
            ExtendedFloatingActionButton(
                onClick = actions.openGroceries,
                icon = { Icon(Icons.Outlined.ShoppingCart, null) },
                text = { Text("Grocery list", style = MaterialTheme.typography.titleMedium) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }

    if (askAi) {
        InstructionsSheet(
            instructions = s.instructions,
            hasPlan = s.hasPlan,
            onDismiss = { askAi = false },
            onRemove = actions.removeInstruction,
        ) { text, keep ->
            actions.applyInstruction(text, keep)
            askAi = false
        }
    }

    if (askNutriAi) {
        val day = s.selected ?: s.today
        NutriDaySheet(
            day = day,
            today = s.today,
            onDismiss = { askNutriAi = false },
            onDishes = { actions.makeDishes(day); askNutriAi = false },
            onAdjust = { text -> actions.adjustDay(day, text); askNutriAi = false },
        )
    }

    val proposal = (s.nutriAi as? NutriAiState.Ready)?.proposal
    if (s.followsNutritionist && proposal != null && proposal !is NutriProposal.Import) {
        ProposalSheet(proposal, onSave = actions.saveProposal, onDiscard = actions.discardProposal)
    }

    swapTarget?.let { meal ->
        SwapSheet(meal, onDismiss = { swapTarget = null }) { hint, fridge ->
            actions.swap(meal, hint, fridge)
            swapTarget = null
        }
    }
}

/** A profile following a nutritionist's plan: the day as written. AI changes it only
 *  when asked, and every change is shown before it's saved. */
private fun androidx.compose.foundation.lazy.LazyListScope.nutritionistDay(
    s: MealsUiState.Ready,
    actions: MealsActions,
    view: DayView,
    onView: (DayView) -> Unit,
    onAskAi: () -> Unit,
    onSwap: (MealEntity) -> Unit,
) {
    val working = s.nutriAi as? NutriAiState.Working
    if (s.hasPlan) item { DayStrip(s.days, s.selected, s.today, emptySet(), actions.select) }
    item { DayViewToggle(view, onView) }
    item { PlanSummaryCard(s.planned, s.eaten, s.targets) }
    if (s.nutriAi is NutriAiState.Failed || (working != null && working.mealId == null)) {
        item { NutriAiStatusCard(s.nutriAi, onCancel = actions.cancelNutriAi, onDismiss = actions.discardProposal) }
    }
    if (s.dayMeals.isNotEmpty() && s.aiReady) item { NutriAiCard(enabled = working == null, onOpen = onAskAi) }
    if (s.dayMeals.isEmpty()) {
        item {
            EmptyState("📝", "Your plan has no items yet", "Add what your nutritionist wrote for each meal, with the amounts.") {
                Button(onClick = actions.openNutritionistPlan, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                    Text("Edit nutritionist plan", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        return
    }
    when (view) {
        DayView.FOOD -> items(s.dayMeals, key = { it.id }) { meal ->
            SectionMealCard(
                meal = meal,
                time = s.mealTimes[meal.id]?.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())),
                onToggleEaten = { actions.toggleEaten(meal) },
                onChoose = { item, option -> actions.choose(meal, item, option) },
                onOpen = { actions.openMeal(meal.id) },
                canSwap = s.aiReady && working == null && !meal.eaten,
                working = working?.mealId == meal.id,
                onSwap = { onSwap(meal) },
                onBackToPlan = { actions.backToPlan(meal) },
            )
        }
        DayView.NUTRI -> item { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { PlanNutriCard(s.dayMeals, s.planned, s.targets) } }
    }
    item {
        OutlinedButton(onClick = actions.openNutritionistPlan, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
            Text("Edit nutritionist plan", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Header(s: MealsUiState.Ready, onOpenSettings: () -> Unit, onOpenHelp: () -> Unit) {
    Row(Modifier.fillMaxWidth().statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Meals", style = MaterialTheme.typography.headlineLarge)
            Text(
                (if (s.followsNutritionist) "Nutritionist plan · " else "") + "${s.targets.kcal} kcal · ${s.targets.proteinG} g protein a day",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HelpButton(onOpenHelp)
        SettingsAvatar(s.profile, AppTheme.isDark, onOpenSettings)
    }
}

@Composable
private fun SetupCard(onOpenSettings: () -> Unit) {
    SectionCard {
        Text("AI is optional", style = MaterialTheme.typography.titleLarge)
        Text(
            "Without it you get built-in home-style dishes, scaled to your calories and protein and checked against your diet rules. " +
                "With AI, Claude writes new dishes for you and takes requests like \"more South Indian\".",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = onOpenSettings, modifier = Modifier.heightIn(min = TapTarget)) { Text("Set up AI") }
    }
}

@Composable
private fun NoPlan(aiReady: Boolean, onPlan: () -> Unit) {
    EmptyState(
        emoji = "🍛",
        title = "Plan your week",
        body = "Seven days of home-cookable meals built from your diet rules, with calories and macros for each, one-tap swaps, recipes and a grocery list.",
    ) {
        Button(onClick = onPlan, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
            Icon(Icons.Outlined.AutoAwesome, null)
            Spacer(Modifier.width(8.dp))
            Text("Plan my week", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            if (aiReady) "Takes a few minutes. You can leave the app while it works." else "Built-in dishes, planned on this phone straight away.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
}

@Composable
private fun ProgressCard(job: PlanJob.Running, onCancel: () -> Unit) {
    SectionCard {
        val what = when {
            job.singleDay != null -> "Planning ${job.singleDay.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())}"
            job.amending -> "Updating your plan"
            else -> "Planning your week"
        }
        Text(what, style = MaterialTheme.typography.titleLarge)
        val detail = when {
            job.total == 0 -> "Waiting for a connection…"
            job.attempt > 1 -> "Fixing ${job.total} day${if (job.total == 1) "" else "s"} that missed a rule (try ${job.attempt} of 3)…"
            job.done == 0 -> "Thinking about your targets and rules…"
            else -> "Writing day ${job.done} of ${job.total}…"
        }
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (job.total > 0 && job.done > 0) {
            LinearProgressIndicator(progress = { job.done / job.total.toFloat() }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Every meal is checked against your rules before it's saved.",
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
private fun DayStrip(days: List<LocalDate>, selected: LocalDate?, today: LocalDate, empty: Set<LocalDate>, onSelect: (LocalDate) -> Unit) {
    val haptics = LocalHapticFeedback.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(days) { d ->
            val isSelected = d == selected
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
                    Text(
                        if (d == today) "Today" else d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleLarge)
                    if (d in empty) Text("!", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun DayTotalsCard(s: MealsUiState.Ready) {
    val (protein, carbs, fat) = macroColors()
    val planned = s.planned
    val eaten = s.eaten
    SectionCard {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${eaten.kcal}", style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.width(8.dp))
            Text(
                "of ${planned.kcal} kcal planned · target ${s.targets.kcal}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        MacroBar("Calories eaten", eaten.kcal, planned.kcal.coerceAtLeast(1), "kcal", AppTheme.accent.accent)
        // Eaten so far against the day's plan, the same as the calories bar above;
        // the note keeps the daily target in view.
        MacroBar("Protein", eaten.proteinG, planned.proteinG, "g", protein, note = "Target ${s.targets.proteinG} g")
        MacroBar("Carbs", eaten.carbsG, planned.carbsG, "g", carbs, note = "Target ${s.targets.carbsG} g")
        MacroBar("Fat", eaten.fatG, planned.fatG, "g", fat, note = "Target ${s.targets.fatG} g")
    }
}

@Composable
private fun MealCard(
    meal: MealEntity,
    time: String?,
    swapping: Boolean,
    canSwap: Boolean,
    onOpen: () -> Unit,
    onToggleEaten: () -> Unit,
    onSwap: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (meal.eaten) 2.dp else 1.dp, if (meal.eaten) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DishBadge(meal.name, meal.slot)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        (listOfNotNull(meal.slot.label, time) + "${meal.cookMinutes} min").joinToString(" · ").uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(meal.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${meal.kcal}\u00A0kcal · P\u00A0${meal.proteinG.roundToInt()} · C\u00A0${meal.carbsG.roundToInt()} · F\u00A0${meal.fatG.roundToInt()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (swapping) {
                Text("Finding a swap that fits your rules…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                ButtonRow {
                    val eatenColors = if (meal.eaten) ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) else ButtonDefaults.filledTonalButtonColors()
                    FilledTonalButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            onToggleEaten()
                        },
                        colors = eatenColors,
                        modifier = Modifier.heightIn(min = TapTarget),
                    ) {
                        Icon(Icons.Outlined.Check, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (meal.eaten) "Eaten" else "Mark eaten", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(onClick = onSwap, enabled = canSwap, modifier = Modifier.heightIn(min = TapTarget)) {
                        Icon(Icons.Outlined.SwapHoriz, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Swap", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDayCard(day: LocalDate, enabled: Boolean, onGenerate: () -> Unit) {
    SectionCard {
        Text("${day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())} isn't planned yet", style = MaterialTheme.typography.titleLarge)
        Text(
            "Its meals didn't pass the checks against your rules, so nothing was saved for this day.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onGenerate, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
            Text("Generate this day", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun PlanMoreCard(s: MealsUiState.Ready, enabled: Boolean, canRepeat: Boolean, onNext: () -> Unit, onRepeat: () -> Unit, onRedo: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (s.offerNextWeek) {
            Button(onClick = onNext, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                Icon(Icons.Outlined.AutoAwesome, null)
                Spacer(Modifier.width(8.dp))
                Text("Plan the next 7 days", style = MaterialTheme.typography.titleMedium)
            }
            OutlinedButton(onClick = onRepeat, enabled = canRepeat, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                Icon(Icons.Outlined.Repeat, null)
                Spacer(Modifier.width(8.dp))
                Text("Repeat these 7 days", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                "Same dishes, portions fitted to today's targets and re-checked against your rules. Anything that no longer fits is re-planned.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onRedo, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Start a fresh plan from today")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwapSheet(meal: MealEntity, onDismiss: () -> Unit, onSwap: (SwapHint?, String) -> Unit) {
    var hint by rememberSaveable { mutableStateOf<SwapHint?>(SwapHint.DIFFERENT) }
    var fridge by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Swap ${meal.title.lowercase()}", style = MaterialTheme.typography.headlineMedium)
            Text("Replacing ${meal.displayName}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (meal.fromNutritionist) {
                Text(
                    "Keeps within 5 % of this meal's ${meal.kcal} kcal and protein. You'll see the swap before it's saved.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ChoiceChips(SwapHint.entries, hint, { it.label }, { hint = if (hint == it) null else it })
            OutlinedTextField(
                value = fridge,
                onValueChange = { fridge = it.take(200) },
                label = { Text("What's in the fridge? (optional)") },
                placeholder = { Text("e.g. paneer, spinach, half a cabbage") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = MaterialTheme.shapes.medium,
            )
            Button(onClick = { onSwap(hint, fridge) }, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                Icon(Icons.Outlined.SwapHoriz, null)
                Spacer(Modifier.width(8.dp))
                Text("Find a swap", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
