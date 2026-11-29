package dev.krishnabuilds.fitness.domain.nutrition

import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import kotlin.math.roundToInt

data class Targets(
    val bmr: Int,
    val tdee: Int,
    val kcal: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int,
    val waterMl: Int,
)

/** Daily targets from body stats. Mifflin–St Jeor for BMR; protein per kg chosen to
 *  be reachable on a vegetarian diet. These numbers are re-checked weekly. */
object NutritionTargets {

    const val FAT_FRACTION = 0.25

    fun bmr(sex: Sex, weightKg: Double, heightCm: Double, age: Int): Double {
        val base = 10 * weightKg + 6.25 * heightCm - 5 * age
        return if (sex == Sex.MALE) base + 5 else base - 161
    }

    fun compute(
        sex: Sex,
        weightKg: Double,
        heightCm: Double,
        age: Int,
        activity: ActivityLevel,
        goal: Goal,
        proteinOverrideG: Int? = null,
        /** The weekly check-ins' change, added before the safety floor. */
        kcalAdjustment: Int = 0,
    ): Targets {
        val bmr = bmr(sex, weightKg, heightCm, age)
        val tdee = bmr * activity.multiplier
        val kcal = when (goal) {
            Goal.LOSE_FAT -> tdee - minOf(tdee * 0.20, 500.0)
            Goal.BUILD_MUSCLE -> tdee + minOf(tdee * 0.10, 300.0)
            Goal.MAINTAIN -> tdee
        }.plus(kcalAdjustment).coerceAtLeast(bmr * 1.1)
        val proteinPerKg = when (goal) {
            Goal.LOSE_FAT, Goal.BUILD_MUSCLE -> 1.6
            Goal.MAINTAIN -> 1.2
        }
        val protein = proteinOverrideG ?: (weightKg * proteinPerKg).roundToInt()
        val roundedKcal = (kcal / 10).roundToInt() * 10
        // Fat at 25 % of calories; carbs fill the rest (never below 50 g).
        val fat = (roundedKcal * FAT_FRACTION / 9).roundToInt()
        val carbs = ((roundedKcal - protein * 4 - fat * 9) / 4.0).roundToInt().coerceAtLeast(50)
        return Targets(
            bmr = bmr.roundToInt(),
            tdee = tdee.roundToInt(),
            kcal = roundedKcal,
            proteinG = protein,
            carbsG = carbs,
            fatG = fat,
            waterMl = waterMl(weightKg),
        )
    }

    /** 35 ml per kg, rounded to a whole glass (250 ml), between 1.5 and 4 litres. */
    fun waterMl(weightKg: Double): Int =
        ((weightKg * 35 / 250).roundToInt() * 250).coerceIn(1500, 4000)
}
