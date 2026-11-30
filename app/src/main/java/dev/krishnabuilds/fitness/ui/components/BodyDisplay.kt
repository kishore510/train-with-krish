package dev.krishnabuilds.fitness.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import dev.krishnabuilds.fitness.domain.units.BodyUnits

/**
 * How weight and tape numbers are shown on this phone: the units, and whether the
 * actual numbers show or only what was gained or lost. Provided at the app root from
 * settings; the default (metric, numbers hidden) is what a fresh install gets.
 */
data class BodyDisplay(
    val units: BodyUnits = BodyUnits(),
    val showNumbers: Boolean = false,
    val setShowNumbers: (Boolean) -> Unit = {},
)

val LocalBodyDisplay = compositionLocalOf { BodyDisplay() }

/** The eye on a card: shows or hides actual body numbers everywhere at once. */
@Composable
fun NumbersToggle() {
    val d = LocalBodyDisplay.current
    IconButton(onClick = { d.setShowNumbers(!d.showNumbers) }) {
        Icon(
            if (d.showNumbers) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
            contentDescription = if (d.showNumbers) "Hide actual numbers" else "Show actual numbers",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
