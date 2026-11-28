package dev.krishnabuilds.fitness.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** The swappable accent slot (Plotwise pattern). Each profile picks one, so the
 *  primary colour, rings, hero gradient and selected nav pill follow whoever's day
 *  you're viewing. */
@Immutable
data class Accent(
    val accent: Color,
    val onAccent: Color,
    val container: Color,
    val onContainer: Color,
    /** Signature gradient for hero cards; text on it uses [onContainer]. */
    val gradient: List<Color>,
)

private fun List<Long>.toAccent() = map { Color(it) }.let { c -> Accent(c[0], c[1], c[2], c[3], listOf(c[4], c[5])) }

/** Names shown in the profile editor, in the same order as the accents below. */
val AccentNames = listOf("Volt", "Coral", "Aqua", "Violet", "Sunrise")
private val LightAccents = listOf(VoltLight, CoralLight, AquaLight, VioletLight, SunriseLight).map { it.toAccent() }
private val DarkAccents = listOf(VoltDark, CoralDark, AquaDark, VioletDark, SunriseDark).map { it.toAccent() }

/** Number of profile accents, for picking a default colour for a new profile. */
val AccentCount: Int get() = AccentNames.size

fun accentFor(index: Int, dark: Boolean): Accent =
    (if (dark) DarkAccents else LightAccents)[Math.floorMod(index, LightAccents.size)]

/** App-specific tones that aren't Material roles. */
@Immutable
data class AppColors(
    val water: Color,
    val waterTrack: Color,
    val protein: Color,
    val carbs: Color,
    val fat: Color,
    val streak: Color,
    val cautionContainer: Color,
    val onCautionContainer: Color,
    val track: Color,
)

private val LightAppColors = AppColors(
    water = WaterLight, waterTrack = WaterTrackLight, protein = ProteinLight, carbs = CarbsLight, fat = FatLight,
    streak = StreakLight, cautionContainer = CautionContainerLight, onCautionContainer = OnCautionContainerLight,
    track = FrostRaised,
)

private val DarkAppColors = AppColors(
    water = WaterDark, waterTrack = WaterTrackDark, protein = ProteinDark, carbs = CarbsDark, fat = FatDark,
    streak = StreakDark, cautionContainer = CautionContainerDark, onCautionContainer = OnCautionContainerDark,
    track = CarbonRaised,
)

private fun lightScheme(a: Accent): ColorScheme = lightColorScheme(
    primary = a.accent, onPrimary = a.onAccent, primaryContainer = a.container, onPrimaryContainer = a.onContainer,
    secondary = InkMuted, onSecondary = Snow, secondaryContainer = a.container, onSecondaryContainer = a.onContainer,
    tertiary = WaterLight, onTertiary = Snow, tertiaryContainer = WaterTrackLight, onTertiaryContainer = Ink,
    error = ErrorLight, onError = Snow,
    background = Frost, onBackground = Ink,
    surface = Snow, onSurface = Ink, surfaceVariant = FrostRaised, onSurfaceVariant = InkMuted,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Snow, surfaceContainerLow = Snow, surfaceContainer = Snow,
    surfaceContainerHigh = Snow, surfaceContainerHighest = FrostRaised,
    surfaceBright = Snow, surfaceDim = Frost,
    inverseSurface = Ink, inverseOnSurface = Snow, inversePrimary = a.container,
    outline = Outline, outlineVariant = Hairline, scrim = Ink,
)

private fun darkScheme(a: Accent): ColorScheme = darkColorScheme(
    primary = a.accent, onPrimary = a.onAccent, primaryContainer = a.container, onPrimaryContainer = a.onContainer,
    secondary = MistMuted, onSecondary = Carbon, secondaryContainer = a.container, onSecondaryContainer = a.onContainer,
    tertiary = WaterDark, onTertiary = Carbon, tertiaryContainer = WaterTrackDark, onTertiaryContainer = Mist,
    error = ErrorDark, onError = Carbon,
    background = Carbon, onBackground = Mist,
    surface = CarbonSurface, onSurface = Mist, surfaceVariant = CarbonRaised, onSurfaceVariant = MistMuted,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = CarbonSurface, surfaceContainerLow = CarbonSurface, surfaceContainer = CarbonSurface,
    surfaceContainerHigh = CarbonSurface, surfaceContainerHighest = CarbonRaised,
    surfaceBright = CarbonRaised, surfaceDim = Carbon,
    inverseSurface = Mist, inverseOnSurface = Carbon, inversePrimary = a.container,
    outline = OutlineDark, outlineVariant = HairlineDark, scrim = Color.Black,
)

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

/** Whether the app (not necessarily the system) is currently dark. */
val LocalDarkTheme = staticCompositionLocalOf { false }

val LocalAccent = staticCompositionLocalOf { LightAccents.first() }

object AppTheme {
    val accent: Accent
        @Composable @ReadOnlyComposable get() = LocalAccent.current

    val colors: AppColors
        @Composable @ReadOnlyComposable get() = LocalAppColors.current

    val isDark: Boolean
        @Composable @ReadOnlyComposable get() = LocalDarkTheme.current
}

@Composable
fun FitnessTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accentIndex: Int = 0,
    content: @Composable () -> Unit,
) {
    val accent = accentFor(accentIndex, darkTheme)
    CompositionLocalProvider(
        LocalAppColors provides if (darkTheme) DarkAppColors else LightAppColors,
        LocalDarkTheme provides darkTheme,
        LocalAccent provides accent,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) darkScheme(accent) else lightScheme(accent),
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
