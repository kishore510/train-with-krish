package dev.krishnabuilds.fitness.ui.meals

import dev.krishnabuilds.fitness.ui.components.keepUnits
import dev.krishnabuilds.fitness.ui.components.TextWithAction
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.krishnabuilds.fitness.data.db.MealEntity
import dev.krishnabuilds.fitness.domain.nutrition.Targets
import dev.krishnabuilds.fitness.domain.plan.Ingredient
import dev.krishnabuilds.fitness.domain.plan.formatQuantity
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.theme.AppTheme
import java.util.Locale
import kotlin.math.roundToInt

enum class DayView(val label: String) { FOOD("Food view"), NUTRI("Nutri view") }

@Composable
fun DayViewToggle(view: DayView, onChange: (DayView) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        DayView.entries.forEachIndexed { i, v ->
            SegmentedButton(
                selected = view == v,
                onClick = { onChange(v) },
                shape = SegmentedButtonDefaults.itemShape(i, DayView.entries.size),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(v.label) }
        }
    }
}

/** Planned calories against the nutritionist's goal, with macros; over-goal numbers turn red. */
@Composable
fun PlanSummaryCard(planned: Totals, eaten: Totals, targets: Targets) {
    SectionCard {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("${planned.kcal}", style = MaterialTheme.typography.displayMedium)
                Text("Calories planned", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${targets.kcal} kcal", style = MaterialTheme.typography.titleLarge)
                Text("Goal", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        MacroBar("Eaten so far", eaten.kcal, planned.kcal.coerceAtLeast(1), "kcal", AppTheme.accent.accent)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            GoalFigure("Protein", planned.proteinG, targets.proteinG)
            GoalFigure("Carbs", planned.carbsG, targets.carbsG)
            GoalFigure("Fats", planned.fatG, targets.fatG)
        }
    }
}

@Composable
private fun GoalFigure(label: String, value: Int, goal: Int) {
    val over = goal > 0 && value > goal * 1.05
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$value", style = MaterialTheme.typography.titleMedium, color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            Text(" / $goal g", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Nutri view: how the day's calories split, and what each section brings. */
@Composable
fun PlanNutriCard(meals: List<MealEntity>, planned: Totals, targets: Targets) {
    val (protein, carbs, fat) = macroColors()
    val total = (4.0 * planned.proteinG + 4.0 * planned.carbsG + 9.0 * planned.fatG).coerceAtLeast(1.0)
    fun pct(k: Double) = (k / total * 100).roundToInt()
    SectionCard(title = "Nutrition") {
        MacroBar("Protein · ${planned.proteinG} g", pct(4.0 * planned.proteinG), 100, "% of kcal", protein)
        MacroBar("Carbs · ${planned.carbsG} g", pct(4.0 * planned.carbsG), 100, "% of kcal", carbs)
        MacroBar("Fats · ${planned.fatG} g", pct(9.0 * planned.fatG), 100, "% of kcal", fat)
        Text(
            "Against the goal: protein ${signed(planned.proteinG - targets.proteinG)} g, carbs ${signed(planned.carbsG - targets.carbsG)} g, fats ${signed(planned.fatG - targets.fatG)} g.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    SectionCard(title = "By meal") {
        meals.forEach { m ->
            Row(Modifier.fillMaxWidth()) {
                Text(m.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text("${m.kcal} kcal · P ${oneDecimal(m.proteinG)} g", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun signed(v: Int) = if (v > 0) "+$v" else "$v"

fun oneDecimal(v: Double): String = String.format(Locale.getDefault(), "%.1f", v).removeSuffix(".0").removeSuffix(",0")

/** One section of the day (Breakfast, Lunch…), laid out like the nutritionist's sheet. */
@Composable
fun SectionMealCard(
    meal: MealEntity,
    time: String?,
    onToggleEaten: () -> Unit,
    onChoose: (itemIndex: Int, optionIndex: Int) -> Unit,
    onOpen: () -> Unit,
    canSwap: Boolean = false,
    working: Boolean = false,
    onSwap: () -> Unit = {},
    onBackToPlan: () -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (meal.eaten) 2.dp else 1.dp, if (meal.eaten) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextWithAction(action = {
                FilledTonalButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onToggleEaten()
                    },
                    colors = if (meal.eaten) ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) else ButtonDefaults.filledTonalButtonColors(),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (meal.eaten) "Eaten" else "Mark eaten", style = MaterialTheme.typography.labelLarge)
                }
            }) {
                Column {
                    Text(meal.title, style = MaterialTheme.typography.titleLarge)
                    meal.dishName?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                    Text(
                        listOfNotNull(time?.replace(' ', '\u00A0'), "${meal.kcal}\u00A0kcal", "P\u00A0${oneDecimal(meal.proteinG)}\u00A0g").joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            meal.aiChange?.let { AiChangeBadge(it, onBackToPlan) }
            meal.ingredients.forEachIndexed { i, item -> PlanItemRow(item) { opt -> onChoose(i, opt) } }
            if (working) {
                Text("Working on it…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else if (canSwap) {
                OutlinedButton(onClick = onSwap, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(Icons.Outlined.SwapHoriz, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Swap for something else", style = MaterialTheme.typography.labelLarge)
                }
            }
            Surface(
                onClick = onOpen,
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget),
            ) {
                Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Outlined.Notes, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (meal.hasDish) "Recipe, notes & feedback" else "Notes & feedback", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Text(
                        meal.note.ifBlank { "No notes" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
    }
}

/** One item: name (or its options to pick from), amount and kcal, then P/C/F. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanItemRow(item: Ingredient, onChoose: ((Int) -> Unit)? = null) {
    val haptics = LocalHapticFeedback.current
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.name, style = MaterialTheme.typography.titleSmall)
            if (item.options.size > 1) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    item.options.forEachIndexed { i, option ->
                        FilterChip(
                            selected = i == item.chosen,
                            enabled = onChoose != null,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                onChoose?.invoke(i)
                            },
                            label = { Text(option, style = MaterialTheme.typography.labelMedium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier.heightIn(min = 36.dp),
                        )
                    }
                }
            }
            Text(
                (formatQuantity(item.quantity, item.unit) + (item.kcal?.let { " · ${it.roundToInt()} kcal" } ?: "")).keepUnits(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            if (item.proteinG != null) {
                Text(
                    "P ${oneDecimal(item.proteinG)} g · C ${oneDecimal(item.carbsG ?: 0.0)} g · F ${oneDecimal(item.fatG ?: 0.0)} g".keepUnits(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun NutritionistPrompt(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Have a plan from a nutritionist?", style = MaterialTheme.typography.titleMedium)
            Text(
                "Enter it once, item by item, and every day follows it exactly, with calories and macros per item.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
