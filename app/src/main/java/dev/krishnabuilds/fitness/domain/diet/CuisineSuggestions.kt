package dev.krishnabuilds.fitness.domain.diet

import dev.krishnabuilds.fitness.domain.profile.Ethnicity

/**
 * A starting point for a new profile's food, from the background picked on the same
 * screen. Background isn't what someone eats, so this only pre-selects: the person
 * sees the cuisines and diet straight away and can change them, and once they have,
 * a later change of background leaves them alone (see ProfileEditViewModel).
 */
object CuisineSuggestions {

    /** Cuisines to pre-select. Null (prefer not to say) keeps the app's defaults. */
    fun cuisinesFor(ethnicity: Ethnicity?): Set<Cuisine> = when (ethnicity) {
        null -> Cuisine.DEFAULT
        Ethnicity.ASIAN_INDIAN -> setOf(Cuisine.NORTH_INDIAN, Cuisine.SOUTH_INDIAN)
        Ethnicity.ASIAN_PAKISTANI -> setOf(Cuisine.NORTH_INDIAN, Cuisine.MIDDLE_EASTERN)
        Ethnicity.ASIAN_BANGLADESHI -> setOf(Cuisine.EAST_INDIAN, Cuisine.NORTH_INDIAN)
        Ethnicity.ASIAN_SRI_LANKAN -> setOf(Cuisine.SOUTH_INDIAN)
        Ethnicity.ASIAN_CHINESE -> setOf(Cuisine.EAST_ASIAN)
        Ethnicity.ASIAN_OTHER -> setOf(Cuisine.EAST_ASIAN, Cuisine.BRITISH)
        Ethnicity.BLACK_AFRICAN, Ethnicity.BLACK_CARIBBEAN -> setOf(Cuisine.AFRICAN_CARIBBEAN, Cuisine.BRITISH)
        Ethnicity.MIDDLE_EASTERN -> setOf(Cuisine.MIDDLE_EASTERN, Cuisine.MEDITERRANEAN)
        Ethnicity.WHITE -> setOf(Cuisine.BRITISH, Cuisine.CONTINENTAL, Cuisine.MEDITERRANEAN)
        Ethnicity.HISPANIC -> setOf(Cuisine.LATIN_AMERICAN, Cuisine.MEDITERRANEAN)
        Ethnicity.MIXED, Ethnicity.OTHER -> setOf(Cuisine.BRITISH, Cuisine.MEDITERRANEAN, Cuisine.NORTH_INDIAN)
    }

    /**
     * The diet to start from. Vegetarian stays the default for Indian backgrounds (and
     * for "prefer not to say"), as before; for everyone else it's non-vegetarian, so
     * the meat choices show up in the likes list. One tap changes it either way.
     */
    fun dietFor(ethnicity: Ethnicity?): DietType =
        if (ethnicity == null || ethnicity == Ethnicity.ASIAN_INDIAN) DietType.VEGETARIAN else DietType.NON_VEGETARIAN
}
