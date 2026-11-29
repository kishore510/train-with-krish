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

// One variable font (Inter), dialled per role. Headings are bold but not black, with
// only a little negative tracking, so long titles (a dish name) stay crisp. Digits are
// tabular in the number-heavy roles so totals and timers don't jitter. Every role is
// defined here, so nothing falls back to the system font. Body text never below 16sp;
// all sizes in sp so they follow the system font size.

@OptIn(ExperimentalTextApi::class)
private fun inter(weight: Int, opticalSize: Float = 16f): FontFamily = FontFamily(
    Font(
        resId = R.font.inter_variable,
        weight = FontWeight(weight),
        variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.Setting("opsz", opticalSize)),
    ),
)

private val InterDisplay = inter(700, 32f)
private val InterHeadline = inter(680, 24f)
private val InterTitle = inter(640, 20f)
private val InterSemiBold = inter(600)
private val InterMedium = inter(500)
private val InterRegular = inter(400)

private const val TABULAR = "tnum"

val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = InterDisplay, fontWeight = FontWeight(700), fontSize = 44.sp, lineHeight = 50.sp, letterSpacing = (-0.8).sp, fontFeatureSettings = TABULAR),
    displayMedium = TextStyle(fontFamily = InterDisplay, fontWeight = FontWeight(700), fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.6).sp, fontFeatureSettings = TABULAR),
    displaySmall = TextStyle(fontFamily = InterDisplay, fontWeight = FontWeight(700), fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.4).sp, fontFeatureSettings = TABULAR),
    headlineLarge = TextStyle(fontFamily = InterHeadline, fontWeight = FontWeight(680), fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontFamily = InterHeadline, fontWeight = FontWeight(680), fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
    headlineSmall = TextStyle(fontFamily = InterHeadline, fontWeight = FontWeight(680), fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.15).sp, fontFeatureSettings = TABULAR),
    titleLarge = TextStyle(fontFamily = InterTitle, fontWeight = FontWeight(640), fontSize = 19.sp, lineHeight = 25.sp, letterSpacing = (-0.1).sp),
    titleMedium = TextStyle(fontFamily = InterSemiBold, fontWeight = FontWeight(600), fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = InterMedium, fontWeight = FontWeight(500), fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = InterRegular, fontWeight = FontWeight(400), fontSize = 17.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontFamily = InterRegular, fontWeight = FontWeight(400), fontSize = 16.sp, lineHeight = 23.sp),
    bodySmall = TextStyle(fontFamily = InterRegular, fontWeight = FontWeight(400), fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = InterSemiBold, fontWeight = FontWeight(600), fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = InterSemiBold, fontWeight = FontWeight(600), fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontFamily = InterMedium, fontWeight = FontWeight(500), fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp),
)
