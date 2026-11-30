package dev.krishnabuilds.fitness.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.foundation.border
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.krishnabuilds.fitness.R
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.ui.theme.accentFor
import kotlinx.coroutines.delay

/** Minimum height for anything tappable: comfortably above the 48dp guideline. */
val TapTarget: Dp = 56.dp

/** An animated circular progress ring. [progress] may exceed 1 (it just stays full). */
@Composable
fun ProgressRing(
    progress: Float,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 132.dp,
    stroke: Dp = 12.dp,
    /** Optional sweep gradient for the filled arc (e.g. the calorie ring). */
    brush: Brush? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 120f),
        label = "ring",
    )
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val arcSize = Size(this.size.width - s, this.size.height - s)
            val topLeft = Offset(s / 2, s / 2)
            drawArc(trackColor, 0f, 360f, false, topLeft, arcSize, style = Stroke(s))
            if (animated > 0f) {
                if (brush != null) {
                    // Sweep gradients start at 3 o'clock; rotate so the arc starts at 12.
                    rotate(-90f) { drawArc(brush, 0f, 360f * animated, false, topLeft, arcSize, style = Stroke(s, cap = StrokeCap.Round)) }
                } else {
                    drawArc(color, -90f, 360f * animated, false, topLeft, arcSize, style = Stroke(s, cap = StrokeCap.Round))
                }
            }
        }
        content()
    }
}

/** A quiet card: paper surface, hairline border, no elevation. */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    container: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = container,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        // Cards grow and shrink smoothly when their content changes (a message, a loaded list).
        Column(Modifier.animateContentSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

/** The profile's emoji on its own accent tint. */
@Composable
fun ProfileAvatar(profile: Profile?, dark: Boolean, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    val accent = accentFor(profile?.colorIndex ?: 0, dark)
    Box(
        modifier.size(size).clip(CircleShape).background(accent.container),
        contentAlignment = Alignment.Center,
    ) {
        Text(profile?.avatarEmoji ?: "🙂", style = MaterialTheme.typography.titleLarge)
    }
}

/**
 * The avatar at the top of the Meals, Workout and Journal tabs: one tap opens settings.
 * A small gear on its corner says so, so nobody has to guess the avatar is a button.
 */
@Composable
fun SettingsAvatar(profile: Profile?, dark: Boolean, onClick: () -> Unit, size: Dp = 40.dp) {
    Box(
        Modifier.size(TapTarget).clip(CircleShape).clickable(onClickLabel = "Open settings", onClick = onClick)
            .semantics { contentDescription = "Settings" },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(size)) {
            ProfileAvatar(profile, dark, Modifier.clearAndSetSemantics {}, size = size)
            Box(
                Modifier.align(Alignment.BottomEnd).size(18.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A "?" button at the top of every tab: help, what's new and the health guides. */
@Composable
fun HelpButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(TapTarget)) {
        Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = "Help and guides")
    }
}

/** A plain gear button that opens settings (next to the bell on Today). */
@Composable
fun SettingsButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(TapTarget)) {
        Icon(Icons.Outlined.Settings, contentDescription = "Settings")
    }
}

/** One-of-many choice as large chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceChips(
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val isSelected = option == selected
            FilterChip(
                selected = isSelected,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onSelect(option)
                },
                label = { Text(label(option), style = MaterialTheme.typography.labelLarge) },
                leadingIcon = if (isSelected) ({ Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) }) else null,
                modifier = Modifier.height(44.dp),
                shape = MaterialTheme.shapes.small,
                colors = chipColors(),
            )
        }
    }
}

/** Many-of-many choice. [locked] options are shown selected but can't be toggled
 *  (e.g. exclusions implied by the diet type). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> MultiChips(
    options: List<T>,
    selected: Set<T>,
    label: (T) -> String,
    onToggle: (T) -> Unit,
    modifier: Modifier = Modifier,
    locked: Set<T> = emptySet(),
) {
    val haptics = LocalHapticFeedback.current
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val isLocked = option in locked
            val isSelected = isLocked || option in selected
            FilterChip(
                selected = isSelected,
                enabled = !isLocked,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onToggle(option)
                },
                label = { Text(label(option), style = MaterialTheme.typography.labelLarge) },
                leadingIcon = when {
                    isLocked -> ({ Icon(Icons.Filled.Lock, null, Modifier.size(16.dp)) })
                    isSelected -> ({ Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) })
                    else -> null
                },
                modifier = Modifier.height(44.dp),
                shape = MaterialTheme.shapes.small,
                colors = chipColors(),
            )
        }
    }
}

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
    disabledSelectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
    disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    disabledLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** − value + with big buttons. */
@Composable
fun Stepper(value: Int, range: IntRange, onChange: (Int) -> Unit, suffix: String, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(
            onClick = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onChange(value - 1) },
            enabled = value > range.first,
            modifier = Modifier.size(48.dp),
        ) { Icon(Icons.Outlined.Remove, contentDescription = "Less") }
        Text(
            "$value $suffix",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(120.dp),
        )
        FilledTonalIconButton(
            onClick = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onChange(value + 1) },
            enabled = value < range.last,
            modifier = Modifier.size(48.dp),
        ) { Icon(Icons.Outlined.Add, contentDescription = "More") }
    }
}

@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier, hint: String? = null) {
    Column(modifier) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Warm empty state for screens whose content arrives in a later phase. */
@Composable
fun EmptyState(emoji: String, title: String, body: String, modifier: Modifier = Modifier, extra: @Composable ColumnScope.() -> Unit = {}) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(emoji, style = MaterialTheme.typography.displayMedium)
        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        extra()
    }
}

/** Branded overlay for a moment on cold start: icon, app name and tagline, then
 *  fades out over Today. The name comes from the app_name resource. */
@Composable
fun LaunchBrand() {
    val visible = remember { MutableTransitionState(true) }
    LaunchedEffect(Unit) {
        delay(650)
        visible.targetState = false
    }
    AnimatedVisibility(visibleState = visible, exit = fadeOut(tween(350)) + scaleOut(targetScale = 1.04f, animationSpec = tween(350))) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // Like a launcher: the adaptive layers are 108dp, of which the middle 72dp show.
                Box(Modifier.size(112.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.requiredSize(168.dp))
                    Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(168.dp))
                }
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
                Text(
                    stringResource(R.string.app_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The 1–5 mood scale, saddest first. */
val Moods = listOf("😞", "😕", "😐", "🙂", "😄")

/** One step of a 1–5 scale as a round tap target. */
@Composable
fun ScalePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.size(TapTarget),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        }
    }
}
