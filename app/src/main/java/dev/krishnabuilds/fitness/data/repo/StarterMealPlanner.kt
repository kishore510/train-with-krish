package dev.krishnabuilds.fitness.data.repo

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.domain.plan.Meal
import dev.krishnabuilds.fitness.domain.plan.StarterDishes
import dev.krishnabuilds.fitness.domain.plan.StarterMeals
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Reads the built-in dishes once, on first use. */
@Singleton
class StarterDishProvider @Inject constructor(@ApplicationContext private val context: Context) {
    val dishes: StarterDishes by lazy {
        context.assets.open(StarterDishes.ASSET).bufferedReader().use { StarterDishes.parse(it.readText()) }
    }
}

/**
 * Meal plans made on the phone when there's no AI ([StarterMeals]): instant, offline,
 * and checked by the same validator as AI plans.
 */
@Singleton
class StarterMealPlanner @Inject constructor(
    private val meals: MealRepository,
    private val provider: StarterDishProvider,
    private val clock: Clock,
) {
    /** A new plan for [days] days from [start]. Returns how many days were planned. */
    suspend fun planDays(profile: Profile, start: LocalDate, days: Int): Int {
        val dates = (0 until days).map { start.plusDays(it.toLong()) }
        val rules = profile.mealPlanInput(LocalDate.now(clock)).rules
        val planned = StarterMeals.days(provider.dishes, rules, profile.diet.cuisines, dates)
        if (planned.isNotEmpty()) meals.savePlan(profile.id, dates, planned, rules.dailyKcal, rules.dailyProteinG)
        return planned.size
    }

    /** Fills [dates] inside the plan that covers them (or a new plan). Returns how many were filled. */
    suspend fun fillDays(profile: Profile, dates: List<LocalDate>): Int {
        if (dates.isEmpty()) return 0
        val rules = profile.mealPlanInput(LocalDate.now(clock)).rules
        val planned = StarterMeals.days(provider.dishes, rules, profile.diet.cuisines, dates)
        if (planned.isEmpty()) return 0
        val plan = meals.planCovering(profile.id, dates.min())
        if (plan != null) planned.forEach { (d, day) -> meals.saveDay(plan.id, profile.id, d, day.meals) }
        else meals.savePlan(profile.id, dates, planned, rules.dailyKcal, rules.dailyProteinG)
        return planned.size
    }

    /** Another built-in dish for [meal]'s slot at the same calories, not already on [day]. */
    fun swap(profile: Profile, meal: Meal, day: List<Meal>): Meal? {
        val rules = profile.mealPlanInput(LocalDate.now(clock)).rules
        return StarterMeals.swap(provider.dishes, rules, profile.diet.cuisines, meal, day.map { it.name }.toSet())
    }
}
