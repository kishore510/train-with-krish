package dev.krishnabuilds.fitness.ui.workout

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.krishnabuilds.fitness.ui.components.EmptyState

@Composable
fun WorkoutScreen() {
    Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.Center) {
        EmptyState(
            emoji = "🏋️",
            title = "Workouts are coming",
            body = "Warm-up, main sets and cool-down for each training day, with rest timers, form cues and set and weight logging.",
        )
    }
}
