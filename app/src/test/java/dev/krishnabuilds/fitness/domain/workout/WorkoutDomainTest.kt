package dev.krishnabuilds.fitness.domain.workout

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.exercise.ExerciseKind
import dev.krishnabuilds.fitness.domain.plan.ExerciseItem
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures
import dev.krishnabuilds.fitness.domain.plan.Validated
import dev.krishnabuilds.fitness.domain.plan.WorkoutPlanValidator
import org.junit.Test
import java.time.LocalDate

class WorkoutDomainTest {

    private val long = PlanFixtures.session("2026-11-30").copy(
        estimatedMinutes = 45,
        main = listOf(
            ExerciseItem("goblet_squat", 4, reps = "8-12", restSec = 90),
            ExerciseItem("pushup", 4, reps = "10", restSec = 90),
            ExerciseItem("glute_bridge", 4, reps = "12", restSec = 75),
        ),
    )

    @Test fun `timing counts work, rest between sets and transitions`() {
        assertThat(SessionTiming.repsUpper("8-12")).isEqualTo(12)
        assertThat(SessionTiming.repsLower("8-12")).isEqualTo(8)
        assertThat(SessionTiming.repsUpper("10/side")).isEqualTo(10)
        // 3 sets × 10 reps × 3 s + 2 rests × 60 s + 20 s
        assertThat(SessionTiming.itemSeconds(ExerciseItem("x", 3, reps = "10", restSec = 60))).isEqualTo(90 + 120 + 20)
        // per side doubles the work
        assertThat(SessionTiming.setSeconds(ExerciseItem("x", 1, reps = "10/side"))).isEqualTo(60)
        assertThat(SessionTiming.setSeconds(ExerciseItem("x", 1, durationSec = 40))).isEqualTo(40)
    }

    @Test fun `compressing fits the time, keeps warm-up and cool-down, and stays valid`() {
        for (minutes in SessionCompressor.CHOICES) {
            val short = SessionCompressor.fit(long, minutes)
            assertThat(SessionTiming.minutes(short)).isAtMost(minutes)
            assertThat(short.warmup).hasSize(2)
            assertThat(short.cooldown).hasSize(2)
            assertThat(short.main).isNotEmpty()
            assertThat(short.main.map { it.exerciseId }).isEqualTo(long.main.map { it.exerciseId }.take(short.main.size))
            assertThat(WorkoutPlanValidator.validateSession(short, PlanFixtures.workoutRules)).isInstanceOf(Validated.Valid::class.java)
        }
    }

    @Test fun `compressing a short session changes little`() {
        val short = SessionCompressor.fit(PlanFixtures.session("2026-11-30"), 30)
        assertThat(short.main).isEqualTo(PlanFixtures.session("2026-11-30").main)
    }

    @Test fun `the flow walks every set in order with rest between`() {
        val steps = SessionFlow.steps(long)
        assertThat(steps).hasSize(2 + 12 + 2)
        assertThat(steps.first().block).isEqualTo(ExerciseKind.WARMUP)
        assertThat(steps.last().block).isEqualTo(ExerciseKind.COOLDOWN)
        val firstMain = steps.indexOfFirst { it.block == ExerciseKind.MAIN }
        assertThat(SessionFlow.restAfter(steps, firstMain)).isEqualTo(90)
        assertThat(SessionFlow.restAfter(steps, steps.lastIndex)).isEqualTo(0)
        assertThat(SessionFlow.resumeIndex(steps, steps.take(5).map { it.key }.toSet())).isEqualTo(5)
        assertThat(SessionFlow.resumeIndex(steps, steps.map { it.key }.toSet())).isEqualTo(steps.size)
    }

    @Test fun `training days are spread out`() {
        val start = LocalDate.parse("2026-11-30")
        assertThat(TrainingDays.dates(start, 3)).containsExactly(start, start.plusDays(2), start.plusDays(4)).inOrder()
        (1..7).forEach { assertThat(TrainingDays.offsets(it)).hasSize(it) }
    }

    @Test fun `progress lines come from the latest day of each move`() {
        val d1 = LocalDate.parse("2026-11-20")
        val d2 = LocalDate.parse("2026-11-24")
        val logs = listOf(
            LoggedSet("goblet_squat", d1, 10, null, 10.0, 7),
            LoggedSet("goblet_squat", d2, 12, null, 12.0, 7),
            LoggedSet("goblet_squat", d2, 10, null, 14.0, 8),
            LoggedSet("glute_bridge", d1, 15, null, null, null),
            LoggedSet("not_a_move", d2, 15, null, null, null),
        )
        val lines = Progress.summary(logs, PlanFixtures.library)
        assertThat(lines).containsExactly(
            "goblet_squat on 2026-11-24: 2 sets, best 10 reps at 14 kg, hardest RPE 8",
            "glute_bridge on 2026-11-20: 1 set, best 15 reps",
        ).inOrder()
        assertThat(Progress.lastWeight(logs, "goblet_squat")).isEqualTo(14.0)
        assertThat(Progress.lastWeight(logs, "glute_bridge")).isNull()
    }
}
