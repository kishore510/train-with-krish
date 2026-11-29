package dev.krishnabuilds.fitness.domain.diet

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class FoodPreferencesTest {

    private val nonVeg = DietRules(dietType = DietType.NON_VEGETARIAN)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test fun `avoided meat is rejected with its synonyms, loved meat passes`() {
        val diet = nonVeg.withLiking(FoodItem.CHICKEN, Liking.LOVE).withLiking(FoodItem.LAMB, Liking.AVOID)
        val c = diet.checker()
        assertThat(c.check("Mutton rogan josh", "dish")).isNotEmpty()
        assertThat(c.check("Goat curry", "dish").single().item).isEqualTo(FoodItem.LAMB)
        assertThat(c.check("Chicken tikka", "dish")).isEmpty()
        assertThat(c.check("Mutton curry", "dish").single().reason).contains("marked Avoid")
    }

    @Test fun `safe phrases keep look-alike foods apart`() {
        val diet = nonVeg.withLiking(FoodItem.CAULIFLOWER, Liking.AVOID).withLiking(FoodItem.DRUMSTICK, Liking.AVOID)
            .withLiking(FoodItem.PEAS, Liking.AVOID).withLiking(FoodItem.POTATO, Liking.AVOID)
        val c = diet.checker()
        assertThat(c.check("Patta gobi sabzi", "dish")).isEmpty()
        assertThat(c.check("Aloo gobi", "dish").map { it.item }).containsExactly(FoodItem.CAULIFLOWER, FoodItem.POTATO)
        assertThat(c.check("Tandoori chicken drumsticks", "dish")).isEmpty()
        assertThat(c.check("Drumstick sambar", "dish")).isNotEmpty()
        assertThat(c.check("Chickpea salad", "dish")).isEmpty()
        assertThat(c.check("Matar paneer", "dish")).isNotEmpty()
        assertThat(c.check("Sweet potato chaat", "dish")).isEmpty()
    }

    @Test fun `foods the diet already rules out don't apply`() {
        val veg = DietRules(dietType = DietType.VEGETARIAN).withLiking(FoodItem.CHICKEN, Liking.LOVE).withLiking(FoodItem.OKRA, Liking.LOVE)
        assertThat(veg.allows(FoodItem.CHICKEN)).isFalse()
        assertThat(veg.marked(Liking.LOVE)).containsExactly(FoodItem.OKRA)
        val jain = DietRules(dietType = DietType.JAIN)
        assertThat(jain.allows(FoodItem.POTATO)).isFalse()
        assertThat(jain.allows(FoodItem.MUSHROOM)).isFalse()
    }

    @Test fun `only my loved meats avoids every other meat and fish, not eggs`() {
        val diet = nonVeg.withLiking(FoodItem.CHICKEN, Liking.LOVE).onlyTheseMeats(setOf(FoodItem.CHICKEN))
        assertThat(diet.liking(FoodItem.CHICKEN)).isEqualTo(Liking.LOVE)
        assertThat(diet.liking(FoodItem.LAMB)).isEqualTo(Liking.AVOID)
        assertThat(diet.liking(FoodItem.FISH)).isEqualTo(Liking.AVOID)
        assertThat(diet.liking(FoodItem.EGG)).isEqualTo(Liking.FINE)
        // Setting lamb back to Fine stores no mark at all.
        assertThat(diet.withLiking(FoodItem.LAMB, Liking.FINE).likings).doesNotContainKey(FoodItem.LAMB)
    }

    @Test fun `likings round-trip, and diets saved before them still load`() {
        val diet = nonVeg.withLiking(FoodItem.CHICKEN, Liking.LOVE).withLiking(FoodItem.BEEF, Liking.AVOID)
        assertThat(json.decodeFromString<DietRules>(json.encodeToString(diet))).isEqualTo(diet)
        val old = """{"dietType":"NON_VEGETARIAN","exclusions":[],"customExclusions":[],"allergies":[],"cuisines":["NORTH_INDIAN"],"maxCookMinutes":30,"proteinTargetG":null,"mealsPerDay":4}"""
        assertThat(json.decodeFromString<DietRules>(old).likings).isEmpty()
    }

    @Test fun `the variety warning counts vegetables left`() {
        val all = FoodItem.inCategory(FoodCategory.VEGETABLE)
        assertThat(nonVeg.vegetablesLeft()).isEqualTo(all.size)
        val narrow = all.drop(5).fold(nonVeg) { d, item -> d.withLiking(item, Liking.AVOID) }
        assertThat(narrow.vegetablesLeft()).isEqualTo(5)
    }
}
