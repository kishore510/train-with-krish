package dev.krishnabuilds.fitness.domain.nutritionist

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import kotlin.math.abs

class FoodLibraryTest {
    @Test fun `ids are unique`() {
        assertThat(FoodLibrary.foods.map { it.id }).containsNoDuplicates()
    }

    @Test fun `calories agree with macros for every food`() {
        FoodLibrary.foods.forEach { f ->
            val fromMacros = 4 * f.proteinG + 4 * f.carbsG + 9 * f.fatG
            // Within 15 %, or 8 kcal for leafy vegetables where fibre skews the 4/4/9 rule.
            assertWithMessage(f.name).that(abs(fromMacros - f.kcal)).isAtMost(maxOf(f.kcal * 0.15, 8.0))
        }
    }

    @Test fun `the nutritionist's everyday foods are all there`() {
        listOf("milk", "chia", "flax", "orange", "paneer", "curd", "plant protein", "bran", "green vegetables").forEach {
            assertWithMessage(it).that(FoodLibrary.search(it)).isNotEmpty()
        }
        // Exchange groups are found by any of their options.
        assertThat(FoodLibrary.search("quinoa").map { it.id }).contains("grp_cereal")
        assertThat(FoodLibrary.search("moth beans").map { it.id }).contains("grp_pulse")
        assertThat(FoodLibrary.search("gingelly").map { it.id }).contains("grp_oil")
    }

    @Test fun `scaling is per 100 g`() {
        val paneer = FoodLibrary.byId.getValue("paneer").scaled(50.0)
        assertThat(paneer.kcalInt).isEqualTo(133)
        assertThat(paneer.proteinG).isWithin(0.01).of(9.15)
    }
}
