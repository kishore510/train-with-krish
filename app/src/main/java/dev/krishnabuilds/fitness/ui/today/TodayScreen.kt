package dev.krishnabuilds.fitness.ui.today

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import dev.krishnabuilds.fitness.domain.steps.StepsSummary
import dev.krishnabuilds.fitness.domain.steps.DaySteps
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import java.time.format.TextStyle
import androidx.compose.material3.Button
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.krishnabuilds.fitness.domain.updates.UpdateItem
import dev.krishnabuilds.fitness.domain.guides.Guide
import dev.krishnabuilds.fitness.ui.guides.GuideForYouCard
import dev.krishnabuilds.fitness.ui.guides.GuideForYouViewModel
import dev.krishnabuilds.fitness.domain.updates.UpdateTarget
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.krishnabuilds.fitness.data.db.JournalEntry
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.WorkoutSessionEntity
import dev.krishnabuilds.fitness.domain.workout.SessionTiming
import dev.krishnabuilds.fitness.domain.today.NextUp
import dev.krishnabuilds.fitness.ui.components.HelpButton
import dev.krishnabuilds.fitness.ui.components.Moods
import dev.krishnabuilds.fitness.ui.components.ScalePill
import dev.krishnabuilds.fitness.ui.components.EmptyState
import dev.krishnabuilds.fitness.ui.components.ProfileAvatar
import dev.krishnabuilds.fitness.ui.components.SettingsButton
import dev.krishnabuilds.fitness.ui.yoga.YogaEntryCard
import dev.krishnabuilds.fitness.ui.components.ProgressRing
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import dev.krishnabuilds.fitness.ui.profiles.CautionNote
import dev.krishnabuilds.fitness.ui.profiles.ProfileSwitcherSheet
import dev.krishnabuilds.fitness.ui.theme.AppTheme
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TodayScreen(
    onOpenProfiles: () -> Unit,
    onOpenHelp: () -> Unit = {},
    onCreateProfile: () -> Unit,
    onOpenJournal: () -> Unit,
    onOpenWorkout: () -> Unit,
    onOpenMeals: () -> Unit = {},
    onOpenMeal: (Long) -> Unit = {},
    onStartSession: (Long) -> Unit = {},
    onOpenUpdate: (UpdateTarget) -> Unit = {},
    onOpenGuide: (String) -> Unit = {},
    onOpenYoga: () -> Unit = {},
    onBreathe: () -> Unit = {},
    viewModel: TodayViewModel = hiltViewModel(),
    updatesViewModel: UpdatesViewModel = hiltViewModel(),
    guideViewModel: GuideForYouViewModel = hiltViewModel(),
) {
    val guide by guideViewModel.guide.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val updates by updatesViewModel.items.collectAsStateWithLifecycle()
    LifecycleResumeEffect(updatesViewModel) {
        updatesViewModel.refresh()
        viewModel.refreshSteps()
        onPauseOrDispose { }
    }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is TodayEvent.WaterAdded -> {
                    val result = snackbar.showSnackbar("Added ${event.amountMl} ml", actionLabel = "Undo", duration = SnackbarDuration.Short)
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoWater(event.logId)
                }
                TodayEvent.JournalSaved -> snackbar.showSnackbar("Logged. Nice one.", duration = SnackbarDuration.Short)
                is TodayEvent.MealEaten -> {
                    val result = snackbar.showSnackbar("Marked as eaten", actionLabel = "Undo", duration = SnackbarDuration.Short)
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoEaten(event.mealId)
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        when (val s = state) {
            TodayUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            TodayUiState.NoProfile -> Welcome(onCreateProfile)
            is TodayUiState.Ready -> TodayContent(
                s,
                TodayActions(
                    addWater = { viewModel.addWater() },
                    saveJournal = viewModel::saveQuickJournal,
                    switchProfile = viewModel::switchProfile,
                    openProfiles = onOpenProfiles,
                    openHelp = onOpenHelp,
                    createProfile = onCreateProfile,
                    openJournal = onOpenJournal,
                    openWorkout = onOpenWorkout,
                    openMeals = onOpenMeals,
                    openMeal = onOpenMeal,
                    markEaten = viewModel::markEaten,
                    startSession = onStartSession,
                    openUpdate = { onOpenUpdate(it.target) },
                    dismissUpdate = updatesViewModel::dismiss,
                    openGuide = { onOpenGuide(it.id) },
                    skipGuide = guideViewModel::skip,
                    openYoga = onOpenYoga,
                    breathe = onBreathe,
                ),
                updates = updates,
                guide = guide,
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
}

@Composable
private fun Welcome(onCreateProfile: () -> Unit) {
    Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.Center) {
        EmptyState(
            emoji = "👋",
            title = "Let's set you up",
            body = "Create a profile for each of you: body stats, goal and diet rules. Everything is stored on this phone.",
        ) {
            Button(onClick = onCreateProfile, modifier = Modifier.heightIn(min = TapTarget).fillMaxWidth()) {
                Text("Create a profile", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** Everything Today can do, so [TodayContent] stays stateless and previewable. */
class TodayActions(
    val addWater: () -> Unit = {},
    val saveJournal: (mood: Int?, energy: Int?, note: String) -> Unit = { _, _, _ -> },
    val switchProfile: (Long) -> Unit = {},
    val openProfiles: () -> Unit = {},
    val openHelp: () -> Unit = {},
    val createProfile: () -> Unit = {},
    val openJournal: () -> Unit = {},
    val openWorkout: () -> Unit = {},
    val openMeals: () -> Unit = {},
    val openMeal: (Long) -> Unit = {},
    val markEaten: (Long) -> Unit = {},
    val startSession: (Long) -> Unit = {},
    val openUpdate: (UpdateItem) -> Unit = {},
    val dismissUpdate: (UpdateItem) -> Unit = {},
    val openGuide: (Guide) -> Unit = {},
    val skipGuide: (Guide) -> Unit = {},
    val openYoga: () -> Unit = {},
    val breathe: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TodayContent(s: TodayUiState.Ready, actions: TodayActions, updates: List<UpdateItem> = emptyList(), guide: Guide? = null) {
    var showSwitcher by rememberSaveable { mutableStateOf(false) }
    var showUpdates by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            // With one profile there is nobody to switch to, so the avatar goes straight to settings.
            val single = s.profiles.size <= 1
            Header(
                s, updates.size, single,
                onTap = { if (single) actions.openProfiles() else showSwitcher = true },
                onUpdates = { showUpdates = true },
                onSettings = actions.openProfiles,
                onHelp = actions.openHelp,
            )
        }
        item { NutritionRings(s.targets, s.eaten) }
        if (s.profile.needsCaution) item { CautionNote() }
        item {
            NextUpCard(
                s.nextUp,
                hasPlanToday = s.hasPlanToday,
                onWater = actions.addWater,
                onJournal = actions.openJournal,
                onEaten = actions.markEaten,
                onOpenMeals = actions.openMeals,
                onOpenMeal = actions.openMeal,
            )
        }
        item { WaterCard(s.waterMl, s.targets.waterMl, onAdd = actions.addWater) }
        s.steps?.let { st -> item(key = "steps") { StepsCard(st) } }
        item { WorkoutCard(s.profile, s.workout, actions.openWorkout, actions.startSession, s.roughDay) }
        item { YogaEntryCard(actions.openYoga, actions.breathe) }
        item { QuickJournalCard(s.todayEntries, onSave = actions.saveJournal) }
        guide?.let { g -> item(key = "guide-${g.id}") { GuideForYouCard(g, onRead = { actions.openGuide(g) }, onSkip = { actions.skipGuide(g) }) } }
    }

    if (showUpdates) {
        UpdatesSheet(
            items = updates,
            onOpen = { showUpdates = false; actions.openUpdate(it) },
            onDismissItem = actions.dismissUpdate,
            onClose = { showUpdates = false },
        )
    }

    if (showSwitcher) {
        ProfileSwitcherSheet(
            profiles = s.profiles,
            activeId = s.profile.id,
            onSelect = { actions.switchProfile(it); showSwitcher = false },
            onAdd = { showSwitcher = false; actions.createProfile() },
            onManage = { showSwitcher = false; actions.openProfiles() },
            onDismiss = { showSwitcher = false },
        )
    }
}

@Composable
private fun Header(s: TodayUiState.Ready, updateCount: Int, single: Boolean, onTap: () -> Unit, onUpdates: () -> Unit, onSettings: () -> Unit, onHelp: () -> Unit) {
    val switchLabel = if (single) "Open settings" else "Switch profile"
    Column(Modifier.fillMaxWidth().statusBarsPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Avatar + chevron is the profile switcher: one tap to change person.
            // With a single profile it's the way into settings instead.
            Row(
                Modifier.clip(MaterialTheme.shapes.small).clickable(onClickLabel = switchLabel, onClick = onTap).heightIn(min = TapTarget).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileAvatar(s.profile, dark = AppTheme.isDark)
                if (!single) Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Switch profile")
            }
            Spacer(Modifier.weight(1f))
            if (s.streakDays > 0) StreakChip(s.streakDays)
            UpdatesBell(updateCount, onUpdates)
            // Help and settings in plain sight, not only behind the avatar.
            HelpButton(onHelp)
            SettingsButton(onSettings)
        }
        // The name gets the full width on its own line, so it isn't squeezed to
        // "A…" by the icons above. Long names wrap to a second line before truncating.
        Text(
            "${greeting(s.now)}, ${s.profile.name}",
            style = MaterialTheme.typography.headlineMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().clickable(onClickLabel = switchLabel, onClick = onTap),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CalendarToday, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                s.now.format(DateTimeFormatter.ofPattern("EEEE d MMM", Locale.getDefault())),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Calories as a big multi-colour ring, with protein, carbs and fat beside it. Eaten
 *  amounts are the plan's meals marked eaten today. */
@Composable
private fun NutritionRings(t: dev.krishnabuilds.fitness.domain.nutrition.Targets, eaten: Eaten = Eaten()) {
    val c = AppTheme.colors
    val calorieBrush = Brush.sweepGradient(listOf(c.carbs, c.water, c.protein, c.fat, c.carbs))
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(
                progress = eaten.kcal / t.kcal.toFloat(),
                color = c.carbs,
                trackColor = c.track,
                brush = calorieBrush,
                size = 136.dp,
                stroke = 14.dp,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Calories", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${eaten.kcal}", style = MaterialTheme.typography.displayMedium)
                    Text("of ${"%,d".format(t.kcal)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MacroRow("Protein", eaten.proteinG, t.proteinG, c.protein)
                MacroRow("Carbs", eaten.carbsG, t.carbsG, c.carbs)
                MacroRow("Fat", eaten.fatG, t.fatG, c.fat)
            }
        }
    }
}

data class Eaten(val kcal: Int = 0, val proteinG: Int = 0, val carbsG: Int = 0, val fatG: Int = 0) {
    companion object {
        fun of(meals: List<dev.krishnabuilds.fitness.data.db.MealEntity>) = Eaten(
            kcal = meals.sumOf { it.kcal },
            proteinG = meals.sumOf { it.proteinG }.roundToInt(),
            carbsG = meals.sumOf { it.carbsG }.roundToInt(),
            fatG = meals.sumOf { it.fatG }.roundToInt(),
        )
    }
}

@Composable
private fun MacroRow(label: String, eaten: Int, target: Int, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ProgressRing(eaten / target.toFloat(), color, color.copy(alpha = 0.22f), size = 36.dp, stroke = 5.dp)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text("$eaten / $target g", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WorkoutCard(profile: Profile, session: WorkoutSessionEntity?, onOpen: () -> Unit, onStart: (Long) -> Unit, roughDay: Boolean = false) {
    SectionCard {
        Text("TODAY'S WORKOUT", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when {
            session == null -> {
                Text("Rest day", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "${profile.workoutDaysPerWeek} days a week · ${profile.workoutMinutes} min · " +
                        (if (profile.equipment.isEmpty()) "Bodyweight" else profile.equipment.joinToString { it.label }),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onOpen, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                    Text("See the week", style = MaterialTheme.typography.titleMedium)
                }
            }
            else -> {
                Text(session.title, style = MaterialTheme.typography.headlineMedium)
                Text(
                    "${SessionTiming.minutes(session.toSession())} min · ${session.main.size} main moves" + (session.adjusted?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (roughDay && !session.done) {
                    Text(
                        "You've logged a rough day. Go easier: lighter weights, or open Workout and choose \"Easier today\". A walk counts too.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedButton(onClick = onOpen, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                        Text("Make it easier", style = MaterialTheme.typography.titleMedium)
                    }
                }
                if (session.done) {
                    OutlinedButton(onClick = { onStart(session.id) }, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                        Text("Done ✓  See your sets", style = MaterialTheme.typography.titleMedium)
                    }
                } else {
                    Button(onClick = { onStart(session.id) }, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                        Icon(Icons.Outlined.PlayArrow, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (session.started) "Resume workout" else "Start workout", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun StreakChip(days: Int) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.LocalFireDepartment, contentDescription = null, tint = AppTheme.colors.streak, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("$days", style = MaterialTheme.typography.labelLarge)
        }
    }
}

private fun greeting(now: LocalDateTime): String = when (now.hour) {
    in 4..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}

@Composable
private fun NextUpCard(
    next: NextUp,
    hasPlanToday: Boolean,
    onWater: () -> Unit,
    onJournal: () -> Unit,
    onEaten: (Long) -> Unit,
    onOpenMeals: () -> Unit,
    onOpenMeal: (Long) -> Unit,
) {
    val (eyebrow, title, body) = when (next) {
        is NextUp.Water -> Triple("Next up", "Have a glass of water", "You're about ${roundToGlass(next.behindMl)} ml behind your pace for today.")
        is NextUp.Meal -> {
            val time = next.at.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))
            val p = next.planned
            when {
                p != null -> Triple("${p.title ?: next.slot.label} · $time", p.name, "${p.kcal} kcal · ${p.proteinG} g protein")
                hasPlanToday -> Triple("Next up · $time", next.slot.label, "Nothing planned for this slot today. Swap or add a meal from the Meals tab.")
                else -> Triple("Next up · $time", next.slot.label, "Plan your week and the dish shows up here, ready to tick off.")
            }
        }
        NextUp.Journal -> Triple("Before bed", "How was today?", "Thirty seconds: mood, energy, one line.")
        NextUp.WindDown -> Triple("Wind down", "All done for today", "Lights out on time is the cheapest recovery there is.")
    }
    val accent = AppTheme.accent
    val onHero = MaterialTheme.colorScheme.onPrimaryContainer
    val haptics = LocalHapticFeedback.current
    fun confirm(action: () -> Unit) { haptics.performHapticFeedback(HapticFeedbackType.Confirm); action() }
    val heroButton = ButtonDefaults.buttonColors(containerColor = accent.onContainer, contentColor = accent.container)
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.background(Brush.linearGradient(accent.gradient)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(eyebrow.uppercase(), style = MaterialTheme.typography.labelMedium, color = onHero.copy(alpha = 0.75f))
            AnimatedContent(targetState = title, label = "nextUp") { t ->
                Text(t, style = MaterialTheme.typography.headlineMedium, color = onHero, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(body, style = MaterialTheme.typography.bodyMedium, color = onHero.copy(alpha = 0.85f))
            val heroOutline = ButtonDefaults.outlinedButtonColors(contentColor = onHero)
            val heroBorder = BorderStroke(1.dp, onHero.copy(alpha = 0.4f))
            when (next) {
                is NextUp.Water -> {
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = { confirm(onWater) }, modifier = Modifier.heightIn(min = TapTarget), colors = heroButton) { Text("+250 ml") }
                }
                is NextUp.Meal -> {
                    Spacer(Modifier.height(6.dp))
                    val p = next.planned
                    if (p != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { confirm { onEaten(p.id) } }, modifier = Modifier.heightIn(min = TapTarget), colors = heroButton) {
                                Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Eaten")
                            }
                            OutlinedButton(
                                onClick = { onOpenMeal(p.id) },
                                modifier = Modifier.heightIn(min = TapTarget),
                                border = heroBorder,
                                colors = heroOutline,
                            ) { Text(if (p.title != null) "Details" else "Recipe") }
                        }
                    } else {
                        Button(onClick = onOpenMeals, modifier = Modifier.heightIn(min = TapTarget), colors = heroButton) {
                            Text(if (hasPlanToday) "Open meals" else "Plan my meals")
                        }
                    }
                }
                NextUp.Journal -> {
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = onJournal, modifier = Modifier.heightIn(min = TapTarget), colors = heroButton) { Text("Open journal") }
                }
                else -> Unit
            }
        }
    }
}

private fun roundToGlass(ml: Int): Int = ((ml + 125) / 250) * 250

@Composable
private fun WaterCard(waterMl: Int, targetMl: Int, onAdd: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val colors = AppTheme.colors
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(
                progress = if (targetMl > 0) waterMl / targetMl.toFloat() else 0f,
                color = colors.water,
                trackColor = colors.waterTrack,
                size = 128.dp,
                modifier = Modifier.clip(CircleShape).clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onAdd()
                },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.WaterDrop, contentDescription = null, tint = colors.water)
                    Text(formatLitres(waterMl), style = MaterialTheme.typography.titleLarge)
                    Text("of ${formatLitres(targetMl)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Water", style = MaterialTheme.typography.titleLarge)
                Text(
                    if (waterMl >= targetMl) "Target reached 🎉" else "${((targetMl - waterMl) + 249) / 250} glasses to go",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilledTonalButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onAdd()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.waterTrack, contentColor = colors.water),
                ) { Text("+250 ml", style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

/** Only on Today when this profile has Health Connect steps on and allowed. Read-only:
 *  the count comes from the phone or watch, not from the app. */
@Composable
internal fun StepsCard(steps: StepsSummary) {
    val colors = AppTheme.colors
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(colors.waterTrack),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.AutoMirrored.Outlined.DirectionsWalk, contentDescription = null, tint = colors.water) }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Steps today", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatCount(steps.today), style = MaterialTheme.typography.headlineMedium)
                Text(
                    steps.weekAverage?.let { "${formatCount(it)} a day on average last week" } ?: "From Health Connect",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (steps.lastSevenDays.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            WeekBars(steps.lastSevenDays)
        }
    }
}

/** The last seven days as bars, today last and in full colour. Read out as one line. */
@Composable
private fun WeekBars(days: List<DaySteps>) {
    val colors = AppTheme.colors
    val max = days.maxOf { it.steps }.coerceAtLeast(1)
    val spoken = days.joinToString("; ") { "${it.day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${formatCount(it.steps)}" }
    Row(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Steps, last 7 days: $spoken" },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        days.forEachIndexed { i, d ->
            val isToday = i == days.lastIndex
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(BAR_MAX), contentAlignment = Alignment.BottomCenter) {
                    // A sliver even on a zero day, so the week always reads as seven slots.
                    val h = (BAR_MAX * (d.steps.toFloat() / max)).coerceAtLeast(3.dp)
                    Box(
                        Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                            .background(if (isToday) colors.water else colors.water.copy(alpha = 0.35f)),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    d.day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isToday) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val BAR_MAX = 56.dp

private fun formatCount(n: Long): String = String.format(Locale.getDefault(), "%,d", n)

private fun formatLitres(ml: Int): String =
    if (ml < 1000) "$ml ml" else String.format(Locale.getDefault(), "%.1f L", ml / 1000.0)

@Composable
private fun QuickJournalCard(entries: List<JournalEntry>, onSave: (Int?, Int?, String) -> Unit) {
    var mood by rememberSaveable { mutableStateOf<Int?>(null) }
    var energy by rememberSaveable { mutableStateOf<Int?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    val haptics = LocalHapticFeedback.current

    SectionCard(title = "Quick check-in") {
        if (entries.isNotEmpty()) {
            val last = entries.first()
            Text(
                "Logged today: " + listOfNotNull(
                    last.mood?.let { "mood ${Moods[it - 1]}" },
                    last.energy?.let { "energy $it/5" },
                    last.note.takeIf { it.isNotBlank() }?.let { "“$it”" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text("Mood", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Moods.forEachIndexed { i, emoji ->
                ScalePill(label = emoji, selected = mood == i + 1) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    mood = if (mood == i + 1) null else i + 1
                }
            }
        }
        Text("Energy", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            (1..5).forEach { level ->
                ScalePill(label = "$level", selected = energy == level) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    energy = if (energy == level) null else level
                }
            }
        }
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            placeholder = { Text("One line about today (optional)") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            shape = MaterialTheme.shapes.medium,
        )
        Button(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onSave(mood, energy, note)
                mood = null; energy = null; note = ""
            },
            enabled = mood != null || energy != null || note.isNotBlank(),
            modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget),
        ) { Text("Save check-in", style = MaterialTheme.typography.titleMedium) }
    }
}

