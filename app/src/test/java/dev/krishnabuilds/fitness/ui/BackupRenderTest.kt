package dev.krishnabuilds.fitness.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import dev.krishnabuilds.fitness.ui.profiles.BackupCardContent
import dev.krishnabuilds.fitness.ui.profiles.BackupState
import dev.krishnabuilds.fitness.ui.theme.FitnessTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h900dp-xxhdpi", sdk = [35])
class BackupRenderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun backup_card() {
        compose.setContent {
            FitnessTheme(darkTheme = false, accentIndex = 0) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(16.dp)) {
                        BackupCardContent(BackupState.Message("Saved: 2 profiles and 14 photos. Keep the file somewhere private: it holds your health logs and photos."), {}, {}, {})
                        BackupCardContent(BackupState.Message("This backup is from a newer version of the app. Update the app first.", error = true), {}, {}, {})
                    }
                }
            }
        }
        compose.onNodeWithText("Saved: 2 profiles and 14 photos. Keep the file somewhere private: it holds your health logs and photos.").assertIsDisplayed()
        compose.onNodeWithText("This backup is from a newer version of the app. Update the app first.").assertIsDisplayed()
        if (System.getProperty("screenshots") == "true") {
            val dir = File("build/screenshots").apply { mkdirs() }
            File(dir, "backup.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
