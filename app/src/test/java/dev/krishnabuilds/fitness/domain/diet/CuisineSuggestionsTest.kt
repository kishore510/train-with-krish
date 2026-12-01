package dev.krishnabuilds.fitness.domain.diet

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.profile.Ethnicity
import org.junit.Test

class CuisineSuggestionsTest {

    @Test fun `every background gets at least one cuisine`() {
        (Ethnicity.entries + null).forEach { assertThat(CuisineSuggestions.cuisinesFor(it)).isNotEmpty() }
    }

    @Test fun `no background keeps the app's defaults`() {
        assertThat(CuisineSuggestions.cuisinesFor(null)).isEqualTo(Cuisine.DEFAULT)
        assertThat(CuisineSuggestions.dietFor(null)).isEqualTo(DietType.VEGETARIAN)
        assertThat(CuisineSuggestions.dietFor(Ethnicity.ASIAN_INDIAN)).isEqualTo(DietType.VEGETARIAN)
    }

    @Test fun `a White background starts with British food, meat included, and no Indian names`() {
        val diet = DietRules(dietType = CuisineSuggestions.dietFor(Ethnicity.WHITE), cuisines = CuisineSuggestions.cuisinesFor(Ethnicity.WHITE))
        assertThat(diet.dietType).isEqualTo(DietType.NON_VEGETARIAN)
        assertThat(diet.cuisines).contains(Cuisine.BRITISH)
        assertThat(diet.eatsIndian).isFalse()
        assertThat(diet.offers(FoodItem.CHICKEN)).isTrue()
        assertThat(diet.labelOf(FoodItem.OKRA)).isEqualTo("Okra")
    }

    @Test fun `South Asian backgrounds keep Indian cuisines`() {
        listOf(Ethnicity.ASIAN_INDIAN, Ethnicity.ASIAN_PAKISTANI, Ethnicity.ASIAN_BANGLADESHI, Ethnicity.ASIAN_SRI_LANKAN).forEach {
            assertThat(CuisineSuggestions.cuisinesFor(it).any { c -> c.indian }).isTrue()
        }
    }
}
