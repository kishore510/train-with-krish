package dev.krishnabuilds.fitness.domain.nutrition

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import org.junit.Test

class NutritionTargetsTest {

    @Test fun `mifflin st jeor matches the published formula`() {
        assertThat(NutritionTargets.bmr(Sex.MALE, 70.0, 175.0, 35)).isWithin(0.01).of(1623.75) // 700 + 1093.75 − 175 + 5
        assertThat(NutritionTargets.bmr(Sex.FEMALE, 60.0, 160.0, 32)).isWithin(0.01).of(1279.0) // 600 + 1000 − 160 − 161
    }

    @Test fun `fat loss is a moderate deficit and never below bmr`() {
        val t = NutritionTargets.compute(Sex.MALE, 80.0, 178.0, 36, ActivityLevel.LIGHT, Goal.LOSE_FAT)
        assertThat(t.kcal).isLessThan(t.tdee)
        assertThat(t.tdee - t.kcal).isAtMost(510)
        assertThat(t.kcal.toDouble()).isAtLeast(t.bmr * 1.1 - 10)
        assertThat(t.proteinG).isEqualTo(128)
    }

    @Test fun `a check-in adjustment moves the target but never below the floor`() {
        // Moderate activity leaves room above the BMR × 1.1 floor.
        val base = NutritionTargets.compute(Sex.MALE, 80.0, 178.0, 36, ActivityLevel.MODERATE, Goal.LOSE_FAT)
        val cut = NutritionTargets.compute(Sex.MALE, 80.0, 178.0, 36, ActivityLevel.MODERATE, Goal.LOSE_FAT, kcalAdjustment = -100)
        assertThat(base.kcal.toDouble()).isGreaterThan(base.bmr * 1.1 + 100)
        assertThat(cut.kcal).isEqualTo(base.kcal - 100)
        assertThat(cut.bmr).isEqualTo(base.bmr)
        val huge = NutritionTargets.compute(Sex.MALE, 80.0, 178.0, 36, ActivityLevel.LIGHT, Goal.LOSE_FAT, kcalAdjustment = -5000)
        assertThat(huge.kcal.toDouble()).isAtLeast(huge.bmr * 1.1 - 5)
    }

    @Test fun `macros add up to the calorie target`() {
        val t = NutritionTargets.compute(Sex.FEMALE, 58.0, 160.0, 33, ActivityLevel.MODERATE, Goal.BUILD_MUSCLE)
        val fromMacros = t.proteinG * 4 + t.carbsG * 4 + t.fatG * 9
        assertThat(fromMacros.toDouble()).isWithin(15.0).of(t.kcal.toDouble())
    }

    @Test fun `protein override wins`() {
        val t = NutritionTargets.compute(Sex.MALE, 70.0, 170.0, 40, ActivityLevel.SEDENTARY, Goal.MAINTAIN, proteinOverrideG = 140)
        assertThat(t.proteinG).isEqualTo(140)
    }

    @Test fun `water is 35 ml per kg in whole glasses`() {
        assertThat(NutritionTargets.waterMl(70.0)).isEqualTo(2500)
        assertThat(NutritionTargets.waterMl(30.0)).isEqualTo(1500)
        assertThat(NutritionTargets.waterMl(200.0)).isEqualTo(4000)
    }
}
