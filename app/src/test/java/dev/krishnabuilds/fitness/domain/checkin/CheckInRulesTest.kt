package dev.krishnabuilds.fitness.domain.checkin

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.plan.Validated
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.progress.Summary
import dev.krishnabuilds.fitness.domain.progress.WeightPoint
import dev.krishnabuilds.fitness.domain.progress.WeightTrend
import org.junit.Test
import java.time.LocalDate

class CheckInRulesTest {
    private val monday = LocalDate.of(2026, 11, 16)
    private val sunday = monday.plusDays(6)

    /** Daily weigh-ins for five weeks up to Sunday, changing by [kgPerWeek], so the trend has settled. */
    private fun weights(kgPerWeek: Double, start: Double = 76.0, days: Long = 35) =
        (0 until days).map { i -> WeightPoint(sunday.minusDays(days - 1 - i), start + kgPerWeek * i / 7.0) }

    private val goodWeek = Summary(days = 7, waterDaysMet = 6, avgSleepHours = 7.4, kcalOnTargetDays = 6, planDays = 7, workoutsDone = 4, workoutsDue = 4, avgMood = 4.0, avgEnergy = 3.5)
    private val poorWeek = goodWeek.copy(kcalOnTargetDays = 3, workoutsDone = 1)

    // bmr 1600 → floor 1760; tdee 2400 at 76 kg → the 0.75 %/week deficit floor is 1773, so 1780 rounds up.
    private fun input(goal: Goal, kgPerWeek: Double, week: Summary = goodWeek, kcal: Int = 1900, nutritionist: Boolean = false, points: List<WeightPoint> = weights(kgPerWeek)) =
        CheckInInput(monday, goal, 76.0, bmr = 1600, tdee = 2400, kcalTarget = kcal, nutritionistSetsKcal = nutritionist, trend = WeightTrend.of(points), week = week)

    @Test fun `likely premenstrual water holds a cut for a week, but never a raise`() {
        val held = CheckInRules.decide(input(Goal.LOSE_FAT, 0.3).copy(waterRetentionLikely = true))
        assertThat(held.decision).isEqualTo(Decision.ON_TRACK)
        assertThat(held.waterHold).isTrue()
        assertThat(FallbackAdvice.of(held).headline).isEqualTo("Holding steady: likely water, not fat")
        val fast = CheckInRules.decide(input(Goal.LOSE_FAT, -0.9).copy(waterRetentionLikely = true))
        assertThat(fast.decision).isEqualTo(Decision.ADD)
        assertThat(fast.waterHold).isFalse()
        val muscle = CheckInRules.decide(input(Goal.BUILD_MUSCLE, 0.6).copy(waterRetentionLikely = true))
        assertThat(muscle.decision).isEqualTo(Decision.CUT)
    }

    @Test fun `Claude's prompt never mentions the cycle`() {
        val held = CheckInRules.decide(input(Goal.LOSE_FAT, 0.3).copy(waterRetentionLikely = true))
        val prompt = dev.krishnabuilds.fitness.ai.CheckInPrompts.prompt(dev.krishnabuilds.fitness.ai.CheckInContext(held, "", emptyList())).lowercase()
        listOf("period", "cycle", "menstrua", "luteal").forEach { assertThat(prompt).doesNotContain(it) }
        assertThat(prompt).contains("water")
    }

    @Test fun `a shrinking waist holds the cut on fat loss`() {
        val f = CheckInRules.decide(input(Goal.LOSE_FAT, 0.0).copy(waistChangeCm = -1.5))
        assertThat(f.decision).isEqualTo(Decision.ON_TRACK)
        assertThat(f.kcalChange).isEqualTo(0)
        assertThat(f.recomposition).isTrue()
        assertThat(FallbackAdvice.of(f).headline).contains("waist")
        // Under a centimetre isn't enough to tell from tape error.
        val small = CheckInRules.decide(input(Goal.LOSE_FAT, 0.0).copy(waistChangeCm = -0.5))
        assertThat(small.decision).isEqualTo(Decision.CUT)
        assertThat(small.recomposition).isFalse()
    }

    @Test fun `a shrinking waist doesn't stop a raise for losing too fast, or touch other goals`() {
        val fast = CheckInRules.decide(input(Goal.LOSE_FAT, -0.9).copy(waistChangeCm = -2.0))
        assertThat(fast.decision).isEqualTo(Decision.ADD)
        assertThat(fast.recomposition).isFalse()
        val maintain = CheckInRules.decide(input(Goal.MAINTAIN, 0.4).copy(waistChangeCm = -2.0))
        assertThat(maintain.decision).isEqualTo(Decision.CUT)
    }

    @Test fun `Sunday reviews the week ending today, Monday to Saturday the week before`() {
        val sun = LocalDate.of(2026, 11, 29)
        assertThat(dev.krishnabuilds.fitness.data.repo.CheckInRepository.reviewedWeek(sun)).isEqualTo(LocalDate.of(2026, 11, 23))
        assertThat(dev.krishnabuilds.fitness.data.repo.CheckInRepository.reviewedWeek(sun.plusDays(1))).isEqualTo(LocalDate.of(2026, 11, 23))
        assertThat(dev.krishnabuilds.fitness.data.repo.CheckInRepository.reviewedWeek(sun.minusDays(1))).isEqualTo(LocalDate.of(2026, 11, 16))
    }

    @Test fun `fat loss flat for two weeks with good adherence cuts 100`() {
        val f = CheckInRules.decide(input(Goal.LOSE_FAT, 0.0))
        assertThat(f.decision).isEqualTo(Decision.CUT)
        assertThat(f.kcalChange).isEqualTo(-100)
        assertThat(f.kcalAfter).isEqualTo(1800)
        assertThat(f.trendDays).isEqualTo(14)
    }

    @Test fun `fat loss while gaining cuts 150, but never below the safe floor`() {
        val f = CheckInRules.decide(input(Goal.LOSE_FAT, 0.3))
        assertThat(f.decision).isEqualTo(Decision.CUT)
        assertThat(f.kcalAfter).isEqualTo(1780) // 1750 would break the 0.75 %/week floor
        val atFloor = CheckInRules.decide(input(Goal.LOSE_FAT, 0.3, kcal = 1780))
        assertThat(atFloor.decision).isEqualTo(Decision.AT_SAFE_MINIMUM)
        assertThat(atFloor.kcalChange).isEqualTo(0)
    }

    @Test fun `the floor is the higher of BMR x 1_1 and the max-deficit target`() {
        assertThat(CheckInRules.bounds(input(Goal.LOSE_FAT, 0.0)).first).isEqualTo(1780)
        assertThat(CheckInRules.bounds(input(Goal.LOSE_FAT, 0.0).copy(bmr = 1700)).first).isEqualTo(1870)
    }

    @Test fun `a target below the floor is raised whatever the trend`() {
        val f = CheckInRules.decide(input(Goal.LOSE_FAT, -0.3, kcal = 1500))
        assertThat(f.decision).isEqualTo(Decision.ADD)
        assertThat(f.kcalAfter).isEqualTo(1780)
    }

    @Test fun `fat loss at a good pace stays on track`() {
        val f = CheckInRules.decide(input(Goal.LOSE_FAT, -0.4))
        assertThat(f.decision).isEqualTo(Decision.ON_TRACK)
        assertThat(f.kcalChange).isEqualTo(0)
        assertThat(f.kgPerWeek!!).isWithin(0.05).of(-0.4)
    }

    @Test fun `losing faster than 0_75 percent a week adds 150 even with poor adherence`() {
        val f = CheckInRules.decide(input(Goal.LOSE_FAT, -1.0, week = poorWeek))
        assertThat(f.decision).isEqualTo(Decision.ADD)
        assertThat(f.kcalChange).isEqualTo(150)
    }

    @Test fun `low adherence holds the target`() {
        val f = CheckInRules.decide(input(Goal.LOSE_FAT, 0.0, week = poorWeek))
        assertThat(f.decision).isEqualTo(Decision.LOW_ADHERENCE)
        assertThat(f.adherencePct).isEqualTo(34) // (3/7 + 1/4) / 2
        assertThat(f.kcalChange).isEqualTo(0)
    }

    @Test fun `a single week of readings is not enough to call a plateau`() {
        val f = CheckInRules.decide(input(Goal.LOSE_FAT, 0.0, points = weights(0.0, days = 9)))
        assertThat(f.trendDays).isLessThan(CheckInRules.TWO_WEEKS_SPAN)
        assertThat(f.decision).isEqualTo(Decision.ON_TRACK)
    }

    @Test fun `too few weigh-ins means not enough data`() {
        val f = CheckInRules.decide(input(Goal.LOSE_FAT, 0.0, points = listOf(WeightPoint(sunday, 76.0), WeightPoint(sunday.minusDays(2), 76.2))))
        assertThat(f.decision).isEqualTo(Decision.NOT_ENOUGH_DATA)
        assertThat(f.kgPerWeek).isNull()
        assertThat(f.weighIns).isEqualTo(2)
    }

    @Test fun `readings after the reviewed week are ignored`() {
        val later = weights(0.0) + (1..3).map { WeightPoint(sunday.plusDays(it.toLong()), 70.0) }
        assertThat(CheckInRules.decide(input(Goal.LOSE_FAT, 0.0, points = later)).decision).isEqualTo(Decision.CUT)
    }

    @Test fun `muscle gain flat adds 100, gaining too fast cuts 100`() {
        assertThat(CheckInRules.decide(input(Goal.BUILD_MUSCLE, 0.0, kcal = 2600)).kcalChange).isEqualTo(100)
        assertThat(CheckInRules.decide(input(Goal.BUILD_MUSCLE, -0.3, kcal = 2600)).kcalChange).isEqualTo(150)
        assertThat(CheckInRules.decide(input(Goal.BUILD_MUSCLE, 0.6, kcal = 2600)).kcalChange).isEqualTo(-100)
        assertThat(CheckInRules.decide(input(Goal.BUILD_MUSCLE, 0.2, kcal = 2600)).decision).isEqualTo(Decision.ON_TRACK)
    }

    @Test fun `muscle gain never goes more than 500 above TDEE`() {
        val f = CheckInRules.decide(input(Goal.BUILD_MUSCLE, 0.0, kcal = 2850))
        assertThat(f.kcalAfter).isEqualTo(2900)
    }

    @Test fun `maintenance corrects drift either way`() {
        assertThat(CheckInRules.decide(input(Goal.MAINTAIN, -0.3, kcal = 2400)).kcalChange).isEqualTo(100)
        assertThat(CheckInRules.decide(input(Goal.MAINTAIN, 0.3, kcal = 2400)).kcalChange).isEqualTo(-100)
        assertThat(CheckInRules.decide(input(Goal.MAINTAIN, 0.1, kcal = 2400)).decision).isEqualTo(Decision.ON_TRACK)
    }

    @Test fun `a nutritionist's plan makes the change advisory`() {
        val f = CheckInRules.decide(input(Goal.LOSE_FAT, 0.0, nutritionist = true))
        assertThat(f.kcalChange).isEqualTo(-100)
        assertThat(f.advisoryOnly).isTrue()
        assertThat(FallbackAdvice.of(f).explanation).contains("nutritionist")
    }

    @Test fun `adherence uses whatever was planned`() {
        assertThat(CheckInRules.adherencePct(goodWeek.copy(planDays = 0, kcalOnTargetDays = 0))).isEqualTo(100)
        assertThat(CheckInRules.adherencePct(goodWeek.copy(planDays = 0, kcalOnTargetDays = 0, workoutsDue = 0, workoutsDone = 0))).isNull()
    }

    @Test fun `the built-in write-up passes its own checks for every outcome`() {
        val cases = listOf(
            input(Goal.LOSE_FAT, 0.0), input(Goal.LOSE_FAT, 0.3), input(Goal.LOSE_FAT, 0.3, kcal = 1780), input(Goal.LOSE_FAT, -1.0),
            input(Goal.LOSE_FAT, 0.0, week = poorWeek), input(Goal.LOSE_FAT, -0.4), input(Goal.LOSE_FAT, -0.3, kcal = 1500),
            input(Goal.BUILD_MUSCLE, 0.0, kcal = 2600), input(Goal.BUILD_MUSCLE, 0.6, kcal = 2600), input(Goal.MAINTAIN, 0.3, kcal = 2400),
            input(Goal.LOSE_FAT, 0.0, points = emptyList()), input(Goal.LOSE_FAT, 0.0, nutritionist = true),
        )
        val seen = mutableSetOf<Decision>()
        for (c in cases) {
            val f = CheckInRules.decide(c)
            seen += f.decision
            val advice = FallbackAdvice.of(f)
            assertThat(AdviceValidator.validate(advice, f)).isInstanceOf(Validated.Valid::class.java)
        }
        assertThat(seen).containsExactlyElementsIn(Decision.entries)
    }

    @Test fun `the validator rejects calorie numbers the rules didn't produce`() {
        val f = CheckInRules.decide(input(Goal.LOSE_FAT, 0.0))
        val ok = CheckInAdvice("Eat 100 kcal less", "Your target goes from 1,900 to 1800 kcal.", listOf(Suggestion(SuggestionArea.MEALS, "Swap one snack.")))
        assertThat(AdviceValidator.validate(ok, f)).isInstanceOf(Validated.Valid::class.java)
        val bad = ok.copy(suggestions = listOf(Suggestion(SuggestionArea.MEALS, "Try 1,200 calories on rest days.")))
        val result = AdviceValidator.validate(bad, f) as Validated.Invalid
        assertThat(result.violations.single().path).isEqualTo("suggestions[0].text")
        val long = ok.copy(headline = "x".repeat(81), suggestions = emptyList())
        assertThat((AdviceValidator.validate(long, f) as Validated.Invalid).violations.map { it.path }).containsExactly("headline", "suggestions")
    }

    @Test fun `facts survive a JSON round trip`() {
        val f = CheckInRules.decide(input(Goal.LOSE_FAT, -0.4))
        val json = kotlinx.serialization.json.Json { encodeDefaults = true }
        assertThat(json.decodeFromString(CheckInFacts.serializer(), json.encodeToString(CheckInFacts.serializer(), f))).isEqualTo(f)
    }
}
