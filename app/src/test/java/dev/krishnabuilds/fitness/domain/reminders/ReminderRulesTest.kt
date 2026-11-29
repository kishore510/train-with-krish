package dev.krishnabuilds.fitness.domain.reminders

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class ReminderRulesTest {
    private val monday = LocalDate.of(2026, 11, 30)
    private fun at(day: LocalDate, h: Int, m: Int = 0) = day.atTime(h, m)
    private val noQuiet = QuietHours(enabled = false)
    private val water = ReminderConfig.default(ReminderType.WATER).copy(enabled = true, atMinute = 9 * 60, untilMinute = 12 * 60, everyMinutes = 90)

    @Test fun `quiet hours across midnight`() {
        val q = QuietHours(true, LocalTime.of(22, 0), LocalTime.of(7, 0))
        assertThat(q.contains(LocalTime.of(23, 30))).isTrue()
        assertThat(q.contains(LocalTime.of(2, 0))).isTrue()
        assertThat(q.contains(LocalTime.of(6, 59))).isTrue()
        assertThat(q.contains(LocalTime.of(7, 0))).isFalse()
        assertThat(q.contains(LocalTime.of(21, 59))).isFalse()
        assertThat(q.contains(LocalTime.of(22, 0))).isTrue()
    }

    @Test fun `quiet hours within a day, off, and empty`() {
        val q = QuietHours(true, LocalTime.of(13, 0), LocalTime.of(14, 0))
        assertThat(q.contains(LocalTime.of(13, 30))).isTrue()
        assertThat(q.contains(LocalTime.of(14, 0))).isFalse()
        assertThat(q.copy(enabled = false).contains(LocalTime.of(13, 30))).isFalse()
        assertThat(QuietHours(true, LocalTime.NOON, LocalTime.NOON).contains(LocalTime.NOON)).isFalse()
    }

    @Test fun `water slots run from start to end at the interval`() {
        assertThat(ReminderTimes.waterSlots(water)).containsExactly(LocalTime.of(9, 0), LocalTime.of(10, 30), LocalTime.of(12, 0)).inOrder()
    }

    @Test fun `next water nudge is the next slot today`() {
        val next = ReminderTimes.next(at(monday, 10, 0), water, noQuiet) { ReminderTimes.waterSlots(water) }
        assertThat(next).isEqualTo(at(monday, 10, 30))
    }

    @Test fun `a slot exactly now is not next, so a fired alarm never repeats itself`() {
        val next = ReminderTimes.next(at(monday, 10, 30), water, noQuiet) { ReminderTimes.waterSlots(water) }
        assertThat(next).isEqualTo(at(monday, 12, 0))
    }

    @Test fun `after the last slot it moves to tomorrow`() {
        val next = ReminderTimes.next(at(monday, 12, 0), water, noQuiet) { ReminderTimes.waterSlots(water) }
        assertThat(next).isEqualTo(at(monday.plusDays(1), 9, 0))
    }

    @Test fun `slots inside quiet hours are skipped`() {
        val q = QuietHours(true, LocalTime.of(10, 0), LocalTime.of(11, 0))
        val next = ReminderTimes.next(at(monday, 9, 30), water, q) { ReminderTimes.waterSlots(water) }
        assertThat(next).isEqualTo(at(monday, 12, 0))
    }

    @Test fun `days switched off are skipped`() {
        val weekdaysOnly = water.copy(days = WeekDays.toggle(WeekDays.toggle(WeekDays.ALL, DayOfWeek.SATURDAY), DayOfWeek.SUNDAY))
        val friday = monday.plusDays(4)
        val next = ReminderTimes.next(at(friday, 13, 0), weekdaysOnly, noQuiet) { ReminderTimes.waterSlots(weekdaysOnly) }
        assertThat(next).isEqualTo(at(friday.plusDays(3), 9, 0))
    }

    @Test fun `off, no days, or no slots means nothing to schedule`() {
        assertThat(ReminderTimes.next(at(monday, 8), water.copy(enabled = false), noQuiet) { ReminderTimes.waterSlots(water) }).isNull()
        assertThat(ReminderTimes.next(at(monday, 8), water.copy(days = 0), noQuiet) { ReminderTimes.waterSlots(water) }).isNull()
        assertThat(ReminderTimes.next(at(monday, 8), water, noQuiet) { emptyList() }).isNull()
    }

    @Test fun `meal reminders come lead minutes early and never cross midnight`() {
        val slots = ReminderTimes.mealSlots(listOf(LocalTime.of(8, 0), LocalTime.of(13, 0), LocalTime.of(0, 5)), 10)
        assertThat(slots).containsExactly(LocalTime.of(7, 50), LocalTime.of(12, 50), LocalTime.of(0, 0)).inOrder()
    }

    @Test fun `per-day slots, like training days only`() {
        val workout = ReminderConfig.default(ReminderType.WORKOUT).copy(enabled = true)
        val wednesday = monday.plusDays(2)
        val next = ReminderTimes.next(at(monday, 7), workout, noQuiet) { d -> if (d == wednesday) listOf(workout.at) else emptyList() }
        assertThat(next).isEqualTo(at(wednesday, 18, 0))
    }

    @Test fun `water skips when the target is met or a drink was logged recently`() {
        val now = Instant.parse("2026-11-30T10:00:00Z")
        assertThat(SkipRules.water(now, null, 2_500, 2_500)).isEqualTo("target met")
        assertThat(SkipRules.water(now, now.minusSeconds(44 * 60), 500, 2_500)).isEqualTo("logged recently")
        assertThat(SkipRules.water(now, now.minusSeconds(45 * 60), 500, 2_500)).isNull()
        assertThat(SkipRules.water(now, null, 0, 2_500)).isNull()
    }

    @Test fun `meal, workout and journal skipping`() {
        assertThat(SkipRules.meal(eaten = true)).isNotNull()
        assertThat(SkipRules.meal(eaten = false)).isNull()
        assertThat(SkipRules.workout(hasSession = false, completed = false)).isEqualTo("rest day")
        assertThat(SkipRules.workout(hasSession = true, completed = true)).isEqualTo("already done")
        assertThat(SkipRules.workout(hasSession = true, completed = false)).isNull()
        assertThat(SkipRules.journal(loggedToday = true)).isNotNull()
        assertThat(SkipRules.journal(loggedToday = false)).isNull()
    }

    @Test fun `week day bits`() {
        assertThat(WeekDays.has(WeekDays.ALL, DayOfWeek.SUNDAY)).isTrue()
        val noMonday = WeekDays.toggle(WeekDays.ALL, DayOfWeek.MONDAY)
        assertThat(WeekDays.has(noMonday, DayOfWeek.MONDAY)).isFalse()
        assertThat(WeekDays.has(noMonday, DayOfWeek.TUESDAY)).isTrue()
        assertThat(WeekDays.toggle(noMonday, DayOfWeek.MONDAY)).isEqualTo(WeekDays.ALL)
    }

    @Test fun `defaults are off, except the Sunday review at 19_00`() {
        ReminderType.entries.filter { it != ReminderType.WEEKLY_REVIEW }.forEach { assertThat(ReminderConfig.default(it).enabled).isFalse() }
        val weekly = ReminderConfig.default(ReminderType.WEEKLY_REVIEW)
        assertThat(weekly.enabled).isTrue()
        assertThat(weekly.at).isEqualTo(LocalTime.of(19, 0))
        assertThat(DayOfWeek.entries.filter { WeekDays.has(weekly.days, it) }).containsExactly(DayOfWeek.SUNDAY)
        // Monday 08:00 → the coming Sunday at 19:00.
        val next = ReminderTimes.next(LocalDateTime.of(monday, LocalTime.of(8, 0)), weekly, QuietHours()) { listOf(weekly.at) }
        assertThat(next).isEqualTo(monday.plusDays(6).atTime(19, 0))
    }

    @Test fun `weekly review skips a brand-new profile and a week already reviewed`() {
        assertThat(SkipRules.weeklyReview(profileHasWeek = false, alreadyDecided = false)).isNotNull()
        assertThat(SkipRules.weeklyReview(profileHasWeek = true, alreadyDecided = true)).isNotNull()
        assertThat(SkipRules.weeklyReview(profileHasWeek = true, alreadyDecided = false)).isNull()
    }

    @Test fun `quiet hours do not swallow a whole lookahead`() {
        // Everything in quiet hours: the search gives up rather than loop.
        val q = QuietHours(true, LocalTime.of(0, 0), LocalTime.of(23, 59))
        val next = ReminderTimes.next(LocalDateTime.of(monday, LocalTime.of(8, 0)), water, q) { ReminderTimes.waterSlots(water) }
        assertThat(next).isNull()
    }
}
