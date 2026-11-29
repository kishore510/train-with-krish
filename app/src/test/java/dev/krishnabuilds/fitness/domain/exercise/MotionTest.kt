package dev.krishnabuilds.fitness.domain.exercise

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.hypot

class MotionTest {

    private fun len(a: Pt, b: Pt) = hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).toFloat()

    @Test fun `bones keep their length through every motion`() {
        for (m in Motion.entries) for (step in 0..10) {
            val s = Figure.place(m, step / 10f)
            val k = Figure.scale(m) // a figure shrunk to fit keeps its proportions
            assertThat(len(s.hip, s.neck)).isWithin(0.01f).of(Figure.TORSO * k)
            assertThat(len(s.hip, s.nearKnee)).isWithin(0.01f).of(Figure.THIGH * k)
            assertThat(len(s.nearKnee, s.nearFoot)).isWithin(0.01f).of(Figure.SHIN * k)
            assertThat(len(s.farKnee, s.farFoot)).isWithin(0.01f).of(Figure.SHIN * k)
            assertThat(len(s.neck, s.nearElbow)).isWithin(0.01f).of(Figure.UPPER_ARM * k)
            assertThat(len(s.farElbow, s.farHand)).isWithin(0.01f).of(Figure.FOREARM * k)
        }
    }

    @Test fun `figures are only shrunk, and never below half size`() {
        for (m in Motion.entries) assertThat(Figure.scale(m)).isIn(com.google.common.collect.Range.closed(0.5f, 1f))
    }

    @Test fun `the eye shows which way the face points`() {
        // Face down (cobra starts propped on the forearms) looks at the floor; on the back, at the ceiling.
        assertThat(Figure.facing(Motion.SUPERMAN, 0f).y).isGreaterThan(0.9f)
        assertThat(Figure.facing(Motion.BREATHE, 0f).y).isLessThan(-0.9f)
        assertThat(Figure.facing(Motion.MOUNTAIN_REACH, 0f).x).isGreaterThan(0.9f)
    }

    @Test fun `floor work is drawn on a mat and standing work isn't`() {
        for (m in listOf(Motion.CHILD_POSE, Motion.BRIDGE, Motion.COBRA, Motion.EASY_SEAT, Motion.CAT_COW)) assertThat(Figure.onMat(m)).isTrue()
        for (m in listOf(Motion.SQUAT, Motion.TREE, Motion.WARRIOR_TWO, Motion.PULLUP)) assertThat(Figure.onMat(m)).isFalse()
    }

    @Test fun `yoga poses rest on the floor where the body does`() {
        fun floorY(m: Motion, t: Float) = Figure.place(m, t)
        val down = floorY(Motion.DOWN_DOG, 1f)
        assertThat(down.nearHand.y).isWithin(0.5f).of(down.nearFoot.y) // hands and feet both down
        val bridge = floorY(Motion.BRIDGE, 1f)
        // Head and feet down (a foot is drawn half a stroke above its point), hips up.
        assertThat(bridge.head.y + Figure.HEAD_R).isWithin(0.01f).of(Figure.FLOOR)
        assertThat(bridge.nearFoot.y).isWithin(3.5f).of(Figure.FLOOR)
        assertThat(bridge.hip.y).isLessThan(bridge.nearFoot.y - 10f)
        val warrior = floorY(Motion.WARRIOR_ONE, 1f)
        assertThat(warrior.nearFoot.y).isWithin(0.5f).of(warrior.farFoot.y) // both feet on the floor
    }

    @Test fun `every figure stays inside its box and on the floor or the bar`() {
        for (m in Motion.entries) for (step in 0..10) {
            val s = Figure.place(m, step / 10f)
            val pts = s.points
            assertThat(pts.minOf { it.x }).isAtLeast(-1f)
            assertThat(pts.maxOf { it.x }).isAtMost(Figure.SIZE + 1f)
            assertThat(s.head.y - Figure.HEAD_R).isAtLeast(-12f)
            when (m.anchor) {
                // The head shrinks with a figure that's scaled to fit.
                Anchor.GROUND -> assertThat(maxOf(pts.maxOf { it.y }, s.head.y + Figure.HEAD_R * Figure.scale(m))).isWithin(0.01f).of(Figure.FLOOR)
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
