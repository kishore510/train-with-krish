package dev.krishnabuilds.fitness.domain.health

import dev.krishnabuilds.fitness.domain.profile.Ethnicity
import dev.krishnabuilds.fitness.domain.profile.Sex
import kotlin.math.log10
import kotlin.math.round

/** Where a measure sits, from the person's point of view. Never a diagnosis. */
enum class Level(val label: String) {
    LOW("Below range"),
    HEALTHY("Healthy range"),
    INCREASED("Increased risk"),
    HIGH("High risk"),
}

enum class BmiCategory(val label: String, val level: Level) {
    UNDERWEIGHT("Underweight", Level.LOW),
    HEALTHY("Healthy weight", Level.HEALTHY),
    OVERWEIGHT("Overweight", Level.INCREASED),
    OBESE("Obesity", Level.HIGH),
}

data class BmiResult(
    val bmi: Double,
    val category: BmiCategory,
    /** True when the lower cut-offs for the person's background were used. */
    val lowerBands: Boolean,
    /** Upper edge of the healthy range used: 22.9 with lower bands, otherwise 24.9. */
    val healthyMax: Double,
    /** The healthy weight range for this height, in kg, rounded to whole kg. */
    val healthyKg: ClosedRange<Int>,
)

data class RatioResult(val value: Double, val level: Level)

/**
 * Body measures from height, weight and a tape measure, with the cut-offs each one uses.
 * All pure maths; the sources are listed on [HealthSources].
 */
object BodyMetrics {
    const val UNDERWEIGHT_BELOW = 18.5

    fun bmi(weightKg: Double, heightCm: Double): Double {
        val m = heightCm / 100.0
        return weightKg / (m * m)
    }

    /**
     * BMI with NICE's bands: for South Asian, Chinese, other Asian, Middle Eastern, Black
     * African and African-Caribbean backgrounds, overweight starts at 23 and obesity at
     * 27.5 (instead of 25 and 30). With no background given the standard bands are used.
     */
    fun bmiResult(weightKg: Double, heightCm: Double, ethnicity: Ethnicity?): BmiResult {
        val value = bmi(weightKg, heightCm)
        val lower = ethnicity?.lowerBmiBands == true
        val overweightFrom = if (lower) 23.0 else 25.0
        val obeseFrom = if (lower) 27.5 else 30.0
        // Banded on the value shown (one decimal), so 22.96 reads as 23.0 and is overweight.
        val shown = round1(value)
        val category = when {
            shown < UNDERWEIGHT_BELOW -> BmiCategory.UNDERWEIGHT
            shown < overweightFrom -> BmiCategory.HEALTHY
            shown < obeseFrom -> BmiCategory.OVERWEIGHT
            else -> BmiCategory.OBESE
        }
        val healthyMax = if (lower) 22.9 else 24.9
        val m2 = (heightCm / 100.0).let { it * it }
        val low = kotlin.math.ceil(UNDERWEIGHT_BELOW * m2).toInt()
        val high = kotlin.math.floor(healthyMax * m2).toInt()
        return BmiResult(shown, category, lower, healthyMax, low..high)
    }

    /** Waist-to-height (NICE): under 0.5 healthy, 0.5–0.59 increased, 0.6 and over high. Same for everyone. */
    fun waistToHeight(waistCm: Double, heightCm: Double): RatioResult {
        val r = round2(waistCm / heightCm)
        val level = when {
            r < 0.5 -> Level.HEALTHY
            r < 0.6 -> Level.INCREASED
            else -> Level.HIGH
        }
        return RatioResult(r, level)
    }

    /** Waist-to-hip (WHO): 0.90 and over for men, 0.85 and over for women, is a substantially increased risk. */
    fun waistToHip(waistCm: Double, hipCm: Double, sex: Sex): RatioResult {
        val r = round2(waistCm / hipCm)
        val limit = if (sex == Sex.MALE) 0.90 else 0.85
        return RatioResult(r, if (r >= limit) Level.HIGH else Level.HEALTHY)
    }

    /**
     * Waist alone (IDF): from 80 cm for women; for men from 90 cm with an Asian background,
     * otherwise 94 cm. High risk from 88 cm for women and, without an Asian background,
     * from 102 cm for men (WHO).
     */
    fun waist(waistCm: Double, sex: Sex, ethnicity: Ethnicity?): RatioResult {
        val asian = ethnicity?.asianWaist == true
        // IDF gives Asian men a single cut-off, so there is no separate "high" step for them.
        val (increased, high) = when {
            sex == Sex.FEMALE -> 80.0 to 88.0
            asian -> 90.0 to null
            else -> 94.0 to 102.0
        }
        val level = when {
            high != null && waistCm >= high -> Level.HIGH
            waistCm >= increased -> Level.INCREASED
            else -> Level.HEALTHY
        }
        return RatioResult(waistCm, level)
    }

    /** The waist above which risk goes up, as [waist] uses it. */
    fun waistLimitCm(sex: Sex, ethnicity: Ethnicity?): Int = when {
        sex == Sex.FEMALE -> 80
        ethnicity?.asianWaist == true -> 90
        else -> 94
    }

    /**
     * US Navy estimate of body fat %, from a tape measure. Needs neck and waist, plus hips
     * for women. Null when the numbers can't give a sensible answer (2–60 %).
     */
    fun navyBodyFat(sex: Sex, heightCm: Double, neckCm: Double?, waistCm: Double?, hipCm: Double?): Double? {
        if (neckCm == null || waistCm == null) return null
        val pct = when (sex) {
            Sex.MALE -> {
                val d = waistCm - neckCm
                if (d <= 0) return null
                495.0 / (1.0324 - 0.19077 * log10(d) + 0.15456 * log10(heightCm)) - 450.0
            }
            Sex.FEMALE -> {
                if (hipCm == null) return null
                val d = waistCm + hipCm - neckCm
                if (d <= 0) return null
                495.0 / (1.29579 - 0.35004 * log10(d) + 0.22100 * log10(heightCm)) - 450.0
            }
        }
        return round1(pct).takeIf { it in 2.0..60.0 }
    }

    internal fun round1(v: Double) = round(v * 10) / 10
    internal fun round2(v: Double) = round(v * 100) / 100
}
