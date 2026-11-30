package dev.krishnabuilds.fitness.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import dev.krishnabuilds.fitness.domain.steps.StepsSummary
import dev.krishnabuilds.fitness.domain.steps.DaySteps
import androidx.compose.ui.test.onNodeWithContentDescription
import dev.krishnabuilds.fitness.ui.profiles.StepsSettingsContent
import dev.krishnabuilds.fitness.ui.profiles.StepsSettingsState
import dev.krishnabuilds.fitness.ui.steps.StepsPrivacy
import dev.krishnabuilds.fitness.ui.theme.FitnessTheme
import dev.krishnabuilds.fitness.ui.today.StepsCard
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.util.Locale

/** The steps card on Today, its Settings card and Health Connect's privacy screen.
 *  Images go to build/screenshots only with -Dscreenshots=true. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h900dp-xxhdpi", sdk = [35])
class StepsRenderTest {
    @get:Rule val compose = createComposeRule()

    private fun profile(id: Long, name: String) = Profile(
        id = id, name = name, avatarEmoji = "🏃", colorIndex = 0, birthYear = 1990, sex = Sex.FEMALE, heightCm = 165.0,
        weightKg = 62.0, goal = Goal.MAINTAIN, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(),
        workoutDaysPerWeek = 3, workoutMinutes = 40, limitations = emptySet(), healthNotes = "",
        diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH,
    )
    private val asha = profile(1, "Asha")
    private val ravi = profile(2, "Ravi")

    private fun show(name: String, dark: Boolean, content: @androidx.compose.runtime.Composable () -> Unit) {
        Locale.setDefault(Locale.UK)
        compose.setContent {
            FitnessTheme(darkTheme = dark) {
                Surface(color = MaterialTheme.colorScheme.background) { Column(Modifier.padding(16.dp)) { content() } }
            }
        }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            val dir = File("build/screenshots").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun today_card_with_average() {
        show("steps_today_light", dark = false) { StepsCard(StepsSummary(today = 4321, weekAverage = 7480)) }
        compose.onNodeWithText("4,321").assertIsDisplayed()
        compose.onNodeWithText("7,480 a day on average last week").assertIsDisplayed()
    }

    @Test fun today_card_with_week_bars() {
        val today = java.time.LocalDate.of(2026, 11, 30) // a Monday
        val week = listOf(6200L, 8400L, 0L, 10_300L, 7100L, 5600L, 2300L).mapIndexed { i, n -> DaySteps(today.minusDays(6L - i), n) }
        show("steps_today_week", dark = false) { StepsCard(StepsSummary(today = 2300, weekAverage = 6267, lastSevenDays = week)) }
        compose.onNodeWithContentDescription("Steps, last 7 days:", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Monday 2,300", substring = true).assertIsDisplayed()
    }

    @Test fun today_card_without_average() {
        show("steps_today_dark", dark = true) { StepsCard(StepsSummary(today = 0, weekAverage = null)) }
        compose.onNodeWithText("From Health Connect").assertIsDisplayed()
    }

    @Test fun settings_off_asks_to_turn_on() {
        var toggled: Boolean? = null
        show("steps_settings_off", dark = false) {
            StepsSettingsContent(StepsSettingsState(available = true, active = asha), onToggle = { toggled = it }, onOpenHealthConnect = {})
        }
        compose.onNode(isToggleable()).assertIsOff().performClick()
        assertThat(toggled).isTrue()
    }

    @Test fun settings_on_for_this_profile() {
        show("steps_settings_on", dark = true) {
            StepsSettingsContent(StepsSettingsState(available = true, allowed = true, active = asha, owner = asha), onToggle = {}, onOpenHealthConnect = {})
        }
        compose.onNode(isToggleable()).assertIsOn()
        compose.onNodeWithText("last week's average goes with it", substring = true).assertIsDisplayed()
    }

    @Test fun settings_say_who_has_steps_now() {
        show("steps_settings_other", dark = false) {
            StepsSettingsContent(StepsSettingsState(available = true, allowed = true, active = ravi, owner = asha), onToggle = {}, onOpenHealthConnect = {})
        }
        compose.onNode(isToggleable()).assertIsOff()
        compose.onNodeWithText("Shown for Asha now", substring = true).assertIsDisplayed()
    }

    @Test fun settings_refused_offers_health_connect() {
        var opened = false
        show("steps_settings_refused", dark = false) {
            StepsSettingsContent(StepsSettingsState(available = true, active = asha, refused = true), onToggle = {}, onOpenHealthConnect = { opened = true })
        }
        compose.onNodeWithText("Open Health Connect").performClick()
        assertThat(opened).isTrue()
    }

    @Test fun privacy_screen() {
        var done = false
        show("steps_privacy", dark = false) { StepsPrivacy(onDone = { done = true }) }
        compose.onNodeWithText("Your steps").assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()
        assertThat(done).isTrue()
    }
}
