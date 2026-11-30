package dev.krishnabuilds.fitness.ui.nav

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dev.krishnabuilds.fitness.ReminderLink
import dev.krishnabuilds.fitness.domain.reminders.ReminderType
import dev.krishnabuilds.fitness.ui.checkin.CheckInScreen
import dev.krishnabuilds.fitness.ui.journal.JournalScreen
import dev.krishnabuilds.fitness.ui.body.BodyScreen
import dev.krishnabuilds.fitness.ui.help.HelpScreen
import dev.krishnabuilds.fitness.ui.cycle.CycleScreen
import dev.krishnabuilds.fitness.ui.guides.GuideScreen
import dev.krishnabuilds.fitness.ui.guides.GuidesScreen
import dev.krishnabuilds.fitness.domain.checkin.FocusAction
import dev.krishnabuilds.fitness.domain.updates.UpdateTarget
import dev.krishnabuilds.fitness.ui.meals.GroceryScreen
import dev.krishnabuilds.fitness.ui.photos.PhotoCaptureScreen
import dev.krishnabuilds.fitness.ui.photos.PhotoCompareScreen
import dev.krishnabuilds.fitness.ui.photos.ProgressPhotosScreen
import dev.krishnabuilds.fitness.ui.meals.MealDetailScreen
import dev.krishnabuilds.fitness.ui.meals.MealsScreen
import dev.krishnabuilds.fitness.ui.meals.NutritionistPlanScreen
import dev.krishnabuilds.fitness.ui.onboarding.OnboardingScreen
import dev.krishnabuilds.fitness.ui.profiles.ProfileEditScreen
import dev.krishnabuilds.fitness.ui.profiles.ProfilesScreen
import dev.krishnabuilds.fitness.ui.reminders.BatteryGuideScreen
import dev.krishnabuilds.fitness.ui.reminders.RemindersScreen
import dev.krishnabuilds.fitness.ui.today.TodayScreen
import dev.krishnabuilds.fitness.ui.workout.SessionPlayerScreen
import dev.krishnabuilds.fitness.ui.workout.WorkoutScreen
import dev.krishnabuilds.fitness.ui.breathe.BreathScreen
import dev.krishnabuilds.fitness.ui.yoga.YogaHubScreen
import dev.krishnabuilds.fitness.ui.yoga.YogaPlayerScreen
import kotlin.reflect.KClass

private data class TopLevel(val route: Any, val routeClass: KClass<*>, val label: String, val icon: ImageVector)

private val TOP_LEVEL = listOf(
    TopLevel(TodayRoute, TodayRoute::class, "Today", Icons.Outlined.WbSunny),
    TopLevel(MealsRoute, MealsRoute::class, "Meals", Icons.Outlined.RestaurantMenu),
    TopLevel(WorkoutRoute, WorkoutRoute::class, "Workout", Icons.Outlined.FitnessCenter),
    TopLevel(JournalRoute, JournalRoute::class, "Journal", Icons.AutoMirrored.Outlined.MenuBook),
)

@Composable
fun AppNavHost(
    navController: NavHostController = rememberNavController(),
    link: ReminderLink? = null,
    onLinkHandled: () -> Unit = {},
    startOnboarding: Boolean = false,
) {
    val backStack by navController.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val showBottomBar = TOP_LEVEL.any { top -> destination?.hierarchy?.any { it.hasRoute(top.routeClass) } == true }
    val haptics = LocalHapticFeedback.current

    fun goTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // Settings is a screen on top of the current tab, reached from the avatar on each tab.
    val openProfiles = { navController.navigate(ProfilesRoute) { launchSingleTop = true } }
    val editProfile = { id: Long -> navController.navigate(ProfileEditRoute(id)) }
    val openMeal = { id: Long -> navController.navigate(MealDetailRoute(id)) }
    val openSession = { id: Long -> navController.navigate(WorkoutSessionRoute(id)) }
    val openGuide = { id: String -> navController.navigate(GuideRoute(id)) }
    val openYoga = { navController.navigate(YogaRoute) { launchSingleTop = true } }
    val openBreathe = { navController.navigate(BreathRoute) { launchSingleTop = true } }
    // Help & guides: the "?" next to settings on every tab.
    val openHelp = { navController.navigate(HelpRoute) { launchSingleTop = true } }

    // A tapped reminder: go to its tab, then to the meal or session when there is one.
    LaunchedEffect(link) {
        val l = link ?: return@LaunchedEffect
        when (l.type) {
            ReminderType.WATER -> goTopLevel(TodayRoute)
            ReminderType.MEAL -> if (l.mealId != null) { goTopLevel(TodayRoute); openMeal(l.mealId) } else goTopLevel(MealsRoute)
            ReminderType.WORKOUT -> if (l.sessionId != null) { goTopLevel(WorkoutRoute); openSession(l.sessionId) } else goTopLevel(WorkoutRoute)
            ReminderType.JOURNAL -> goTopLevel(JournalRoute)
            ReminderType.WEEKLY_REVIEW -> { goTopLevel(JournalRoute); navController.navigate(CheckInRoute) }
        }
        onLinkHandled()
    }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                Column {
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                        TOP_LEVEL.forEach { top ->
                            val selected = destination?.hierarchy?.any { it.hasRoute(top.routeClass) } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    goTopLevel(top.route)
                                },
                                icon = { Icon(top.icon, contentDescription = null) },
                                label = { Text(top.label, style = MaterialTheme.typography.labelMedium) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = if (startOnboarding) OnboardingRoute() else TodayRoute,
            modifier = Modifier.padding(padding),
            enterTransition = { fadeIn() },
            exitTransition = { fadeOut() },
        ) {
            composable<TodayRoute> {
                TodayScreen(
                    onOpenProfiles = openProfiles,
                    onOpenHelp = openHelp,
                    onCreateProfile = { editProfile(0L) },
                    onOpenJournal = { goTopLevel(JournalRoute) },
                    onOpenWorkout = { goTopLevel(WorkoutRoute) },
                    onOpenMeals = { goTopLevel(MealsRoute) },
                    onOpenMeal = openMeal,
                    onStartSession = openSession,
                    onOpenGuide = openGuide,
                    onOpenYoga = openYoga,
                    onBreathe = openBreathe,
                    onOpenUpdate = { target ->
                        when (target) {
                            UpdateTarget.CHECK_IN -> navController.navigate(CheckInRoute)
                            UpdateTarget.BODY -> navController.navigate(BodyRoute)
                            UpdateTarget.PHOTOS -> navController.navigate(PhotoCaptureRoute)
                            UpdateTarget.REMINDERS -> navController.navigate(RemindersRoute)
                            UpdateTarget.CYCLE -> navController.navigate(CycleRoute)
                        }
                    },
                )
            }
            composable<MealsRoute> {
                MealsScreen(
                    onOpenMeal = openMeal,
                    onOpenGroceries = { navController.navigate(GroceryRoute) },
                    onOpenSettings = openProfiles,
                    onOpenHelp = openHelp,
                    onOpenNutritionistPlan = { navController.navigate(NutritionistPlanRoute) },
                )
            }
            composable<MealDetailRoute> { MealDetailScreen(onBack = { navController.popBackStack() }) }
            composable<NutritionistPlanRoute> { NutritionistPlanScreen(onBack = { navController.popBackStack() }) }
            composable<GroceryRoute> { GroceryScreen(onBack = { navController.popBackStack() }) }
            composable<WorkoutRoute> { WorkoutScreen(onStartSession = openSession, onOpenSettings = openProfiles, onOpenHelp = openHelp, onOpenYoga = openYoga, onBreathe = openBreathe) }
            composable<YogaRoute> {
                YogaHubScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSession = { id -> navController.navigate(YogaSessionRoute(id)) },
                    onBreathe = openBreathe,
                )
            }
            composable<YogaSessionRoute> { YogaPlayerScreen(onBack = { navController.popBackStack() }) }
            composable<BreathRoute> { BreathScreen(onBack = { navController.popBackStack() }) }
            composable<WorkoutSessionRoute> { SessionPlayerScreen(onBack = { navController.popBackStack() }) }
            composable<JournalRoute> {
                JournalScreen(
                    onOpenPhotos = { navController.navigate(ProgressPhotosRoute) },
                    onTakePhotos = { navController.navigate(PhotoCaptureRoute) },
                    onCompare = { navController.navigate(PhotoCompareRoute) },
                    onOpenCheckIn = { navController.navigate(CheckInRoute) },
                    onOpenBody = { navController.navigate(BodyRoute) },
                    onOpenCycle = { navController.navigate(CycleRoute) },
                    onOpenGuides = { navController.navigate(GuidesRoute) },
                    onOpenSettings = openProfiles,
                    onOpenHelp = openHelp,
                )
            }
            composable<CheckInRoute> {
                CheckInScreen(
                    onBack = { navController.popBackStack() },
                    onOpenGuide = openGuide,
                    onFocus = { action ->
                        when (action) {
                            FocusAction.MEALS -> goTopLevel(MealsRoute)
                            FocusAction.WORKOUT -> goTopLevel(WorkoutRoute)
                            FocusAction.REMINDERS -> navController.navigate(RemindersRoute)
                            FocusAction.BODY -> navController.navigate(BodyRoute)
                            FocusAction.JOURNAL -> goTopLevel(JournalRoute)
                        }
                    },
                )
            }
            composable<BodyRoute> { BodyScreen(onBack = { navController.popBackStack() }, onOpenGuide = openGuide) }
            composable<CycleRoute> { CycleScreen(onBack = { navController.popBackStack() }, onOpenGuide = openGuide) }
            composable<GuidesRoute> { GuidesScreen(onBack = { navController.popBackStack() }, onOpen = openGuide) }
            composable<GuideRoute> { GuideScreen(onBack = { navController.popBackStack() }) }
            composable<ProgressPhotosRoute> {
                ProgressPhotosScreen(
                    onBack = { navController.popBackStack() },
                    onTakePhotos = { navController.navigate(PhotoCaptureRoute) },
                    onCompare = { navController.navigate(PhotoCompareRoute) },
                )
            }
            composable<PhotoCaptureRoute> { PhotoCaptureScreen(onDone = { navController.popBackStack() }) }
            composable<PhotoCompareRoute> { PhotoCompareScreen(onBack = { navController.popBackStack() }) }
            composable<ProfilesRoute> {
                ProfilesScreen(
                    onEdit = editProfile,
                    onBack = { navController.popBackStack() },
                    onOpenReminders = { navController.navigate(RemindersRoute) },
                    onOpenTour = { navController.navigate(OnboardingRoute(replay = true)) },
                    onOpenHelp = openHelp,
                )
            }
            composable<HelpRoute> { HelpScreen(onBack = { navController.popBackStack() }, onOpenGuides = { navController.navigate(GuidesRoute) }) }
            composable<OnboardingRoute> { entry ->
                val replay = entry.toRoute<OnboardingRoute>().replay
                OnboardingScreen(
                    onCreateProfile = { editProfile(0L) },
                    onEditProfile = editProfile,
                    onOpenReminders = { navController.navigate(RemindersRoute) },
                    onFinish = {
                        if (replay) {
                            navController.popBackStack()
                        } else {
                            navController.navigate(TodayRoute) {
                                popUpTo<OnboardingRoute> { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    },
                )
            }
            composable<RemindersRoute> {
                RemindersScreen(onBack = { navController.popBackStack() }, onOpenBatteryGuide = { navController.navigate(BatteryGuideRoute) })
            }
            composable<BatteryGuideRoute> { BatteryGuideScreen(onBack = { navController.popBackStack() }) }
            composable<ProfileEditRoute> {
                ProfileEditScreen(onDone = { navController.popBackStack() })
            }
        }
    }
}
