package dev.krishnabuilds.fitness.ui

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import dev.krishnabuilds.fitness.data.db.CheckInEntity
import dev.krishnabuilds.fitness.data.db.CheckInStatus
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.repo.CheckIn
import dev.krishnabuilds.fitness.domain.checkin.CheckInFacts
import dev.krishnabuilds.fitness.domain.checkin.Decision
import dev.krishnabuilds.fitness.domain.checkin.FallbackAdvice
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import dev.krishnabuilds.fitness.ui.checkin.AdviceSource
import dev.krishnabuilds.fitness.ui.checkin.CheckInActions
import dev.krishnabuilds.fitness.ui.checkin.CheckInContent
import dev.krishnabuilds.fitness.ui.checkin.CheckInUiState
import dev.krishnabuilds.fitness.ui.theme.FitnessTheme
import androidx.compose.ui.test.performClick
import dev.krishnabuilds.fitness.domain.checkin.FocusAction
import dev.krishnabuilds.fitness.domain.checkin.WeekFocus
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDate


/** The Sunday review and the bell on Today (images in build/screenshots with -Dscreenshots=true). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h2600dp-xxhdpi", sdk = [35])
class SundayReviewRenderTest {
    @get:Rule val compose = createComposeRule()

    private val profile = Profile(
        id = 1, name = "Krish", avatarEmoji = "🏋️", colorIndex = 0, birthYear = 1989, sex = Sex.MALE, heightCm = 175.0,
        weightKg = 76.0, goal = Goal.LOSE_FAT, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(),
        workoutDaysPerWeek = 4, workoutMinutes = 45, limitations = emptySet(), healthNotes = "",
        diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH,
    )
    private val facts = CheckInFacts(
        weekStart = "2026-11-23", goal = Goal.LOSE_FAT, weightKg = 76.0, kgPerWeek = 0.02, trendDays = 14, weighIns = 9,
        days = 7, workoutsDone = 3, workoutsDue = 4, kcalOnTargetDays = 6, planDays = 7, waterDaysMet = 5,
        avgMood = 3.9, avgSleepHours = 7.2, adherencePct = 86, decision = Decision.ON_TRACK, kcalBefore = 1900, kcalAfter = 1900,
        proteinOnTargetDays = 3, proteinPlanDays = 7, proteinTargetG = 125, setsDone = 46, volumeKg = 6240.0, lastWeekVolumeKg = 5800.0,
        personalBests = listOf("Goblet squat", "Dumbbell row"), waistChangeCm = -1.4, waistChangeDays = 14, recomposition = true,
    )

    private fun <T> shot(name: String, dark: Boolean, content: @androidx.compose.runtime.Composable () -> T) {
        compose.setContent {
            FitnessTheme(darkTheme = dark, accentIndex = 0) { Surface(color = MaterialTheme.colorScheme.background) { content() } }
        }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            val dir = File("build/screenshots").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun sunday_review() {
        var tapped: FocusAction? = null
        val state = CheckInUiState.Ready(
            profile = profile, facts = facts, advice = FallbackAdvice.of(facts), source = AdviceSource.BUILT_IN, status = null,
            focus = WeekFocus.of(facts, measurementsDue = false, waterRemindersOn = true),
        )
        shot("sunday_review", dark = false) { CheckInContent(state, CheckInActions(focus = { tapped = it })) }
        compose.onNodeWithText("Working: your waist is shrinking").assertIsDisplayed()
        compose.onNodeWithText("Next week's focus").assertIsDisplayed()
        compose.onNodeWithText("3/7").assertIsDisplayed()
        compose.onNodeWithText("🏆 Personal bests: Goblet squat, Dumbbell row").assertIsDisplayed()
        compose.onNodeWithText("Open workouts").performClick()
        assertThat(tapped).isEqualTo(FocusAction.WORKOUT)
    }
}
