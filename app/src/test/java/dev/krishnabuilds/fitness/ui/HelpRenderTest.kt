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
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import dev.krishnabuilds.fitness.domain.help.ChangeLog
import dev.krishnabuilds.fitness.ui.help.HelpScreen
import dev.krishnabuilds.fitness.ui.theme.FitnessTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders Help (images in build/screenshots with -Dscreenshots=true). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h2400dp-xxhdpi", sdk = [35])
class HelpRenderTest {
    @get:Rule val compose = createComposeRule()

    private fun render(name: String, dark: Boolean) {
        compose.setContent { FitnessTheme(darkTheme = dark, accentIndex = 0) { Surface(color = MaterialTheme.colorScheme.background) { HelpScreen(onBack = {}) } } }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            File(File("build/screenshots").apply { mkdirs() }, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun help_light() {
        render("help_light", dark = false)
        compose.onNodeWithText("What's new").assertIsDisplayed()
        compose.onNodeWithText(ChangeLog.entries.first().title).assertIsDisplayed()
        compose.onNodeWithText("Weight & measurements").performClick()
        compose.onNodeWithText("How often should I measure?").assertIsDisplayed()
    }

    @Test fun help_search_dark() {
        render("help_search_dark", dark = true)
        compose.onNode(hasSetTextAction()).performTextInput("pounds")
        compose.onNodeWithText("How do I switch to pounds, inches or feet?").assertIsDisplayed()
        compose.onAllNodesWithText("What's new").assertCountEquals(0)
        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.onNodeWithText("What's new").assertIsDisplayed()
    }
}
