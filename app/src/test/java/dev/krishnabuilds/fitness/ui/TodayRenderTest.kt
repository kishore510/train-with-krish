package dev.krishnabuilds.fitness.ui

import android.graphics.Bitmap
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import dev.krishnabuilds.fitness.data.db.JournalEntry
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.BodyArea
import dev.krishnabuilds.fitness.domain.profile.Equipment
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import dev.krishnabuilds.fitness.domain.today.NextUp
import dev.krishnabuilds.fitness.domain.today.PlannedMeal
import dev.krishnabuilds.fitness.domain.plan.MealSlot
import java.time.LocalTime
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import dev.krishnabuilds.fitness.ui.theme.FitnessTheme
import dev.krishnabuilds.fitness.ui.today.TodayActions
import dev.krishnabuilds.fitness.ui.today.TodayContent
import dev.krishnabuilds.fitness.ui.today.TodayUiState
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.updates.UpdateInput
import dev.krishnabuilds.fitness.domain.updates.UpdateItem
import dev.krishnabuilds.fitness.domain.updates.UpdateTarget
import dev.krishnabuilds.fitness.domain.updates.Updates
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/** Renders Today so it can be eyeballed without a phone. Images go to
 *  build/screenshots (only when -Dscreenshots=true; otherwise it just checks it renders). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h1400dp-xxhdpi", sdk = [35])
class TodayRenderTest {
    @get:Rule val compose = createComposeRule()

    private val profile = Profile(
        id = 1, name = "Krish", avatarEmoji = "🏋️", colorIndex = 0, birthYear = 1989, sex = Sex.MALE, heightCm = 175.0,
        weightKg = 76.0, goal = Goal.LOSE_FAT, activityLevel = ActivityLevel.LIGHT, equipment = setOf(Equipment.DUMBBELLS),
        workoutDaysPerWeek = 4, workoutMinutes = 45, limitations = setOf(BodyArea.KNEE), healthNotes = "",
        diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH,
    )

    private fun state(p: Profile) = TodayUiState.Ready(
        profile = p, profiles = listOf(p), now = LocalDateTime.of(2026, 11, 28, 15, 10),
        targets = p.targets(LocalDate.of(2026, 11, 28)), waterMl = 1250, nextUp = NextUp.Water(750), streakDays = 6,
        todayEntries = listOf(JournalEntry(profileId = 1, day = LocalDate.of(2026, 11, 28), loggedAt = Instant.EPOCH, mood = 4, energy = 3, note = "Good sleep")),
    )

    private fun render(name: String, dark: Boolean, accent: Int, next: NextUp? = null) {
        compose.setContent {
            FitnessTheme(darkTheme = dark, accentIndex = accent) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    val s = state(profile.copy(colorIndex = accent))
                    TodayContent(if (next != null) s.copy(nextUp = next) else s, TodayActions())
                }
            }
        }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            val dir = File("build/screenshots").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun today_light_volt() = render("today_light_volt", dark = false, accent = 0)
    @Test fun today_dark_volt() = render("today_dark_volt", dark = true, accent = 0)
    @Test fun today_dark_coral() = render("today_dark_coral", dark = true, accent = 1)
    @Test fun today_light_violet() = render("today_light_violet", dark = false, accent = 3)

    /** Without Health Connect steps (the default), Today has no steps card at all. */
    @Test fun today_without_steps_has_no_card() {
        render("today_light_volt_nosteps", dark = false, accent = 0)
        assertThat(compose.onAllNodesWithText("Steps today").fetchSemanticsNodes()).isEmpty()
    }

    /** A long dish name stays at two lines in the hero card, ending in "…". */
    @Test fun today_dark_meal() {
        val name = "Paneer beans poriyal with toor dal sambar, basmati rice and salad"
        val meal = PlannedMeal(1, MealSlot.LUNCH, name, kcal = 768, proteinG = 38, eaten = false)
        render("today_dark_meal", dark = true, accent = 2, next = NextUp.Meal(MealSlot.LUNCH, LocalTime.of(13, 0), meal))
        compose.onNodeWithText(name).assertIsDisplayed()
        compose.onNodeWithText("Eaten").assertIsDisplayed()
    }

    /** The bell shows a count; tapping it lists what's waiting, and the buttons work. */
    @Test fun today_updates_sheet() {
        var opened: UpdateItem? = null
        var dismissed: UpdateItem? = null
        val items = Updates.of(
            UpdateInput(
                today = LocalDate.of(2026, 11, 29), pendingReviewWeek = LocalDate.of(2026, 11, 23), lastMeasured = null,
                measurementsDueInDays = null, lastPhotos = LocalDate.of(2026, 11, 10), photosDueInDays = -5, gpCheckIds = emptyList(), notificationsBlocked = false,
            ),
            emptySet(),
        )
        compose.setContent {
            FitnessTheme(darkTheme = false, accentIndex = 0) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    TodayContent(state(profile), TodayActions(openUpdate = { opened = it }, dismissUpdate = { dismissed = it }), updates = items)
                }
            }
        }
        compose.onNodeWithContentDescription("Updates: 3 waiting").performClick()
        compose.onNodeWithText("Your weekly review is ready").assertIsDisplayed()
        compose.onNodeWithText("Add your measurements").assertIsDisplayed()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            File(File("build/screenshots").apply { mkdirs() }, "today_updates.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        compose.onAllNodesWithText("Not now")[1].performClick()
        assertThat(dismissed?.key).isEqualTo("measure:first")
        compose.onNodeWithText("Open review").performClick()
        assertThat(opened?.target).isEqualTo(UpdateTarget.CHECK_IN)
    }
}
