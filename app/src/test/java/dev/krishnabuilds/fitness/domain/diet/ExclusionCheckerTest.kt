package dev.krishnabuilds.fitness.domain.diet

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class ExclusionCheckerTest {

    private val noEgg = ExclusionChecker(setOf(FoodGroup.EGG))

    private fun hits(checker: ExclusionChecker, text: String) = checker.check(text, "text")

    @Test fun `egg and its synonyms are caught`() {
        listOf(
            "Masala omelette", "2 eggs, beaten", "Egg curry", "Veg sandwich with mayonnaise", "Mayo dip",
            "Anda bhurji", "Spanish frittata", "Lemon meringue", "Egg white scramble", "Garlic aioli",
            "Vanilla custard", "OMELETTES", "Pasta carbonara", "Brioche toast", "Chocolate mousse",
        ).forEach { text -> assertWithMessage(text).that(hits(noEgg, text)).isNotEmpty() }
    }

    @Test fun `words that only look like egg are not flagged`() {
        listOf(
            "Baingan bharta (eggplant)", "Eggless banana cake", "Egg-free pancakes", "Egg free muffins",
            "Sandwich with eggless mayonnaise", "Vegan mayo wrap", "Flax egg binder", "Leggings",
            "Veggie upma", "Begging",
        ).forEach { text -> assertWithMessage(text).that(hits(noEgg, text)).isEmpty() }
    }

    @Test fun `safe phrase only clears its own mention`() {
        // "eggless" is fine, but the same dish also lists real egg.
        assertThat(hits(noEgg, "Eggless cake topped with a fried egg")).isNotEmpty()
    }

    @Test fun `vegetarian implies no meat, fish or egg`() {
        val veg = DietRules(dietType = DietType.VEGETARIAN).checker()
        listOf("Chicken tikka", "Mutton keema", "Fish curry", "Prawn masala", "Gelatin dessert", "Boiled egg")
            .forEach { assertWithMessage(it).that(hits(veg, it)).isNotEmpty() }
        listOf("Paneer tikka", "Soya keema", "Chana masala with curd", "Chickpea salad", "Oyster mushroom stir fry")
            .forEach { assertWithMessage(it).that(hits(veg, it)).isEmpty() }
    }

    @Test fun `vegan also rejects dairy and honey but not plant milks`() {
        val vegan = DietRules(dietType = DietType.VEGAN).checker()
        listOf("Palak paneer", "Dal with ghee", "Mango lassi", "Cucumber raita", "Honey lemon water", "Butter naan")
            .forEach { assertWithMessage(it).that(hits(vegan, it)).isNotEmpty() }
        listOf("Coconut milk curry", "Peanut butter toast", "Oat milk porridge", "Tofu bhurji")
            .forEach { assertWithMessage(it).that(hits(vegan, it)).isEmpty() }
    }

    @Test fun `jain excludes onion garlic and root vegetables`() {
        val jain = DietRules(dietType = DietType.JAIN).checker()
        listOf("Aloo gobi", "Onion pakora", "Garlic naan", "Gajar halwa", "Fresh ginger tea")
            .forEach { assertWithMessage(it).that(hits(jain, it)).isNotEmpty() }
        assertThat(hits(jain, "Moong dal with dry ginger powder")).isEmpty()
    }

    @Test fun `allergies use Indian names too`() {
        val rules = DietRules(allergies = setOf(Allergen.PEANUT, Allergen.TREE_NUT, Allergen.GLUTEN))
        val c = rules.checker()
        listOf("Poha with moongphali", "Groundnut chutney", "Kaju katli", "Badam milk", "Rava upma", "Atta roti")
            .forEach { assertWithMessage(it).that(hits(c, it)).isNotEmpty() }
        listOf("Jowar roti", "Coconut chutney", "Nutmeg spiced rice", "Water chestnut stir fry")
            .forEach { assertWithMessage(it).that(hits(c, it)).isEmpty() }
    }

    @Test fun `peanut butter is fine for dairy but not for peanut allergy`() {
        val dairyFree = ExclusionChecker(setOf(FoodGroup.DAIRY))
        val peanutFree = ExclusionChecker(setOf(FoodGroup.PEANUT))
        assertThat(hits(dairyFree, "Peanut butter toast")).isEmpty()
        assertThat(hits(peanutFree, "Peanut butter toast")).isNotEmpty()
    }

    @Test fun `custom exclusions match whole words and plurals`() {
        val c = ExclusionChecker(emptySet(), listOf("Capsicum", "  ", "bitter gourd"))
        assertThat(hits(c, "Paneer with capsicums")).isNotEmpty()
        assertThat(hits(c, "Karela (bitter gourd) fry")).isNotEmpty()
        assertThat(hits(c, "Capsicumless salad")).isEmpty()
        assertThat(c.check("Capsicum curry", "dish name").single().reason).contains("capsicum".replaceFirstChar { it.uppercase() })
    }

    @Test fun `matching ignores case punctuation and accents`() {
        assertThat(hits(noEgg, "SOUFFLÉ, cheese")).isNotEmpty()
        assertThat(hits(noEgg, "egg.")).isNotEmpty()
        assertThat(hits(noEgg, "(eggs)")).isNotEmpty()
    }

    @Test fun `checkDish reports where the hit is`() {
        val hits = noEgg.checkDish(
            name = "Veg club sandwich",
            ingredients = listOf("Bread", "Cucumber", "Mayonnaise"),
            steps = listOf("Toast the bread", "Spread the mayo and layer the vegetables"),
        )
        assertThat(hits.map { it.where }).containsExactly("ingredient 3 (\"Mayonnaise\")", "step 2")
        assertThat(hits.first().toString()).contains("Egg")
    }

    @Test fun `effective groups combine diet type, exclusions and allergies`() {
        val rules = DietRules(dietType = DietType.EGGETARIAN, exclusions = setOf(FoodGroup.MUSHROOM), allergies = setOf(Allergen.SESAME))
        assertThat(rules.effectiveGroups).containsAtLeast(FoodGroup.MEAT, FoodGroup.MUSHROOM, FoodGroup.SESAME)
        assertThat(rules.effectiveGroups).doesNotContain(FoodGroup.EGG)
    }

    @Test fun `every food group has catalogue entries`() {
        FoodGroup.entries.forEach { assertWithMessage(it.name).that(ExclusionCatalog.termsFor(it)).isNotEmpty() }
    }

    @Test fun `prompt list names every term the code checks`() {
        val list = noEgg.promptList()
        assertThat(list).contains("mayonnaise")
        assertThat(list).contains("omelette")
    }
}
