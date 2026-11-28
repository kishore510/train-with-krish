package dev.krishnabuilds.fitness.domain.diet

/**
 * Synonyms for each [FoodGroup], in English and the Indian names you actually see
 * in recipes. Matching is whole-word with optional plural "s"/"es" (see
 * [ExclusionChecker]), so "egg" catches "eggs" but never "eggplant".
 *
 * [safePhrases] are removed before a group is checked, so "eggless cake",
 * "coconut milk" or "peanut butter" (for DAIRY) don't cause false rejections. They
 * only apply to their own group: "peanut butter" is still a PEANUT hit.
 *
 * When in doubt a term is included. A false rejection costs one regeneration; a
 * false acceptance breaks someone's diet or triggers an allergy.
 */
object ExclusionCatalog {

    data class Entry(val terms: List<String>, val safePhrases: List<String> = emptyList())

    private val vegKeema = listOf("soya keema", "soy keema", "veg keema", "paneer keema", "vegetable keema", "mushroom keema")

    val entries: Map<FoodGroup, Entry> = mapOf(
        FoodGroup.MEAT to Entry(
            terms = listOf(
                "meat", "mutton", "lamb", "goat", "beef", "veal", "pork", "bacon", "ham", "sausage", "salami",
                "pepperoni", "prosciutto", "chorizo", "keema", "kheema", "gosht", "boti", "nihari", "venison",
                "lard", "bone broth", "meat stock", "beef stock", "rogan josh", "meatball", "mince",
            ),
            safePhrases = vegKeema + listOf("soya mince", "soy mince", "meat-free", "meatless", "mock meat", "plant based meat", "vegan meat"),
        ),
        FoodGroup.POULTRY to Entry(
            terms = listOf("chicken", "turkey", "duck", "quail", "murgh", "murg", "chicken stock"),
            safePhrases = listOf("vegan chicken", "mock chicken"),
        ),
        FoodGroup.FISH to Entry(
            terms = listOf(
                "fish", "salmon", "tuna", "cod", "sardine", "mackerel", "anchovy", "anchovies", "pomfret", "rohu",
                "hilsa", "surmai", "bangda", "basa", "tilapia", "trout", "haddock", "fish sauce", "worcestershire",
                "machli", "machhli", "meen",
            ),
            safePhrases = listOf("vegan fish sauce", "fish-free", "vegan worcestershire"),
        ),
        FoodGroup.SHELLFISH to Entry(
            terms = listOf(
                "prawn", "shrimp", "crab", "lobster", "oyster", "mussel", "clam", "scallop", "squid", "calamari",
                "octopus", "jhinga", "oyster sauce",
            ),
            safePhrases = listOf("oyster mushroom", "vegan oyster sauce", "mushroom oyster sauce", "vegetarian oyster sauce"),
        ),
        FoodGroup.GELATIN to Entry(
            terms = listOf("gelatin", "gelatine", "isinglass", "marshmallow", "jello"),
            safePhrases = listOf("agar", "vegan gelatin", "vegetarian gelatin"),
        ),
        FoodGroup.EGG to Entry(
            terms = listOf(
                "egg", "omelette", "omelet", "frittata", "mayonnaise", "mayo", "meringue", "aioli", "hollandaise",
                "anda", "ande", "quiche", "custard", "albumen", "albumin", "yolk", "egg white", "carbonara",
                "eggnog", "french toast", "brioche", "egg noodles", "pavlova", "souffle", "tiramisu", "mousse",
                "caesar dressing", "tartar sauce", "tartare sauce", "shakshuka",
            ),
            safePhrases = listOf(
                "eggless", "egg-free", "egg free", "without egg", "without eggs", "no egg", "no eggs",
                "egg replacer", "flax egg", "chia egg", "vegan egg",
                "vegan mayo", "vegan mayonnaise", "eggless mayo", "eggless mayonnaise",
                "eggless custard", "eggless mousse", "vegan mousse", "eggless brioche",
            ),
        ),
        FoodGroup.DAIRY to Entry(
            terms = listOf(
                "milk", "paneer", "curd", "dahi", "ghee", "butter", "buttermilk", "cream", "cheese", "yogurt",
                "yoghurt", "khoya", "khoa", "mawa", "malai", "lassi", "raita", "chaas", "chhaas", "chhach",
                "shrikhand", "rabri", "rabdi", "rasmalai", "rasgulla", "whey", "casein", "ricotta", "mozzarella",
                "cheddar", "parmesan", "feta", "kulfi", "ice cream", "makhani", "makhan", "kheer", "basundi",
                "chhena", "chenna", "lactose", "kadhi", "dahi vada", "milk powder", "condensed milk",
            ),
            safePhrases = listOf(
                "coconut milk", "almond milk", "oat milk", "soy milk", "soya milk", "rice milk", "cashew milk",
                "peanut milk", "plant milk", "peanut butter", "almond butter", "cashew butter", "nut butter",
                "seed butter", "cocoa butter", "sunflower butter", "coconut cream", "cashew cream", "vegan cheese",
                "vegan butter", "vegan curd", "vegan yogurt", "coconut yogurt", "coconut yoghurt", "soy yogurt",
                "soy curd", "peanut curd", "dairy-free", "dairy free", "cream of tartar", "vegan ghee",
                "vegan paneer", "milk thistle",
            ),
        ),
        FoodGroup.HONEY to Entry(terms = listOf("honey", "shahad"), safePhrases = listOf("honey-free")),
        FoodGroup.ONION_GARLIC to Entry(
            terms = listOf(
                "onion", "garlic", "shallot", "leek", "chive", "scallion", "spring onion", "pyaz", "pyaaz", "kanda",
                "lehsun", "lahsun", "lasun", "ginger garlic paste",
            ),
            safePhrases = listOf("no onion", "without onion", "onion-free", "no garlic", "without garlic", "garlic-free", "no onion no garlic"),
        ),
        FoodGroup.ROOT_VEGETABLES to Entry(
            terms = listOf(
                "potato", "aloo", "carrot", "gajar", "beetroot", "beet", "radish", "mooli", "turnip", "shalgam",
                "sweet potato", "shakarkandi", "ginger", "adrak", "yam", "suran", "arbi", "colocasia", "onion",
                "garlic",
            ),
            safePhrases = listOf("dry ginger", "ginger powder", "sonth", "saunth"),
        ),
        FoodGroup.MUSHROOM to Entry(terms = listOf("mushroom", "khumb", "khumbi", "shiitake", "portobello", "porcini", "truffle")),
        FoodGroup.ALCOHOL to Entry(
            terms = listOf("wine", "beer", "rum", "vodka", "brandy", "whisky", "whiskey", "sake", "mirin", "liqueur", "gin", "cider"),
            safePhrases = listOf("non-alcoholic", "alcohol-free", "apple cider vinegar", "cider vinegar", "wine vinegar"),
        ),
        FoodGroup.PEANUT to Entry(
            terms = listOf("peanut", "groundnut", "moongphali", "mungfali", "moongfali", "shengdana", "monkey nut", "arachis", "chikki"),
            safePhrases = listOf("peanut-free", "peanut free"),
        ),
        FoodGroup.TREE_NUT to Entry(
            terms = listOf(
                "almond", "badam", "cashew", "kaju", "walnut", "akhrot", "pistachio", "pista", "hazelnut", "pecan",
                "macadamia", "brazil nut", "pine nut", "chilgoza", "praline", "marzipan", "nut", "dry fruit",
                "chestnut", "nutella",
            ),
            safePhrases = listOf("nut-free", "nut free", "water chestnut", "singhara", "tiger nut"),
        ),
        FoodGroup.GLUTEN to Entry(
            terms = listOf(
                "wheat", "atta", "maida", "sooji", "suji", "semolina", "rava", "rawa", "bread", "roti", "chapati",
                "chapatti", "phulka", "paratha", "naan", "kulcha", "bhatura", "puri", "poori", "pasta", "noodles",
                "spaghetti", "macaroni", "barley", "jau", "rye", "couscous", "bulgur", "seitan", "dalia", "daliya",
                "upma", "seviyan", "vermicelli", "soy sauce", "biscuit", "rusk", "cake", "pizza", "bun", "tortilla",
                "wrap", "crouton", "panko", "breadcrumb", "farro", "spelt", "khakhra", "thepla", "malt",
            ),
            safePhrases = listOf(
                "gluten-free", "gluten free", "jowar roti", "bajra roti", "ragi roti", "makki roti",
                "makki ki roti", "rice roti", "akki roti", "jowar bhakri", "bajra bhakri", "rice noodles",
                "rice vermicelli", "rice pasta", "tamari", "gluten-free soy sauce", "corn tortilla", "rice paper",
                "millet roti", "jowar paratha", "ragi paratha",
            ),
        ),
        FoodGroup.SOY to Entry(
            terms = listOf("soy", "soya", "tofu", "edamame", "tempeh", "miso", "nutrela", "soy sauce", "soya chunks", "soybean"),
            safePhrases = listOf("soy-free", "soy free", "coconut aminos"),
        ),
        FoodGroup.SESAME to Entry(
            terms = listOf("sesame", "til", "tahini", "gingelly", "ellu"),
            safePhrases = listOf("sesame-free", "sesame free"),
        ),
        FoodGroup.MUSTARD to Entry(
            terms = listOf("mustard", "sarson", "rai", "kasundi"),
            safePhrases = listOf("mustard-free"),
        ),
    )

    fun termsFor(group: FoodGroup): List<String> = entries.getValue(group).terms
}
