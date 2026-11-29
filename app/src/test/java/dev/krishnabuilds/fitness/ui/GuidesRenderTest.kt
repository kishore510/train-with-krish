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
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.guides.GuideParser
import dev.krishnabuilds.fitness.ui.guides.GuideArticle
import dev.krishnabuilds.fitness.ui.guides.GuideForYouCard
import dev.krishnabuilds.fitness.ui.guides.GuideLibrary
import dev.krishnabuilds.fitness.ui.guides.LibraryState
import dev.krishnabuilds.fitness.ui.theme.FitnessTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the guides (images in build/screenshots with -Dscreenshots=true). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h2400dp-xxhdpi", sdk = [35])
class GuidesRenderTest {
    @get:Rule val compose = createComposeRule()

    private val dir = listOf("src/main/assets/guides", "app/src/main/assets/guides").map(::File).first { it.isDirectory }
    private val all = dir.listFiles()!!.filter { it.name.endsWith(".md") }.sortedBy { it.name }.map { GuideParser.parse(it.readText()) }

    private fun render(name: String, dark: Boolean, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { FitnessTheme(darkTheme = dark, accentIndex = 0) { Surface(color = MaterialTheme.colorScheme.background) { content() } } }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            File(File("build/screenshots").apply { mkdirs() }, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun guide_article() {
        render("guide_bmi", dark = false) { GuideArticle(all.first { it.id == "bmi" }) }
        compose.onNodeWithText("BMI, its limits, and why ethnicity matters").assertIsDisplayed()
        compose.onNodeWithText("Why ethnicity changes them").assertIsDisplayed()
    }

    @Test fun guide_library_dark() {
        render("guide_library_dark", dark = true) { GuideLibrary(LibraryState(all, setOf("sleep"))) }
        compose.onNodeWithText("Health guides").assertIsDisplayed()
        compose.onNodeWithText("Protein on a vegetarian diet").assertIsDisplayed()
    }

    @Test fun guide_for_you_card() {
        var read = false
        val waist = all.first { it.id == "waist" }
        render("guide_card", dark = false) { GuideForYouCard(waist, onRead = { read = true }, onSkip = {}) }
        compose.onNodeWithText("Read · ${waist.minutes} min").performClick()
        assertThat(read).isTrue()
    }
}
