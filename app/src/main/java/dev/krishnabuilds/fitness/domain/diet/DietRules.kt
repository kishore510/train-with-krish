package dev.krishnabuilds.fitness.domain.diet

import kotlinx.serialization.Serializable

/** Groups of foods a profile can exclude. Each group has a list of synonyms in
 *  [ExclusionCatalog]. Diet types and allergies are both expressed as groups, so a
 *  single checker enforces all of them. */
@Serializable
enum class FoodGroup(val label: String) {
    MEAT("Meat"),
    POULTRY("Poultry"),
    FISH("Fish"),
    SHELLFISH("Shellfish"),
    GELATIN("Gelatin"),
    EGG("Egg"),
    DAIRY("Dairy"),
    HONEY("Honey"),
    ONION_GARLIC("Onion & garlic"),
    ROOT_VEGETABLES("Root vegetables"),
    MUSHROOM("Mushroom"),
    ALCOHOL("Alcohol"),
    PEANUT("Peanut"),
    TREE_NUT("Tree nuts"),
    GLUTEN("Gluten"),
    SOY("Soy"),
    SESAME("Sesame"),
    MUSTARD("Mustard"),
}

@Serializable
enum class DietType(val label: String, val blurb: String, val implied: Set<FoodGroup>) {
    VEGETARIAN(
        "Vegetarian", "No meat, fish or egg. Dairy is fine.",
        setOf(FoodGroup.MEAT, FoodGroup.POULTRY, FoodGroup.FISH, FoodGroup.SHELLFISH, FoodGroup.GELATIN, FoodGroup.EGG),
    ),
    EGGETARIAN(
        "Eggetarian", "Vegetarian plus eggs.",
        setOf(FoodGroup.MEAT, FoodGroup.POULTRY, FoodGroup.FISH, FoodGroup.SHELLFISH, FoodGroup.GELATIN),
    ),
    VEGAN(
        "Vegan", "No animal products at all.",
        setOf(
            FoodGroup.MEAT, FoodGroup.POULTRY, FoodGroup.FISH, FoodGroup.SHELLFISH, FoodGroup.GELATIN,
            FoodGroup.EGG, FoodGroup.DAIRY, FoodGroup.HONEY,
        ),
    ),
    JAIN(
        "Jain", "Vegetarian without onion, garlic or root vegetables.",
        setOf(
            FoodGroup.MEAT, FoodGroup.POULTRY, FoodGroup.FISH, FoodGroup.SHELLFISH, FoodGroup.GELATIN,
            FoodGroup.EGG, FoodGroup.HONEY, FoodGroup.ONION_GARLIC, FoodGroup.ROOT_VEGETABLES,
            FoodGroup.MUSHROOM, FoodGroup.ALCOHOL,
        ),
    ),
    PESCATARIAN("Pescatarian", "Fish and seafood, no meat.", setOf(FoodGroup.MEAT, FoodGroup.POULTRY, FoodGroup.GELATIN)),
    NON_VEGETARIAN("Non-vegetarian", "Everything.", emptySet()),
}

@Serializable
enum class Allergen(val label: String, val groups: Set<FoodGroup>) {
    PEANUT("Peanut", setOf(FoodGroup.PEANUT)),
    TREE_NUT("Tree nuts", setOf(FoodGroup.TREE_NUT)),
    DAIRY("Dairy / lactose", setOf(FoodGroup.DAIRY)),
    GLUTEN("Gluten", setOf(FoodGroup.GLUTEN)),
    SOY("Soy", setOf(FoodGroup.SOY)),
    SESAME("Sesame", setOf(FoodGroup.SESAME)),
    MUSTARD("Mustard", setOf(FoodGroup.MUSTARD)),
    EGG("Egg", setOf(FoodGroup.EGG)),
    FISH("Fish", setOf(FoodGroup.FISH)),
    SHELLFISH("Shellfish", setOf(FoodGroup.SHELLFISH)),
}

/**
 * Cuisines a profile enjoys. They steer the AI prompt and the built-in dishes, and
 * [indian] decides which food names the likes list shows (see [eatsIndian]).
 * Stored by name, so new entries can be added but none renamed or removed.
 */
@Serializable
enum class Cuisine(val label: String, val indian: Boolean = false) {
    NORTH_INDIAN("North Indian", indian = true),
    SOUTH_INDIAN("South Indian", indian = true),
    WEST_INDIAN("Gujarati / Maharashtrian", indian = true),
    EAST_INDIAN("Bengali / East", indian = true),
    INDO_CHINESE("Indo-Chinese", indian = true),
    BRITISH("British & Irish"),
    CONTINENTAL("Continental"),
    MEDITERRANEAN("Mediterranean"),
    EAST_ASIAN("Chinese & East Asian"),
    MIDDLE_EASTERN("Middle Eastern"),
    AFRICAN_CARIBBEAN("African & Caribbean"),
    LATIN_AMERICAN("Mexican & Latin American"),
    ;

    companion object {
        val DEFAULT: Set<Cuisine> = setOf(NORTH_INDIAN, SOUTH_INDIAN)
    }
}

/** Food groups a profile can choose to exclude on top of its diet type. Allergens
 *  are picked separately because they are safety-critical. */
val SelectableExclusions: List<FoodGroup> = listOf(
    FoodGroup.EGG, FoodGroup.DAIRY, FoodGroup.ONION_GARLIC, FoodGroup.ROOT_VEGETABLES,
    FoodGroup.MUSHROOM, FoodGroup.HONEY, FoodGroup.GELATIN, FoodGroup.ALCOHOL,
    FoodGroup.MEAT, FoodGroup.POULTRY, FoodGroup.FISH, FoodGroup.SHELLFISH,
)

/** The structured diet rules of one profile. Never free text, so every rule can be
 *  enforced in code as well as in the prompt. */
@Serializable
data class DietRules(
    val dietType: DietType = DietType.VEGETARIAN,
    val exclusions: Set<FoodGroup> = emptySet(),
    val customExclusions: List<String> = emptyList(),
    val allergies: Set<Allergen> = emptySet(),
    val cuisines: Set<Cuisine> = Cuisine.DEFAULT,
    val maxCookMinutes: Int = 30,
    /** Null means "work it out from my weight and goal". */
    val proteinTargetG: Int? = null,
    val mealsPerDay: Int = 4,
    /** Love / Avoid marks per food; unmarked foods are Fine. Avoid is enforced in code,
     *  but kept apart from [exclusions] and [allergies], which never relax. */
    val likings: Map<FoodItem, Liking> = emptyMap(),
) {
    /** Indian food names make sense to this person: an Indian cuisine is picked, or none is. */
    val eatsIndian: Boolean get() = cuisines.isEmpty() || cuisines.any { it.indian }

    /** Some non-Indian cuisine is picked, so everyday Western foods belong in the likes list. */
    val eatsOther: Boolean get() = cuisines.any { !it.indian }

    /** Everything this profile must never be served: diet type, explicit
     *  exclusions and allergies combined. */
    val effectiveGroups: Set<FoodGroup>
        get() = dietType.implied + exclusions + allergies.flatMap { it.groups }

    companion object {
        val MEALS_PER_DAY_RANGE = 3..6
        val COOK_MINUTE_CHOICES = listOf(15, 20, 30, 45, 60)
    }
}
