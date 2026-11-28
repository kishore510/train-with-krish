package dev.krishnabuilds.fitness.ai

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.nutritionist.Dish
import dev.krishnabuilds.fitness.domain.nutritionist.DishesAnswer
import dev.krishnabuilds.fitness.domain.nutritionist.ImportAnswer
import dev.krishnabuilds.fitness.domain.nutritionist.ImportGoals
import dev.krishnabuilds.fitness.domain.nutritionist.ImportItem
import dev.krishnabuilds.fitness.domain.nutritionist.ImportSection
import dev.krishnabuilds.fitness.domain.nutritionist.NutriItem
import dev.krishnabuilds.fitness.domain.nutritionist.NutriSection
import dev.krishnabuilds.fitness.domain.nutritionist.NutriSectionsAnswer
import dev.krishnabuilds.fitness.domain.nutritionist.PlanSection
import dev.krishnabuilds.fitness.domain.nutritionist.ProteinRule
import dev.krishnabuilds.fitness.domain.plan.Aisle
import dev.krishnabuilds.fitness.domain.plan.Ingredient
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures
import dev.krishnabuilds.fitness.domain.plan.PlanJson
import dev.krishnabuilds.fitness.domain.plan.QuantityUnit
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.KSerializer
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class NutritionistAiTest {

    private class FakeClient(vararg replies: String) : PlanClient {
        val queue = ArrayDeque(replies.toList())
        val requests = mutableListOf<Pair<Endpoint, PlanRequest>>()
        override suspend fun complete(endpoint: Endpoint, request: PlanRequest, onText: (String) -> Unit): String {
            requests += endpoint to request
            return queue.removeFirst()
        }
        override suspend fun ping() = Unit
    }

    private val input = MealPlanInput(PlanFixtures.mealRules, PlanFixtures.vegNoEgg, carbsG = 250, fatG = 55)
    private val day = LocalDate.of(2026, 11, 30)

    private fun ing(name: String, p: Double, c: Double, f: Double) = Ingredient(name, 100.0, QuantityUnit.G, Aisle.OTHER, 4 * p + 4 * c + 9 * f, p, c, f)
    private fun item(name: String, p: Double, c: Double, f: Double) = NutriItem(name, 100.0, QuantityUnit.G, Aisle.OTHER, 4 * p + 4 * c + 9 * f, p, c, f)
    private fun <T> json(s: KSerializer<T>, v: T) = PlanJson.strict.encodeToString(s, v)

    private val plan = mapOf(
        PlanSection.BREAKFAST to listOf(ing("Poha", 6.0, 45.0, 5.0)),
        PlanSection.LUNCH to listOf(ing("Moong dal", 24.0, 60.0, 1.0), ing("Spinach", 3.0, 4.0, 0.0)),
    )

    @Test fun `a swap that breaks a rule is retried with the problem, then kept`() = runTest {
        val eggy = NutriSectionsAnswer(listOf(NutriSection(PlanSection.BREAKFAST, listOf(item("Egg bhurji", 6.0, 45.0, 5.0)))))
        val good = NutriSectionsAnswer(listOf(NutriSection(PlanSection.BREAKFAST, listOf(item("Vegetable upma", 6.0, 45.0, 5.0)))))
        val client = FakeClient(json(NutriSectionsAnswer.serializer(), eggy), json(NutriSectionsAnswer.serializer(), good))

        val result = NutritionistAi(client).swapSection(input, day, plan, PlanSection.BREAKFAST, SwapHint.DIFFERENT, "")

        assertThat(result.items.single().name).isEqualTo("Vegetable upma")
        assertThat(client.requests.map { it.first }).containsExactly(Endpoint.NUTRITIONIST_SECTIONS, Endpoint.NUTRITIONIST_SECTIONS)
        val first = client.requests[0].second.messages[0].content
        assertThat(first).contains("BREAKFAST only")
        assertThat(first).contains("234–264 kcal") // 249 ± 15
        assertThat(first).contains("Egg") // the forbidden list is in the prompt
        assertThat(client.requests[1].second.messages.last().content).contains("never eats")
    }

    @Test fun `gives up after three tries`() = runTest {
        val same = json(NutriSectionsAnswer.serializer(), NutriSectionsAnswer(listOf(NutriSection(PlanSection.BREAKFAST, listOf(item("Poha", 6.0, 45.0, 5.0))))))
        val client = FakeClient(same, same, same)
        assertThrows(InvalidPlanException::class.java) {
            kotlinx.coroutines.runBlocking { NutritionistAi(client).swapSection(input, day, plan, PlanSection.BREAKFAST, SwapHint.DIFFERENT, "") }
        }
        assertThat(client.requests).hasSize(MealPlanGenerator.MAX_ATTEMPTS)
    }

    @Test fun `a day change returns every section and lets protein rise when asked`() = runTest {
        val answer = NutriSectionsAnswer(
            listOf(
                NutriSection(PlanSection.LUNCH, listOf(item("Moong dal", 24.0, 60.0, 1.0), item("Spinach", 3.0, 4.0, 0.0))),
                NutriSection(PlanSection.BREAKFAST, listOf(item("Besan chilla", 14.0, 36.0, 5.0))),
            ),
        )
        val client = FakeClient(json(NutriSectionsAnswer.serializer(), answer))
        val result = NutritionistAi(client).adjustDay(input, day, plan, "Higher protein today")
        assertThat(result.map { it.section }).containsExactly(PlanSection.BREAKFAST, PlanSection.LUNCH).inOrder()
        assertThat(client.requests[0].second.messages[0].content).contains("at least")
        assertThat(NutritionistAi.proteinRuleFor("eating out tonight")).isEqualTo(ProteinRule.KEEP)
    }

    @Test fun `dishes go to their own endpoint and must use only the items`() = runTest {
        val ghee = DishesAnswer(listOf(Dish(PlanSection.LUNCH, "Dal palak", 20, listOf("cumin"), listOf("Heat ghee, add dal and spinach."))))
        val fixed = DishesAnswer(listOf(Dish(PlanSection.LUNCH, "Dal palak", 20, listOf("cumin"), listOf("Cook the dal with spinach in a non-stick pan."))))
        val client = FakeClient(json(DishesAnswer.serializer(), ghee), json(DishesAnswer.serializer(), fixed))
        val result = NutritionistAi(client).dishes(input, day, mapOf(PlanSection.LUNCH to plan.getValue(PlanSection.LUNCH)))
        assertThat(result.single().name).isEqualTo("Dal palak")
        assertThat(client.requests[0].first).isEqualTo(Endpoint.NUTRITIONIST_DISHES)
        assertThat(client.requests[1].second.messages.last().content).contains("\"ghee\"")
    }

    @Test fun `a pasted plan is sent inside the prompt and read back`() = runTest {
        val answer = ImportAnswer(
            listOf(ImportSection(PlanSection.LUNCH, listOf(ImportItem("Grain", 60.0, QuantityUnit.G, Aisle.GRAINS, 207.0, 6.0, 43.0, 1.0, listOf("Rice", "Ragi"), false)))),
            ImportGoals(1800, 90, 0, 0),
        )
        val client = FakeClient(json(ImportAnswer.serializer(), answer))
        val result = NutritionistAi(client).readPlan(input, "Lunch: rice / ragi 60 g, 207 kcal")
        assertThat(result.goals.kcal).isEqualTo(1800)
        assertThat(client.requests[0].first).isEqualTo(Endpoint.NUTRITIONIST_IMPORT)
        assertThat(client.requests[0].second.messages[0].content).contains("rice / ragi 60 g")
    }
}
