package dev.krishnabuilds.fitness.ui.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class KeepUnitsTest {
    private val nb = ' '

    @Test fun `joins numbers to units`() {
        assertThat("12 kg · −3.2 cm · 10 % · 75 s rest".keepUnits())
            .isEqualTo("12${nb}kg · −3.2${nb}cm · 10${nb}% · 75${nb}s rest")
    }

    @Test fun `joins macro letters and RPE to their numbers`() {
        assertThat("420 kcal · P 28 · C 45 · F 12 · RPE 7".keepUnits())
            .isEqualTo("420${nb}kcal · P${nb}28 · C${nb}45 · F${nb}12 · RPE${nb}7")
    }

    @Test fun `joins sets of reps and weight`() {
        assertThat("10 × 12 kg".keepUnits()).isEqualTo("10${nb}×${nb}12${nb}kg")
    }

    @Test fun `leaves ordinary words alone`() {
        assertThat("Lost in 30 days, 2 weigh-ins".keepUnits()).isEqualTo("Lost in 30 days, 2 weigh-ins")
        assertThat("Set up AI in Settings".keepUnits()).isEqualTo("Set up AI in Settings")
        assertThat("Day 26 of Cycle".keepUnits()).isEqualTo("Day 26 of Cycle")
    }
}
