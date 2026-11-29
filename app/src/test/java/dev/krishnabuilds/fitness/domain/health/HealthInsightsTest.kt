package dev.krishnabuilds.fitness.domain.health

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.diet.DietType
import dev.krishnabuilds.fitness.domain.profile.Ethnicity
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import org.junit.Test

class BodyMetricsTest {
    @Test fun `same BMI reads differently for White and Asian Indian backgrounds`() {
        // 175 cm, 73.5 kg: BMI 24.0
        val white = BodyMetrics.bmiResult(73.5, 175.0, Ethnicity.WHITE)
        val indian = BodyMetrics.bmiResult(73.5, 175.0, Ethnicity.ASIAN_INDIAN)
        assertThat(white.bmi).isEqualTo(24.0)
        assertThat(white.category).isEqualTo(BmiCategory.HEALTHY)
        assertThat(indian.category).isEqualTo(BmiCategory.OVERWEIGHT)
        assertThat(indian.lowerBands).isTrue()
    }

    @Test fun `obesity starts at 27_5 with the lower bands and 30 otherwise`() {
        // 170 cm: 80 kg is BMI 27.7
        assertThat(BodyMetrics.bmiResult(80.0, 170.0, Ethnicity.BLACK_AFRICAN).category).isEqualTo(BmiCategory.OBESE)
        assertThat(BodyMetrics.bmiResult(80.0, 170.0, Ethnicity.WHITE).category).isEqualTo(BmiCategory.OVERWEIGHT)
        assertThat(BodyMetrics.bmiResult(80.0, 170.0, null).category).isEqualTo(BmiCategory.OVERWEIGHT)
    }

    @Test fun `bands follow the BMI as shown, so 22_96 is overweight with lower bands`() {
        // 170 cm, 66.36 kg → 22.96, shown as 23.0
        assertThat(BodyMetrics.bmiResult(66.36, 170.0, Ethnicity.ASIAN_CHINESE).category).isEqualTo(BmiCategory.OVERWEIGHT)
    }

    @Test fun `healthy weight range narrows with the lower bands`() {
        assertThat(BodyMetrics.bmiResult(70.0, 175.0, Ethnicity.WHITE).healthyKg).isEqualTo(57..76)
        assertThat(BodyMetrics.bmiResult(70.0, 175.0, Ethnicity.ASIAN_PAKISTANI).healthyKg).isEqualTo(57..70)
    }

    @Test fun `waist to height bands`() {
        assertThat(BodyMetrics.waistToHeight(85.0, 175.0).level).isEqualTo(Level.HEALTHY) // 0.49
        assertThat(BodyMetrics.waistToHeight(88.0, 175.0).level).isEqualTo(Level.INCREASED) // 0.50
        assertThat(BodyMetrics.waistToHeight(105.0, 175.0).level).isEqualTo(Level.HIGH) // 0.60
    }

    @Test fun `men's waist cut-off is 90 cm for Asian backgrounds and 94 otherwise`() {
        assertThat(BodyMetrics.waist(92.0, Sex.MALE, Ethnicity.ASIAN_INDIAN).level).isEqualTo(Level.INCREASED)
        assertThat(BodyMetrics.waist(92.0, Sex.MALE, Ethnicity.WHITE).level).isEqualTo(Level.HEALTHY)
        assertThat(BodyMetrics.waist(103.0, Sex.MALE, Ethnicity.WHITE).level).isEqualTo(Level.HIGH)
        assertThat(BodyMetrics.waist(82.0, Sex.FEMALE, null).level).isEqualTo(Level.INCREASED)
        assertThat(BodyMetrics.waist(89.0, Sex.FEMALE, Ethnicity.ASIAN_INDIAN).level).isEqualTo(Level.HIGH)
    }

    @Test fun `waist to hip uses WHO limits by sex`() {
        assertThat(BodyMetrics.waistToHip(90.0, 100.0, Sex.MALE).level).isEqualTo(Level.HIGH)
        assertThat(BodyMetrics.waistToHip(85.0, 100.0, Sex.MALE).level).isEqualTo(Level.HEALTHY)
        assertThat(BodyMetrics.waistToHip(85.0, 100.0, Sex.FEMALE).level).isEqualTo(Level.HIGH)
    }

    @Test fun `navy body fat estimate`() {
        // Man, 178 cm, neck 38, waist 86: about 17 %
        assertThat(BodyMetrics.navyBodyFat(Sex.MALE, 178.0, 38.0, 86.0, null)!!).isWithin(1.5).of(17.0)
        // Woman, 163 cm, neck 32, waist 72, hips 97: about 26 %
        assertThat(BodyMetrics.navyBodyFat(Sex.FEMALE, 163.0, 32.0, 72.0, 97.0)!!).isWithin(2.0).of(26.0)
        assertThat(BodyMetrics.navyBodyFat(Sex.FEMALE, 163.0, 32.0, 72.0, null)).isNull()
        assertThat(BodyMetrics.navyBodyFat(Sex.MALE, 178.0, 40.0, 38.0, null)).isNull()
    }
}

class HealthInsightsTest {
    private fun input(
        sex: Sex = Sex.MALE,
        age: Int = 37,
        weight: Double = 73.5,
        ethnicity: Ethnicity? = Ethnicity.ASIAN_INDIAN,
        diet: DietType = DietType.VEGETARIAN,
        days: Int = 4,
        waist: Double? = null,
        goal: Goal = Goal.MAINTAIN,
    ) = HealthInput(sex, age, 175.0, weight, ethnicity, goal, diet, days, waistCm = waist)

    private fun ids(i: HealthInput) = HealthInsights.report(i).insights.map { it.id }

    @Test fun `checks come first, then suggestions, then information`() {
        val kinds = HealthInsights.report(input(waist = 106.0)).insights.map { it.kind }
        assertThat(kinds).isInOrder(compareByDescending<InsightKind> { it.ordinal })
        assertThat(kinds.first()).isEqualTo(InsightKind.CHECK)
    }

    @Test fun `diabetes check from 25 for South Asian backgrounds, 40 otherwise, only when heavier`() {
        assertThat(ids(input(age = 30))).contains("diabetes") // BMI 24 is overweight with lower bands
        assertThat(ids(input(age = 30, ethnicity = Ethnicity.WHITE))).doesNotContain("diabetes")
        assertThat(ids(input(age = 45, ethnicity = Ethnicity.WHITE, weight = 80.0))).contains("diabetes")
        assertThat(ids(input(age = 30, weight = 62.0))).doesNotContain("diabetes")
        assertThat(ids(input(age = 22))).doesNotContain("diabetes")
    }

    @Test fun `vitamin D all year for darker skin`() {
        val dark = HealthInsights.report(input()).insights.first { it.id == "vitamin_d" }
        val white = HealthInsights.report(input(ethnicity = Ethnicity.WHITE)).insights.first { it.id == "vitamin_d" }
        assertThat(dark.kind).isEqualTo(InsightKind.SUGGESTION)
        assertThat(dark.title).contains("all year")
        assertThat(white.kind).isEqualTo(InsightKind.INFO)
    }

    @Test fun `no ethnicity explains the lower bands and asks for it`() {
        val bmi = HealthInsights.report(input(ethnicity = null)).insights.first { it.id == "bmi" }
        assertThat(bmi.body).contains("Add your background")
        assertThat(bmi.body).contains("23")
    }

    @Test fun `lower band explanation names the background in plain words`() {
        val bmi = HealthInsights.report(input()).insights.first { it.id == "bmi" }
        assertThat(bmi.body).contains("Asian Indian background")
        assertThat(bmi.body).doesNotContain("British")
    }

    @Test fun `iron for women of menstruating age on plant-based diets`() {
        assertThat(ids(input(sex = Sex.FEMALE, age = 30, weight = 60.0))).contains("iron")
        assertThat(ids(input(sex = Sex.FEMALE, age = 55, weight = 60.0))).doesNotContain("iron")
        assertThat(ids(input(sex = Sex.FEMALE, age = 30, weight = 60.0, diet = DietType.NON_VEGETARIAN))).doesNotContain("iron")
        assertThat(ids(input(age = 30))).doesNotContain("iron")
    }

    @Test fun `B12 is a suggestion for vegans and information for vegetarians`() {
        assertThat(HealthInsights.report(input(diet = DietType.VEGAN)).insights.first { it.id == "b12" }.kind).isEqualTo(InsightKind.SUGGESTION)
        assertThat(HealthInsights.report(input()).insights.first { it.id == "b12" }.kind).isEqualTo(InsightKind.INFO)
        assertThat(ids(input(diet = DietType.NON_VEGETARIAN))).doesNotContain("b12")
    }

    @Test fun `age and training notes`() {
        assertThat(ids(input(days = 1))).contains("strength")
        assertThat(ids(input(age = 45))).contains("muscle")
        assertThat(ids(input(sex = Sex.FEMALE, age = 55, weight = 60.0))).contains("bones")
        assertThat(ids(input(age = 70))).contains("older")
        assertThat(ids(input())).containsNoneOf("strength", "muscle", "bones", "older")
    }

    @Test fun `underweight on a fat loss goal is flagged`() {
        val low = HealthInsights.report(input(weight = 54.0, goal = Goal.LOSE_FAT)).insights.first { it.id == "bmi_low" }
        assertThat(low.kind).isEqualTo(InsightKind.CHECK)
        assertThat(low.body).contains("deficit")
    }

    @Test fun `waist insight follows the ratio and adds the waist cut-off when it is crossed`() {
        val ok = HealthInsights.report(input(waist = 84.0)).insights.first { it.id == "whtr" }
        assertThat(ok.kind).isEqualTo(InsightKind.INFO)
        val raised = HealthInsights.report(input(waist = 92.0)).insights.first { it.id == "whtr" }
        assertThat(raised.kind).isEqualTo(InsightKind.SUGGESTION)
        assertThat(raised.body).contains("90 cm")
        assertThat(raised.body).contains("under 87 cm")
    }

    @Test fun `without a waist the BMI note asks for one`() {
        assertThat(HealthInsights.report(input()).insights.first { it.id == "bmi" }.body).contains("add a waist measurement")
        assertThat(HealthInsights.report(input(waist = 84.0)).insights.first { it.id == "bmi" }.body).doesNotContain("add a waist measurement")
    }
}
