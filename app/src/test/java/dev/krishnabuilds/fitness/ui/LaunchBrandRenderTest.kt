package dev.krishnabuilds.fitness.ui

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import dev.krishnabuilds.fitness.ui.components.LaunchBrand
import dev.krishnabuilds.fitness.ui.theme.FitnessTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The cold-start brand screen, with the launcher icon's layers. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h800dp-xxhdpi", sdk = [35])
class LaunchBrandRenderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun launch_brand_dark() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            FitnessTheme(darkTheme = true) { Surface(color = MaterialTheme.colorScheme.background) { LaunchBrand() } }
        }
        compose.mainClock.advanceTimeBy(100)
        if (System.getProperty("screenshots") == "true") {
            val dir = File("build/screenshots").apply { mkdirs() }
            File(dir, "launch_brand.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
