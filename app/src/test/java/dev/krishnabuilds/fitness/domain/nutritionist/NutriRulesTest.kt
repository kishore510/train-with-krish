package dev.krishnabuilds.fitness.domain.nutritionist

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.diet.checker
import dev.krishnabuilds.fitness.domain.plan.Aisle
import dev.krishnabuilds.fitness.domain.plan.Ingredient
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures
import dev.krishnabuilds.fitness.domain.plan.QuantityUnit
import dev.krishnabuilds.fitness.domain.plan.Validated
import org.junit.Test

class NutriRulesTest {
    private val checker = PlanFixtures.vegNoEgg.checker()

    /** kcal from the macros, so items always add up unless a test says otherwise. */
    private fun item(name: String, p: Double, c: Double, f: Double, kcal: Double = 4 * p + 4 * c + 9 * f) =
        NutriItem(name, 100.0, QuantityUnit.G, Aisle.OTHER, kcal, p, c, f)

    private fun ing(name: String, p: Double, c: Double, f: Double) =
        Ingredient(name, 100.0, QuantityUnit.G, Aisle.OTHER, 4 * p + 4 * c + 9 * f, p, c, f)

    private val breakfast = listOf(ing("Poha", 6.0, 45.0, 5.0)) // 249 kcal, 6 g protein
    private val budget = Budget.of(breakfast)

    private fun sections(vararg items: NutriItem, section: PlanSection = PlanSection.BREAKFAST) =
        NutriSectionsAnswer(listOf(NutriSection(section, items.toList())))

    private fun problems(r: Validated<*>) = (r as Validated.Invalid).violations.joinToString("\n")

    @Test fun `a swap within 5 percent of calories and protein passes`() {
        val r = NutriRules.validateSections(sections(item("Upma", 6.2, 44.0, 5.2)), listOf(PlanSection.BREAKFAST), budget, checker)
        assertThat(r).isInstanceOf(Validated.Valid::class.java)
    }

    @Test fun `too many calories or too little protein is rejected with the range`() {
        val heavy = NutriRules.validateSections(sections(item("Aloo paratha", 8.0, 60.0, 14.0)), listOf(PlanSection.BREAKFAST), budget, checker)
        assertThat(problems(heavy)).contains("must be")
        assertThat(problems(heavy)).contains("kcal")
        val lowProtein = NutriRules.validateSections(sections(item("Fruit bowl", 1.0, 50.0, 5.0)), listOf(PlanSection.BREAKFAST), budget, checker)
        assertThat(problems(lowProtein)).contains("protein")
    }

    @Test fun `higher protein may go up but not down`() {
        val more = sections(item("Moong chilla", 14.0, 36.0, 5.0)) // 245 kcal
        assertThat(NutriRules.validateSections(more, listOf(PlanSection.BREAKFAST), budget, checker, ProteinRule.AT_LEAST)).isInstanceOf(Validated.Valid::class.java)
        assertThat(NutriRules.validateSections(more, listOf(PlanSection.BREAKFAST), budget, checker, ProteinRule.KEEP)).isInstanceOf(Validated.Invalid::class.java)
    }

    @Test fun `forbidden foods, wrong sections and macros that don't add up are caught`() {
        val eggy = NutriRules.validateSections(sections(item("Egg bhurji", 6.0, 45.0, 5.0)), listOf(PlanSection.BREAKFAST), budget, checker)
        assertThat(problems(eggy)).contains("never eats")

        val wrong = NutriRules.validateSections(sections(item("Upma", 6.0, 45.0, 5.0), section = PlanSection.LUNCH), listOf(PlanSection.BREAKFAST), budget, checker)
        assertThat(problems(wrong)).contains("exactly one BREAKFAST")
        assertThat(problems(wrong)).contains("LUNCH wasn't asked for")

        val off = NutriRules.validateSections(sections(item("Upma", 6.0, 45.0, 5.0, kcal = 400.0)), listOf(PlanSection.BREAKFAST), Budget(400.0, 6.0), checker)
        assertThat(problems(off)).contains("doesn't match its macros")
    }

    @Test fun `something different can't return the same food`() {
        val same = sections(item("Poha", 6.0, 45.0, 5.0))
        val r = NutriRules.validateSections(same, listOf(PlanSection.BREAKFAST), budget, checker, before = mapOf(PlanSection.BREAKFAST to breakfast), mustDiffer = true)
        assertThat(problems(r)).contains("same food")
    }

    @Test fun `a tiny section still gets a little room`() {
        val tea = listOf(ing("Green tea", 0.0, 0.5, 0.0)) // 2 kcal
        val r = NutriRules.validateSections(sections(item("Lemon water", 0.0, 3.0, 0.0), section = PlanSection.EARLY_MORNING), listOf(PlanSection.EARLY_MORNING), Budget.of(tea), checker)
        assertThat(r).isInstanceOf(Validated.Valid::class.java)
    }

    private val lunch = mapOf(PlanSection.LUNCH to listOf(ing("Moong dal", 24.0, 60.0, 1.0), ing("Spinach", 3.0, 4.0, 0.0)))

    private fun dish(name: String, steps: List<String>, extras: List<String> = listOf("cumin", "salt"), cook: Int = 20) =
        DishesAnswer(listOf(Dish(PlanSection.LUNCH, name, cook, extras, steps)))

    @Test fun `a dish that uses only its items and seasonings passes`() {
        val r = NutriRules.validateDishes(dish("Dal palak", listOf("Pressure-cook the moong dal with spinach.", "Temper with cumin and salt.")), lunch, checker, 30)
        assertThat(r).isInstanceOf(Validated.Valid::class.java)
    }

    @Test fun `a dish can't add calories the plan doesn't have`() {
        val r = NutriRules.validateDishes(dish("Dal palak", listOf("Heat 1 tsp ghee.", "Add the dal and spinach.")), lunch, checker, 30)
        assertThat(problems(r)).contains("\"ghee\"")
        val extra = NutriRules.validateDishes(dish("Dal palak", listOf("Cook it."), extras = listOf("2 tbsp cream")), lunch, checker, 30)
        assertThat(problems(extra)).contains("\"cream\"")
    }

    @Test fun `a dish over the cooking limit or missing a section is rejected`() {
        val slow = NutriRules.validateDishes(dish("Dal palak", listOf("Cook it."), cook = 60), lunch, checker, 30)
        assertThat(problems(slow)).contains("over the 30 min limit")
        val missing = NutriRules.validateDishes(DishesAnswer(emptyList()), lunch, checker, 30)
        assertThat(problems(missing)).contains("exactly one dish for LUNCH")
    }

    @Test fun `synonyms of an item don't count as added food`() {
        val roti = mapOf(PlanSection.DINNER to listOf(ing("Chapati", 3.0, 18.0, 0.5)))
        val r = NutriRules.validateDishes(
            DishesAnswer(listOf(Dish(PlanSection.DINNER, "Roti", 10, emptyList(), listOf("Roll the dough and cook the roti on a tawa.")))), roti, checker, 30,
        )
        assertThat(r).isInstanceOf(Validated.Valid::class.java)
    }

    private fun imported(name: String, kcal: Double = 207.0, estimated: Boolean = false, options: List<String> = emptyList()) =
        ImportItem(name, 60.0, QuantityUnit.G, Aisle.GRAINS, kcal, 6.0, 43.0, 1.0, options, estimated)

    @Test fun `an import needs items, positive amounts and two or more options`() {
        val empty = NutriRules.validateImport(ImportAnswer(emptyList(), ImportGoals(0, 0, 0, 0)))
        assertThat(problems(empty)).contains("no items found")
        val oneOption = NutriRules.validateImport(ImportAnswer(listOf(ImportSection(PlanSection.LUNCH, listOf(imported("Grain", options = listOf("Rice"))))), ImportGoals(0, 0, 0, 0)))
        assertThat(problems(oneOption)).contains("two or more")
        val ok = NutriRules.validateImport(ImportAnswer(listOf(ImportSection(PlanSection.LUNCH, listOf(imported("Grain", options = listOf("Rice", "Oats"))))), ImportGoals(1800, 0, 0, 0)))
        assertThat(ok).isInstanceOf(Validated.Valid::class.java)
    }

    @Test fun `imported lines get warnings, not rejections, for forbidden foods and estimates`() {
        assertThat(NutriRules.importWarnings(imported("Boiled egg"), checker).joinToString()).contains("never eats")
        assertThat(NutriRules.importWarnings(imported("Rice", estimated = true), checker).joinToString()).contains("estimated")
        assertThat(NutriRules.importWarnings(imported("Rice", kcal = 500.0), checker).joinToString()).contains("don't match")
        assertThat(NutriRules.importWarnings(imported("Rice"), checker)).isEmpty()
    }
}
