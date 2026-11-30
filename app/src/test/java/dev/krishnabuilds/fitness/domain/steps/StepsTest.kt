package dev.krishnabuilds.fitness.domain.steps

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class StepsTest {
    private val today = LocalDate.of(2026, 11, 30)
    private fun week(vararg counts: Long) = counts.withIndex().associate { (i, n) -> today.minusDays(7L - i) to n }

    @Test fun `the week average leaves today out`() {
        val daily = week(6000, 8000, 7000, 9000, 5000, 6000, 8000) + (today to 1200L)
        val s = Steps.summary(today, daily)
        assertThat(s.today).isEqualTo(1200)
        assertThat(s.weekAverage).isEqualTo(7000)
    }

    @Test fun `the chart has the last seven days ending today, gaps as zero`() {
        val daily = mapOf(today to 1200L, today.minusDays(1) to 9000L, today.minusDays(9) to 5000L)
        val week = Steps.summary(today, daily).lastSevenDays
        assertThat(week.map { it.day }).isEqualTo((6L downTo 0L).map { today.minusDays(it) })
        assertThat(week.map { it.steps }).containsExactly(0L, 0L, 0L, 0L, 0L, 9000L, 1200L).inOrder()
    }

    @Test fun `days with no steps don't drag the average down`() {
        val s = Steps.summary(today, week(0, 0, 8000, 6000, 0, 7000, 9000))
        assertThat(s.weekAverage).isEqualTo(7500)
    }

    @Test fun `too few days with steps give no average`() {
        val s = Steps.summary(today, week(0, 0, 0, 0, 7000, 9000, 8000))
        assertThat(s.weekAverage).isNull()
        assertThat(s.today).isEqualTo(0)
    }

    @Test fun `an average only counts days inside the range`() {
        val from = LocalDate.of(2026, 11, 23)
        val daily = (0L..9L).associate { from.minusDays(1).plusDays(it) to 1000L * (it + 1) }
        val a = Steps.average(daily, from, from.plusDays(6))!!
        assertThat(a.days).isEqualTo(7)
        assertThat(a.perDay).isEqualTo(5000) // 2000..8000
    }
}
