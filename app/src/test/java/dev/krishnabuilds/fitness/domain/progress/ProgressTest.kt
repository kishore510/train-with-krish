package dev.krishnabuilds.fitness.domain.progress

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.data.photos.PhotoStore
import dev.krishnabuilds.fitness.domain.today.Streaks
import dev.krishnabuilds.fitness.ui.journal.ChartPoint
import dev.krishnabuilds.fitness.ui.journal.parseWeight
import dev.krishnabuilds.fitness.ui.body.parseMeasure
import dev.krishnabuilds.fitness.data.db.Measure
import dev.krishnabuilds.fitness.domain.units.BodyUnits
import dev.krishnabuilds.fitness.domain.units.LengthUnit
import dev.krishnabuilds.fitness.domain.units.WeightUnit
import dev.krishnabuilds.fitness.ui.journal.ticksFor
import org.junit.Test
import java.time.LocalDate

class ProgressTest {
    private val d0 = LocalDate.of(2026, 11, 2) // a Monday

    @Test fun `trend starts at the first reading and keeps the last reading of a day`() {
        val t = WeightTrend.of(listOf(WeightPoint(d0, 80.0), WeightPoint(d0, 79.0), WeightPoint(d0.plusDays(1), 79.0)))
        assertThat(t).hasSize(2)
        assertThat(t[0].kg).isEqualTo(79.0)
        assertThat(t[0].trendKg).isEqualTo(79.0)
        assertThat(t[1].trendKg).isWithin(1e-9).of(79.0)
    }

    @Test fun `a gap moves the trend as far as that many daily steps would`() {
        val daily = WeightTrend.of((0..3).map { WeightPoint(d0.plusDays(it.toLong()), if (it == 0) 80.0 else 78.0) })
        val gapped = WeightTrend.of(listOf(WeightPoint(d0, 80.0), WeightPoint(d0.plusDays(3), 78.0)))
        assertThat(gapped.last().trendKg).isWithin(1e-9).of(daily.last().trendKg)
        // One noisy reading barely moves it.
        val spike = WeightTrend.of(listOf(WeightPoint(d0, 80.0), WeightPoint(d0.plusDays(1), 83.0)))
        assertThat(spike.last().trendKg).isWithin(1e-9).of(80.3)
    }

    @Test fun `change needs a week of readings and measures from the cut-off`() {
        val t = WeightTrend.of((0..40).map { WeightPoint(d0.plusDays(it.toLong()), 80.0 - it * 0.05) })
        val today = d0.plusDays(40)
        val c = WeightTrend.change(t, today, 30)!!
        assertThat(c.overDays).isEqualTo(30)
        assertThat(c.kg).isLessThan(0.0)
        assertThat(WeightTrend.change(t.take(3), d0.plusDays(2), 30)).isNull()
        assertThat(WeightTrend.change(emptyList(), today, 30)).isNull()
    }

    @Test fun `days mark workouts, meals, water and mood`() {
        val today = d0.plusDays(2)
        val days = Adherence.days(
            from = d0, to = d0.plusDays(6), today = today,
            meals = mapOf(d0 to MealTally(4, 4, 2000), d0.plusDays(1) to MealTally(4, 2, 900), today to MealTally(4, 1, 400)),
            waterMl = mapOf(d0 to 2500, d0.plusDays(1) to 1000),
            sessions = mapOf(d0 to true, d0.plusDays(1) to false, today to false, d0.plusDays(4) to false),
            readings = listOf(Reading(d0, mood = 4), Reading(d0, mood = 5, sleepHours = 7.5), Reading(today, energy = 3)),
            kcalTarget = 2000, waterTargetMl = 2400,
        )
        assertThat(days).hasSize(7)
        assertThat(days.map { it.workout }).containsExactly(
            WorkoutMark.DONE, WorkoutMark.MISSED, WorkoutMark.UPCOMING, WorkoutMark.NONE, WorkoutMark.UPCOMING, WorkoutMark.NONE, WorkoutMark.NONE,
        ).inOrder()
        assertThat(days[0].kcalOnTarget).isTrue()
        assertThat(days[1].kcalOnTarget).isFalse()
        assertThat(days[2].kcalOnTarget).isNull() // today, not on target yet: not judged
        assertThat(days[0].waterMet).isTrue()
        assertThat(days[0].mood).isEqualTo(4.5)
        assertThat(days[0].sleepHours).isEqualTo(7.5)
        assertThat(days[3].future).isTrue()

        val s = Adherence.summary(days)
        assertThat(s.days).isEqualTo(3)
        assertThat(s.workoutsDone).isEqualTo(1)
        assertThat(s.workoutsDue).isEqualTo(2)
        assertThat(s.waterDaysMet).isEqualTo(1)
        assertThat(s.kcalOnTargetDays).isEqualTo(1)
        assertThat(s.planDays).isEqualTo(2)
        assertThat(s.avgSleepHours).isEqualTo(7.5)
    }

    @Test fun `daily values average a day's readings and skip empty days`() {
        val v = Adherence.daily(listOf(Reading(d0.plusDays(1), mood = 2), Reading(d0, mood = 3), Reading(d0, mood = 5), Reading(d0.plusDays(2)))) { it.mood }
        assertThat(v.map { it.day }).containsExactly(d0, d0.plusDays(1)).inOrder()
        assertThat(v[0].value).isEqualTo(4.0)
        assertThat(Adherence.moodIndex(4.6)).isEqualTo(4)
        assertThat(Adherence.moodIndex(0.0)).isEqualTo(0)
    }

    @Test fun `best streak is the longest run`() {
        assertThat(Streaks.best(setOf(1L, 2, 3, 7, 8, 10, 11, 12, 13))).isEqualTo(4)
        assertThat(Streaks.best(emptySet())).isEqualTo(0)
    }

    @Test fun `photos are due every two weeks`() {
        assertThat(PhotoSchedule.daysUntilDue(null, d0)).isNull()
        assertThat(PhotoSchedule.daysUntilDue(d0, d0.plusDays(4))).isEqualTo(10)
        assertThat(PhotoSchedule.daysUntilDue(d0, d0.plusDays(20))).isEqualTo(-6)
    }

    @Test fun `photos are decoded no smaller than asked`() {
        assertThat(PhotoStore.sampleSize(4000, 1600)).isEqualTo(2)
        assertThat(PhotoStore.sampleSize(1000, 1600)).isEqualTo(1)
        assertThat(PhotoStore.sampleSize(4000, 480)).isEqualTo(8)
    }

    @Test fun `weights parse with either decimal mark and reject typos`() {
        assertThat(parseWeight("72,46")).isEqualTo(72.5)
        assertThat(parseWeight(" 80 ")).isEqualTo(80.0)
        assertThat(parseWeight("7.2")).isNull()
        assertThat(parseWeight("")).isNull()
        val lb = BodyUnits(weight = WeightUnit.LB)
        assertThat(parseWeight("168.4", lb)).isEqualTo(76.38)
        assertThat(parseWeight("40", lb)).isNull() // 18 kg
        val inches = BodyUnits(length = LengthUnit.IN)
        assertThat(parseMeasure("34", Measure.WAIST, inches)).isEqualTo(86.36)
        assertThat(parseMeasure("18", Measure.BODY_FAT, inches)).isEqualTo(18.0) // % is never converted
        assertThat(parseMeasure("90", Measure.WAIST, inches)).isNull() // 229 cm: cm typed by mistake
    }

    @Test fun `axis ticks are round and cover the data`() {
        val ticks = ticksFor(listOf(ChartPoint(d0, 76.3), ChartPoint(d0, 78.9)), null)
        assertThat(ticks.first()).isAtMost(76.3)
        assertThat(ticks.last()).isAtLeast(78.9)
        assertThat(ticks.size).isIn(3..6)
        assertThat(ticksFor(emptyList(), 1.0..5.0)).containsExactly(1.0, 2.0, 3.0, 4.0, 5.0).inOrder()
    }
}
