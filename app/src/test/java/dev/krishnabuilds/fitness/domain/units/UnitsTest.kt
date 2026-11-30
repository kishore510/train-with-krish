package dev.krishnabuilds.fitness.domain.units

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UnitsTest {
    private val metric = BodyUnits()
    private val imperial = BodyUnits(WeightUnit.LB, LengthUnit.IN, HeightUnit.FT_IN)

    @Test fun `metric shows what was stored`() {
        assertThat(metric.weight(76.44)).isEqualTo("76.4 kg")
        assertThat(metric.length(86.0)).isEqualTo("86 cm")
        assertThat(metric.length(86.5)).isEqualTo("86.5 cm")
        assertThat(metric.height(175.0)).isEqualTo("175 cm")
    }

    @Test fun `imperial converts for display`() {
        assertThat(imperial.weight(76.4)).isEqualTo("168.4 lb")
        assertThat(imperial.length(86.36)).isEqualTo("34 in")
        assertThat(imperial.height(175.0)).isEqualTo("5 ft 9 in")
        assertThat(imperial.height(182.88)).isEqualTo("6 ft 0 in")
    }

    @Test fun `changes are signed, and zero has no sign`() {
        assertThat(metric.weightChange(-1.24)).isEqualTo("−1.2 kg")
        assertThat(imperial.weightChange(0.5)).isEqualTo("+1.1 lb")
        assertThat(metric.weightChange(0.02)).isEqualTo("0.0 kg")
        assertThat(metric.lengthChange(-3.0)).isEqualTo("−3 cm")
        assertThat(imperial.lengthChange(2.54)).isEqualTo("+1 in")
    }

    @Test fun `typed values convert back to metric`() {
        assertThat(imperial.kgOf(imperial.weightOf(80.0))).isWithin(1e-9).of(80.0)
        assertThat(imperial.cmOf(34.0)).isWithin(1e-9).of(86.36)
        assertThat(BodyUnits.cmOfFeetInches(5, 9.0)).isWithin(1e-9).of(175.26)
        assertThat(BodyUnits.parse("81,56")).isEqualTo(81.6)
        assertThat(BodyUnits.parse("abc")).isNull()
    }
}
