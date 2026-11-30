package dev.krishnabuilds.fitness.ai

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.checkin.CheckInAdvice
import dev.krishnabuilds.fitness.domain.checkin.CheckInFacts
import dev.krishnabuilds.fitness.domain.checkin.Decision
import dev.krishnabuilds.fitness.domain.checkin.Suggestion
import dev.krishnabuilds.fitness.domain.checkin.SuggestionArea
import dev.krishnabuilds.fitness.domain.plan.PlanJson
import dev.krishnabuilds.fitness.domain.profile.Goal
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test
import dev.krishnabuilds.fitness.domain.steps.StepsAverage

class CheckInWriterTest {

    private class FakeClient(vararg replies: String) : PlanClient {
        val queue = ArrayDeque(replies.toList())
        val requests = mutableListOf<Pair<Endpoint, PlanRequest>>()
        override suspend fun complete(endpoint: Endpoint, request: PlanRequest, onText: (String) -> Unit): String {
            requests += endpoint to request
            return queue.removeFirst()
        }
        override suspend fun ping() = Unit
    }

    private val facts = CheckInFacts(
        weekStart = "2026-11-16", goal = Goal.LOSE_FAT, weightKg = 76.0, kgPerWeek = -0.02, trendDays = 14, weighIns = 10,
        days = 7, workoutsDone = 4, workoutsDue = 4, kcalOnTargetDays = 6, planDays = 7, waterDaysMet = 5,
        avgSleepHours = 6.4, adherencePct = 93, decision = Decision.CUT, kcalBefore = 1900, kcalAfter = 1800,
    )
    private val context = CheckInContext(facts, healthNotes = "Mild asthma", notes = listOf("Felt hungry \"all day\" on Thursday"))

    private fun json(a: CheckInAdvice) = PlanJson.strict.encodeToString(CheckInAdvice.serializer(), a)
    private val good = CheckInAdvice(
        "Eat 100 kcal less a day",
        "Weight has been flat for two weeks while you followed the plan, so the target moves from 1,900 to 1,800 kcal.",
        listOf(Suggestion(SuggestionArea.SLEEP, "Aim for 7 hours: short sleep makes Thursday-style hunger worse.")),
    )

    @Test fun `a valid write-up is kept on the first try`() = runTest {
        val client = FakeClient("```json\n${json(good)}\n```")
        assertThat(CheckInWriter(client).write(context)).isEqualTo(good)
        assertThat(client.requests.single().first).isEqualTo(Endpoint.CHECK_IN)
    }

    @Test fun `the prompt carries the decision as fact and fences in the numbers`() {
        val p = CheckInPrompts.prompt(context)
        assertThat(p).contains("Cut 100 kcal a day: from 1900 to 1800 kcal.")
        assertThat(p).contains("The only calorie numbers you may write are: 1900, 1800, 100.")
        assertThat(p).contains("Mild asthma")
        assertThat(p).contains("'all day'") // quotes in notes can't break out of the quoting
        assertThat(p).doesNotContain("Krish")
    }

    @Test fun `steps go in only when there are some`() {
        assertThat(CheckInPrompts.prompt(context)).doesNotContain("Average daily steps")
        val p = CheckInPrompts.prompt(context.copy(steps = StepsAverage(perDay = 7450, days = 6)))
        assertThat(p).contains("- Average daily steps: 7450 (from their phone or watch, on the 6 days that counted steps).")
        assertThat(p).contains("never turn steps into calories")
    }

    @Test fun `an invented calorie number is sent back with the reason`() = runTest {
        val bad = good.copy(suggestions = listOf(Suggestion(SuggestionArea.MEALS, "Have 1,500 calories on rest days.")))
        val client = FakeClient(json(bad), json(good))
        assertThat(CheckInWriter(client).write(context)).isEqualTo(good)
        val retry = client.requests[1].second.messages
        assertThat(retry).hasSize(3)
        assertThat(retry.last().content).contains("mentions 1500 kcal")
    }

    @Test fun `three failures throw with the last problem`() = runTest {
        val client = FakeClient("not json", "{}", json(good.copy(headline = "")))
        val e = assertThrows(InvalidCheckInException::class.java) { kotlinx.coroutines.runBlocking { CheckInWriter(client).write(context) } }
        assertThat(e.violations.single().path).isEqualTo("headline")
    }
}
