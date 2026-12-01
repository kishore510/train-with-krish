package dev.krishnabuilds.fitness.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import dev.krishnabuilds.fitness.domain.today.NextUp
import dev.krishnabuilds.fitness.ui.profiles.StepsSettingsContent
import dev.krishnabuilds.fitness.ui.profiles.StepsSettingsState
import dev.krishnabuilds.fitness.ui.theme.FitnessTheme
import dev.krishnabuilds.fitness.ui.today.TodayActions
import dev.krishnabuilds.fitness.ui.today.TodayContent
import dev.krishnabuilds.fitness.ui.today.TodayUiState
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Profile names of different lengths, on a roomy phone and on a narrow one with large
 * text: every name shows in full and lines only break between words, never mid-name.
 * Images in build/screenshots with -Dscreenshots=true.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ProfileNameRenderTest(private val name: String, private val narrow: Boolean) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} narrow={1}")
        fun cases(): List<Array<Any>> =
            listOf("Archie", "Vinay", "Archana", "Venkatalakshmi", "Archana Krishnamurthy")
                .flatMap { listOf(arrayOf<Any>(it, false), arrayOf<Any>(it, true)) }
    }

    @get:Rule val compose = createComposeRule()

    @Before fun screen() {
        if (narrow) {
            RuntimeEnvironment.setQualifiers("w360dp-h1200dp-xxhdpi")
            RuntimeEnvironment.setFontScale(1.3f)
        } else {
            RuntimeEnvironment.setQualifiers("w411dp-h1200dp-xxhdpi")
        }
    }

    private val profile = Profile(
        id = 1, name = name, avatarEmoji = "🧘", colorIndex = 1, birthYear = 1990, sex = Sex.FEMALE, heightCm = 162.0,
        weightKg = 60.0, goal = Goal.LOSE_FAT, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(),
        workoutDaysPerWeek = 3, workoutMinutes = 30, limitations = emptySet(), healthNotes = "",
        diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH,
    )

    @Test fun name_shows_in_full_and_wraps_between_words() {
        val today = TodayUiState.Ready(
            profile = profile, profiles = listOf(profile, profile.copy(id = 2, name = "Krish")),
            now = LocalDateTime.of(2026, 11, 28, 15, 10), targets = profile.targets(LocalDate.of(2026, 11, 28)),
            waterMl = 500, nextUp = NextUp.Water(500), streakDays = 6, todayEntries = emptyList(),
        )
        compose.setContent {
            FitnessTheme(darkTheme = false, accentIndex = 1) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column {
                        Box(Modifier.height(260.dp)) { TodayContent(today, TodayActions()) }
                        StepsSettingsContent(StepsSettingsState(available = true, active = profile), onToggle = {}, onOpenHealthConnect = {})
                    }
                }
            }
        }
        assertWellWrapped("Good afternoon, $name", substring = true)
        assertWellWrapped("Steps for $name")
        if (System.getProperty("screenshots") == "true") {
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            val file = "names_${name.replace(' ', '_')}${if (narrow) "_narrow" else ""}.png"
            File(File("build/screenshots").apply { mkdirs() }, file).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** Not cut off (no "…"), and each line ends at a space, never inside a word. */
    private fun assertWellWrapped(text: String, substring: Boolean = false) {
        val node = compose.onNodeWithText(text, substring = substring).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        val layout = results.single()
        val shown = layout.layoutInput.text.text
        assertWithMessage("\"$shown\" is cut off").that(layout.hasVisualOverflow).isFalse()
        for (line in 0 until layout.lineCount - 1) {
            val end = layout.getLineEnd(line)
            assertWithMessage("\"$shown\" breaks mid-word after \"${shown.substring(0, end)}\"")
                .that(shown[end - 1].isWhitespace() || shown[end].isWhitespace()).isTrue()
        }
    }
}
