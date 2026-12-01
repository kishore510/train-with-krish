package dev.krishnabuilds.fitness.ui.meals

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.krishnabuilds.fitness.domain.diet.ExclusionChecker
import dev.krishnabuilds.fitness.domain.plan.MealSlot
import dev.krishnabuilds.fitness.ui.theme.AppTheme

/** No stock photos: each dish gets an emoji picked from words in its name. */
fun dishEmoji(name: String, slot: MealSlot): String {
    val words = " ${ExclusionChecker.normalize(name)} "
    val rules = listOf(
        listOf("dosa", "uttapam", "chilla", "cheela", "pancake", "pesarattu") to "🥞",
        listOf("idli", "dhokla") to "🍙",
        listOf("smoothie", "shake", "lassi", "chaas", "buttermilk") to "🥤",
        listOf("salad", "kosambari", "sprouts") to "🥗",
        listOf("soup", "rasam", "shorba") to "🍜",
        listOf("oats", "porridge", "daliya", "dalia", "muesli", "granola") to "🥣",
        listOf("poha", "upma", "pulao", "biryani", "khichdi", "rice", "chawal", "bisi bele") to "🍚",
        listOf("roti", "chapati", "phulka", "paratha", "thepla", "wrap", "kathi", "frankie") to "🥙",
        listOf("sandwich", "toast") to "🥪",
        listOf("paneer", "tofu") to "🧀",
        listOf("dal", "sambar", "rajma", "chole", "chana", "curry", "kadhi") to "🍲",
        listOf("omelette", "egg", "bhurji") to "🍳",
        listOf("fruit", "apple", "banana", "papaya") to "🍎",
        listOf("nuts", "makhana", "trail") to "🥜",
        listOf("yogurt", "curd", "dahi", "raita") to "🥛",
        listOf("tikki", "cutlet", "kebab") to "🧆",
    )
    rules.firstOrNull { (keys, _) -> keys.any { words.contains(" $it") } }?.let { return it.second }
    return when (slot) {
        MealSlot.BREAKFAST -> "🍳"
        MealSlot.SNACK -> "🍏"
        else -> "🍛"
    }
}

@Composable
fun DishBadge(name: String, slot: MealSlot, modifier: Modifier = Modifier, size: Dp = 52.dp) {
    Box(
        modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(dishEmoji(name, slot), style = if (size > 60.dp) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineMedium)
    }
}

/** A labelled horizontal bar: value against target. */
@Composable
fun MacroBar(label: String, value: Int, target: Int, unit: String, color: Color, modifier: Modifier = Modifier, note: String? = null) {
    val fraction by animateFloatAsState(if (target > 0) (value / target.toFloat()).coerceIn(0f, 1f) else 0f, label = "bar")
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text("$value / $target $unit", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = 0.18f))) {
            Box(Modifier.fillMaxWidth(fraction).height(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
        }
        if (note != null) Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun macroColors(): Triple<Color, Color, Color> = AppTheme.colors.let { Triple(it.protein, it.carbs, it.fat) }
