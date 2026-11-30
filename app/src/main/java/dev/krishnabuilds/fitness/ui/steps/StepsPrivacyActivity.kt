package dev.krishnabuilds.fitness.ui.steps

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.theme.FitnessTheme

/**
 * What Health Connect shows when someone asks why this app wants their steps. Health
 * Connect won't offer the permission without it. Plain text, nothing to set here.
 */
class StepsPrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FitnessTheme(darkTheme = isSystemInDarkTheme()) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    StepsPrivacy(onDone = ::finish)
                }
            }
        }
    }
}

@Composable
internal fun StepsPrivacy(onDone: () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Your steps", style = MaterialTheme.typography.headlineMedium)
        StepsPrivacyLines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) { Text("Done") }
    }
}

internal val StepsPrivacyLines = listOf(
    "The app reads your daily step totals from Health Connect to show them on Today, with your average for the week before.",
    "It only reads steps, only while the app is open, and never writes to Health Connect. Steps aren't saved in the app or in its backups.",
    "If you ask AI to write your weekly check-in, last week's average daily steps goes with the other numbers in that request. Nothing else about steps leaves the phone.",
    "Turn steps off in Settings → Steps, or take the permission back in Health Connect at any time.",
)
