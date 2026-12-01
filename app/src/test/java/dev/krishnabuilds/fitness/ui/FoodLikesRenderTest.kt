package dev.krishnabuilds.fitness.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.diet.Cuisine
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.diet.DietType
import dev.krishnabuilds.fitness.domain.diet.FoodItem
import dev.krishnabuilds.fitness.domain.diet.Liking
import dev.krishnabuilds.fitness.domain.diet.liking
import dev.krishnabuilds.fitness.domain.diet.onlyTheseMeats
import dev.krishnabuilds.fitness.domain.diet.withLiking
import dev.krishnabuilds.fitness.ui.profiles.FoodLikesSection
import dev.krishnabuilds.fitness.ui.theme.FitnessTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the profile's Likes & dislikes card (images in build/screenshots with -Dscreenshots=true). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h1800dp-xxhdpi", sdk = [35])
class FoodLikesRenderTest {
    @get:Rule val compose = createComposeRule()

    /** Mostly chicken, some lamb or fish, nothing else. */
    private val chickenMostly = DietRules(dietType = DietType.NON_VEGETARIAN)
        .withLiking(FoodItem.CHICKEN, Liking.LOVE)
        .onlyTheseMeats(setOf(FoodItem.CHICKEN, FoodItem.LAMB, FoodItem.FISH))
        .withLiking(FoodItem.OKRA, Liking.LOVE)

    private fun render(name: String, dark: Boolean, start: DietRules): () -> DietRules {
        var diet by mutableStateOf(start)
        compose.setContent {
            FitnessTheme(darkTheme = dark, accentIndex = 1) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                        FoodLikesSection(diet) { change -> diet = change(diet) }
                    }
                }
            }
        }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            val dir = File("build/screenshots").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return { diet }
    }

    @Test fun meatEaterLight() {
        render("likes-meat-light", dark = false, chickenMostly)
        compose.onNodeWithText("Chicken").assertIsDisplayed()
        compose.onNodeWithText("Only my loved meats: avoid the rest").assertIsDisplayed()
    }

    @Test fun meatEaterDark() {
        render("likes-meat-dark", dark = true, chickenMostly)
    }

    @Test fun vegetarianHidesMeat() {
        render("likes-veg-light", dark = false, DietRules(dietType = DietType.VEGETARIAN).withLiking(FoodItem.PANEER, Liking.LOVE))
        assertThat(compose.onAllNodesWithTextCount("Chicken")).isEqualTo(0)
        compose.onNodeWithText("Paneer").assertIsDisplayed()
    }

    @Test fun britishCuisinesShowBritishFoods() {
        val british = DietRules(dietType = DietType.NON_VEGETARIAN, cuisines = setOf(Cuisine.BRITISH, Cuisine.MEDITERRANEAN))
        render("likes-british-light", dark = false, british)
        compose.onNodeWithText("Vegetables").performClick()
        compose.onNodeWithText("Tofu, beans & lentils").assertIsDisplayed()
        compose.onNodeWithText("Parsnip").assertIsDisplayed()
        compose.onNodeWithText("Spinach").assertIsDisplayed()
        assertThat(compose.onAllNodesWithTextCount("Paneer")).isEqualTo(0)
        assertThat(compose.onAllNodesWithTextCount("Bottle gourd (lauki)")).isEqualTo(0)
        if (System.getProperty("screenshots") == "true") {
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            File("build/screenshots/likes-british-open.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun tapsCycleFineLoveAvoid() {
        val diet = render("likes-tap", dark = false, DietRules(dietType = DietType.NON_VEGETARIAN))
        compose.onNodeWithText("Duck").performClick()
        assertThat(diet().liking(FoodItem.DUCK)).isEqualTo(Liking.LOVE)
        compose.onNodeWithText("Duck").performClick()
        assertThat(diet().liking(FoodItem.DUCK)).isEqualTo(Liking.AVOID)
        compose.onNodeWithText("Duck").performClick()
        assertThat(diet().liking(FoodItem.DUCK)).isEqualTo(Liking.FINE)
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String): Int =
        onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size
}
