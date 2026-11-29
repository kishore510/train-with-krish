package dev.krishnabuilds.fitness.domain.checkin

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.profile.Goal
import org.junit.Test
import java.time.LocalDate

class WeekStatsTest {
    private val monday = LocalDate.of(2026, 11, 23)
    private val sunday = monday.plusDays(6)

    @Test fun `protein days count planned days up to today that reached 90 percent`() {
        val planned = (0L..6L).map { monday.plusDays(it) }.toSet()
        val eaten = mapOf(monday to 120.0, monday.plusDays(1) to 108.0, monday.plusDays(2) to 107.9, monday.plusDays(5) to 200.0)
        // Thursday is "today": Friday on doesn't count yet.
        assertThat(WeekStats.proteinDays(planned, eaten, 120, monday.plusDays(3))).isEqualTo(2 to 4)
        assertThat(WeekStats.proteinDays(planned, eaten, 120, sunday)).isEqualTo(3 to 7)
    }

    private fun set(id: String, day: LocalDate, reps: Int?, kg: Double?, main: Boolean = true) = SetRecord(id, day, reps, kg, main)

    @Test fun `volume and sets count main-block sets in range only`() {
        val sets = listOf(
            set("squat", monday, 10, 40.0),
            set("squat", monday, 8, 45.0),
            set("plank", monday, null, null),
            set("wu_swings", monday, 10, 8.0, main = false),
            set("squat", monday.minusDays(3), 10, 40.0),
        )
        assertThat(WeekStats.volumeKg(sets, monday, sunday)).isEqualTo(760.0)
        assertThat(WeekStats.setsDone(sets, monday, sunday)).isEqualTo(3)
        assertThat(WeekStats.volumeKg(sets, monday.minusDays(7), monday.minusDays(1))).isEqualTo(400.0)
    }

    @Test fun `a personal best beats every earlier set of that move, and a first try is not one`() {
        val sets = listOf(
            set("squat", monday.minusDays(40), 5, 50.0),
            set("squat", monday.minusDays(3), 8, 45.0),
            set("squat", monday.plusDays(2), 5, 52.5),
            set("row", monday.minusDays(10), 10, 20.0),
            set("row", monday.plusDays(1), 10, 20.0),
            set("press", monday.plusDays(1), 10, 15.0),
            set("deadlift", sunday.plusDays(1), 5, 100.0),
        )
        assertThat(WeekStats.personalBests(sets, monday, sunday)).containsExactly("squat")
    }

    @Test fun `waist change needs a recent reading and one 10 to 35 days before it`() {
        val r = listOf(sunday.minusDays(1) to 88.4, sunday.minusDays(15) to 90.0, sunday.minusDays(60) to 95.0)
        assertThat(WeekStats.waistChange(r, sunday)).isEqualTo(-1.6 to 14L)
        // Latest is too old.
        assertThat(WeekStats.waistChange(listOf(sunday.minusDays(20) to 88.0, sunday.minusDays(40) to 90.0), sunday)).isNull()
        // Only readings a few days apart.
        assertThat(WeekStats.waistChange(listOf(sunday to 88.0, sunday.minusDays(4) to 89.0), sunday)).isNull()
        // Readings after the week's end are ignored.
        assertThat(WeekStats.waistChange(r + (sunday.plusDays(2) to 80.0), sunday)).isEqualTo(-1.6 to 14L)
    }
}

class WeekFocusTest {
    private val base = CheckInFacts(
        weekStart = "2026-11-23", goal = Goal.LOSE_FAT, weightKg = 76.0, weighIns = 8, days = 7,
        workoutsDone = 4, workoutsDue = 4, kcalOnTargetDays = 6, planDays = 7, waterDaysMet = 6, avgSleepHours = 7.5,
        decision = Decision.ON_TRACK, kcalBefore = 1900, kcalAfter = 1900,
        proteinOnTargetDays = 6, proteinPlanDays = 7, proteinTargetG = 120,
    )

    @Test fun `a good week gets one keep-going item that names what went well`() {
        val f = WeekFocus.of(base.copy(personalBests = listOf("Goblet squat")), measurementsDue = false, waterRemindersOn = true)
        assertThat(f).hasSize(1)
        assertThat(f.single().title).isEqualTo("Keep it going")
        assertThat(f.single().text).contains("all 4 workouts")
        assertThat(f.single().text).contains("1 personal best")
    }

    @Test fun `at most three, weakest first, with buttons where the app can help`() {
        val bad = base.copy(workoutsDone = 2, proteinOnTargetDays = 2, kcalOnTargetDays = 3, weighIns = 1, avgSleepHours = 6.0, waterDaysMet = 2)
        val f = WeekFocus.of(bad, measurementsDue = true, waterRemindersOn = false)
        assertThat(f).hasSize(3)
        assertThat(f.map { it.area }).containsExactly(SuggestionArea.TRAINING, SuggestionArea.MEALS, SuggestionArea.MEALS).inOrder()
        assertThat(f[0].action).isEqualTo(FocusAction.WORKOUT)
        assertThat(f[0].text).contains("missed 2 of 4")
        assertThat(f[1].text).contains("120 g on 2 of 7")
    }

    @Test fun `water points to reminders only when they're off`() {
        val dry = base.copy(waterDaysMet = 2)
        assertThat(WeekFocus.of(dry, false, waterRemindersOn = false).single().action).isEqualTo(FocusAction.REMINDERS)
        assertThat(WeekFocus.of(dry, false, waterRemindersOn = true).single().action).isNull()
    }

    @Test fun `measurements due adds a measure item`() {
        assertThat(WeekFocus.of(base, measurementsDue = true, waterRemindersOn = true).single().action).isEqualTo(FocusAction.BODY)
    }

    @Test fun `notification line summarises the week`() {
        val line = WeekSummary.line(base.copy(kgPerWeek = -0.31, waistChangeCm = -1.0, personalBests = listOf("Row", "Squat")))
        assertThat(line).startsWith("4/4 workouts · protein 6/7 days · −0.31 kg a week · waist −1 cm · 2 personal bests.")
        assertThat(WeekSummary.line(base.copy(workoutsDue = 0, proteinPlanDays = 0))).startsWith("Your weekly review is ready.")
    }
}
