package dev.krishnabuilds.fitness.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.prefs.AiConfig
import dev.krishnabuilds.fitness.data.prefs.AiMode
import dev.krishnabuilds.fitness.data.prefs.AiSettingsStore
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.data.repo.WeekPlanner
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.profiles.AiSettingsViewModel
import dev.krishnabuilds.fitness.ui.profiles.OwnKeySetup
import dev.krishnabuilds.fitness.ui.profiles.ProxySetup
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

enum class OnboardingStep { WELCOME, PROFILE, AI, PLAN, TOUR }

/** How plans will be made, as chosen on the AI step. [SKIP] stores nothing. */
enum class AiChoice { OWN_KEY, PROXY, SKIP }

sealed interface FirstWeek {
    data object NotStarted : FirstWeek
    data object Working : FirstWeek
    /** One line per plan; empty lines mean the AI is writing it in the background. */
    data class Done(val lines: List<String>) : FirstWeek
}

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val profile: Profile? = null,
    val ai: AiConfig = AiConfig(),
    val firstWeek: FirstWeek = FirstWeek.NotStarted,
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    profiles: ProfileRepository,
    ai: AiSettingsStore,
    private val planner: WeekPlanner,
    private val settings: SettingsStore,
    private val clock: Clock,
    private val saved: SavedStateHandle,
) : ViewModel() {

    private val step = saved.getStateFlow(KEY_STEP, OnboardingStep.WELCOME.name)
    private val firstWeek = MutableStateFlow<FirstWeek>(FirstWeek.NotStarted)

    val state: StateFlow<OnboardingUiState> = combine(step, profiles.activeProfile, ai.config, firstWeek) { s, p, cfg, week ->
        OnboardingUiState(OnboardingStep.valueOf(s), p, cfg, week)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OnboardingUiState())

    fun go(to: OnboardingStep) {
        saved[KEY_STEP] = to.name
    }

    fun next() = OnboardingStep.entries.getOrNull(state.value.step.ordinal + 1)?.let(::go)

    /** False when already on the first step, so the system back can leave the tour. */
    fun back(): Boolean {
        val prev = OnboardingStep.entries.getOrNull(state.value.step.ordinal - 1) ?: return false
        go(prev)
        return true
    }

    fun planFirstWeek(meals: Boolean, workouts: Boolean) = viewModelScope.launch {
        val profile = state.value.profile ?: return@launch
        firstWeek.value = FirstWeek.Working
        val today = LocalDate.now(clock)
        val lines = buildList {
            if (meals) add(planner.meals(profile, today, 7) ?: "Claude is writing your meals in the background. They'll appear on Meals.")
            if (workouts) add(planner.workouts(profile, today) ?: "Claude is writing your workouts in the background. They'll appear on Workout.")
        }
        firstWeek.value = FirstWeek.Done(lines)
    }

    fun finish(then: () -> Unit) = viewModelScope.launch {
        if (!settings.settings.first().onboardingDone) settings.setOnboardingDone(true)
        then()
    }

    private companion object {
        const val KEY_STEP = "step"
    }
}

@Composable
fun OnboardingScreen(
    onCreateProfile: () -> Unit,
    onEditProfile: (Long) -> Unit,
    onOpenReminders: () -> Unit,
    onFinish: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val finish = { viewModel.finish(onFinish); Unit }
    BackHandler(enabled = state.step != OnboardingStep.WELCOME) { viewModel.back() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                LinearProgressIndicator(
                    progress = { (state.step.ordinal + 1) / OnboardingStep.entries.size.toFloat() },
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = finish, modifier = Modifier.heightIn(min = 48.dp)) { Text("Skip tour") }
            }
            AnimatedContent(state.step, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "step", modifier = Modifier.weight(1f)) { step ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (step) {
                        OnboardingStep.WELCOME -> WelcomeStep()
                        OnboardingStep.PROFILE -> ProfileStep(state.profile, onCreateProfile, onEditProfile)
                        OnboardingStep.AI -> AiStep(state.ai)
                        OnboardingStep.PLAN -> PlanStep(state, viewModel::planFirstWeek)
                        OnboardingStep.TOUR -> TourStep(onOpenReminders)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.step != OnboardingStep.WELCOME) {
                    OutlinedButton(onClick = { viewModel.back() }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Back") }
                }
                val last = state.step == OnboardingStep.TOUR
                // A profile is the one thing the app can't work without.
                val canGo = state.step != OnboardingStep.PROFILE || state.profile != null
                Button(
                    onClick = { if (last) finish() else viewModel.next() },
                    enabled = canGo && state.firstWeek != FirstWeek.Working,
                    modifier = Modifier.weight(1f).heightIn(min = TapTarget),
                ) { Text(if (last) "Start" else "Next", style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

@Composable
private fun ColumnScope.Heading(title: String, body: String) {
    Text(title, style = MaterialTheme.typography.headlineMedium)
    Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ColumnScope.WelcomeStep() {
    Heading(
        "Welcome",
        "Meal plans, workouts, water, reminders and a journal, built around your body, your diet rules and the equipment you have. " +
            "Everything is stored on this phone and works offline.",
    )
    Feature(Icons.Outlined.RestaurantMenu, "Meals", "A week of home-style meals that fit your calories, protein and diet, with recipes and a grocery list.")
    Feature(Icons.Outlined.FitnessCenter, "Workouts", "Sessions for your days, minutes and equipment, that steer clear of areas you need to protect.")
    Feature(Icons.AutoMirrored.Outlined.MenuBook, "Journal", "Mood, energy, weight and photos, with a short review every Sunday.")
    Text("Setting up takes about two minutes.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ColumnScope.ProfileStep(profile: Profile?, onCreate: () -> Unit, onEdit: (Long) -> Unit) {
    Heading(
        "About you",
        "Your height, weight, goal and activity set your calorie and protein targets. Diet type, allergies, equipment and areas to protect keep every plan safe for you.",
    )
    if (profile == null) {
        Button(onClick = onCreate, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) { Text("Create my profile", style = MaterialTheme.typography.titleMedium) }
        Text(
            "Sharing the phone with someone? Add their profile later from Settings; each profile has its own plans and colour.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text("${profile.avatarEmoji} ${profile.name} is set up", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            TextButton(onClick = { onEdit(profile.id) }) { Text("Change details") }
        }
    }
}

@Composable
private fun ColumnScope.AiStep(config: AiConfig) {
    Heading(
        "AI plans (optional)",
        "Without AI the app makes built-in plans on the phone, straight away. With AI, Claude writes plans around you, swaps any meal on request and explains your weekly review.",
    )
    val aiViewModel: AiSettingsViewModel = hiltViewModel()
    val initial = when {
        config.mode == AiMode.OWN_KEY && config.hasKey -> AiChoice.OWN_KEY
        config.mode == AiMode.PROXY && config.ready -> AiChoice.PROXY
        else -> AiChoice.SKIP
    }
    var choice by rememberSaveable { mutableStateOf(initial) }
    val options = listOf(
        Triple(AiChoice.OWN_KEY, "Use my own Claude API key", "You pay Anthropic directly for what you use: on the default model, a week of plans costs about a cent."),
        Triple(AiChoice.PROXY, "Use an invite", "A friend sent you an invite link. They cover the AI; you just paste it."),
        Triple(AiChoice.SKIP, "Not now", "Built-in plans. You can add AI any time in Settings → AI."),
    )
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { (value, title, body) ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = TapTarget).selectable(
                    selected = choice == value,
                    role = Role.RadioButton,
                    onClick = {
                        choice = value
                        when (value) {
                            AiChoice.OWN_KEY -> aiViewModel.setMode(AiMode.OWN_KEY)
                            AiChoice.PROXY -> aiViewModel.setMode(AiMode.PROXY)
                            AiChoice.SKIP -> Unit
                        }
                    },
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = choice == value, onClick = null)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    when (choice) {
        AiChoice.OWN_KEY -> SectionCard { OwnKeySetup(aiViewModel) }
        AiChoice.PROXY -> SectionCard { ProxySetup(aiViewModel) }
        AiChoice.SKIP -> Unit
    }
}

@Composable
private fun ColumnScope.PlanStep(state: OnboardingUiState, onPlan: (meals: Boolean, workouts: Boolean) -> Unit) {
    Heading(
        "Your first week",
        if (state.ai.ready) "Claude will write seven days of meals and a training week. It takes a few minutes and carries on if you leave the app."
        else "Built-in plans are made on the phone in a moment. Swap any meal you don't fancy; repeat a week to make workouts a step harder.",
    )
    var meals by rememberSaveable { mutableStateOf(true) }
    var workouts by rememberSaveable { mutableStateOf(true) }
    when (val week = state.firstWeek) {
        FirstWeek.NotStarted, FirstWeek.Working -> {
            CheckRow("Meals for 7 days", meals) { meals = it }
            CheckRow("Workouts for this week", workouts) { workouts = it }
            Button(
                onClick = { onPlan(meals, workouts) },
                enabled = state.profile != null && (meals || workouts) && week == FirstWeek.NotStarted,
                modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget),
            ) { Text(if (week == FirstWeek.Working) "Planning…" else "Plan my first week", style = MaterialTheme.typography.titleMedium) }
            Text(
                "Following a nutritionist's plan? Skip meals here and add it from the Meals tab.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        is FirstWeek.Done -> SectionCard {
            week.lines.forEach { line ->
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(line, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = TapTarget).selectable(selected = checked, role = Role.Checkbox, onClick = { onChange(!checked) }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ColumnScope.TourStep(onOpenReminders: () -> Unit) {
    Heading("Finding your way", "Four tabs at the bottom, and Settings behind your avatar at the top of each one.")
    Feature(Icons.Outlined.WbSunny, "Today", "Water, today's meals and session at a glance. The bell shows what's due, like a check-in or photos.")
    Feature(Icons.Outlined.RestaurantMenu, "Meals", "Tap a meal for its recipe, tick it when eaten, swap it, and open the grocery list.")
    Feature(Icons.Outlined.FitnessCenter, "Workout", "Start a session for a timer and voice coach. Short on time? Fit it into 15, 20 or 30 minutes.")
    Feature(Icons.AutoMirrored.Outlined.MenuBook, "Journal", "Log how you feel, your weight and photos. Guides and the Sunday review live here too.")
    Feature(Icons.Outlined.AccountCircle, "Settings", "Profiles, reminders, AI, backup and appearance.")
    OutlinedButton(onClick = onOpenReminders, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) { Text("Set up reminders now") }
}

@Composable
private fun Feature(icon: ImageVector, title: String, body: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
