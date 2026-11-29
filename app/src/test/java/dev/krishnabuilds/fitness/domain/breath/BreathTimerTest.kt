package dev.krishnabuilds.fitness.domain.breath

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BreathTimerTest {

    @Test fun `box breathing walks in, hold, out, hold`() {
        val p = BreathPattern.BOX
        assertThat(BreathTimer.at(p, 1, 0.5f).step.cue).isEqualTo("Breathe in")
        assertThat(BreathTimer.at(p, 1, 4.5f).step.cue).isEqualTo("Hold")
        assertThat(BreathTimer.at(p, 1, 8.5f).step.cue).isEqualTo("Breathe out")
        assertThat(BreathTimer.at(p, 1, 12.5f).step.cue).isEqualTo("Hold")
        assertThat(BreathTimer.at(p, 1, 16.5f).round).isEqualTo(2)
    }

    @Test fun `the count runs down in whole seconds`() {
        val p = BreathPattern.BOX
        assertThat(BreathTimer.at(p, 1, 0f).count).isEqualTo(4)
        assertThat(BreathTimer.at(p, 1, 0.2f).count).isEqualTo(4)
        assertThat(BreathTimer.at(p, 1, 3.5f).count).isEqualTo(1)
    }

    @Test fun `the circle grows on the way in, holds, and shrinks on the way out`() {
        val p = BreathPattern.BOX
        assertThat(BreathTimer.at(p, 1, 0f).size).isWithin(0.01f).of(0f)
        assertThat(BreathTimer.at(p, 1, 2f).size).isWithin(0.01f).of(0.5f)
        assertThat(BreathTimer.at(p, 1, 6f).size).isWithin(0.01f).of(1f)
        assertThat(BreathTimer.at(p, 1, 14f).size).isWithin(0.01f).of(0f)
    }

    @Test fun `a session is whole breaths and then finishes`() {
        for (p in BreathPattern.entries) for (m in BreathPattern.MINUTES) {
            val total = p.totalSeconds(m)
            assertThat(total).isAtMost(m * 60f)
            assertThat(total + p.roundSeconds).isGreaterThan(m * 60f)
            assertThat(BreathTimer.at(p, m, total - 0.01f).finished).isFalse()
            assertThat(BreathTimer.at(p, m, total).finished).isTrue()
        }
    }

    @Test fun `the sigh sips in on top of a breath`() {
        val p = BreathPattern.SIGH
        assertThat(BreathTimer.at(p, 1, 1.99f).size).isWithin(0.02f).of(0.8f)
        assertThat(BreathTimer.at(p, 1, 2.5f).step.cue).isEqualTo("Sip in more")
        assertThat(BreathTimer.at(p, 1, 3f).size).isWithin(0.02f).of(1f)
    }

    @Test fun `only 4-7-8 has a caution, and every hold is gentle`() {
        assertThat(BreathPattern.entries.filter { it.caution != null }).containsExactly(BreathPattern.RELAX_478)
        for (p in BreathPattern.entries) for (s in p.steps) if (s.isHold) assertThat(s.seconds).isAtMost(7f)
    }
}
