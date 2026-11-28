package dev.krishnabuilds.fitness

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.krishnabuilds.fitness.data.prefs.ThemeMode
import dev.krishnabuilds.fitness.ui.components.LaunchBrand
import dev.krishnabuilds.fitness.ui.nav.AppNavHost
import dev.krishnabuilds.fitness.ui.theme.FitnessTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Hold the system splash until the first database read, so Today never flashes empty.
        splash.setKeepOnScreenCondition { !viewModel.state.value.ready }
        enableEdgeToEdge()
        val coldStart = savedInstanceState == null

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val dark = when (state.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            FitnessTheme(darkTheme = dark, accentIndex = state.accentIndex) {
                AppNavHost()
                if (coldStart) LaunchBrand()
            }
        }
    }
}
