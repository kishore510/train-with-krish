package dev.krishnabuilds.fitness.domain.yoga

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.profile.BodyArea
import org.junit.Test

class YogaTest {

    @Test fun `every pose in a session and every fallback exists`() {
        val ids = Yoga.POSES.map { it.id }
        assertThat(ids.toSet()).hasSize(ids.size)
        Yoga.SESSIONS.forEach { s -> s.poses.forEach { assertThat(Yoga.pose(it)).isNotNull() } }
        Yoga.POSES.forEach { p -> p.instead?.let { assertThat(Yoga.pose(it)).isNotNull() } }
    }

    @Test fun `every pose explains itself in a line or two`() {
        Yoga.POSES.forEach { p ->
            assertThat(p.cue.length).isIn(20..140)
            assertThat(p.benefit.length).isIn(15..90)
            assertThat(p.holdSec).isIn(15..120)
        }
    }

    @Test fun `protected areas are never loaded, whatever is protected`() {
        val areas = BodyArea.entries
        // Every single area, every pair, and all of them at once.
        val sets = areas.map { setOf(it) } + areas.flatMap { a -> areas.map { b -> setOf(a, b) } } + listOf(areas.toSet())
        for (protect in sets) for (s in Yoga.SESSIONS) {
            val steps = Yoga.steps(s, protect)
            steps.forEach { assertThat(it.pose.stresses intersect protect).isEmpty() }
        }
    }

    @Test fun `even with everything protected, each session still has something to do`() {
        for (s in Yoga.SESSIONS) assertThat(Yoga.steps(s, BodyArea.entries.toSet()).size).isAtLeast(3)
    }

    @Test fun `one-sided poses are done on both sides`() {
        val steps = Yoga.steps(Yoga.session("morning")!!)
        val tree = steps.filter { it.pose.id == "tree" }
        assertThat(tree.map { it.side }).containsExactly("Right", "Left").inOrder()
        assertThat(steps.first { it.side == null }.title).doesNotContain("side")
    }

    @Test fun `sessions run about 5 to 20 minutes`() {
        for (s in Yoga.SESSIONS) assertThat(Yoga.minutes(Yoga.steps(s))).isIn(5..20)
    }

    @Test fun `a swap that repeats the pose before it is merged`() {
        // With knees protected, chair and warriors all become mountain: no mountain four times in a row.
        val steps = Yoga.steps(Yoga.session("morning")!!, setOf(BodyArea.KNEE))
        steps.zipWithNext().forEach { (a, b) -> assertThat(a.pose.id == b.pose.id && a.side == null).isFalse() }
    }
}
