package dev.krishnabuilds.fitness.domain.diet

import kotlinx.serialization.Serializable

/** How much someone likes a food. Anything not marked is [FINE]. */
@Serializable
enum class Liking(val label: String) {
    LOVE("Love"),
    FINE("Fine"),
    AVOID("Avoid"),
}

@Serializable
enum class FoodCategory(val label: String, val plainLabel: String = label) {
    MEAT_FISH("Meat, fish & eggs"),
    VEG_PROTEIN("Paneer, tofu & pulses", "Tofu, beans & lentils"),
    VEGETABLE("Vegetables"),
    FRUIT("Fruit"),
}

/** Which kitchens a food belongs to, so the likes list only shows foods someone would
 *  recognise: bottle gourd means little to a British cook, parsnip little to an Indian one. */
enum class FoodReach {
    /** Everyday almost anywhere. */
    EVERYWHERE,
    /** Mostly found in Indian cooking; shown when an Indian cuisine is picked. */
    INDIAN,
    /** Mostly found in British, European and other non-Indian cooking. */
    OTHER,
}

/**
 * Foods someone can mark Love, Fine or Avoid. [terms] are matched the same way as
 * the exclusion catalogue (whole words, optional plural, accents ignored), after
 * [safePhrases] are taken out, so "patta gobi" (cabbage) doesn't count as
 * cauliflower and "chicken drumstick" doesn't count as drumstick (moringa).
 *
 * [needs] is the food group a diet must allow for the item to apply: chicken means
 * nothing to a vegetarian, so it's hidden and ignored for them.
 *
 * [plainLabel] drops the Hindi or Tamil name for someone who eats no Indian cuisine,
 * and [reach] hides foods that don't belong to their kitchens. Hiding never drops a
 * mark: a hidden food marked Avoid is still kept out.
 *
 * Avoid is enforced in code like an exclusion; Love and Fine steer the prompt, and
 * for meat and fish Love is also checked across the week
 * (see [dev.krishnabuilds.fitness.domain.plan.MealPreferenceRules]).
 */
@Serializable
enum class FoodItem(
    val label: String,
    val category: FoodCategory,
    val terms: List<String>,
    val safePhrases: List<String> = emptyList(),
    val needs: FoodGroup? = null,
    val plainLabel: String = label,
    val reach: FoodReach = FoodReach.EVERYWHERE,
) {
    // Meat, fish and eggs. Terms name one animal only: "keema" or "sausage" alone
    // could be anything, which is why a profile that avoids some meats must have the
    // meat named (MealPreferenceRules.unnamedMeat).
    CHICKEN("Chicken", FoodCategory.MEAT_FISH, listOf("chicken", "murgh", "murg", "chicken stock"), listOf("vegan chicken", "mock chicken"), FoodGroup.POULTRY),
    TURKEY("Turkey", FoodCategory.MEAT_FISH, listOf("turkey"), needs = FoodGroup.POULTRY),
    DUCK("Duck", FoodCategory.MEAT_FISH, listOf("duck"), needs = FoodGroup.POULTRY),
    LAMB("Lamb, mutton & goat", FoodCategory.MEAT_FISH, listOf("lamb", "mutton", "goat", "rogan josh", "raan"), listOf("lamb s lettuce", "lambs lettuce", "goat cheese", "goats cheese", "goat s cheese"), FoodGroup.MEAT),
    BEEF("Beef & veal", FoodCategory.MEAT_FISH, listOf("beef", "veal", "brisket"), needs = FoodGroup.MEAT),
    PORK("Pork, ham & bacon", FoodCategory.MEAT_FISH, listOf("pork", "bacon", "ham", "prosciutto", "pancetta", "chorizo", "lard", "gammon"), needs = FoodGroup.MEAT),
    OTHER_MEAT("Other meat (venison, rabbit, quail)", FoodCategory.MEAT_FISH, listOf("venison", "rabbit", "quail", "pheasant"), needs = FoodGroup.MEAT),
    FISH("Fish", FoodCategory.MEAT_FISH, ExclusionCatalog.termsFor(FoodGroup.FISH), listOf("vegan fish sauce", "fish-free", "vegan worcestershire"), FoodGroup.FISH),
    SHELLFISH("Prawns & shellfish", FoodCategory.MEAT_FISH, ExclusionCatalog.termsFor(FoodGroup.SHELLFISH), listOf("oyster mushroom", "vegan oyster sauce", "mushroom oyster sauce", "vegetarian oyster sauce"), FoodGroup.SHELLFISH),
    EGG("Eggs", FoodCategory.MEAT_FISH, listOf("egg", "omelette", "omelet", "frittata", "anda", "ande", "bhurji", "shakshuka", "yolk", "egg white"), listOf("eggless", "egg-free", "egg free", "paneer bhurji", "tofu bhurji", "soya bhurji", "flax egg", "chia egg", "vegan egg"), FoodGroup.EGG),

    // Vegetarian proteins.
    PANEER("Paneer", FoodCategory.VEG_PROTEIN, listOf("paneer", "chhena", "chenna"), listOf("vegan paneer", "tofu paneer"), FoodGroup.DAIRY, reach = FoodReach.INDIAN),
    TOFU("Tofu", FoodCategory.VEG_PROTEIN, listOf("tofu"), needs = FoodGroup.SOY),
    SOYA_CHUNKS("Soya chunks", FoodCategory.VEG_PROTEIN, listOf("soya chunks", "soy chunks", "nutrela", "soya keema", "soya granules", "soya mince", "soy mince", "tvp"), needs = FoodGroup.SOY, plainLabel = "Soya mince & chunks"),
    RAJMA("Rajma (kidney beans)", FoodCategory.VEG_PROTEIN, listOf("rajma", "kidney bean"), plainLabel = "Kidney beans"),
    CHANA("Chana & chickpeas", FoodCategory.VEG_PROTEIN, listOf("chana", "chickpea", "chole", "chhole", "kabuli chana", "hummus", "falafel"), listOf("chana dal", "besan", "chana flour"), plainLabel = "Chickpeas"),
    MOONG("Moong dal", FoodCategory.VEG_PROTEIN, listOf("moong", "mung", "green gram"), listOf("moong dal halwa"), reach = FoodReach.INDIAN),
    MASOOR("Masoor dal", FoodCategory.VEG_PROTEIN, listOf("masoor", "red lentil"), plainLabel = "Red lentils"),
    TOOR("Toor dal", FoodCategory.VEG_PROTEIN, listOf("toor", "tuvar", "arhar", "pigeon pea"), reach = FoodReach.INDIAN),
    LENTILS("Green & brown lentils", FoodCategory.VEG_PROTEIN, listOf("green lentil", "brown lentil", "puy lentil", "beluga lentil"), reach = FoodReach.OTHER),
    BEANS("Beans (black, butter, baked)", FoodCategory.VEG_PROTEIN, listOf("black bean", "butter bean", "cannellini", "haricot", "baked beans", "pinto bean", "borlotti", "refried beans", "black eyed bean"), reach = FoodReach.OTHER),
    URAD("Urad dal", FoodCategory.VEG_PROTEIN, listOf("urad", "black gram", "dal makhani"), reach = FoodReach.INDIAN),

    // Vegetables.
    OKRA("Okra (bhindi)", FoodCategory.VEGETABLE, listOf("okra", "bhindi", "lady finger", "ladies finger", "vendakka"), plainLabel = "Okra"),
    AUBERGINE("Aubergine (baingan)", FoodCategory.VEGETABLE, listOf("aubergine", "baingan", "brinjal", "eggplant", "bharta", "vangi"), plainLabel = "Aubergine"),
    CAULIFLOWER("Cauliflower", FoodCategory.VEGETABLE, listOf("cauliflower", "gobi", "gobhi", "phool gobi"), listOf("patta gobi", "patta gobhi", "band gobi", "bandh gobi", "bandhgobi")),
    CABBAGE("Cabbage", FoodCategory.VEGETABLE, listOf("cabbage", "patta gobi", "patta gobhi", "band gobi", "bandh gobi", "coleslaw")),
    BROCCOLI("Broccoli", FoodCategory.VEGETABLE, listOf("broccoli")),
    SPINACH("Spinach (palak)", FoodCategory.VEGETABLE, listOf("spinach", "palak", "saag"), plainLabel = "Spinach"),
    METHI("Fenugreek leaves (methi)", FoodCategory.VEGETABLE, listOf("methi", "fenugreek leaves", "kasuri methi"), listOf("methi seeds", "fenugreek seeds", "methi dana"), reach = FoodReach.INDIAN),
    BITTER_GOURD("Bitter gourd (karela)", FoodCategory.VEGETABLE, listOf("bitter gourd", "karela", "pavakkai"), reach = FoodReach.INDIAN),
    BOTTLE_GOURD("Bottle gourd (lauki)", FoodCategory.VEGETABLE, listOf("bottle gourd", "lauki", "doodhi", "dudhi", "ghiya", "sorakaya"), reach = FoodReach.INDIAN),
    RIDGE_GOURD("Ridge gourd (turai)", FoodCategory.VEGETABLE, listOf("ridge gourd", "turai", "tori", "turiya", "beerakaya"), reach = FoodReach.INDIAN),
    PUMPKIN("Pumpkin & squash", FoodCategory.VEGETABLE, listOf("pumpkin", "kaddu", "squash", "butternut"), listOf("pumpkin seeds")),
    COURGETTE("Courgette (zucchini)", FoodCategory.VEGETABLE, listOf("courgette", "zucchini")),
    PEAS("Peas (matar)", FoodCategory.VEGETABLE, listOf("pea", "green peas", "matar", "mattar", "mutter"), listOf("chickpea", "pigeon pea", "black eyed pea"), plainLabel = "Peas"),
    GREEN_BEANS("Green beans", FoodCategory.VEGETABLE, listOf("green beans", "french beans", "runner beans", "string beans", "beans poriyal")),
    CAPSICUM("Capsicum (bell pepper)", FoodCategory.VEGETABLE, listOf("capsicum", "bell pepper", "shimla mirch"), plainLabel = "Peppers (bell pepper)"),
    CARROT("Carrot", FoodCategory.VEGETABLE, listOf("carrot", "gajar"), needs = FoodGroup.ROOT_VEGETABLES),
    BEETROOT("Beetroot", FoodCategory.VEGETABLE, listOf("beetroot", "beet", "chukandar"), needs = FoodGroup.ROOT_VEGETABLES),
    POTATO("Potato", FoodCategory.VEGETABLE, listOf("potato", "aloo", "alu"), listOf("sweet potato"), FoodGroup.ROOT_VEGETABLES),
    SWEET_POTATO("Sweet potato", FoodCategory.VEGETABLE, listOf("sweet potato", "shakarkandi"), needs = FoodGroup.ROOT_VEGETABLES),
    TOMATO("Tomato", FoodCategory.VEGETABLE, listOf("tomato", "tamatar"), listOf("tomato ketchup")),
    CUCUMBER("Cucumber", FoodCategory.VEGETABLE, listOf("cucumber", "kheera", "kakdi")),
    CORN("Sweetcorn", FoodCategory.VEGETABLE, listOf("corn", "sweetcorn", "sweet corn", "bhutta", "makka"), listOf("corn flour", "cornflour", "corn starch", "cornstarch", "corn flakes", "cornflakes", "makki atta", "makki roti", "makki ki roti", "pop corn")),
    MUSHROOM("Mushroom", FoodCategory.VEGETABLE, ExclusionCatalog.termsFor(FoodGroup.MUSHROOM), needs = FoodGroup.MUSHROOM),
    RADISH("Radish (mooli)", FoodCategory.VEGETABLE, listOf("radish", "mooli"), needs = FoodGroup.ROOT_VEGETABLES, plainLabel = "Radish"),
    DRUMSTICK("Drumstick (moringa)", FoodCategory.VEGETABLE, listOf("drumstick", "moringa", "murungakkai", "sahjan"), listOf("chicken drumstick", "drumstick chicken", "turkey drumstick"), reach = FoodReach.INDIAN),
    JACKFRUIT("Jackfruit (kathal)", FoodCategory.VEGETABLE, listOf("jackfruit", "kathal", "chakka"), plainLabel = "Jackfruit"),
    RAW_BANANA("Raw banana", FoodCategory.VEGETABLE, listOf("raw banana", "kacha kela", "kachha kela", "plantain", "vazhakkai"), plainLabel = "Plantain"),

    KALE("Kale", FoodCategory.VEGETABLE, listOf("kale", "cavolo nero"), reach = FoodReach.OTHER),
    ASPARAGUS("Asparagus", FoodCategory.VEGETABLE, listOf("asparagus"), reach = FoodReach.OTHER),
    BRUSSELS_SPROUTS("Brussels sprouts", FoodCategory.VEGETABLE, listOf("brussels sprout", "brussel sprout"), reach = FoodReach.OTHER),
    LEEK("Leek", FoodCategory.VEGETABLE, listOf("leek"), reach = FoodReach.OTHER),
    CELERY("Celery", FoodCategory.VEGETABLE, listOf("celery"), listOf("celery salt", "celery seed"), reach = FoodReach.OTHER),
    PARSNIP("Parsnip", FoodCategory.VEGETABLE, listOf("parsnip"), needs = FoodGroup.ROOT_VEGETABLES, reach = FoodReach.OTHER),
    SWEDE("Swede & turnip", FoodCategory.VEGETABLE, listOf("swede", "turnip", "rutabaga"), needs = FoodGroup.ROOT_VEGETABLES, reach = FoodReach.OTHER),
    SALAD_LEAVES("Salad leaves", FoodCategory.VEGETABLE, listOf("lettuce", "rocket", "arugula", "salad leaves", "mixed leaves", "romaine", "watercress"), reach = FoodReach.OTHER),

    // Fruit.
    BANANA("Banana", FoodCategory.FRUIT, listOf("banana", "kela"), listOf("raw banana", "kacha kela", "kachha kela")),
    APPLE("Apple", FoodCategory.FRUIT, listOf("apple", "seb"), listOf("apple cider vinegar", "cider vinegar", "custard apple")),
    MANGO("Mango", FoodCategory.FRUIT, listOf("mango", "aam"), listOf("raw mango powder", "aam papad")),
    PAPAYA("Papaya", FoodCategory.FRUIT, listOf("papaya", "papita")),
    ORANGE("Orange", FoodCategory.FRUIT, listOf("orange", "santra", "mosambi", "sweet lime", "clementine", "satsuma", "mandarin"), listOf("orange zest")),
    GRAPES("Grapes", FoodCategory.FRUIT, listOf("grape", "angoor"), listOf("grapeseed oil")),
    POMEGRANATE("Pomegranate", FoodCategory.FRUIT, listOf("pomegranate", "anar", "anardana")),
    GUAVA("Guava", FoodCategory.FRUIT, listOf("guava", "amrood", "peru")),
    PINEAPPLE("Pineapple", FoodCategory.FRUIT, listOf("pineapple", "ananas")),
    WATERMELON("Watermelon", FoodCategory.FRUIT, listOf("watermelon", "tarbooz", "tarbuj")),
    MELON("Melon", FoodCategory.FRUIT, listOf("melon", "muskmelon", "cantaloupe", "kharbooza", "honeydew")),
    BERRIES("Berries", FoodCategory.FRUIT, listOf("berry", "berries", "strawberry", "strawberries", "blueberry", "blueberries", "raspberry", "raspberries", "blackberry", "blackberries", "mulberry", "mulberries")),
    PEAR("Pear", FoodCategory.FRUIT, listOf("pear", "nashpati")),
    KIWI("Kiwi", FoodCategory.FRUIT, listOf("kiwi")),
    CHIKOO("Chikoo (sapota)", FoodCategory.FRUIT, listOf("chikoo", "chiku", "sapota", "sapodilla"), reach = FoodReach.INDIAN),
    DATES("Dates", FoodCategory.FRUIT, listOf("dates", "khajur", "khajoor", "medjool")),
    FIGS("Figs", FoodCategory.FRUIT, listOf("fig", "anjeer", "anjir")),
    COCONUT("Coconut", FoodCategory.FRUIT, listOf("coconut", "nariyal", "copra", "kopra")),
    AVOCADO("Avocado", FoodCategory.FRUIT, listOf("avocado", "guacamole")),
    PLUM("Plums", FoodCategory.FRUIT, listOf("plum", "prune", "damson"), listOf("plum tomato"), reach = FoodReach.OTHER),
    CHERRIES("Cherries", FoodCategory.FRUIT, listOf("cherry", "cherries"), listOf("cherry tomato", "cherry tomatoes"), reach = FoodReach.OTHER),
    ;

    /** Meat or fish: what the weekly "loved share" counts. Eggs aren't counted. */
    val isMeatOrFish: Boolean get() = category == FoodCategory.MEAT_FISH && this != EGG

    companion object {
        fun inCategory(category: FoodCategory): List<FoodItem> = entries.filter { it.category == category }
        val meatAndFish: List<FoodItem> get() = entries.filter { it.isMeatOrFish }
    }
}

/** True when this profile's diet allows [item] at all (chicken is irrelevant to a vegetarian). */
fun DietRules.allows(item: FoodItem): Boolean = item.needs == null || item.needs !in effectiveGroups

/** True when [item] belongs to this profile's kitchens (see [FoodReach]). */
fun DietRules.recognises(item: FoodItem): Boolean = when (item.reach) {
    FoodReach.EVERYWHERE -> true
    FoodReach.INDIAN -> eatsIndian
    FoodReach.OTHER -> eatsOther
}

/** Foods the likes list offers: the diet allows them and they belong to its cuisines.
 *  A food already marked stays offered, so a mark can always be taken off. */
fun DietRules.offers(item: FoodItem): Boolean = allows(item) && (recognises(item) || item in likings)

/** The name to show: with its Indian name for someone who cooks Indian food, plain otherwise. */
fun DietRules.labelOf(item: FoodItem): String = if (eatsIndian) item.label else item.plainLabel

fun DietRules.labelOf(category: FoodCategory): String = if (eatsIndian) category.label else category.plainLabel

/** The profile's mark for [item]; unmarked is Fine. */
fun DietRules.liking(item: FoodItem): Liking = likings[item] ?: Liking.FINE

/** Items marked [level] that this diet allows, in catalogue order. */
fun DietRules.marked(level: Liking): List<FoodItem> = FoodItem.entries.filter { allows(it) && likings[it] == level }

/** Sets one mark; Fine is the default, so it's stored as no mark. */
fun DietRules.withLiking(item: FoodItem, level: Liking): DietRules =
    copy(likings = if (level == Liking.FINE) likings - item else likings + (item to level))

/**
 * "Only these meats": every meat or fish this diet allows that isn't marked Love or
 * Fine on purpose becomes Avoid. [keep] are the ones the person picked.
 */
fun DietRules.onlyTheseMeats(keep: Set<FoodItem>): DietRules {
    val next = likings.toMutableMap()
    FoodItem.meatAndFish.filter { allows(it) }.forEach { item ->
        if (item in keep) { if (next[item] == Liking.AVOID) next.remove(item) } else next[item] = Liking.AVOID
    }
    return copy(likings = next)
}

/** Vegetables this diet still has once Avoids are taken out, for a variety warning.
 *  Only ones from its own kitchens count: bottle gourd doesn't widen a British menu. */
fun DietRules.vegetablesLeft(): Int = FoodItem.inCategory(FoodCategory.VEGETABLE).count { allows(it) && recognises(it) && liking(it) != Liking.AVOID }

/** Below this many vegetables, the profile editor warns about fibre and micronutrients. */
const val NARROW_VEGETABLE_LIST = 10
