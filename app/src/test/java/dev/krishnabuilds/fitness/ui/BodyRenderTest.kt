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
import dev.krishnabuilds.fitness.data.db.BodyMeasurement
import dev.krishnabuilds.fitness.data.db.Measure
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.repo.BodyRepository
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Ethnicity
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import dev.krishnabuilds.fitness.ui.body.BodyActions
import dev.krishnabuilds.fitness.ui.body.BodyContent
import dev.krishnabuilds.fitness.ui.body.BodyUiState
import dev.krishnabuilds.fitness.ui.body.MeasureSeries
import dev.krishnabuilds.fitness.ui.journal.ChartPoint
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

/** Renders the Body screen (images in build/screenshots with -Dscreenshots=true). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h3200dp-xxhdpi", sdk = [35])
class BodyRenderTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.of(2026, 11, 29)
    private val profile = Profile(
        id = 1, name = "Krish", avatarEmoji = "🏋️", colorIndex = 0, birthYear = 1989, sex = Sex.MALE, heightCm = 175.0,
        weightKg = 76.0, goal = Goal.LOSE_FAT, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(),
        workoutDaysPerWeek = 4, workoutMinutes = 45, limitations = emptySet(), healthNotes = "",
        diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH, ethnicity = Ethnicity.ASIAN_INDIAN,
    )

    private fun state(p: Profile, entries: List<BodyMeasurement>): BodyUiState.Ready {
        val series = Measure.entries.mapNotNull { m ->
            entries.mapNotNull { e -> m.of(e)?.let { ChartPoint(e.day, it) } }.reversed().takeIf { it.isNotEmpty() }?.let { MeasureSeries(m, it) }
        }
        return BodyUiState.Ready(
            profile = p, today = today, report = BodyRepository.report(p, entries, today), latest = BodyRepository.latest(entries),
            series = series, selected = series.firstOrNull()?.measure, entries = entries, daysUntilDue = if (entries.isEmpty()) null else 6,
        )
    }

    private val logged = (0..4).map { i ->
        BodyMeasurement(
            id = i + 1L, profileId = 1, day = today.minusDays(i * 14L), loggedAt = Instant.EPOCH,
            waistCm = 91.0 + i * 0.8, hipCm = 99.0 + i * 0.3, neckCm = 38.0, chestCm = 100.0, thighLeftCm = 56.0, thighRightCm = 56.5,
        )
    }

    private fun render(name: String, dark: Boolean, state: BodyUiState) {
        compose.setContent {
            FitnessTheme(darkTheme = dark, accentIndex = 0) {
                Surface(color = MaterialTheme.colorScheme.background) { BodyContent(state, BodyActions()) }
            }
        }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            val dir = File("build/screenshots").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun body_measured_light() {
        render("body_measured_light", dark = false, state = state(profile, logged))
        compose.onNodeWithText("Worth a type 2 diabetes check").assertIsDisplayed()
        compose.onNodeWithText("Vitamin D all year").assertIsDisplayed()
        compose.onNodeWithText("Trends").assertIsDisplayed()
    }

    @Test fun body_new_dark() {
        render("body_new_dark", dark = true, state = state(profile.copy(ethnicity = null, sex = Sex.FEMALE, weightKg = 62.0, heightCm = 162.0), emptyList()))
        compose.onNodeWithText("Log your waist").assertIsDisplayed()
        compose.onNodeWithText("Help your body absorb iron").assertIsDisplayed()
    }
}
