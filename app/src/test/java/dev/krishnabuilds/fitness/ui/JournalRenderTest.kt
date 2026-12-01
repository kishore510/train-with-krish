package dev.krishnabuilds.fitness.ui

import dev.krishnabuilds.fitness.ui.components.keepUnits
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.runtime.CompositionLocalProvider
import dev.krishnabuilds.fitness.domain.units.BodyUnits
import dev.krishnabuilds.fitness.domain.units.HeightUnit
import dev.krishnabuilds.fitness.domain.units.LengthUnit
import dev.krishnabuilds.fitness.domain.units.WeightUnit
import dev.krishnabuilds.fitness.ui.components.BodyDisplay
import dev.krishnabuilds.fitness.ui.components.LocalBodyDisplay
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import dev.krishnabuilds.fitness.data.db.CheckInStatus
import dev.krishnabuilds.fitness.data.db.JournalEntry
import dev.krishnabuilds.fitness.data.db.Measure
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.repo.StreakInfo
import dev.krishnabuilds.fitness.data.repo.TapeReading
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import dev.krishnabuilds.fitness.domain.progress.Adherence
import dev.krishnabuilds.fitness.domain.progress.MealTally
import dev.krishnabuilds.fitness.domain.progress.Reading
import dev.krishnabuilds.fitness.domain.progress.WeightPoint
import dev.krishnabuilds.fitness.domain.progress.WeightTrend
import dev.krishnabuilds.fitness.ui.journal.ChartRange
import dev.krishnabuilds.fitness.ui.journal.BodyBanner
import dev.krishnabuilds.fitness.ui.journal.CheckInBanner
import dev.krishnabuilds.fitness.ui.journal.JournalActions
import dev.krishnabuilds.fitness.ui.journal.JournalContent
import dev.krishnabuilds.fitness.ui.journal.JournalUiState
import dev.krishnabuilds.fitness.ui.journal.PhotoCard
import dev.krishnabuilds.fitness.ui.journal.WeightCard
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
import kotlin.math.sin

/** Renders the Journal (images in build/screenshots with -Dscreenshots=true). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h2600dp-xxhdpi", sdk = [35])
class JournalRenderTest {
    @get:Rule val compose = createComposeRule()

    private val profile = Profile(
        id = 1, name = "Krish", avatarEmoji = "🏋️", colorIndex = 0, birthYear = 1989, sex = Sex.MALE, heightCm = 175.0,
        weightKg = 76.0, goal = Goal.LOSE_FAT, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(),
        workoutDaysPerWeek = 4, workoutMinutes = 45, limitations = emptySet(), healthNotes = "",
        diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH,
    )
    private val today = LocalDate.of(2026, 12, 2) // a Wednesday
    private val monday = today.minusDays(2)

    private fun state(): JournalUiState.Ready {
        val weights = (0..40 step 2).map { WeightPoint(today.minusDays(40L - it), 78.0 - it * 0.05 + sin(it.toDouble()) * 0.6) }
        val trend = WeightTrend.of(weights)
        val readings = (0..28).map { Reading(today.minusDays(it.toLong()), mood = 3 + (it % 3), energy = 2 + (it % 4), sleepHours = 6.5 + (it % 3) * 0.5) }
        val week = Adherence.days(
            monday, monday.plusDays(6), today,
            meals = mapOf(monday to MealTally(4, 4, 2050), monday.plusDays(1) to MealTally(4, 3, 1500), today to MealTally(4, 1, 450)),
            waterMl = mapOf(monday to 2800, monday.plusDays(1) to 1600, today to 750),
            sessions = mapOf(monday to true, monday.plusDays(1) to false, monday.plusDays(3) to false, monday.plusDays(5) to false),
            readings = readings, kcalTarget = 2100, waterTargetMl = 2750,
        )
        return JournalUiState.Ready(
            profile = profile,
            today = today,
            range = ChartRange.MONTH,
            weight = WeightCard(trend.filter { !it.day.isBefore(today.minusDays(30)) }, trend.last(), WeightTrend.change(trend, today, 30)),
            mood = Adherence.daily(readings) { it.mood },
            energy = Adherence.daily(readings) { it.energy },
            sleep = Adherence.daily(readings) { it.sleepHours },
            weekStart = monday,
            week = week,
            summary = Adherence.summary(week),
            streak = StreakInfo(current = 12, best = 30),
            photos = PhotoCard(emptyList(), 0, null),
            entries = listOf(
                JournalEntry(1, 1, today, Instant.parse("2026-12-02T07:10:00Z"), mood = 4, energy = 3, sleepHours = 7.5, weightKg = 76.4, note = "Legs sore after squats."),
                JournalEntry(2, 1, today.minusDays(1), Instant.parse("2026-12-01T19:30:00Z"), mood = 5, note = "Hit the protein target."),
            ),
        )
    }

    private val body = BodyBanner(
        bmi = 24.6, bmiLabel = "Healthy", waistToHeight = 0.49, insightCount = 2, daysUntilDue = 3,
        tape = listOf(
            TapeReading(Measure.WAIST, today.minusDays(11), 86.5, -3.0, today.minusDays(53)),
            TapeReading(Measure.CHEST, today.minusDays(11), 101.0, 1.5, today.minusDays(53)),
        ),
    )

    private fun render(name: String, dark: Boolean, state: JournalUiState, display: BodyDisplay = BodyDisplay()) {
        compose.setContent {
            FitnessTheme(darkTheme = dark, accentIndex = 2) {
                CompositionLocalProvider(LocalBodyDisplay provides display) {
                    Surface(color = MaterialTheme.colorScheme.background) { JournalContent(state, JournalActions()) }
                }
            }
        }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            val dir = File("build/screenshots").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun journal_light() {
        render("journal_light", dark = false, state = state().copy(checkIn = CheckInBanner(monday.minusWeeks(1), null, 0), body = body))
        compose.onNodeWithText("Your weekly check-in is ready").assertIsDisplayed()
        compose.onNodeWithText("This week").assertIsDisplayed()
        compose.onNodeWithText("12 days in a row").assertIsDisplayed()
        compose.onNodeWithText("Log weight").assertIsDisplayed()
        // Numbers are hidden by default: only what was gained or lost shows.
        compose.onNodeWithText("Weight trend").assertIsDisplayed()
        compose.onNodeWithText("↓ −3 cm".keepUnits()).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("↑ +1.5 cm".keepUnits()).assertIsDisplayed()
        compose.onAllNodesWithText("86.5 cm").assertCountEquals(0)
        compose.onNodeWithText("Measure").assertIsDisplayed()
    }

    @Test fun journal_dark() {
        val imperial = BodyDisplay(BodyUnits(WeightUnit.LB, LengthUnit.IN, HeightUnit.FT_IN), showNumbers = true)
        render("journal_dark", dark = true, state = state().copy(checkIn = CheckInBanner(monday.minusWeeks(1), CheckInStatus.APPLIED, -100), body = body), display = imperial)
        compose.onNodeWithText("Weekly check-in done").assertIsDisplayed()
        compose.onNodeWithText("34.1 in").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("↓ −1.2 in since 10 Oct".keepUnits()).assertIsDisplayed()
        compose.onNodeWithText("How you've felt").performScrollTo().assertIsDisplayed()
    }

    @Test fun journal_empty_profile() {
        val empty = state().copy(
            weight = WeightCard(emptyList(), null, null), mood = emptyList(), energy = emptyList(), sleep = emptyList(),
            entries = emptyList(), streak = StreakInfo(0, 0),
        )
        render("journal_empty", dark = false, state = empty)
        compose.onNodeWithText("No weight yet").assertIsDisplayed()
        compose.onNodeWithText("Start a streak today").assertIsDisplayed()
    }
}
