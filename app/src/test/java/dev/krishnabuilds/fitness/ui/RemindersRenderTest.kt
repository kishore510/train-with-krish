package dev.krishnabuilds.fitness.ui

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsDisplayed
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import dev.krishnabuilds.fitness.domain.reminders.QuietHours
import dev.krishnabuilds.fitness.domain.reminders.ReminderConfig
import dev.krishnabuilds.fitness.domain.reminders.ReminderType
import dev.krishnabuilds.fitness.notify.MealTime
import dev.krishnabuilds.fitness.ui.reminders.DeviceStatus
import dev.krishnabuilds.fitness.ui.reminders.ReminderRow
import dev.krishnabuilds.fitness.ui.reminders.RemindersActions
import dev.krishnabuilds.fitness.ui.reminders.RemindersContent
import dev.krishnabuilds.fitness.ui.reminders.RemindersUiState
import dev.krishnabuilds.fitness.ui.reminders.tipsFor
import dev.krishnabuilds.fitness.ui.theme.FitnessTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime

/** Renders the Reminders screen (images in build/screenshots with -Dscreenshots=true). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h2200dp-xxhdpi", sdk = [35])
class RemindersRenderTest {
    @get:Rule val compose = createComposeRule()

    private val profile = Profile(
        id = 1, name = "Krish", avatarEmoji = "🏋️", colorIndex = 0, birthYear = 1989, sex = Sex.MALE, heightCm = 175.0,
        weightKg = 76.0, goal = Goal.LOSE_FAT, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(),
        workoutDaysPerWeek = 4, workoutMinutes = 45, limitations = emptySet(), healthNotes = "",
        diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH,
    )
    private val now = LocalDateTime.of(2026, 11, 30, 9, 15)

    private fun state(status: DeviceStatus) = RemindersUiState.Ready(
        profile = profile,
        rows = listOf(
            ReminderRow(ReminderConfig.default(ReminderType.WATER).copy(enabled = true), now.withHour(10).withMinute(30)),
            ReminderRow(ReminderConfig.default(ReminderType.MEAL).copy(enabled = true), now.withHour(12).withMinute(50)),
            ReminderRow(ReminderConfig.default(ReminderType.WORKOUT).copy(enabled = true), now.plusDays(2).withHour(18).withMinute(0)),
            ReminderRow(ReminderConfig.default(ReminderType.JOURNAL), null),
            ReminderRow(ReminderConfig.default(ReminderType.WEEKLY_REVIEW), now.plusDays(6).withHour(19).withMinute(0)),
        ),
        quiet = QuietHours(),
        mealTimes = listOf(
            MealTime("Breakfast", LocalTime.of(8, 0), null), MealTime("Lunch", LocalTime.of(13, 0), null),
            MealTime("Snack", LocalTime.of(16, 30), null), MealTime("Dinner", LocalTime.of(20, 0), null),
        ),
        status = status,
        now = now,
    )

    private fun render(name: String, dark: Boolean, status: DeviceStatus) {
        compose.setContent {
            FitnessTheme(darkTheme = dark, accentIndex = 0) {
                Surface(color = MaterialTheme.colorScheme.background) { RemindersContent(state(status), RemindersActions()) }
            }
        }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            val dir = File("build/screenshots").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun reminders_light_all_allowed() {
        render("reminders_light", dark = false, status = DeviceStatus())
        compose.onNodeWithText("Next: today 10:30").assertIsDisplayed()
        compose.onNodeWithText("Next: Wed 18:00").assertIsDisplayed()
    }

    @Test fun reminders_dark_with_warnings() {
        render("reminders_dark_warnings", dark = true, status = DeviceStatus(notificationsAllowed = false, exactAlarmsAllowed = false, batteryUnrestricted = false))
        compose.onNodeWithText("Notifications are off").assertIsDisplayed()
        compose.onNodeWithText("Reminders may be a few minutes late").assertIsDisplayed()
    }

    @Test fun battery_tips_put_this_phone_first() {
        assertThat(tipsFor("samsung").first().name).isEqualTo("Samsung")
        assertThat(tipsFor("Xiaomi").first().name).startsWith("Xiaomi")
        assertThat(tipsFor("Google").first().name).isEqualTo("Pixel and others")
        assertThat(tipsFor("OnePlus").map { it.name }.toSet()).hasSize(5)
    }
}
