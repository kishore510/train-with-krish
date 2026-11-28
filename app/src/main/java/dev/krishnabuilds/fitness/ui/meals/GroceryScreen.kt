package dev.krishnabuilds.fitness.ui.meals

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.repo.MealRepository
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.domain.plan.GroceryAisle
import dev.krishnabuilds.fitness.domain.plan.GroceryItem
import dev.krishnabuilds.fitness.domain.plan.GroceryList
import dev.krishnabuilds.fitness.ui.components.EmptyState
import dev.krishnabuilds.fitness.ui.components.SectionCard
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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

enum class GroceryRange(val label: String, val days: Long) { TODAY("Today", 1), THREE("3 days", 3), WEEK("7 days", 7) }

data class GroceryState(
    val range: GroceryRange = GroceryRange.WEEK,
    val aisles: List<GroceryAisle> = emptyList(),
    val checked: Set<String> = emptySet(),
    val mealCount: Int = 0,
    val loaded: Boolean = false,
) {
    val remaining: Int get() = aisles.sumOf { a -> a.items.count { it.key !in checked } }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GroceryViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val meals: MealRepository,
    private val clock: Clock,
) : ViewModel() {
    private val range = MutableStateFlow(GroceryRange.WEEK)

    val state: StateFlow<GroceryState> = combine(profiles.activeProfile, range) { p, r -> p to r }.flatMapLatest { (profile, r) ->
        if (profile == null) return@flatMapLatest flowOf(GroceryState(loaded = true))
        val today = LocalDate.now(clock)
        combine(meals.mealsBetween(profile.id, today, today.plusDays(r.days - 1)), meals.checkedGroceries(profile.id)) { list, checks ->
            // Already-eaten meals don't need shopping for.
            val open = list.filter { !it.eaten }
            GroceryState(r, GroceryList.build(open.map { it.toMeal() }), checks.toSet(), open.size, loaded = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GroceryState())

    fun setRange(r: GroceryRange) {
        range.value = r
    }

    fun toggle(item: GroceryItem) = withProfile { meals.setGroceryChecked(it, item.key, item.key !in state.value.checked) }

    fun clearTicks() = withProfile { meals.clearGroceryChecks(it) }

    private fun withProfile(block: suspend (Long) -> Unit) = viewModelScope.launch {
        profiles.activeProfile.first()?.let { block(it.id) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroceryScreen(onBack: () -> Unit, viewModel: GroceryViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Grocery list", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                actions = {
                    IconButton(
                        enabled = s.remaining > 0,
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, GroceryList.asText(s.aisles, s.checked))
                            context.startActivity(Intent.createChooser(send, "Share grocery list"))
                        },
                    ) { Icon(Icons.Outlined.Share, "Share list") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        GroceryContent(s, Modifier.padding(padding), viewModel::setRange, viewModel::toggle, viewModel::clearTicks)
    }
}

@Composable
internal fun GroceryContent(
    s: GroceryState,
    modifier: Modifier = Modifier,
    onRange: (GroceryRange) -> Unit = {},
    onToggle: (GroceryItem) -> Unit = {},
    onClear: () -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                GroceryRange.entries.forEachIndexed { i, r ->
                    SegmentedButton(
                        selected = s.range == r,
                        onClick = { onRange(r) },
                        shape = SegmentedButtonDefaults.itemShape(i, GroceryRange.entries.size),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(r.label) }
                }
            }
        }
        if (s.loaded && s.aisles.isEmpty()) {
            item { EmptyState("🛒", "Nothing to buy", "No uneaten meals are planned in this range.") }
        } else {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${s.remaining} to buy · for ${s.mealCount} meals",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (s.checked.isNotEmpty()) TextButton(onClick = onClear) { Text("Clear ticks") }
                }
            }
            items(s.aisles, key = { it.aisle.name }) { aisle ->
                SectionCard(title = aisle.aisle.label) {
                    Column {
                        // Ticked items sink to the bottom of their aisle.
                        aisle.items.sortedBy { it.key in s.checked }.forEach { item ->
                            val done = item.key in s.checked
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    onToggle(item)
                                },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = done, onCheckedChange = { onToggle(item) })
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        item.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        textDecoration = if (done) TextDecoration.LineThrough else null,
                                        color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (item.mealCount > 1) {
                                        Text("in ${item.mealCount} meals", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Text(item.amountText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
