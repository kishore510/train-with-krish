package dev.krishnabuilds.fitness.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.krishnabuilds.fitness.R

// One variable font (Inter), dialled per role: heavy, tightly tracked display for big
// numbers and headings (scoreboard feel), regular for body. Body text never below
// 16sp; all sizes in sp so they follow the system font size. Same type-scale structure
// as Plotwise, sportier voice.

@OptIn(ExperimentalTextApi::class)
private fun inter(weight: Int, opticalSize: Float = 16f): FontFamily = FontFamily(
    Font(
        resId = R.font.inter_variable,
        weight = FontWeight(weight),
        variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.Setting("opsz", opticalSize)),
    ),
)

private val InterBlack = inter(850, 32f)
private val InterExtraBold = inter(780, 28f)
private val InterBold = inter(700, 22f)
private val InterSemiBold = inter(600)
private val InterMedium = inter(500)
private val InterRegular = inter(400)

val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = InterBlack, fontWeight = FontWeight(850), fontSize = 48.sp, lineHeight = 52.sp, letterSpacing = (-1.5).sp),
    displayMedium = TextStyle(fontFamily = InterBlack, fontWeight = FontWeight(850), fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-1).sp),
    headlineLarge = TextStyle(fontFamily = InterExtraBold, fontWeight = FontWeight(780), fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontFamily = InterExtraBold, fontWeight = FontWeight(780), fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontFamily = InterBold, fontWeight = FontWeight(700), fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = InterSemiBold, fontWeight = FontWeight(600), fontSize = 17.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontFamily = InterMedium, fontWeight = FontWeight(500), fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = InterRegular, fontWeight = FontWeight(400), fontSize = 17.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontFamily = InterRegular, fontWeight = FontWeight(400), fontSize = 16.sp, lineHeight = 23.sp),
    bodySmall = TextStyle(fontFamily = InterRegular, fontWeight = FontWeight(400), fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = InterSemiBold, fontWeight = FontWeight(600), fontSize = 16.sp, lineHeight = 21.sp),
    labelMedium = TextStyle(fontFamily = InterSemiBold, fontWeight = FontWeight(600), fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontFamily = InterMedium, fontWeight = FontWeight(500), fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp),
)
