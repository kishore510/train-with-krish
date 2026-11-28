package dev.krishnabuilds.fitness.domain.plan

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GroceryListTest {
    private fun meal(vararg ings: Ingredient) = PlanFixtures.meal(MealSlot.LUNCH, "Dish", 400, 20.0, 50.0, 12.0).copy(ingredients = ings.toList())

    @Test fun `same ingredient merges across meals, units stay apart`() {
        val list = GroceryList.build(
            listOf(
                meal(Ingredient("Moong dal (split, soaked)", 60.0, QuantityUnit.G, Aisle.PULSES), Ingredient("Tomatoes", 2.0, QuantityUnit.PIECE, Aisle.VEGETABLES)),
                meal(Ingredient("moong dal", 40.0, QuantityUnit.G, Aisle.PULSES), Ingredient("tomato, chopped", 1.0, QuantityUnit.PIECE, Aisle.VEGETABLES)),
                meal(Ingredient("Moong dal", 1.0, QuantityUnit.CUP, Aisle.PULSES), Ingredient("Water", 500.0, QuantityUnit.ML, Aisle.OTHER)),
            ),
        )
        assertThat(list.map { it.aisle }).containsExactly(Aisle.VEGETABLES, Aisle.PULSES).inOrder()
        val dal = list.single { it.aisle == Aisle.PULSES }.items.single()
        assertThat(dal.name).isEqualTo("Moong dal")
        assertThat(dal.amounts).containsExactly(QuantityUnit.G, 100.0, QuantityUnit.CUP, 1.0)
        assertThat(dal.amountText).isEqualTo("100 g + 1 cup")
        assertThat(dal.mealCount).isEqualTo(3)
        assertThat(list.single { it.aisle == Aisle.VEGETABLES }.items.single().amountText).isEqualTo("3 pieces")
    }

    @Test fun `share text leaves out ticked items`() {
        val list = GroceryList.build(listOf(meal(Ingredient("Paneer", 200.0, QuantityUnit.G, Aisle.DAIRY), Ingredient("Spinach", 1200.0, QuantityUnit.G, Aisle.VEGETABLES))))
        val text = GroceryList.asText(list, checked = setOf("paneer"))
        assertThat(text).contains("• Spinach, 1.2 kg")
        assertThat(text).doesNotContain("Paneer")
    }

    @Test fun `an any-one item shops for the option picked that day`() {
        val cereal = Ingredient("Cereal (any one)", 60.0, QuantityUnit.G, Aisle.GRAINS, options = listOf("Rice", "Oats", "Ragi"), chosen = 1)
        val list = GroceryList.build(listOf(meal(cereal), meal(cereal.copy(chosen = 2))))
        assertThat(list.single().items.map { it.name }).containsExactly("Oats", "Ragi").inOrder()
    }

    @Test fun `keys ignore preparation words`() {
        assertThat(GroceryList.keyFor("Finely chopped onions")).isEqualTo("onion")
        assertThat(GroceryList.keyFor("Salt to taste")).isEqualTo("salt")
    }
}
