package dev.krishnabuilds.fitness.domain.plan

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures.session
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures.validWorkout
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures.workoutRules
import dev.krishnabuilds.fitness.domain.profile.BodyArea
import dev.krishnabuilds.fitness.domain.profile.Equipment
import org.junit.Test

class WorkoutPlanValidatorTest {

    private fun violations(plan: WorkoutPlan, rules: WorkoutRules = workoutRules) =
        (WorkoutPlanValidator.validate(plan, rules) as? Validated.Invalid)?.violations.orEmpty().map { it.toString() }

    private fun withMain(vararg items: ExerciseItem) = validWorkout().copy(
        sessions = validWorkout().sessions.mapIndexed { i, s -> if (i == 0) s.copy(main = items.toList()) else s },
    )

    @Test fun `a well formed plan is valid and round trips through JSON`() {
        val json = PlanJson.strict.encodeToString(WorkoutPlan.serializer(), validWorkout())
        assertThat(WorkoutPlanValidator.parseAndValidate(json, workoutRules)).isEqualTo(Validated.Valid(validWorkout()))
    }

    @Test fun `invented exercises are rejected`() {
        val v = violations(withMain(ExerciseItem("super_burpee_9000", 3, reps = "10")))
        assertThat(v.single()).contains("not in the exercise library")
    }

    @Test fun `exercises needing equipment the profile lacks are rejected`() {
        val v = violations(withMain(ExerciseItem("barbell_deadlift", 3, reps = "5")))
        assertThat(v.joinToString()).contains("needs Barbell")
        val gym = workoutRules.copy(equipment = setOf(Equipment.FULL_GYM))
        assertThat(violations(withMain(ExerciseItem("barbell_deadlift", 3, reps = "5")), gym)).isEmpty()
    }

    @Test fun `exercises loading a protected area are rejected and RPE is capped`() {
        val kneeCare = workoutRules.copy(limitations = setOf(BodyArea.KNEE))
        assertThat(violations(validWorkout(), kneeCare).joinToString()).contains("knee")
        val safe = withMain(ExerciseItem("glute_bridge", 3, reps = "12", targetRpe = 9))
        assertThat(violations(safe, kneeCare).joinToString()).contains("RPE 9 is outside 1–7")
        assertThat(violations(safe)).isEmpty()
    }

    @Test fun `warm-up and cool-down are required and kinds must match`() {
        val noWarmup = validWorkout().copy(sessions = validWorkout().sessions.map { it.copy(warmup = it.warmup.take(1)) })
        assertThat(violations(noWarmup).joinToString()).contains("at least 2 warm-up")
        val stretchAsMain = withMain(ExerciseItem("cd_child_pose", 3, reps = "10"))
        assertThat(violations(stretchAsMain).joinToString()).contains("is a COOLDOWN move, not MAIN")
    }

    @Test fun `reps and duration are validated`() {
        assertThat(violations(withMain(ExerciseItem("glute_bridge", 3, reps = "as many as possible"))).joinToString()).contains("must look like")
        assertThat(violations(withMain(ExerciseItem("glute_bridge", 3)))).isNotEmpty()
        assertThat(violations(withMain(ExerciseItem("glute_bridge", 3, reps = "10", durationSec = 30)))).isNotEmpty()
        assertThat(violations(withMain(ExerciseItem("glute_bridge", 9, reps = "10")))).isNotEmpty()
        assertThat(violations(withMain(ExerciseItem("glute_bridge", 3, reps = "12/side", restSec = 600)))).isNotEmpty()
    }

    @Test fun `session count, dates and length are validated`() {
        val tooMany = validWorkout().copy(sessions = validWorkout().sessions + session("2026-12-05"))
        assertThat(violations(tooMany).joinToString()).contains("must have 3 sessions")
        val sameDay = validWorkout().copy(sessions = validWorkout().sessions.map { it.copy(date = "2026-11-30") })
        assertThat(violations(sameDay).joinToString()).contains("share a date")
        val nextWeek = validWorkout().copy(sessions = validWorkout().sessions.mapIndexed { i, s -> if (i == 2) s.copy(date = "2026-12-09") else s })
        assertThat(violations(nextWeek).joinToString()).contains("within the week")
        val tooLong = validWorkout().copy(sessions = validWorkout().sessions.map { it.copy(estimatedMinutes = 90) })
        assertThat(violations(tooLong).joinToString()).contains("over the 45 min limit")
    }
}
