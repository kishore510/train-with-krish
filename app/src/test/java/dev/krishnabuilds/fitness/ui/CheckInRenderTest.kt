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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDate

/** Renders the weekly check-in (images in build/screenshots with -Dscreenshots=true). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h1800dp-xxhdpi", sdk = [35])
class CheckInRenderTest {
    @get:Rule val compose = createComposeRule()

    private val profile = Profile(
        id = 1, name = "Krish", avatarEmoji = "🏋️", colorIndex = 0, birthYear = 1989, sex = Sex.MALE, heightCm = 175.0,
        weightKg = 76.0, goal = Goal.LOSE_FAT, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(),
        workoutDaysPerWeek = 4, workoutMinutes = 45, limitations = emptySet(), healthNotes = "",
        diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH,
    )
    private val facts = CheckInFacts(
        weekStart = "2026-11-16", goal = Goal.LOSE_FAT, weightKg = 76.0, kgPerWeek = -0.02, trendDays = 14, weighIns = 10,
        days = 7, workoutsDone = 4, workoutsDue = 4, kcalOnTargetDays = 6, planDays = 7, waterDaysMet = 3,
        avgMood = 3.8, avgSleepHours = 6.4, adherencePct = 93, decision = Decision.CUT, kcalBefore = 1900, kcalAfter = 1800,
    )
    private val past = facts.copy(weekStart = "2026-11-09", kgPerWeek = -0.35, decision = Decision.ON_TRACK, kcalAfter = 1900)

    private fun state(status: CheckInStatus? = null, f: CheckInFacts = facts) = CheckInUiState.Ready(
        profile = profile, facts = f, advice = FallbackAdvice.of(f), source = AdviceSource.BUILT_IN, status = status,
        history = listOf(CheckIn(CheckInEntity(id = 9, profileId = 1, weekStart = LocalDate.of(2026, 11, 9), status = CheckInStatus.KEPT, kcalChange = 0, facts = "", updatedAt = Instant.EPOCH), past, null)),
    )

    private fun render(name: String, dark: Boolean, state: CheckInUiState, actions: CheckInActions = CheckInActions()) {
        compose.setContent {
            FitnessTheme(darkTheme = dark, accentIndex = 2) {
                Surface(color = MaterialTheme.colorScheme.background) { CheckInContent(state, actions) }
            }
        }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            val dir = File("build/screenshots").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun checkin_cut_light() {
        var applied = false
        render("checkin_cut_light", dark = false, state = state(), actions = CheckInActions(apply = { applied = true }))
        compose.onNodeWithText("Eat 100 kcal less a day").assertIsDisplayed()
        compose.onNodeWithText("1,900 → 1,800 kcal").assertIsDisplayed()
        compose.onNodeWithText("Ask Claude to explain").assertIsDisplayed()
        compose.onNodeWithText("Apply new target: 1,800 kcal").performClick()
        check(applied)
    }

    @Test fun checkin_applied_dark() {
        render("checkin_applied_dark", dark = true, state = state(CheckInStatus.APPLIED))
        compose.onNodeWithText("Applied. Your daily target is now 1,800 kcal; the next meal plan you make uses it.").assertIsDisplayed()
        compose.onNodeWithText("Earlier check-ins").assertIsDisplayed()
    }

    @Test fun checkin_not_enough_data() {
        val f = facts.copy(kgPerWeek = null, trendDays = 0, weighIns = 2, decision = Decision.NOT_ENOUGH_DATA, kcalAfter = 1900)
        render("checkin_no_data", dark = false, state = state(f = f))
        compose.onNodeWithText("Log your weight to unlock check-ins").assertIsDisplayed()
        compose.onNodeWithText("Done").assertIsDisplayed()
    }
}
