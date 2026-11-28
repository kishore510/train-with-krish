package dev.krishnabuilds.fitness.ai

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.plan.ExerciseItem
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures
import dev.krishnabuilds.fitness.domain.plan.PlanJson
import dev.krishnabuilds.fitness.domain.plan.WorkoutPlan
import dev.krishnabuilds.fitness.domain.plan.WorkoutSession
import dev.krishnabuilds.fitness.domain.profile.Goal
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class WorkoutPlanGeneratorTest {

    private class FakeClient(vararg replies: String) : PlanClient {
        val queue = ArrayDeque(replies.toList())
        val requests = mutableListOf<Pair<Endpoint, PlanRequest>>()
        override suspend fun complete(endpoint: Endpoint, request: PlanRequest, onText: (String) -> Unit): String {
            requests += endpoint to request
            return queue.removeFirst().also { reply -> reply.chunked(40).forEach(onText) }
        }
        override suspend fun ping() = Unit
    }

    private val input = WorkoutPlanInput(PlanFixtures.workoutRules, Goal.BUILD_MUSCLE)
    private val dates = listOf("2026-11-30", "2026-12-02", "2026-12-04").map(LocalDate::parse)
    private fun json(plan: WorkoutPlan) = PlanJson.strict.encodeToString(WorkoutPlan.serializer(), plan)
    private fun json(s: WorkoutSession) = PlanJson.strict.encodeToString(WorkoutSession.serializer(), s)

    @Test fun `a valid week is kept on the first try`() = runTest {
        val client = FakeClient(json(PlanFixtures.validWorkout()))
        val result = WorkoutPlanGenerator(client).generateSessions(input, dates)
        assertThat(result.complete).isTrue()
        assertThat(result.sessions.keys).containsExactlyElementsIn(dates).inOrder()
        assertThat(client.requests.single().first).isEqualTo(Endpoint.WORKOUT_PLAN)
    }

    @Test fun `the prompt lists only moves this profile may use`() {
        val prompt = WorkoutPrompts.weekPrompt(input, dates)
        assertThat(prompt).contains("goblet_squat")
        assertThat(prompt).doesNotContain("barbell_deadlift") // needs a barbell
        assertThat(prompt).contains(dates.joinToString())
        val knee = WorkoutPrompts.weekPrompt(input.copy(rules = input.rules.copy(limitations = setOf(dev.krishnabuilds.fitness.domain.profile.BodyArea.KNEE))), dates)
        assertThat(knee).doesNotContain("goblet_squat")
        assertThat(knee).contains("at most 7")
    }

    @Test fun `bad sessions are retried alone, good ones kept`() = runTest {
        val plan = PlanFixtures.validWorkout()
        val bad = plan.copy(sessions = plan.sessions.mapIndexed { i, s -> if (i == 1) s.copy(main = listOf(ExerciseItem("barbell_deadlift", 3, reps = "5"))) else s })
        val fix = plan.copy(weekStart = dates[1].toString(), sessions = listOf(plan.sessions[1]))
        val client = FakeClient(json(bad), json(fix))
        val result = WorkoutPlanGenerator(client).generateSessions(input, dates)
        assertThat(result.complete).isTrue()
        assertThat(client.requests).hasSize(2)
        val retry = client.requests[1].second.messages.last().content
        assertThat(retry).contains("ONLY these sessions, in this order: ${dates[1]}")
        assertThat(retry).contains("needs Barbell")
    }

    @Test fun `sessions that never pass are reported, not saved`() = runTest {
        val plan = PlanFixtures.validWorkout()
        val bad = plan.copy(sessions = plan.sessions.map { it.copy(warmup = emptyList()) })
        val result = WorkoutPlanGenerator(FakeClient(json(bad), json(bad), json(bad))).generateSessions(input, dates)
        assertThat(result.sessions).isEmpty()
        assertThat(result.failed.keys).containsExactlyElementsIn(dates)
    }

    @Test fun `a different session must change the moves`() = runTest {
        val current = PlanFixtures.session("2026-11-30")
        val different = current.copy(main = listOf(ExerciseItem("glute_bridge", 3, reps = "12", restSec = 60)))
        val client = FakeClient(json(current), json(different.copy(date = "1999-01-01")))
        val out = WorkoutPlanGenerator(client).rewriteSession(input, current, SessionHint.DIFFERENT)
        assertThat(out.main.single().exerciseId).isEqualTo("glute_bridge")
        assertThat(out.date).isEqualTo(current.date) // the date is ours, not the model's
        assertThat(client.requests.map { it.first }).containsExactly(Endpoint.WORKOUT_ITEM, Endpoint.WORKOUT_ITEM)
    }

    @Test fun `no equipment today rejects equipment moves`() = runTest {
        val current = PlanFixtures.session("2026-11-30")
        val client = FakeClient(json(current), json(current), json(current))
        assertThrows(InvalidWorkoutException::class.java) {
            kotlinx.coroutines.runBlocking { WorkoutPlanGenerator(client).rewriteSession(input, current, SessionHint.NO_EQUIPMENT) }
        }
    }
}
