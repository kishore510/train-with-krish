package dev.krishnabuilds.fitness.ui.profiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.diet.FoodCategory
import dev.krishnabuilds.fitness.domain.diet.FoodItem
import dev.krishnabuilds.fitness.domain.diet.Liking
import dev.krishnabuilds.fitness.domain.diet.NARROW_VEGETABLE_LIST
import dev.krishnabuilds.fitness.domain.diet.labelOf
import dev.krishnabuilds.fitness.domain.diet.liking
import dev.krishnabuilds.fitness.domain.diet.offers
import dev.krishnabuilds.fitness.domain.diet.onlyTheseMeats
import dev.krishnabuilds.fitness.domain.diet.vegetablesLeft
import dev.krishnabuilds.fitness.domain.diet.withLiking
import dev.krishnabuilds.fitness.ui.components.FieldLabel
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget

/** Fine → Love → Avoid → Fine: one tap at a time, so no menu is needed. */
internal fun Liking.next(): Liking = when (this) {
    Liking.FINE -> Liking.LOVE
    Liking.LOVE -> Liking.AVOID
    Liking.AVOID -> Liking.FINE
}

/** Love / Fine / Avoid per food. Only foods the diet allows, from the cuisines picked above, are shown. */
@Composable
internal fun FoodLikesSection(diet: DietRules, onChange: ((DietRules) -> DietRules) -> Unit) {
    SectionCard(title = "Likes & dislikes") {
        Text(
            "Tap a food once for Love, twice for Avoid, again for Fine. Loved foods come up often; Avoid is checked " +
                "on every dish like your exclusions, but stays separate from allergies.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FoodCategory.entries.forEach { category ->
            val items = FoodItem.inCategory(category).filter { diet.offers(it) }
            if (items.isNotEmpty()) CategoryBlock(category, items, diet, onChange)
        }
        if (diet.vegetablesLeft() < NARROW_VEGETABLE_LIST) {
            Text(
                "Only ${diet.vegetablesLeft()} vegetables are left. A narrow list makes it harder to get enough fibre, " +
                    "vitamins and minerals; consider moving a few back to Fine.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryBlock(category: FoodCategory, items: List<FoodItem>, diet: DietRules, onChange: ((DietRules) -> DietRules) -> Unit) {
    // Meat and proteins are short lists people set first; vegetables and fruit start folded.
    var open by rememberSaveable(category) { mutableStateOf(category == FoodCategory.MEAT_FISH || category == FoodCategory.VEG_PROTEIN) }
    val loved = items.count { diet.liking(it) == Liking.LOVE }
    val avoided = items.count { diet.liking(it) == Liking.AVOID }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { open = !open }, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    FieldLabel(diet.labelOf(category))
                    if (loved + avoided > 0) {
                        Text(
                            listOfNotNull(loved.takeIf { it > 0 }?.let { "$it loved" }, avoided.takeIf { it > 0 }?.let { "$it avoided" }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, if (open) "Fold" else "Show")
            }
        }
        if (!open) return@Column
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { item -> LikingChip(diet.labelOf(item), diet.liking(item)) { onChange { d -> d.withLiking(item, d.liking(item).next()) } } }
        }
        if (category == FoodCategory.MEAT_FISH && items.any { it.isMeatOrFish && diet.liking(it) == Liking.LOVE }) {
            TextButton(
                onClick = { onChange { d -> d.onlyTheseMeats(FoodItem.meatAndFish.filter { d.liking(it) == Liking.LOVE }.toSet()) } },
                modifier = Modifier.heightIn(min = TapTarget),
            ) { Text("Only my loved meats: avoid the rest") }
            Text(
                "Then tap any you're happy to have now and then (e.g. lamb or fish) to set it back to Fine.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LikingChip(label: String, liking: Liking, onTap: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    // Love is a filled chip; Avoid is an outlined chip in the error colour, so the two
    // can't be mistaken for each other whatever the profile's accent is.
    val avoid = liking == Liking.AVOID
    val colors = if (avoid) {
        FilterChipDefaults.filterChipColors(labelColor = MaterialTheme.colorScheme.error, iconColor = MaterialTheme.colorScheme.error)
    } else {
        FilterChipDefaults.filterChipColors()
    }
    FilterChip(
        selected = liking == Liking.LOVE,
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onTap()
        },
        border = if (avoid) FilterChipDefaults.filterChipBorder(enabled = true, selected = false, borderColor = MaterialTheme.colorScheme.error) else FilterChipDefaults.filterChipBorder(enabled = true, selected = liking == Liking.LOVE),
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        leadingIcon = when (liking) {
            Liking.LOVE -> ({ Icon(Icons.Filled.Favorite, null, Modifier.size(18.dp)) })
            Liking.AVOID -> ({ Icon(Icons.Filled.Block, null, Modifier.size(18.dp)) })
            Liking.FINE -> null
        },
        colors = colors,
        modifier = Modifier.semantics { stateDescription = liking.label },
    )
}
