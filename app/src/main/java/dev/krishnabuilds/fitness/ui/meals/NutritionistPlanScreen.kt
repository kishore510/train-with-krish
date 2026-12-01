package dev.krishnabuilds.fitness.ui.meals

import dev.krishnabuilds.fitness.ui.components.keepUnits
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.db.CustomFood
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.TemplateItem
import dev.krishnabuilds.fitness.data.repo.NutritionistPlan
import dev.krishnabuilds.fitness.data.prefs.AiSettingsStore
import dev.krishnabuilds.fitness.data.repo.NutriAiState
import dev.krishnabuilds.fitness.data.repo.NutriProposal
import dev.krishnabuilds.fitness.data.repo.NutriTask
import dev.krishnabuilds.fitness.data.repo.NutritionistAiService
import dev.krishnabuilds.fitness.data.repo.NutritionistPlanRepository
import dev.krishnabuilds.fitness.data.repo.profileId
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.domain.nutrition.Targets
import dev.krishnabuilds.fitness.domain.nutritionist.Food
import dev.krishnabuilds.fitness.domain.nutritionist.FoodLibrary
import dev.krishnabuilds.fitness.domain.nutritionist.PlanSection
import dev.krishnabuilds.fitness.domain.plan.Aisle
import dev.krishnabuilds.fitness.domain.plan.QuantityUnit
import dev.krishnabuilds.fitness.domain.plan.formatQuantity
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.roundToInt

data class PlanEditorState(
    val loaded: Boolean = false,
    val profile: Profile? = null,
    val plan: NutritionistPlan? = null,
    val profileTargets: Targets? = null,
    val customFoods: List<Food> = emptyList(),
    val aiReady: Boolean = false,
    /** Reading a pasted plan: working, lines to review, or a problem. */
    val nutriAi: NutriAiState = NutriAiState.Idle,
) {
    val active: Boolean get() = plan?.template?.active == true
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NutritionistPlanViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val repo: NutritionistPlanRepository,
    private val nutriAi: NutritionistAiService,
    ai: AiSettingsStore,
    private val clock: Clock,
) : ViewModel() {
    val state: StateFlow<PlanEditorState> = profiles.activeProfile.flatMapLatest { p ->
        if (p == null) return@flatMapLatest flowOf(PlanEditorState(loaded = true))
        combine(repo.plan(p.id), repo.customFoods, ai.config, nutriAi.state) { plan, custom, cfg, n ->
            val mine = n.takeIf { it.profileId == p.id && (it as? NutriAiState.Working)?.task != NutriTask.SWAP } ?: NutriAiState.Idle
            PlanEditorState(true, p, plan, p.targets(LocalDate.now(clock)), custom, cfg.ready, mine)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanEditorState())

    fun readPlan(text: String) = withProfile { nutriAi.readPlan(it, text) }
    fun acceptImport(picked: Set<Int>, replace: Boolean, useGoals: Boolean) = nutriAi.acceptImport(picked, replace, useGoals)
    fun dismissAi() = nutriAi.dismiss()
    fun cancelAi() = nutriAi.cancel()

    fun save(item: TemplateItem, saveAsFood: Food?) = withProfile { id ->
        repo.saveItem(id, item)
        saveAsFood?.let { f -> repo.addCustomFood(CustomFood(name = f.name, kcal = f.kcal, proteinG = f.proteinG, carbsG = f.carbsG, fatG = f.fatG, aisle = f.aisle, unit = f.unit)) }
    }

    fun delete(item: TemplateItem) = withProfile { repo.deleteItem(it, item.id) }
    fun move(item: TemplateItem, delta: Int) = withProfile { repo.moveItem(it, item, delta) }
    fun setActive(active: Boolean) = withProfile { repo.setActive(it, active) }
    fun saveGoals(kcal: Int?, p: Int?, c: Int?, f: Int?) = withProfile { repo.saveGoals(it, kcal, p, c, f) }

    private fun withProfile(block: suspend (Long) -> Unit) = viewModelScope.launch { profiles.activeProfile.first()?.let { block(it.id) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NutritionistPlanScreen(onBack: () -> Unit, viewModel: NutritionistPlanViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Nutritionist plan", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (!s.loaded) {
            CircularProgressIndicator(Modifier.padding(padding).padding(32.dp))
        } else {
            NutritionistPlanContent(
                s, Modifier.padding(padding),
                onSave = viewModel::save, onDelete = viewModel::delete, onMove = viewModel::move,
                onActive = viewModel::setActive, onGoals = viewModel::saveGoals,
                onReadPlan = viewModel::readPlan, onAcceptImport = viewModel::acceptImport,
                onDismissAi = viewModel::dismissAi, onCancelAi = viewModel::cancelAi,
            )
        }
    }
}

/** What the item sheet is editing: an existing item, or a new one in a section. */
private data class Editing(val section: PlanSection, val item: TemplateItem?)

@Composable
internal fun NutritionistPlanContent(
    s: PlanEditorState,
    modifier: Modifier = Modifier,
    onSave: (TemplateItem, Food?) -> Unit = { _, _ -> },
    onDelete: (TemplateItem) -> Unit = {},
    onMove: (TemplateItem, Int) -> Unit = { _, _ -> },
    onActive: (Boolean) -> Unit = {},
    onGoals: (Int?, Int?, Int?, Int?) -> Unit = { _, _, _, _ -> },
    onReadPlan: (String) -> Unit = {},
    onAcceptImport: (Set<Int>, Boolean, Boolean) -> Unit = { _, _, _ -> },
    onDismissAi: () -> Unit = {},
    onCancelAi: () -> Unit = {},
) {
    var editing by remember { mutableStateOf<Editing?>(null) }
    var pasting by rememberSaveable { mutableStateOf(false) }
    val items = s.plan?.items.orEmpty()
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 64.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Follow this plan", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Meals and Today show exactly these items every day. Turn off to use AI plans instead.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = s.active, onCheckedChange = onActive, enabled = items.isNotEmpty())
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PastePlanCard(enabled = s.aiReady && s.nutriAi !is NutriAiState.Working) { pasting = true }
                NutriAiStatusCard(s.nutriAi, onCancel = onCancelAi, onDismiss = onDismissAi)
            }
        }
        item { GoalsCard(s, onGoals) }
        PlanSection.entries.forEach { section ->
            val list = s.plan?.itemsIn(section).orEmpty()
            item(key = section.name) {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(section.label, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        if (list.isNotEmpty()) {
                            Text(
                                "${list.sumOf { it.kcal }.roundToInt()} kcal · P ${oneDecimal(list.sumOf { it.proteinG })} g",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    list.forEachIndexed { i, item ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Column(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { editing = Editing(section, item) }.padding(vertical = 6.dp),
                        ) {
                            Text(
                                if (item.options.size > 1) "${item.name}: ${item.options.joinToString(" / ")}" else item.name,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                "${formatQuantity(item.quantity, item.unit)} · ${item.kcal.roundToInt()} kcal · P ${oneDecimal(item.proteinG)} · C ${oneDecimal(item.carbsG)} · F ${oneDecimal(item.fatG)}".keepUnits(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    TextButton(onClick = { editing = Editing(section, null) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Outlined.Add, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Add to ${section.label.lowercase()}")
                    }
                }
            }
        }
        item {
            Text(
                "Built-in foods are typical values per 100 g, there to save typing. Use the numbers on your nutritionist's sheet where they differ.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (pasting) {
        PastePlanSheet(onDismiss = { pasting = false }) { text ->
            onReadPlan(text)
            pasting = false
        }
    }
    ((s.nutriAi as? NutriAiState.Ready)?.proposal as? NutriProposal.Import)?.let { p ->
        ImportReviewSheet(p, hasItems = items.isNotEmpty(), onSave = onAcceptImport, onDiscard = onDismissAi)
    }
    editing?.let { e ->
        ItemSheet(
            section = e.section,
            existing = e.item,
            customFoods = s.customFoods,
            onDismiss = { editing = null },
            onSave = { item, asFood -> onSave(item, asFood); editing = null },
            onDelete = { onDelete(it); editing = null },
            onMove = { item, d -> onMove(item, d); editing = null },
        )
    }
}

@Composable
private fun GoalsCard(s: PlanEditorState, onGoals: (Int?, Int?, Int?, Int?) -> Unit) {
    val t = s.plan?.template
    val profile = s.profileTargets
    var kcal by rememberSaveable(t?.kcalGoal) { mutableStateOf(t?.kcalGoal?.toString().orEmpty()) }
    var protein by rememberSaveable(t?.proteinGoalG) { mutableStateOf(t?.proteinGoalG?.toString().orEmpty()) }
    var carbs by rememberSaveable(t?.carbsGoalG) { mutableStateOf(t?.carbsGoalG?.toString().orEmpty()) }
    var fat by rememberSaveable(t?.fatGoalG) { mutableStateOf(t?.fatGoalG?.toString().orEmpty()) }
    val items = s.plan?.items.orEmpty()
    SectionCard(title = "Daily goals") {
        Text(
            "From your nutritionist. Leave blank to use the profile's targets" + (profile?.let { " (${it.kcal} kcal, P ${it.proteinG} g)." } ?: "."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("Kcal", kcal, Modifier.weight(1.2f)) { kcal = it }
            NumberField("Protein g", protein, Modifier.weight(1f)) { protein = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("Carbs g", carbs, Modifier.weight(1f)) { carbs = it }
            NumberField("Fats g", fat, Modifier.weight(1f)) { fat = it }
        }
        val changed = listOf(kcal to t?.kcalGoal, protein to t?.proteinGoalG, carbs to t?.carbsGoalG, fat to t?.fatGoalG)
            .any { (text, saved) -> text.toIntOrNull() != saved }
        if (changed) {
            Button(onClick = { onGoals(kcal.toIntOrNull(), protein.toIntOrNull(), carbs.toIntOrNull(), fat.toIntOrNull()) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Save goals")
            }
        }
        if (items.isNotEmpty()) {
            Text(
                ("The plan adds up to ${items.sumOf { it.kcal }.roundToInt()} kcal · P ${items.sumOf { it.proteinG }.roundToInt()} g · " +
                    "C ${items.sumOf { it.carbsG }.roundToInt()} g · F ${items.sumOf { it.fatG }.roundToInt()} g a day.").keepUnits(),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun NumberField(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() || it == '.' }.take(7)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
    )
}

private fun num(text: String): Double? = text.toDoubleOrNull()?.takeIf { it >= 0 }
private fun show(v: Double): String = if (v == 0.0) "0" else oneDecimal(v)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ItemSheet(
    section: PlanSection,
    existing: TemplateItem?,
    customFoods: List<Food>,
    onDismiss: () -> Unit,
    onSave: (TemplateItem, Food?) -> Unit,
    onDelete: (TemplateItem) -> Unit,
    onMove: (TemplateItem, Int) -> Unit,
) {
    // Picking a food first, unless editing an item.
    var picking by rememberSaveable { mutableStateOf(existing == null) }
    var query by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var options by rememberSaveable { mutableStateOf(existing?.options?.joinToString(" / ").orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(existing?.quantity?.let(::show).orEmpty()) }
    var unit by rememberSaveable { mutableStateOf(existing?.unit ?: QuantityUnit.G) }
    var kcal by rememberSaveable { mutableStateOf(existing?.kcal?.let(::show).orEmpty()) }
    var protein by rememberSaveable { mutableStateOf(existing?.proteinG?.let(::show).orEmpty()) }
    var carbs by rememberSaveable { mutableStateOf(existing?.carbsG?.let(::show).orEmpty()) }
    var fat by rememberSaveable { mutableStateOf(existing?.fatG?.let(::show).orEmpty()) }
    var aisle by rememberSaveable { mutableStateOf(existing?.aisle ?: Aisle.OTHER) }
    // Per-100 values of the picked food, so changing the amount rescales until the
    // numbers are edited by hand.
    var base by remember { mutableStateOf<Food?>(null) }
    var saveAsFood by rememberSaveable { mutableStateOf(false) }

    fun rescale() {
        val b = base ?: return
        val q = num(amount) ?: return
        if (unit != QuantityUnit.G && unit != QuantityUnit.ML) return
        val n = b.scaled(q)
        kcal = n.kcal.roundToInt().toString(); protein = show(Math.round(n.proteinG * 10) / 10.0)
        carbs = show(Math.round(n.carbsG * 10) / 10.0); fat = show(Math.round(n.fatG * 10) / 10.0)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (existing == null) "Add to ${section.label.lowercase()}" else "Edit item", style = MaterialTheme.typography.headlineMedium)
            if (picking) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search foods") },
                    placeholder = { Text("paneer, oats, dal, fruit…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                )
                val results = FoodLibrary.search(query, customFoods).take(40)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    items(results, key = { it.id }) { food ->
                        Column(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable {
                                base = food
                                name = food.name
                                options = food.options.joinToString(" / ")
                                unit = food.unit
                                amount = show(food.serving)
                                aisle = food.aisle
                                rescale()
                                picking = false
                            }.padding(vertical = 6.dp),
                        ) {
                            Text(food.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                (if (food.options.isNotEmpty()) food.options.joinToString(" / ") + " · " else "") +
                                    "per 100 ${if (food.unit == QuantityUnit.ML) "ml" else "g"}: ${food.kcal.roundToInt()} kcal, P ${oneDecimal(food.proteinG)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = { name = query.trim().replaceFirstChar { it.uppercase() }; picking = false; saveAsFood = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget),
                ) { Text("Not listed: enter it myself") }
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = name, onValueChange = { name = it.take(80) }, label = { Text("Item") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                    )
                    OutlinedTextField(
                        value = options, onValueChange = { options = it.take(300) },
                        label = { Text("Choices (optional)") },
                        placeholder = { Text("Rice / wheat / oats / ragi") },
                        supportingText = { Text("For \"any one of\" items. Separate with /") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        NumberField("Amount", amount, Modifier.weight(1f)) { amount = it; rescale() }
                        Text(unitLabel(unit), style = MaterialTheme.typography.titleMedium)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        QuantityUnit.entries.forEach { u ->
                            FilterChip(selected = unit == u, onClick = { unit = u; rescale() }, label = { Text(unitLabel(u)) })
                        }
                    }
                    Text("Nutrition for this amount", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Kcal", kcal, Modifier.weight(1f)) { kcal = it; base = null }
                        NumberField("Protein", protein, Modifier.weight(1f)) { protein = it; base = null }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Carbs", carbs, Modifier.weight(1f)) { carbs = it; base = null }
                        NumberField("Fats", fat, Modifier.weight(1f)) { fat = it; base = null }
                    }
                    Text("Grocery aisle", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Aisle.entries.forEach { a -> FilterChip(selected = aisle == a, onClick = { aisle = a }, label = { Text(a.label) }) }
                    }
                    val canSaveFood = existing == null && (unit == QuantityUnit.G || unit == QuantityUnit.ML)
                    if (canSaveFood) {
                        Row(Modifier.clickable { saveAsFood = !saveAsFood }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(saveAsFood, { saveAsFood = it })
                            Text("Also save to my foods", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    val q = num(amount)
                    val valid = name.isNotBlank() && q != null && q > 0 && num(kcal) != null
                    Button(
                        onClick = {
                            val item = TemplateItem(
                                id = existing?.id ?: 0, templateId = existing?.templateId ?: 0, section = section, position = existing?.position ?: 0,
                                name = name.trim(), quantity = q!!, unit = unit, kcal = num(kcal)!!, proteinG = num(protein) ?: 0.0,
                                carbsG = num(carbs) ?: 0.0, fatG = num(fat) ?: 0.0, aisle = aisle,
                                options = options.split('/').map { it.trim() }.filter { it.isNotEmpty() },
                            )
                            val asFood = if (canSaveFood && saveAsFood) {
                                val f = 100.0 / q
                                Food("new", item.name, item.kcal * f, item.proteinG * f, item.carbsG * f, item.fatG * f, aisle = aisle, unit = unit)
                            } else null
                            onSave(item, asFood)
                        },
                        enabled = valid,
                        modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget),
                    ) { Text("Save", style = MaterialTheme.typography.titleMedium) }
                    if (existing != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onMove(existing, -1) }) { Icon(Icons.Outlined.ArrowUpward, "Move up") }
                            IconButton(onClick = { onMove(existing, 1) }) { Icon(Icons.Outlined.ArrowDownward, "Move down") }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { onDelete(existing) }) {
                                Icon(Icons.Outlined.Delete, null)
                                Spacer(Modifier.width(6.dp))
                                Text("Remove")
                            }
                        }
                    } else {
                        TextButton(onClick = { picking = true }) { Text("Back to food list") }
                    }
                }
            }
        }
    }
}

private fun unitLabel(u: QuantityUnit) = when (u) {
    QuantityUnit.G -> "g"
    QuantityUnit.ML -> "ml"
    QuantityUnit.PIECE -> "piece"
    QuantityUnit.TBSP -> "tbsp"
    QuantityUnit.TSP -> "tsp"
    QuantityUnit.CUP -> "cup"
}
