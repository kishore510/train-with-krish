package dev.krishnabuilds.fitness.ai

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.plan.Aisle
import dev.krishnabuilds.fitness.domain.plan.Ingredient
import dev.krishnabuilds.fitness.domain.plan.MealPlan
import dev.krishnabuilds.fitness.domain.plan.MealSlot
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures
import dev.krishnabuilds.fitness.domain.plan.PlanJson
import dev.krishnabuilds.fitness.domain.plan.QuantityUnit
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class MealPlanGeneratorTest {

    /** Answers with the next canned reply and records every request. */
    private class FakeClient(vararg replies: String) : PlanClient {
        val queue = ArrayDeque(replies.toList())
        val requests = mutableListOf<Pair<Endpoint, PlanRequest>>()
        override suspend fun complete(endpoint: Endpoint, request: PlanRequest, onText: (String) -> Unit): String {
            requests += endpoint to request
            return queue.removeFirst().also { reply -> reply.chunked(50).forEach(onText) }
        }
        override suspend fun ping() = Unit
    }

    private val input = MealPlanInput(PlanFixtures.mealRules, PlanFixtures.vegNoEgg, carbsG = 250, fatG = 55)
    private val dates = (0L until 7).map { LocalDate.parse(PlanFixtures.WEEK_START).plusDays(it) }
    private fun json(plan: MealPlan) = PlanJson.strict.encodeToString(MealPlan.serializer(), plan)

    @Test fun `a valid week is kept on the first try and progress counts days`() = runTest {
        val client = FakeClient(json(PlanFixtures.validPlan()))
        val progress = mutableListOf<Int>()
        val result = MealPlanGenerator(client).generateDays(input, dates) { done, _, _ -> progress += done }
        assertThat(result.complete).isTrue()
        assertThat(result.days.keys).containsExactlyElementsIn(dates).inOrder()
        assertThat(client.requests).hasSize(1)
        assertThat(client.requests[0].first).isEqualTo(Endpoint.MEAL_PLAN)
        assertThat(progress.last()).isEqualTo(7)
    }

    @Test fun `bad days are retried alone with the exact problems, good days kept`() = runTest {
        val plan = PlanFixtures.validPlan()
        val eggy = plan.days[2].copy(meals = plan.days[2].meals.mapIndexed { i, m -> if (i == 0) m.copy(name = "Masala omelette") else m })
        val first = plan.copy(days = plan.days.toMutableList().also { it[2] = eggy })
        val fix = plan.copy(weekStart = dates[2].toString(), days = listOf(plan.days[2]))
        val client = FakeClient(json(first), json(fix))

        val result = MealPlanGenerator(client).generateDays(input, dates)

        assertThat(result.complete).isTrue()
        assertThat(result.days).hasSize(7)
        assertThat(result.days.getValue(dates[2]).meals[0].name).doesNotContain("omelette")
        val retry = client.requests[1].second.messages
        assertThat(retry.map { it.role }).containsExactly("user", "assistant", "user").inOrder()
        assertThat(retry.last().content).contains("ONLY these days")
        assertThat(retry.last().content).contains(dates[2].toString())
        assertThat(retry.last().content).contains("omelette")
        assertThat(retry.last().content).doesNotContain(dates[3].toString())
    }

    @Test fun `unparseable answers are retried with the parse error`() = runTest {
        val client = FakeClient("I can't do JSON today", json(PlanFixtures.validPlan()))
        val result = MealPlanGenerator(client).generateDays(input, dates)
        assertThat(result.complete).isTrue()
        assertThat(client.requests[1].second.messages.last().content).contains("not a JSON object")
    }

    @Test fun `gives up after three tries and reports the failing days`() = runTest {
        val plan = PlanFixtures.validPlan()
        val short = plan.copy(days = plan.days.take(5))
        val client = FakeClient(json(short), json(plan.copy(days = emptyList())), json(plan.copy(days = emptyList())))
        val result = MealPlanGenerator(client).generateDays(input, dates)
        assertThat(client.requests).hasSize(MealPlanGenerator.MAX_ATTEMPTS)
        assertThat(result.days).hasSize(5)
        assertThat(result.failed.keys).containsExactly(dates[5], dates[6])
    }

    @Test fun `a swap that breaks a rule is retried, then accepted`() = runTest {
        val day = PlanFixtures.day(PlanFixtures.WEEK_START)
        val current = day.meals[1]
        val others = day.meals - current
        val eggy = current.copy(name = "Egg curry with rice")
        val good = current.copy(
            name = "Chole with jeera rice",
            ingredients = listOf(Ingredient("chickpeas", 120.0, QuantityUnit.G, Aisle.PULSES)),
        )
        val client = FakeClient(PlanJson.strict.encodeToString(eggy), PlanJson.strict.encodeToString(good))
        val meal = MealPlanGenerator(client).swapMeal(input, LocalDate.parse(PlanFixtures.WEEK_START), current, others, SwapHint.MORE_PROTEIN)
        assertThat(meal.name).isEqualTo("Chole with jeera rice")
        assertThat(client.requests.map { it.first }).containsExactly(Endpoint.MEAL_ITEM, Endpoint.MEAL_ITEM)
        assertThat(client.requests[0].second.messages[0].content).contains(SwapHint.MORE_PROTEIN.instruction)
        assertThat(client.requests[1].second.messages.last().content).contains("Egg")
    }

    @Test fun `the same dish or the wrong slot is not a swap`() = runTest {
        val day = PlanFixtures.day(PlanFixtures.WEEK_START)
        val current = day.meals[1]
        val same = PlanJson.strict.encodeToString(current)
        val wrongSlot = PlanJson.strict.encodeToString(current.copy(name = "Poha", slot = MealSlot.BREAKFAST))
        val client = FakeClient(same, wrongSlot, same)
        assertThrows(InvalidPlanException::class.java) {
            kotlinx.coroutines.runBlocking { MealPlanGenerator(client).swapMeal(input, LocalDate.parse(PlanFixtures.WEEK_START), current, day.meals - current) }
        }
    }
}
