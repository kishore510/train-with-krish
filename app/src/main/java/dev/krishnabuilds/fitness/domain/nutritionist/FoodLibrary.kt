package dev.krishnabuilds.fitness.domain.nutritionist

import dev.krishnabuilds.fitness.domain.diet.ExclusionChecker
import dev.krishnabuilds.fitness.domain.plan.Aisle
import dev.krishnabuilds.fitness.domain.plan.QuantityUnit
import kotlin.math.roundToInt

/** Nutrition per 100 g (or 100 ml). [options] makes it an "any one of" group, the
 *  way nutritionists write exchange lists ("Rice / wheat / oats / ragi"). */
data class Food(
    val id: String,
    val name: String,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double = 0.0,
    val aisle: Aisle = Aisle.OTHER,
    val unit: QuantityUnit = QuantityUnit.G,
    /** Usual serving, to prefill the amount. */
    val serving: Double = 100.0,
    val options: List<String> = emptyList(),
) {
    /** Nutrition for [amount] of [unit]; scales only for g and ml. */
    fun scaled(amount: Double): Nutrition {
        val f = amount / 100.0
        return Nutrition(kcal * f, proteinG * f, carbsG * f, fatG * f)
    }
}

data class Nutrition(val kcal: Double = 0.0, val proteinG: Double = 0.0, val carbsG: Double = 0.0, val fatG: Double = 0.0) {
    operator fun plus(o: Nutrition) = Nutrition(kcal + o.kcal, proteinG + o.proteinG, carbsG + o.carbsG, fatG + o.fatG)
    val kcalInt: Int get() = kcal.roundToInt()
}

/**
 * A starter list of everyday foods with typical values per 100 g (raw unless the
 * name says cooked), rounded from Indian food composition tables and labels. They
 * only prefill the editor: a nutritionist's own numbers always win.
 */
object FoodLibrary {
    private fun f(id: String, name: String, kcal: Double, p: Double, c: Double, fat: Double, fiber: Double, aisle: Aisle, serving: Double = 100.0, unit: QuantityUnit = QuantityUnit.G, options: List<String> = emptyList()) =
        Food(id, name, kcal, p, c, fat, fiber, aisle, unit, serving, options)

    val foods: List<Food> = listOf(
        // ── Exchange groups ("any one") ──
        f("grp_cereal", "Cereal (any one)", 345.0, 9.0, 72.0, 2.0, 6.0, Aisle.GRAINS, 60.0,
            options = listOf("Rice", "Wheat atta", "Oats", "Quinoa", "Upma (rava)", "Ragi", "Dosa batter")),
        f("grp_pulse", "Dal / pulses (any one)", 340.0, 22.0, 58.0, 1.5, 15.0, Aisle.PULSES, 25.0,
            options = listOf("Toor dal", "Moong dal", "Chickpeas", "Rajma", "Moth beans", "Masoor dal")),
        f("grp_fruit", "Fruit (any one)", 65.0, 0.8, 15.0, 0.3, 2.0, Aisle.FRUITS, 100.0,
            options = listOf("Banana", "Pineapple", "Apple", "Grapes", "Papaya", "Guava")),
        f("grp_oil", "Cooking oil (any one)", 900.0, 0.0, 0.0, 100.0, 0.0, Aisle.OILS, 10.0,
            options = listOf("Groundnut oil", "Gingelly oil", "Palmolein", "Mustard oil", "Coconut oil")),
        f("grp_greens", "Green vegetables for subzi", 25.0, 2.0, 4.0, 0.3, 2.5, Aisle.VEGETABLES, 200.0,
            options = listOf("Beans", "Cabbage", "Spinach", "Bhindi", "Lauki", "Capsicum", "Broccoli")),
        f("grp_nuts", "Nuts (any one)", 600.0, 20.0, 18.0, 52.0, 9.0, Aisle.NUTS_SEEDS, 15.0,
            options = listOf("Almonds", "Walnuts", "Peanuts", "Cashews")),
        // ── Grains and cereals ──
        f("rice_raw", "Rice, raw", 356.0, 7.9, 78.0, 0.5, 1.0, Aisle.GRAINS, 60.0),
        f("rice_cooked", "Rice, cooked", 130.0, 2.7, 28.0, 0.3, 0.4, Aisle.GRAINS, 150.0),
        f("atta", "Wheat atta", 341.0, 12.1, 69.0, 1.7, 11.0, Aisle.GRAINS, 60.0),
        f("roti", "Roti / phulka (cooked)", 297.0, 9.6, 52.0, 6.0, 7.0, Aisle.GRAINS, 40.0),
        f("oats", "Oats", 389.0, 13.0, 66.0, 7.0, 10.0, Aisle.GRAINS, 40.0),
        f("quinoa", "Quinoa", 368.0, 14.0, 64.0, 6.0, 7.0, Aisle.GRAINS, 50.0),
        f("ragi", "Ragi flour", 328.0, 7.3, 72.0, 1.3, 11.0, Aisle.GRAINS, 50.0),
        f("rava", "Rava / sooji", 348.0, 10.4, 74.0, 0.8, 4.0, Aisle.GRAINS, 50.0),
        f("poha", "Poha", 346.0, 6.6, 77.0, 1.2, 2.0, Aisle.GRAINS, 50.0),
        f("dosa_batter", "Dosa / idli batter", 160.0, 4.5, 33.0, 0.8, 1.5, Aisle.GRAINS, 150.0),
        f("bread_ww", "Whole wheat bread", 247.0, 13.0, 41.0, 3.4, 7.0, Aisle.BAKERY, 60.0),
        f("bran_flakes", "Wheat bran cereal", 355.0, 10.0, 77.0, 2.5, 15.0, Aisle.GRAINS, 40.0),
        f("muesli", "Muesli, no added sugar", 370.0, 10.0, 66.0, 6.0, 8.0, Aisle.GRAINS, 40.0),
        f("millet", "Millet (jowar / bajra)", 350.0, 10.5, 70.0, 3.5, 9.0, Aisle.GRAINS, 60.0),
        // ── Pulses and soy ──
        f("toor_dal", "Toor dal", 343.0, 22.0, 58.0, 1.5, 15.0, Aisle.PULSES, 30.0),
        f("moong_dal", "Moong dal", 348.0, 24.0, 60.0, 1.2, 16.0, Aisle.PULSES, 30.0),
        f("chickpeas", "Chickpeas (kabuli chana)", 364.0, 19.0, 61.0, 6.0, 17.0, Aisle.PULSES, 30.0),
        f("rajma", "Rajma", 333.0, 23.0, 60.0, 0.8, 15.0, Aisle.PULSES, 30.0),
        f("roasted_chana", "Roasted chana", 369.0, 22.0, 58.0, 5.0, 17.0, Aisle.PULSES, 30.0),
        f("sprouts", "Moong sprouts", 30.0, 3.0, 4.2, 0.2, 1.8, Aisle.VEGETABLES, 100.0),
        f("soya_chunks", "Soya chunks", 345.0, 52.0, 33.0, 0.5, 13.0, Aisle.SOY_TOFU, 30.0),
        f("tofu", "Tofu", 76.0, 8.0, 1.9, 4.8, 0.3, Aisle.SOY_TOFU, 100.0),
        // ── Dairy ──
        f("milk_toned", "Milk, toned", 58.0, 3.1, 4.7, 3.0, 0.0, Aisle.DAIRY, 200.0, QuantityUnit.ML),
        f("milk_full", "Milk, full cream", 67.0, 3.2, 4.8, 4.1, 0.0, Aisle.DAIRY, 200.0, QuantityUnit.ML),
        f("curd", "Curd / yogurt", 60.0, 3.1, 4.4, 3.4, 0.0, Aisle.DAIRY, 100.0),
        f("greek_yogurt", "Greek yogurt", 73.0, 10.0, 3.6, 2.0, 0.0, Aisle.DAIRY, 100.0),
        f("paneer", "Paneer", 265.0, 18.3, 1.2, 20.8, 0.0, Aisle.DAIRY, 100.0),
        f("paneer_low", "Paneer, low fat", 180.0, 24.0, 4.0, 8.0, 0.0, Aisle.DAIRY, 100.0),
        f("buttermilk", "Buttermilk / chaas", 25.0, 1.5, 2.5, 1.0, 0.0, Aisle.DAIRY, 200.0, QuantityUnit.ML),
        f("cheese", "Cheese", 350.0, 22.0, 2.0, 28.0, 0.0, Aisle.DAIRY, 20.0),
        f("ghee", "Ghee", 900.0, 0.0, 0.0, 100.0, 0.0, Aisle.OILS, 5.0),
        f("butter", "Butter", 717.0, 0.9, 0.1, 81.0, 0.0, Aisle.DAIRY, 10.0),
        // ── Eggs, meat, fish ──
        f("egg", "Egg, whole", 143.0, 12.6, 0.7, 9.5, 0.0, Aisle.OTHER, 50.0),
        f("egg_white", "Egg white", 52.0, 11.0, 0.7, 0.2, 0.0, Aisle.OTHER, 66.0),
        f("chicken", "Chicken breast", 120.0, 22.5, 0.0, 2.6, 0.0, Aisle.OTHER, 100.0),
        f("fish", "Fish (rohu / basa)", 105.0, 19.0, 0.0, 3.0, 0.0, Aisle.OTHER, 100.0),
        // ── Protein powders ──
        f("whey", "Whey protein", 400.0, 78.0, 8.0, 6.0, 0.0, Aisle.OTHER, 30.0),
        f("plant_protein", "Plant protein powder", 382.0, 73.0, 16.0, 4.4, 4.0, Aisle.OTHER, 45.0),
        // ── Nuts and seeds ──
        f("chia", "Chia seeds", 486.0, 17.0, 42.0, 31.0, 34.0, Aisle.NUTS_SEEDS, 10.0),
        f("flax", "Flax seeds", 534.0, 18.0, 29.0, 42.0, 27.0, Aisle.NUTS_SEEDS, 10.0),
        f("pumpkin_seeds", "Pumpkin seeds", 559.0, 30.0, 11.0, 49.0, 6.0, Aisle.NUTS_SEEDS, 10.0),
        f("sunflower_seeds", "Sunflower seeds", 584.0, 21.0, 20.0, 51.0, 9.0, Aisle.NUTS_SEEDS, 10.0),
        f("almonds", "Almonds", 579.0, 21.0, 22.0, 50.0, 12.0, Aisle.NUTS_SEEDS, 15.0),
        f("walnuts", "Walnuts", 654.0, 15.0, 14.0, 65.0, 7.0, Aisle.NUTS_SEEDS, 15.0),
        f("peanuts", "Peanuts", 567.0, 26.0, 16.0, 49.0, 8.5, Aisle.NUTS_SEEDS, 20.0),
        f("peanut_butter", "Peanut butter", 588.0, 25.0, 20.0, 50.0, 6.0, Aisle.NUTS_SEEDS, 16.0),
        f("makhana", "Makhana", 347.0, 9.7, 77.0, 0.1, 7.6, Aisle.NUTS_SEEDS, 25.0),
        // ── Fruit ──
        f("banana", "Banana", 89.0, 1.1, 23.0, 0.3, 2.6, Aisle.FRUITS, 100.0),
        f("apple", "Apple", 52.0, 0.3, 14.0, 0.2, 2.4, Aisle.FRUITS, 150.0),
        f("orange", "Orange", 47.0, 0.9, 12.0, 0.1, 2.4, Aisle.FRUITS, 100.0),
        f("papaya", "Papaya", 43.0, 0.5, 11.0, 0.3, 1.7, Aisle.FRUITS, 150.0),
        f("pineapple", "Pineapple", 50.0, 0.5, 13.0, 0.1, 1.4, Aisle.FRUITS, 100.0),
        f("grapes", "Grapes", 69.0, 0.7, 18.0, 0.2, 0.9, Aisle.FRUITS, 100.0),
        f("guava", "Guava", 68.0, 2.6, 14.0, 1.0, 5.4, Aisle.FRUITS, 100.0),
        f("pomegranate", "Pomegranate", 83.0, 1.7, 19.0, 1.2, 4.0, Aisle.FRUITS, 100.0),
        f("dates", "Dates", 277.0, 1.8, 75.0, 0.2, 7.0, Aisle.FRUITS, 20.0),
        // ── Vegetables ──
        f("mixed_veg", "Mixed vegetables", 45.0, 2.5, 8.0, 0.3, 3.0, Aisle.VEGETABLES, 150.0),
        f("spinach", "Spinach / palak", 23.0, 2.9, 3.6, 0.4, 2.2, Aisle.VEGETABLES, 100.0),
        f("tomato", "Tomato", 18.0, 0.9, 3.9, 0.2, 1.2, Aisle.VEGETABLES, 100.0),
        f("onion", "Onion", 40.0, 1.1, 9.0, 0.1, 1.7, Aisle.VEGETABLES, 50.0),
        f("cucumber", "Cucumber", 15.0, 0.7, 3.6, 0.1, 0.5, Aisle.VEGETABLES, 100.0),
        f("carrot", "Carrot", 41.0, 0.9, 10.0, 0.2, 2.8, Aisle.VEGETABLES, 100.0),
        f("potato", "Potato", 77.0, 2.0, 17.0, 0.1, 2.2, Aisle.VEGETABLES, 100.0),
        f("sweet_potato", "Sweet potato", 86.0, 1.6, 20.0, 0.1, 3.0, Aisle.VEGETABLES, 100.0),
        f("salad", "Green salad", 20.0, 1.2, 3.5, 0.2, 1.8, Aisle.VEGETABLES, 100.0),
        // ── Other ──
        f("coconut_fresh", "Coconut, fresh", 354.0, 3.3, 15.0, 33.0, 9.0, Aisle.OTHER, 20.0),
        f("jaggery", "Jaggery", 383.0, 0.4, 95.0, 0.1, 0.0, Aisle.OTHER, 10.0),
        f("honey", "Honey", 304.0, 0.3, 82.0, 0.0, 0.0, Aisle.OTHER, 10.0),
        f("coconut_water", "Coconut water", 19.0, 0.7, 3.7, 0.2, 1.1, Aisle.FRUITS, 200.0, QuantityUnit.ML),
    )

    val byId: Map<String, Food> = foods.associateBy { it.id }

    /** Matches every word typed against the name and its options. */
    fun search(query: String, extra: List<Food> = emptyList()): List<Food> {
        val words = ExclusionChecker.normalize(query).split(' ').filter { it.isNotEmpty() }
        val all = extra + foods
        if (words.isEmpty()) return all
        return all.filter { food ->
            val hay = ExclusionChecker.normalize((listOf(food.name) + food.options).joinToString(" "))
            words.all { hay.contains(it) }
        }
    }
}
