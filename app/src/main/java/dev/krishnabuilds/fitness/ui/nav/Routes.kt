package dev.krishnabuilds.fitness.ui.nav

import kotlinx.serialization.Serializable

@Serializable data object TodayRoute
@Serializable data object MealsRoute
@Serializable data object WorkoutRoute
@Serializable data object JournalRoute
@Serializable data object ProfilesRoute

/** [id] 0 creates a new profile. */
@Serializable data class ProfileEditRoute(val id: Long = 0)

@Serializable data class MealDetailRoute(val id: Long)
@Serializable data object GroceryRoute
@Serializable data object NutritionistPlanRoute
@Serializable data class WorkoutSessionRoute(val id: Long)
@Serializable data object RemindersRoute
@Serializable data object BatteryGuideRoute
@Serializable data object ProgressPhotosRoute
@Serializable data object PhotoCaptureRoute
@Serializable data object PhotoCompareRoute
@Serializable data object CheckInRoute
@Serializable data object BodyRoute
@Serializable data object CycleRoute
@Serializable data object GuidesRoute
@Serializable data class GuideRoute(val id: String)
@Serializable data object YogaRoute
@Serializable data class YogaSessionRoute(val id: String)
@Serializable data object BreathRoute
@Serializable data object HelpRoute

/** The welcome tour. [replay] when opened again from Settings: finishing goes back there. */
@Serializable data class OnboardingRoute(val replay: Boolean = false)
