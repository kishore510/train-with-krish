package dev.krishnabuilds.fitness.domain.plan

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures.mealRules
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures.validPlan
import org.junit.Test

class MealPlanValidatorTest {

    private fun violations(plan: MealPlan) =
        (MealPlanValidator.validate(plan, mealRules) as? Validated.Invalid)?.violations.orEmpty()

    private fun MealPlan.withMeal(day: Int, index: Int, change: (Meal) -> Meal) = copy(
        days = days.mapIndexed { d, md ->
            if (d != day) md else md.copy(meals = md.meals.mapIndexed { i, m -> if (i == index) change(m) else m })
        },
    )

    @Test fun `a well formed plan is valid`() {
        assertThat(MealPlanValidator.validate(validPlan(), mealRules)).isInstanceOf(Validated.Valid::class.java)
    }

    @Test fun `valid plan round trips through strict JSON`() {
        val json = PlanJson.strict.encodeToString(MealPlan.serializer(), validPlan())
        val parsed = MealPlanValidator.parseAndValidate(json, mealRules)
        assertThat(parsed).isEqualTo(Validated.Valid(validPlan()))
    }

    @Test fun `JSON wrapped in a code fence is still parsed`() {
        val json = PlanJson.strict.encodeToString(MealPlan.serializer(), validPlan())
        assertThat(MealPlanValidator.parseAndValidate("Here you go:\n```json\n$json\n```", mealRules))
            .isInstanceOf(Validated.Valid::class.java)
    }

    @Test fun `malformed JSON is rejected`() {
        val result = MealPlanValidator.parseAndValidate("""{"schemaVersion": 1, "weekStart": """, mealRules)
        assertThat(result).isInstanceOf(Validated.Invalid::class.java)
        assertThat(MealPlanValidator.parseAndValidate("no json here", mealRules)).isInstanceOf(Validated.Invalid::class.java)
    }

    @Test fun `unknown fields, wrong types, missing fields and unknown enums are rejected`() {
        val good = PlanJson.strict.encodeToString(MealPlan.serializer(), validPlan())
        listOf(
            good.replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":1,\"extra\":true"),
            good.replaceFirst("\"kcal\":450", "\"kcal\":\"450\""),
            good.replaceFirst("\"slot\":\"BREAKFAST\",", ""),
            good.replaceFirst("\"BREAKFAST\"", "\"BRUNCH\""),
            good.replaceFirst("\"unit\":\"g\"", "\"unit\":\"grams\""),
        ).forEach { bad ->
            assertThat(bad).isNotEqualTo(good)
            assertWithMessage(bad.take(120)).that(MealPlanValidator.parseAndValidate(bad, mealRules)).isInstanceOf(Validated.Invalid::class.java)
        }
        val quoted = MealPlanValidator.parseAndValidate(good.replaceFirst("\"kcal\":450", "\"kcal\":\"450\""), mealRules) as Validated.Invalid
        assertThat(quoted.violations.single().toString()).isEqualTo("days[0].meals[0].kcal: days[0].meals[0].kcal must be a number")
    }

    @Test fun `an excluded ingredient is rejected with a precise message`() {
        val plan = validPlan().withMeal(2, 0) { it.copy(name = "Veg sandwich", ingredients = it.ingredients + Ingredient("mayonnaise", 20.0, QuantityUnit.G)) }
        val v = violations(plan)
        assertThat(v).hasSize(1)
        assertThat(v.single().path).isEqualTo("days[2].meals[0]")
        assertThat(v.single().message).contains("mayonnaise")
        assertThat(v.single().message).contains("Egg")
    }

    @Test fun `excluded food in the dish name or steps is rejected too`() {
        assertThat(violations(validPlan().withMeal(0, 1) { it.copy(name = "Egg fried rice") })).isNotEmpty()
        assertThat(violations(validPlan().withMeal(0, 1) { it.copy(steps = listOf("Whisk two eggs", "Fry")) })).isNotEmpty()
        assertThat(violations(validPlan().withMeal(0, 1) { it.copy(name = "Chicken biryani") })).isNotEmpty()
    }

    @Test fun `calories that don't match macros are rejected`() {
        val v = violations(validPlan().withMeal(0, 0) { it.copy(kcal = 900) })
        assertThat(v.map { it.path }).contains("days[0].meals[0].kcal")
    }

    @Test fun `cook time over the profile limit is rejected`() {
        val v = violations(validPlan().withMeal(0, 0) { it.copy(cookMinutes = 50) })
        assertThat(v.map { it.toString() }).contains("days[0].meals[0].cookMinutes: 50 min is over the 30 min limit")
    }

    @Test fun `wrong meal count and duplicate slots are rejected`() {
        val plan = validPlan()
        val dropped = plan.copy(days = plan.days.mapIndexed { i, d -> if (i == 0) d.copy(meals = d.meals.drop(1)) else d })
        assertThat(violations(dropped).map { it.message }).contains("must have exactly one BREAKFAST, has 0")
        val twoLunches = plan.withMeal(1, 3) { it.copy(slot = MealSlot.LUNCH) }
        assertThat(violations(twoLunches).map { it.message }).contains("must have exactly one LUNCH, has 2")
    }

    @Test fun `wrong number of days and bad dates are rejected`() {
        assertThat(violations(validPlan().copy(days = validPlan().days.take(6)))).isNotEmpty()
        assertThat(violations(validPlan().copy(weekStart = "30/11/2026"))).isNotEmpty()
        val shuffled = validPlan().let { it.copy(days = it.days.reversed()) }
        assertThat(violations(shuffled)).isNotEmpty()
    }

    @Test fun `day far below calorie or protein target is rejected`() {
        val low = validPlan().withMeal(0, 3) { it.copy(kcal = 200, proteinG = 5.0, carbsG = 30.0, fatG = 6.0) }
        val messages = violations(low).map { it.message }
        assertThat(messages.any { it.startsWith("day total is") }).isTrue()
        assertThat(messages.any { it.startsWith("day protein is") }).isTrue()
    }

    @Test fun `empty ingredients, steps or zero quantity are rejected`() {
        assertThat(violations(validPlan().withMeal(0, 0) { it.copy(ingredients = emptyList()) })).isNotEmpty()
        assertThat(violations(validPlan().withMeal(0, 0) { it.copy(steps = listOf(" ")) })).isNotEmpty()
        assertThat(violations(validPlan().withMeal(0, 0) { m -> m.copy(ingredients = m.ingredients.map { it.copy(quantity = 0.0) }) })).isNotEmpty()
    }

    @Test fun `single meal swap is validated with the same rules`() {
        val lunch = PlanFixtures.meal(MealSlot.LUNCH, "Paneer tikka bowl", 550, 30.0, 55.0, 20.0)
        assertThat(MealPlanValidator.validateMeal(lunch, mealRules, MealSlot.LUNCH)).isInstanceOf(Validated.Valid::class.java)
        assertThat(MealPlanValidator.validateMeal(lunch, mealRules, MealSlot.DINNER)).isInstanceOf(Validated.Invalid::class.java)
        val omelette = lunch.copy(name = "Cheese omelette")
        assertThat(MealPlanValidator.validateMeal(omelette, mealRules)).isInstanceOf(Validated.Invalid::class.java)
    }

    @Test fun `retry feedback lists the violations`() {
        val invalid = MealPlanValidator.validate(validPlan().withMeal(0, 0) { it.copy(name = "Egg paratha") }, mealRules) as Validated.Invalid
        val feedback = invalid.retryFeedback()
        assertThat(feedback).contains("rejected")
        assertThat(feedback).contains("days[0].meals[0]")
        assertThat(feedback).contains("\"egg\"")
    }
}
