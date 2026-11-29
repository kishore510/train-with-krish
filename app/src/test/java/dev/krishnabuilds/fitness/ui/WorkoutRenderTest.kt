package dev.krishnabuilds.fitness.ui

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.SetLog
import dev.krishnabuilds.fitness.data.db.WorkoutSessionEntity
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.exercise.ExerciseKind
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Equipment
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import dev.krishnabuilds.fitness.domain.workout.SessionFlow
import dev.krishnabuilds.fitness.ui.theme.FitnessTheme
import dev.krishnabuilds.fitness.ui.workout.PlayerActions
import dev.krishnabuilds.fitness.ui.workout.PlayerContent
import dev.krishnabuilds.fitness.ui.workout.PlayerUiState
import dev.krishnabuilds.fitness.ui.workout.Rest
import dev.krishnabuilds.fitness.ui.workout.WorkoutActions
import dev.krishnabuilds.fitness.ui.workout.WorkoutContent
import dev.krishnabuilds.fitness.ui.workout.WorkoutUiState
import dev.krishnabuilds.fitness.work.PlanJob
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDate

/** Renders the Workout tab and the session player (see TodayRenderTest). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h1400dp-xxhdpi", sdk = [35])
class WorkoutRenderTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.of(2026, 11, 30)
    private val profile = Profile(
        id = 1, name = "A", avatarEmoji = "🏋️", colorIndex = 2, birthYear = 1990, sex = Sex.FEMALE, heightCm = 162.0,
        weightKg = 60.0, goal = Goal.BUILD_MUSCLE, activityLevel = ActivityLevel.LIGHT, equipment = setOf(Equipment.DUMBBELLS),
        workoutDaysPerWeek = 3, workoutMinutes = 45, limitations = emptySet(), healthNotes = "",
        diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH,
    )
    private val session = WorkoutSessionEntity.from(PlanFixtures.session(today.toString()), 1, 1, today).copy(id = 5)
    private val week = (0L until 7).map { today.plusDays(it) }

    private fun render(name: String, dark: Boolean, content: @Composable () -> Unit) {
        compose.setContent {
            FitnessTheme(darkTheme = dark, accentIndex = 2) { Surface(color = MaterialTheme.colorScheme.background) { content() } }
        }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        if (System.getProperty("screenshots") == "true") {
            val dir = File("build/screenshots").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun tab(selected: LocalDate = today, job: PlanJob = PlanJob.Idle) = WorkoutUiState.Ready(
        profile, today, aiReady = true, job = job, days = week, selected = selected,
        sessions = mapOf(today to session, today.plusDays(2) to session.copy(id = 6, day = today.plusDays(2))), library = PlanFixtures.library,
    )

    private fun player(index: Int, rest: Rest? = null, logs: List<SetLog> = emptyList(), done: Boolean = false) = PlayerUiState.Ready(
        session = session.copy(completedAt = if (done) Instant.EPOCH else null, startedAt = Instant.EPOCH),
        steps = SessionFlow.steps(session.toSession()),
        library = PlanFixtures.library,
        logs = logs,
        index = index,
        rest = rest,
        weights = mapOf("goblet_squat" to 12.0),
    )

    private fun log(set: Int) = SetLog(
        id = set.toLong() + 1, profileId = 1, sessionId = 5, day = today, exerciseId = "goblet_squat", block = ExerciseKind.MAIN,
        itemIndex = 0, setIndex = set, reps = 10, weightKg = 12.0, rpe = 7, doneAt = Instant.EPOCH,
    )

    @Test fun workout_tab_light() {
        render("workout_light", dark = false) { WorkoutContent(tab(), WorkoutActions()) }
        compose.onNodeWithText("Start workout").assertExists()
    }

    @Test fun workout_tab_rest_day_dark() {
        render("workout_rest_dark", dark = true) { WorkoutContent(tab(selected = today.plusDays(1)), WorkoutActions()) }
        compose.onNodeWithText("REST DAY").assertExists()
    }

    @Test fun workout_tab_no_plan() = render("workout_empty", dark = false) {
        WorkoutContent(tab().copy(days = emptyList(), sessions = emptyMap(), selected = null), WorkoutActions())
    }

    @Test fun workout_tab_planning() = render("workout_planning", dark = false) {
        WorkoutContent(tab(job = PlanJob.Running(1, 3, 1, null)), WorkoutActions())
    }

    @Test fun player_main_set() {
        render("player_set", dark = false) { PlayerContent(player(index = 2, logs = listOf(log(0)).map { it.copy(setIndex = 0) }), PlayerActions(now = { 1_000_000L + 754_000L }, openedAtMillis = 1_000_000L, voiceOn = true)) }
        compose.onNodeWithText("Done set").assertExists()
    }

    @Test fun player_timed() = render("player_timed", dark = true) { PlayerContent(player(index = 5), PlayerActions()) }

    @Test fun player_rest() {
        // The countdown ticks forever; don't let the test clock chase it.
        compose.mainClock.autoAdvance = false
        render("player_rest", dark = true) { PlayerContent(player(index = 3, rest = Rest(System.currentTimeMillis() + 60_000, 75)), PlayerActions()) }
        compose.onNodeWithText("Skip rest").assertExists()
    }

    @Test fun player_summary() {
        render("player_summary", dark = false) { PlayerContent(player(index = 7, logs = (0..2).map(::log)), PlayerActions()) }
        compose.onNodeWithText("Finish workout").assertExists()
    }
}
