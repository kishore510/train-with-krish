package dev.krishnabuilds.fitness.domain.workout

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.exercise.Exercise
import dev.krishnabuilds.fitness.domain.exercise.ExerciseKind
import dev.krishnabuilds.fitness.domain.plan.ExerciseItem
import dev.krishnabuilds.fitness.domain.plan.WorkoutSession
import org.junit.Test

class AnnouncerTest {
    private val squat = Exercise("goblet_squat", "Goblet squat", ExerciseKind.MAIN, listOf("quads"), difficulty = 1, cue = "Chest up, sit between the heels.")
    private val item = ExerciseItem("goblet_squat", 3, reps = "8-12", restSec = 90)

    @Test fun `a move's first set names it, gives the dose and the cue`() {
        val line = Announcer.step(Step(ExerciseKind.MAIN, 0, 0, item), squat)
        assertThat(line).isEqualTo("Goblet squat. 3 sets. 8 to 12 reps. Chest up, sit between the heels.")
    }

    @Test fun `later sets only say which set`() {
        assertThat(Announcer.step(Step(ExerciseKind.MAIN, 0, 1, item), squat)).isEqualTo("Set 2 of 3. 8 to 12 reps.")
    }

    @Test fun `holds, per-side reps and rests read naturally`() {
        assertThat(Announcer.dose(ExerciseItem("plank", 1, durationSec = 45))).isEqualTo("Hold for 45 seconds")
        assertThat(Announcer.dose(ExerciseItem("plank", 1, durationSec = 90))).isEqualTo("Hold for 1 minute 30 seconds")
        assertThat(Announcer.dose(ExerciseItem("lunge", 2, reps = "10/side"))).isEqualTo("10 reps each side")
        assertThat(Announcer.rest(90, Step(ExerciseKind.MAIN, 0, 1, item), squat)).isEqualTo("Rest 1 minute 30 seconds. Then set 2.")
        assertThat(Announcer.rest(60, Step(ExerciseKind.MAIN, 1, 0, item), squat)).isEqualTo("Rest 1 minute. Next: Goblet squat.")
    }

    @Test fun `countdowns speak only at the moments that matter`() {
        val spoken = (60 downTo 1).mapNotNull { left -> Announcer.tick(left, 60)?.let { left to it } }
        assertThat(spoken).containsExactly(30 to "Halfway", 10 to "10 seconds", 3 to "3", 2 to "2", 1 to "1").inOrder()
        assertThat((15 downTo 1).mapNotNull { Announcer.tick(it, 15) }).containsExactly("3", "2", "1").inOrder()
    }

    @Test fun `time left counts what isn't done yet`() {
        val session = WorkoutSession("2026-11-30", "Legs", 30, warmup = emptyList(), main = listOf(item), cooldown = emptyList())
        val steps = SessionFlow.steps(session)
        val all = SessionTiming.remainingSeconds(steps, emptySet())
        // 3 sets × 36 s work, rest after the first two, one transition.
        assertThat(all).isEqualTo(3 * 36 + 2 * 90 + SessionTiming.TRANSITION_SEC)
        assertThat(SessionTiming.remainingSeconds(steps, setOf(steps[0].key))).isEqualTo(2 * 36 + 90)
        assertThat(SessionTiming.remainingSeconds(steps, steps.map { it.key }.toSet())).isEqualTo(0)
    }
}
