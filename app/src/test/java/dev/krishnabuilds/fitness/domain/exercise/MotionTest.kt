package dev.krishnabuilds.fitness.domain.exercise

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.hypot

class MotionTest {

    private fun len(a: Pt, b: Pt) = hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).toFloat()

    @Test fun `bones keep their length through every motion`() {
        for (m in Motion.entries) for (step in 0..10) {
            val s = Figure.place(m, step / 10f)
            assertThat(len(s.hip, s.neck)).isWithin(0.01f).of(Figure.TORSO)
            assertThat(len(s.hip, s.nearKnee)).isWithin(0.01f).of(Figure.THIGH)
            assertThat(len(s.nearKnee, s.nearFoot)).isWithin(0.01f).of(Figure.SHIN)
            assertThat(len(s.farKnee, s.farFoot)).isWithin(0.01f).of(Figure.SHIN)
            assertThat(len(s.neck, s.nearElbow)).isWithin(0.01f).of(Figure.UPPER_ARM)
            assertThat(len(s.farElbow, s.farHand)).isWithin(0.01f).of(Figure.FOREARM)
        }
    }

    @Test fun `every figure stays inside its box and on the floor or the bar`() {
        for (m in Motion.entries) for (step in 0..10) {
            val s = Figure.place(m, step / 10f)
            val pts = s.points
            assertThat(pts.minOf { it.x }).isAtLeast(-1f)
            assertThat(pts.maxOf { it.x }).isAtMost(Figure.SIZE + 1f)
            assertThat(s.head.y - Figure.HEAD_R).isAtLeast(-12f)
            when (m.anchor) {
                Anchor.GROUND -> assertThat(maxOf(pts.maxOf { it.y }, s.head.y + Figure.HEAD_R)).isWithin(0.01f).of(Figure.FLOOR)
                Anchor.HANDS -> {
                    assertThat(minOf(s.nearHand.y, s.farHand.y)).isWithin(0.01f).of(Figure.BAR)
                    assertThat(pts.maxOf { it.y }).isAtMost(Figure.SIZE)
                }
            }
        }
    }

    @Test fun `a pinned foot stays put`() {
        val start = Figure.place(Motion.SQUAT, 0f).nearFoot
        val end = Figure.place(Motion.SQUAT, 1f).nearFoot
        assertThat(end.x).isWithin(0.01f).of(start.x)
        assertThat(end.y).isWithin(0.01f).of(start.y)
    }

    @Test fun `every motion moves something`() {
        for (m in Motion.entries) assertThat(m.start.angles).isNotEqualTo(m.end.angles)
        assertThat(Figure.moving(Motion.CURL)).containsExactly(6, 8)
    }
}
