package dev.krishnabuilds.fitness.ui.meals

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.ai.SwapHint
import dev.krishnabuilds.fitness.data.db.MealEntity
import dev.krishnabuilds.fitness.data.prefs.AiSettingsStore
import dev.krishnabuilds.fitness.data.repo.MealRepository
import dev.krishnabuilds.fitness.data.repo.MealSwapper
import dev.krishnabuilds.fitness.data.repo.NutriAiState
import dev.krishnabuilds.fitness.data.repo.NutriProposal
import dev.krishnabuilds.fitness.data.repo.NutritionistAiService
import dev.krishnabuilds.fitness.data.repo.NutritionistPlanRepository
import dev.krishnabuilds.fitness.data.repo.profileId
import dev.krishnabuilds.fitness.domain.plan.formatQuantity
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.nav.MealDetailRoute
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

data class MealDetailState(
    val meal: MealEntity? = null,
    val loaded: Boolean = false,
    val swapping: Boolean = false,
    val aiReady: Boolean = false,
    /** AI on a nutritionist's plan, for this meal's profile. */
    val nutriAi: NutriAiState = NutriAiState.Idle,
)

@HiltViewModel
class MealDetailViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val meals: MealRepository,
    private val swapper: MealSwapper,
    private val nutritionist: NutritionistPlanRepository,
    private val nutriAi: NutritionistAiService,
    ai: AiSettingsStore,
) : ViewModel() {
    private val id = handle.toRoute<MealDetailRoute>().id

    val state: StateFlow<MealDetailState> = combine(meals.meal(id), swapper.inProgress, ai.config, nutriAi.state) { m, swapping, cfg, n ->
        val mine = n.takeIf { m != null && it.profileId == m.profileId } ?: NutriAiState.Idle
        MealDetailState(m, loaded = true, swapping = id in swapping || (mine as? NutriAiState.Working)?.mealId == id, aiReady = cfg.ready, nutriAi = mine)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MealDetailState())

    fun toggleEaten() = viewModelScope.launch { state.value.meal?.let { meals.setEaten(it.id, !it.eaten) } }
    fun saveNote(note: String) = viewModelScope.launch { meals.setNote(id, note) }
    fun swap(hint: SwapHint?, fridge: String) {
        val meal = state.value.meal ?: return
        if (meal.fromNutritionist) nutriAi.swapSection(meal, hint, fridge) else swapper.swap(id, hint, fridge)
    }
    fun makeDish() {
        val meal = state.value.meal ?: return
        nutriAi.makeDishes(meal.profileId, meal.day, only = meal.section, mealId = meal.id)
    }
    fun removeDish() = viewModelScope.launch { nutritionist.removeDish(id) }
    fun backToPlan() = viewModelScope.launch { nutritionist.backToPlan(id) }
    fun saveProposal(everyDay: Boolean) = nutriAi.acceptSectionsOrDishes(everyDay)
    fun discardProposal() = nutriAi.dismiss()
    fun choose(itemIndex: Int, optionIndex: Int) = viewModelScope.launch { nutritionist.choose(id, itemIndex, optionIndex) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealDetailScreen(onBack: () -> Unit, viewModel: MealDetailViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    var showSwap by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(s.meal?.title ?: "", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        val meal = s.meal
        when {
            !s.loaded -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            meal == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { Text("This meal is no longer in your plan.") }
            else -> MealDetailContent(
                meal, s.swapping, s.aiReady, Modifier.padding(padding),
                onToggleEaten = viewModel::toggleEaten,
                // Without AI a swap is a built-in dish of the same calories: no options to pick.
                onSwap = { if (s.aiReady) showSwap = true else viewModel.swap(null, "") },
                onSaveNote = viewModel::saveNote,
                onChoose = viewModel::choose,
                onMakeDish = viewModel::makeDish,
                onRemoveDish = viewModel::removeDish,
                onBackToPlan = viewModel::backToPlan,
                problem = (s.nutriAi as? NutriAiState.Failed)?.message,
                onDismissProblem = viewModel::discardProposal,
            )
        }
    }
    val proposal = (s.nutriAi as? NutriAiState.Ready)?.proposal
    if (proposal != null && proposal !is NutriProposal.Import && s.meal?.fromNutritionist == true) {
        ProposalSheet(
            proposal,
            onSave = { everyDay ->
                viewModel.saveProposal(everyDay)
                // The plan is re-copied for every day, so this row is replaced.
                if (everyDay && proposal is NutriProposal.Sections && proposal.swapped != null) onBack()
            },
            onDiscard = viewModel::discardProposal,
        )
    }
    if (showSwap && s.meal != null) {
        SwapSheet(s.meal!!, onDismiss = { showSwap = false }) { hint, fridge ->
            viewModel.swap(hint, fridge)
            showSwap = false
        }
    }
}

private enum class DetailTab(val label: String) { FOOD("Food"), NUTRITION("Nutrition"), RECIPE("Recipe") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MealDetailContent(
    meal: MealEntity,
    swapping: Boolean,
    aiReady: Boolean,
    modifier: Modifier = Modifier,
    onToggleEaten: () -> Unit = {},
    onSwap: () -> Unit = {},
    onSaveNote: (String) -> Unit = {},
    onChoose: (Int, Int) -> Unit = { _, _ -> },
    onMakeDish: () -> Unit = {},
    onRemoveDish: () -> Unit = {},
    onBackToPlan: () -> Unit = {},
    problem: String? = null,
    onDismissProblem: () -> Unit = {},
) {
    var tab by rememberSaveable { mutableStateOf(DetailTab.FOOD) }
    // A nutritionist's meal is a list of items; it has a recipe only once the AI made it a dish.
    val tabs = if (meal.steps.isEmpty()) DetailTab.entries - DetailTab.RECIPE else DetailTab.entries
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DishBadge(meal.displayName, meal.slot, size = 84.dp)
                Text(meal.displayName, style = MaterialTheme.typography.headlineLarge)
                Text(
                    meal.day.format(DateTimeFormatter.ofPattern("EEEE d MMM", Locale.getDefault())),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOfNotNull("${meal.kcal} kcal", "${meal.cookMinutes} min".takeIf { meal.cookMinutes > 0 }, meal.cuisine, if (meal.servings > 1) "${meal.servings} servings" else null) + if (meal.fromNutritionist) emptyList() else meal.tags.take(3))
                        .forEach { Pill(it) }
                }
            }
        }
        item {
            if (swapping) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Finding a swap that fits your rules…", style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = onToggleEaten,
                        modifier = Modifier.weight(1f).heightIn(min = TapTarget),
                        colors = if (meal.eaten) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
                    ) {
                        Icon(Icons.Outlined.Check, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (meal.eaten) "Eaten" else "Mark eaten", style = MaterialTheme.typography.titleMedium)
                    }
                    OutlinedButton(onClick = onSwap, enabled = (aiReady || !meal.fromNutritionist) && !(meal.fromNutritionist && meal.eaten), modifier = Modifier.weight(1f).heightIn(min = TapTarget)) {
                        Icon(Icons.Outlined.SwapHoriz, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Swap", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        if (problem != null) {
            item {
                SectionCard(container = MaterialTheme.colorScheme.errorContainer) {
                    Text(problem, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                    TextButton(onClick = onDismissProblem, modifier = Modifier.heightIn(min = 48.dp)) { Text("Dismiss") }
                }
            }
        }
        if (meal.fromNutritionist) {
            meal.aiChange?.let { item { AiChangeBadge(it, onBackToPlan) } }
            if (!swapping) {
                item {
                    if (meal.hasDish) {
                        TextButton(onClick = onRemoveDish, modifier = Modifier.heightIn(min = 48.dp)) { Text("Remove the dish, keep the items") }
                    } else if (aiReady) {
                        OutlinedButton(onClick = onMakeDish, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                            Icon(Icons.Outlined.RestaurantMenu, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Make it a dish with a recipe", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                tabs.forEachIndexed { i, t ->
                    SegmentedButton(
                        selected = tab == t,
                        onClick = { tab = t },
                        shape = SegmentedButtonDefaults.itemShape(i, tabs.size),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(t.label) }
                }
            }
        }
        item {
            when (tab) {
                DetailTab.FOOD -> if (meal.fromNutritionist) {
                    SectionCard(title = "Items") { meal.ingredients.forEachIndexed { i, item -> PlanItemRow(item) { onChoose(i, it) } } }
                } else {
                    FoodView(meal)
                }
                DetailTab.NUTRITION -> NutritionView(meal)
                DetailTab.RECIPE -> RecipeView(meal)
            }
        }
        item { NoteCard(meal, onSaveNote) }
    }
}

@Composable
private fun Pill(text: String) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

@Composable
private fun FoodView(meal: MealEntity) {
    SectionCard(title = "Ingredients") {
        meal.ingredients.forEachIndexed { i, ing ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(ing.name.replaceFirstChar { it.titlecase(Locale.getDefault()) }, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(formatQuantity(ing.quantity, ing.unit), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (meal.servings > 1) {
            Text("Makes ${meal.servings} servings; the calories are for one.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NutritionView(meal: MealEntity) {
    val (protein, carbs, fat) = macroColors()
    val fromMacros = (4 * meal.proteinG + 4 * meal.carbsG + 9 * meal.fatG).coerceAtLeast(1.0)
    fun pct(kcal: Double) = (kcal / fromMacros * 100).roundToInt()
    SectionCard(title = "Nutrition") {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${meal.kcal}", style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.width(6.dp))
            Text("kcal", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 6.dp))
        }
        MacroShare("Protein", meal.proteinG, pct(4 * meal.proteinG), protein)
        MacroShare("Carbs", meal.carbsG, pct(4 * meal.carbsG), carbs)
        MacroShare("Fat", meal.fatG, pct(9 * meal.fatG), fat)
        meal.fiberG?.let {
            Text("Fibre ${it.roundToInt()} g", style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            "Estimates from the plan, checked so the macros add up to the calories.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MacroShare(label: String, grams: Double, percent: Int, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).padding(0.dp)) {
            Surface(shape = CircleShape, color = color, modifier = Modifier.fillMaxSize()) {}
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            MacroBar("$label · ${grams.roundToInt()} g", percent, 100, "% of kcal", color)
        }
    }
}

@Composable
private fun RecipeView(meal: MealEntity) {
    SectionCard(title = "Steps") {
        if (meal.fromNutritionist) {
            Text(
                "Uses your plan's items in their amounts" + (if (meal.tags.isNotEmpty()) ", with ${meal.tags.joinToString()}" else "") + ".",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        meal.steps.forEachIndexed { i, step ->
            Row(verticalAlignment = Alignment.Top) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(32.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(step, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun NoteCard(meal: MealEntity, onSave: (String) -> Unit) {
    var note by rememberSaveable(meal.id) { mutableStateOf(meal.note) }
    LaunchedEffect(meal.note) { if (note.isBlank()) note = meal.note }
    SectionCard(title = if (meal.fromNutritionist) "Notes & feedback" else "Notes") {
        OutlinedTextField(
            value = note,
            onValueChange = { note = it.take(500) },
            placeholder = { Text("Less chilli next time, double the spinach…") },
            modifier = Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused && note != meal.note) onSave(note) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            shape = MaterialTheme.shapes.medium,
            minLines = 2,
        )
        if (note.trim() != meal.note) {
            Button(onClick = { onSave(note) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Save note") }
        }
    }
}
