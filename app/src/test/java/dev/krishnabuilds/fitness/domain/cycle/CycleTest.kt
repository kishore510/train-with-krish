package dev.krishnabuilds.fitness.domain.cycle

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class CycleTest {
    private val d0 = LocalDate.of(2026, 8, 3)

    /** A period of [len] days from [start] (medium flow), plus optional extra days. */
    private fun period(start: LocalDate, len: Int = 5, flow: Flow = Flow.MEDIUM) = (0 until len).map { CycleDay(start.plusDays(it.toLong()), flow) }

    /** Periods starting at [starts] offsets from d0. */
    private fun cycles(vararg starts: Long) = starts.flatMap { period(d0.plusDays(it)) }

    @Test fun `periods join days with a one-day gap, and spotting never starts one`() {
        val days = listOf(
            CycleDay(d0, Flow.HEAVY), CycleDay(d0.plusDays(1), Flow.HEAVY), CycleDay(d0.plusDays(3), Flow.LIGHT),
            CycleDay(d0.plusDays(14), Flow.SPOTTING),
            CycleDay(d0.plusDays(29), Flow.MEDIUM),
        )
        val p = Cycles.periods(days)
        assertThat(p).hasSize(2)
        assertThat(p[0].days).isEqualTo(4)
        assertThat(p[0].heavyDays).isEqualTo(2)
        assertThat(p[1].start).isEqualTo(d0.plusDays(29))
    }

    @Test fun `with under two cycles, 28 days is assumed`() {
        val s = Cycles.status(cycles(0), d0.plusDays(10))
        assertThat(s.avgCycle).isEqualTo(28)
        assertThat(s.fromData).isFalse()
        assertThat(s.cycleDay).isEqualTo(11)
        assertThat(s.nextStart).isEqualTo(d0.plusDays(28))
    }

    @Test fun `average of recent plausible cycles predicts the next start`() {
        // 30, 29, 31 days, plus a 70-day gap (a missed log) that is ignored.
        val s = Cycles.status(cycles(0, 30, 59, 90, 160), d0.plusDays(165))
        assertThat(s.cycleLengths).containsExactly(30, 29, 31, 70).inOrder()
        assertThat(s.avgCycle).isEqualTo(30)
        assertThat(s.fromData).isTrue()
        assertThat(s.nextStart).isEqualTo(d0.plusDays(190))
        assertThat(s.cycleDay).isEqualTo(6)
    }

    @Test fun `phases follow the cycle day`() {
        assertThat(Cycles.phaseOf(2, 28, 5, onPeriod = true)).isEqualTo(Phase.PERIOD)
        assertThat(Cycles.phaseOf(8, 28, 5, onPeriod = false)).isEqualTo(Phase.FOLLICULAR)
        assertThat(Cycles.phaseOf(14, 28, 5, onPeriod = false)).isEqualTo(Phase.MID)
        assertThat(Cycles.phaseOf(20, 28, 5, onPeriod = false)).isEqualTo(Phase.LUTEAL)
        assertThat(Cycles.phaseOf(25, 28, 5, onPeriod = false)).isEqualTo(Phase.LATE_LUTEAL)
        // A longer cycle moves mid-cycle later.
        assertThat(Cycles.phaseOf(14, 35, 5, onPeriod = false)).isEqualTo(Phase.FOLLICULAR)
    }

    @Test fun `late counts days past the estimate`() {
        val s = Cycles.status(cycles(0, 28), d0.plusDays(28 + 28 + 9))
        assertThat(s.daysLate).isEqualTo(9)
        assertThat(CycleNotes.of(s, null).map { it.id }).contains("late")
    }

    @Test fun `water retention is likely in the five days before a period and its first two days`() {
        val s = Cycles.status(cycles(0, 28), d0.plusDays(40))
        // Logged start on day 28; predicted next on day 56.
        assertThat(Cycles.waterRetentionLikely(d0.plusDays(24), s)).isTrue()
        assertThat(Cycles.waterRetentionLikely(d0.plusDays(29), s)).isTrue()
        assertThat(Cycles.waterRetentionLikely(d0.plusDays(30), s)).isFalse()
        assertThat(Cycles.waterRetentionLikely(d0.plusDays(15), s)).isFalse()
        assertThat(Cycles.waterRetentionLikely(d0.plusDays(52), s)).isTrue()
    }

    @Test fun `GP notes for irregular cycles and long or heavy periods`() {
        val irregular = Cycles.status(cycles(0, 40, 58), d0.plusDays(60))
        assertThat(CycleNotes.of(irregular, null).filter { it.check }.map { it.id }).containsExactly("cycle_irregular")
        val regular = Cycles.status(cycles(0, 28, 57), d0.plusDays(60))
        assertThat(CycleNotes.of(regular, null).filter { it.check }).isEmpty()
        val heavy = Cycles.status(period(d0, 4, Flow.HEAVY), d0.plusDays(6))
        assertThat(CycleNotes.of(heavy, null).filter { it.check }.map { it.id }).containsExactly("period_heavy")
        val long = Cycles.status(period(d0, 9), d0.plusDays(10))
        assertThat(CycleNotes.of(long, null).first { it.id == "period_heavy" }.body).contains("lasted 9 days")
    }

    @Test fun `rough days and the notes they bring`() {
        val day = CycleDay(d0.plusDays(1), Flow.HEAVY, setOf(Symptom.CRAMPS))
        assertThat(Cycles.roughDay(day)).isTrue()
        assertThat(Cycles.roughDay(CycleDay(d0, Flow.MEDIUM, setOf(Symptom.CRAMPS)))).isFalse()
        assertThat(Cycles.roughDay(CycleDay(d0, Flow.NONE, setOf(Symptom.HEADACHE, Symptom.BLOATING, Symptom.POOR_SLEEP)))).isTrue()
        val s = Cycles.status(period(d0, 5), d0.plusDays(1))
        assertThat(s.phase).isEqualTo(Phase.PERIOD)
        assertThat(CycleNotes.of(s, day).map { it.id }).containsAtLeast("iron", "rough_day")
    }
}
