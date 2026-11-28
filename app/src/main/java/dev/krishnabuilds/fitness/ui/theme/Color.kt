package dev.krishnabuilds.fitness.ui.theme

import androidx.compose.ui.graphics.Color

// "Energy" palette: the ONLY file that declares colour values. Everything else reads
// MaterialTheme.colorScheme or AppTheme.colors (Theme.kt). Crisp cool neutrals so the
// bright accents pop; each profile picks one accent with its own signature gradient.

// ── Light neutrals ──────────────────────────────────────────────────────────────
internal val Frost = Color(0xFFF3F7F5)          // background: fresh, faintly mint white
internal val Snow = Color(0xFFFFFFFF)           // cards, sheets
internal val FrostRaised = Color(0xFFE6EEEA)    // tonal fills (chips, tracks)
internal val Ink = Color(0xFF0E1A16)            // deep green-black text
internal val InkMuted = Color(0xFF475752)       // secondary text, 7.3:1 on Frost
internal val Outline = Color(0xFF768680)        // control boundary, 3.6:1 on Frost
internal val Hairline = Color(0xFFDAE4E0)       // decorative dividers only

// ── Dark neutrals ───────────────────────────────────────────────────────────────
internal val Carbon = Color(0xFF0A110F)
internal val CarbonSurface = Color(0xFF131C19)
internal val CarbonRaised = Color(0xFF1D2824)
internal val Mist = Color(0xFFE4EFEA)
internal val MistMuted = Color(0xFFA3B4AE)
internal val OutlineDark = Color(0xFF7E8F89)
internal val HairlineDark = Color(0xFF26322E)

// ── Profile accents ─────────────────────────────────────────────────────────────
// Each: accent, onAccent, container, onContainer, gradientStart, gradientEnd.
// Light accents pass 4.5:1 on Snow; gradients carry onContainer text (≥ 7:1).
internal val VoltLight = listOf(0xFF2A7F00, 0xFFFFFFFF, 0xFFD7F98A, 0xFF132300, 0xFFD7F98A, 0xFF9CF0CF)
internal val VoltDark = listOf(0xFFB8F035, 0xFF1A2B00, 0xFF2F4D00, 0xFFD7F98A, 0xFF2F4D00, 0xFF00503A)
internal val CoralLight = listOf(0xFFD03A3F, 0xFFFFFFFF, 0xFFFFDAD6, 0xFF410004, 0xFFFFD2CC, 0xFFFFE3A6)
internal val CoralDark = listOf(0xFFFF8A80, 0xFF5C0A0E, 0xFF7F1D22, 0xFFFFDAD6, 0xFF7F1D22, 0xFF6B3A00)
internal val AquaLight = listOf(0xFF00658F, 0xFFFFFFFF, 0xFFC5E7FF, 0xFF001E2F, 0xFFC0E5FF, 0xFFAEF2E6)
internal val AquaDark = listOf(0xFF7FD0FF, 0xFF00344C, 0xFF004C6C, 0xFFC5E7FF, 0xFF004C6C, 0xFF005046)
internal val VioletLight = listOf(0xFF6A3FD8, 0xFFFFFFFF, 0xFFE8DEFF, 0xFF21005E, 0xFFE3D7FF, 0xFFFFD6F1)
internal val VioletDark = listOf(0xFFCFBDFF, 0xFF380090, 0xFF5129BE, 0xFFE8DEFF, 0xFF4A23AE, 0xFF6E1A5C)
internal val SunriseLight = listOf(0xFFB35000, 0xFFFFFFFF, 0xFFFFDCC4, 0xFF341100, 0xFFFFD6B5, 0xFFFFF0A0)
internal val SunriseDark = listOf(0xFFFFB783, 0xFF4F2500, 0xFF713700, 0xFFFFDCC4, 0xFF713700, 0xFF5A4500)

// ── Semantic tones ──────────────────────────────────────────────────────────────
internal val WaterLight = Color(0xFF0086D6)
internal val WaterDark = Color(0xFF5CC6FF)
internal val WaterTrackLight = Color(0xFFD6EEFC)
internal val WaterTrackDark = Color(0xFF12293A)
internal val ProteinLight = Color(0xFFE5484D)
internal val ProteinDark = Color(0xFFFF7B7F)
internal val CarbsLight = Color(0xFF1FA35A)
internal val CarbsDark = Color(0xFF5BE08F)
internal val FatLight = Color(0xFFE0A100)
internal val FatDark = Color(0xFFFFCC4D)
internal val StreakLight = Color(0xFFFF5A1F)
internal val StreakDark = Color(0xFFFF8A4C)
internal val CautionContainerLight = Color(0xFFFFEFC2)
internal val OnCautionContainerLight = Color(0xFF3F2C00)
internal val CautionContainerDark = Color(0xFF3F3210)
internal val OnCautionContainerDark = Color(0xFFFFE3A0)
internal val ErrorLight = Color(0xFFBA1A1A)
internal val ErrorDark = Color(0xFFFFB4AB)
