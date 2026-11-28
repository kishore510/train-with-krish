package dev.krishnabuilds.fitness.ui.meals

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.krishnabuilds.fitness.ui.components.EmptyState

@Composable
fun MealsScreen() {
    Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.Center) {
        EmptyState(
            emoji = "🍛",
            title = "Meal plans are next",
            body = "A week of home-cookable Indian meals built from your diet rules, with calories and macros per item, one-tap swaps, recipes and a grocery list.",
        )
    }
}
