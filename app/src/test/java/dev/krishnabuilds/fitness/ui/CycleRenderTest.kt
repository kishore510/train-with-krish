package dev.krishnabuilds.fitness.ui

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.data.db.CycleLog
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.domain.cycle.CycleNotes
import dev.krishnabuilds.fitness.domain.cycle.Cycles
import dev.krishnabuilds.fitness.domain.cycle.Flow
import dev.krishnabuilds.fitness.domain.cycle.Symptom
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import dev.krishnabuilds.fitness.ui.cycle.CycleActions
import dev.krishnabuilds.fitness.ui.cycle.CycleContent
import dev.krishnabuilds.fitness.ui.cycle.CycleUiState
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
import java.time.YearMonth

/** Renders the Cycle screen (images in build/screenshots with -Dscreenshots=true). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h2400dp-xxhdpi", sdk = [35])
class CycleRenderTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.of(2026, 11, 29)
    private val profile = Profile(
        id = 2, name = "Asha", avatarEmoji = "🌸", colorIndex = 1, birthYear = 1991, sex = Sex.FEMALE, heightCm = 162.0,
        weightKg = 61.0, goal = Goal.LOSE_FAT, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(),
        workoutDaysPerWeek = 3, workoutMinutes = 40, limitations = emptySet(), healthNotes = "",
        diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH, cycleTracking = true,
    )

    private fun logs(): List<CycleLog> {
        val starts = listOf(today.minusDays(84), today.minusDays(55), today.minusDays(25))
        return starts.flatMapIndexed { n, s ->
            (0 until 5).map { i ->
                CycleLog(
                    profileId = 2, day = s.plusDays(i.toLong()), flow = if (i < 2) Flow.HEAVY else Flow.LIGHT,
                    symptoms = if (i == 0) setOf(Symptom.CRAMPS, Symptom.LOW_ENERGY) else emptySet(), loggedAt = Instant.EPOCH,
                )
            }
        } + CycleLog(profileId = 2, day = today.minusDays(1), flow = Flow.NONE, symptoms = setOf(Symptom.BLOATING, Symptom.CRAVINGS), loggedAt = Instant.EPOCH)
    }

    private fun state(): CycleUiState.Ready {
        val l = logs()
        val status = Cycles.status(l.map { it.toDay() }, today)
        return CycleUiState.Ready(profile, today, YearMonth.from(today), status, l.associateBy { it.day }, CycleNotes.of(status, null))
    }

    private fun render(name: String, dark: Boolean, state: CycleUiState, actions: CycleActions = CycleActions()) {
        compose.setContent {
            FitnessTheme(darkTheme = dark, accentIndex = 1) { Surface(color = MaterialTheme.colorScheme.background) { CycleContent(state, actions) } }
        }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            File(File("build/screenshots").apply { mkdirs() }, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun cycle_light() {
        val s = state()
        assertThat(s.status.avgCycle).isEqualTo(30)
        var started: Flow? = null
        render("cycle_light", dark = false, state = s, actions = CycleActions(set = { _, f, _ -> started = f }))
        compose.onNodeWithText("Day 26").assertIsDisplayed()
        compose.onNodeWithText("Before your period (estimate)").assertIsDisplayed()
        compose.onNodeWithText("The scales may jump this week").assertIsDisplayed()
        compose.onNodeWithContentDescription("Sun 29 Nov, today").assertIsDisplayed()
        compose.onNodeWithText("Period started today").performClick()
        assertThat(started).isEqualTo(Flow.MEDIUM)
    }

    @Test fun cycle_dark_day_sheet() {
        render("cycle_dark", dark = true, state = state())
        compose.onNodeWithContentDescription("Sat 28 Nov, bloating, cravings").performClick()
        compose.onNodeWithText("How you feel").assertIsDisplayed()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            File(File("build/screenshots").apply { mkdirs() }, "cycle_dark_sheet.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun cycle_add_past_period() {
        render("cycle_past", dark = false, state = state())
        compose.onNodeWithText("Add a past period").performClick()
        compose.onNodeWithText("Choose a date").assertIsDisplayed()
        compose.onNodeWithText("Save period").assertIsDisplayed()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            File(File("build/screenshots").apply { mkdirs() }, "cycle_past_sheet.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun cycle_off() {
        render("cycle_off", dark = false, state = CycleUiState.Off)
        compose.onNodeWithText("Cycle tracking is off").assertIsDisplayed()
    }
}
