package dev.krishnabuilds.fitness

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.krishnabuilds.fitness.data.prefs.ThemeMode
import dev.krishnabuilds.fitness.domain.reminders.ReminderType
import dev.krishnabuilds.fitness.notify.ReminderNotifier
import dev.krishnabuilds.fitness.ui.components.LaunchBrand
import dev.krishnabuilds.fitness.ui.nav.AppNavHost
import dev.krishnabuilds.fitness.ui.theme.FitnessTheme
import dev.krishnabuilds.fitness.ui.components.BodyDisplay
import dev.krishnabuilds.fitness.ui.components.LocalBodyDisplay
import androidx.compose.runtime.CompositionLocalProvider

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
        if (coldStart) handleReminder(intent)

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val link by viewModel.link.collectAsStateWithLifecycle()
            val dark = when (state.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status-bar icons follow the APP's theme, not the phone's: light app → dark icons.
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            LaunchedEffect(state.fullScreen) { applyFullScreen(state.fullScreen) }

            val bodyDisplay = BodyDisplay(state.units, state.showBodyNumbers, viewModel::setShowBodyNumbers)
            FitnessTheme(darkTheme = dark, accentIndex = state.accentIndex) {
                CompositionLocalProvider(LocalBodyDisplay provides bodyDisplay) {
                    // Composed once the first read is in (the splash covers the wait), so the
                    // start screen is known: the welcome tour on a first run, Today otherwise.
                    if (state.ready) {
                        val startOnboarding = rememberSaveable { state.onboarding }
                        AppNavHost(link = link, onLinkHandled = viewModel::linkHandled, startOnboarding = startOnboarding)
                    }
                    if (coldStart) LaunchBrand()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleReminder(intent)
    }

    /** A tapped reminder carries its profile and what to open. */
    private fun handleReminder(intent: Intent?) {
        val type = intent?.getStringExtra(ReminderNotifier.EXTRA_OPEN)?.let { n -> ReminderType.entries.firstOrNull { it.name == n } } ?: return
        val profileId = intent.getLongExtra(ReminderNotifier.EXTRA_PROFILE, -1)
        val mealId = intent.getLongExtra(ReminderNotifier.EXTRA_MEAL, -1).takeIf { it > 0 }
        val sessionId = intent.getLongExtra(ReminderNotifier.EXTRA_SESSION, -1).takeIf { it > 0 }
        viewModel.openReminder(profileId, ReminderLink(type, mealId, sessionId))
        // Handled once: a rotation or process restore must not open it again.
        intent.removeExtra(ReminderNotifier.EXTRA_OPEN)
    }

    // Android shows the bars again after dialogs, the keyboard or app switching; re-hide.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyFullScreen(viewModel.state.value.fullScreen)
    }

    /** Hides only the navigation bar (status bar with the clock stays). A swipe up from
     *  the bottom edge shows it for a few seconds, over the app, then it hides again. */
    private fun applyFullScreen(enabled: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (enabled) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.navigationBars())
        } else {
            controller.show(WindowInsetsCompat.Type.navigationBars())
        }
    }
}
