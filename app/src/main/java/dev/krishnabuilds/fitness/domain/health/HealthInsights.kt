package dev.krishnabuilds.fitness.domain.health

import dev.krishnabuilds.fitness.domain.diet.DietType
import dev.krishnabuilds.fitness.domain.profile.Ethnicity
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import kotlin.math.floor

/** Where each rule's numbers come from, shown under the insight. */
object HealthSources {
    const val NICE_BMI = "NICE obesity guidance (2022 update): lower BMI thresholds for some ethnic groups"
    const val WHO_ASIA = "WHO expert consultation on BMI in Asian populations (2004)"
    const val NICE_WHTR = "NICE: waist-to-height ratio (2022)"
    const val IDF_WAIST = "International Diabetes Federation: waist cut-offs by ethnic group"
    const val WHO_WHR = "WHO: waist circumference and waist-to-hip ratio (2008)"
    const val DIABETES_UK = "Diabetes UK: type 2 diabetes risk factors"
    const val NHS_VITAMIN_D = "NHS: vitamin D"
    const val NHS_VEG = "NHS: the vegetarian and vegan diet"
    const val NHS_IRON = "NHS: iron, and iron deficiency anaemia"
    const val CMO_ACTIVITY = "UK Chief Medical Officers' physical activity guidelines (2019)"
    const val NHS_BONES = "NHS and Royal Osteoporosis Society: bone health"
    const val NAVY = "US Navy circumference method (an estimate, typically within 3–4 %)"
}

enum class InsightKind {
    /** Good to know; nothing to do. */
    INFO,
    /** Something worth changing in day-to-day habits. */
    SUGGESTION,
    /** Worth raising with a GP or doctor. */
    CHECK,
}

data class Insight(val id: String, val kind: InsightKind, val title: String, val body: String, val source: String)

/** What the insights need: the profile plus the latest tape measurements, all optional. */
data class HealthInput(
    val sex: Sex,
    val age: Int,
    val heightCm: Double,
    val weightKg: Double,
    val ethnicity: Ethnicity?,
    val goal: Goal,
    val dietType: DietType,
    val workoutDaysPerWeek: Int,
    val waistCm: Double? = null,
    val hipCm: Double? = null,
    val neckCm: Double? = null,
)

data class BodyReport(
    val bmi: BmiResult,
    val waistToHeight: RatioResult?,
    val waistToHip: RatioResult?,
    val waist: RatioResult?,
    val bodyFatEstimate: Double?,
    /** Waist below which waist-to-height is healthy: half the height. */
    val waistTargetCm: Int,
    /** Most important first: checks, then suggestions, then information. */
    val insights: List<Insight>,
)

/**
 * Rules that turn the profile and measurements into a few plain-language notes. Each one
 * cites its source and is worded as "worth a check", never as a diagnosis. Nothing here
 * changes plan targets.
 */
object HealthInsights {
    private val PLANT_BASED = setOf(DietType.VEGETARIAN, DietType.EGGETARIAN, DietType.VEGAN, DietType.JAIN)
    private const val LOWER_BAND_GROUPS = "South Asian, Chinese, other Asian, Middle Eastern, Black African or African-Caribbean"

    /** "Asian – Indian" reads as "Asian Indian" in a sentence. */
    private fun background(e: Ethnicity): String =
        if (e == Ethnicity.ASIAN_OTHER) "other Asian" else e.label.replace(" – ", " ").replace(" / ", " or ")

    fun report(input: HealthInput): BodyReport {
        val bmi = BodyMetrics.bmiResult(input.weightKg, input.heightCm, input.ethnicity)
        val whtr = input.waistCm?.let { BodyMetrics.waistToHeight(it, input.heightCm) }
        val whr = if (input.waistCm != null && input.hipCm != null) BodyMetrics.waistToHip(input.waistCm, input.hipCm, input.sex) else null
        val waist = input.waistCm?.let { BodyMetrics.waist(it, input.sex, input.ethnicity) }
        val fat = BodyMetrics.navyBodyFat(input.sex, input.heightCm, input.neckCm, input.waistCm, input.hipCm)
        val insights = buildList {
            addAll(bmiInsights(input, bmi, whtr))
            whtr?.let { add(waistInsight(input, it, waist)) }
            diabetesInsight(input, bmi, whtr, waist)?.let(::add)
            add(vitaminD(input))
            dietInsights(input).forEach(::add)
            addAll(ageInsights(input))
        }.sortedByDescending { it.kind.ordinal }
        return BodyReport(bmi, whtr, whr, waist, fat, floor(input.heightCm / 2).toInt(), insights)
    }

    private fun bmiInsights(input: HealthInput, bmi: BmiResult, whtr: RatioResult?): List<Insight> = buildList {
        val range = "${bmi.healthyKg.start}–${bmi.healthyKg.endInclusive} kg"
        val bands = when {
            input.ethnicity == null ->
                "These are the standard bands (overweight from 25, obesity from 30). For people of $LOWER_BAND_GROUPS background, " +
                    "health risks start at a lower BMI, so overweight starts at 23 and obesity at 27.5. Add your background in your profile to use the right ones."
            bmi.lowerBands ->
                "For people of ${background(input.ethnicity)} background, health risks such as type 2 diabetes start at a lower BMI, " +
                    "so overweight starts at 23 (not 25) and obesity at 27.5 (not 30)."
            else -> "Standard bands: overweight from 25, obesity from 30."
        }
        val caveat = if (whtr == null) " BMI can't tell muscle from fat, so add a waist measurement: it says more." else ""
        add(
            Insight(
                "bmi", InsightKind.INFO,
                "BMI ${"%.1f".format(bmi.bmi)}: ${bmi.category.label.lowercase()}",
                "A healthy weight for your height is about $range. $bands$caveat",
                if (bmi.lowerBands || input.ethnicity == null) "${HealthSources.NICE_BMI}; ${HealthSources.WHO_ASIA}" else HealthSources.NICE_BMI,
            ),
        )
        when (bmi.category) {
            BmiCategory.UNDERWEIGHT -> add(
                Insight(
                    "bmi_low", InsightKind.CHECK, "Below the healthy weight range",
                    (if (input.goal == Goal.LOSE_FAT) "Your goal is fat loss, but your BMI is under 18.5. A calorie deficit isn't a good idea here. " else "") +
                        "Being underweight can affect bones, hormones and immunity. It's worth talking to your GP.",
                    HealthSources.NICE_BMI,
                ),
            )
            BmiCategory.OBESE -> add(
                Insight(
                    "bmi_high", InsightKind.CHECK, "Support is available",
                    "At this BMI, losing even 5–10 % of your weight brings real health benefits. Your GP can check blood pressure, " +
                        "blood sugar and cholesterol, and tell you about local weight-management support.",
                    HealthSources.NICE_BMI,
                ),
            )
            else -> Unit
        }
    }

    private fun waistInsight(input: HealthInput, whtr: RatioResult, waist: RatioResult?): Insight {
        val target = floor(input.heightCm / 2).toInt()
        val waistNote = if (waist != null && waist.level != Level.HEALTHY) {
            " Your waist is also above ${BodyMetrics.waistLimitCm(input.sex, input.ethnicity)} cm, the cut-off for your sex" +
                (if (input.ethnicity?.asianWaist == true && input.sex == Sex.MALE) " and background" else "") + "."
        } else {
            ""
        }
        return when (whtr.level) {
            Level.HEALTHY, Level.LOW -> Insight(
                "whtr", InsightKind.INFO, "Waist-to-height ${"%.2f".format(whtr.value)}: healthy",
                "Under 0.5 means your waist is less than half your height, which goes with lower risk of heart disease and type 2 diabetes. Keep it under $target cm.$waistNote",
                HealthSources.NICE_WHTR,
            )
            Level.INCREASED -> Insight(
                "whtr", InsightKind.SUGGESTION, "Waist-to-height ${"%.2f".format(whtr.value)}: increased risk",
                "Fat around the middle is the kind most linked to heart disease and type 2 diabetes. Aim to bring your waist under $target cm (half your height). " +
                    "Steady fat loss, strength training and sleep all help, and the waist often moves before the scales do.$waistNote",
                HealthSources.NICE_WHTR + if (waistNote.isNotEmpty()) "; ${HealthSources.IDF_WAIST}" else "",
            )
            Level.HIGH -> Insight(
                "whtr", InsightKind.CHECK, "Waist-to-height ${"%.2f".format(whtr.value)}: high risk",
                "A ratio of 0.6 or more carries a high risk of heart disease and type 2 diabetes. It's worth asking your GP for a health check " +
                    "(blood pressure, blood sugar, cholesterol). Aim to bring your waist under $target cm over time.$waistNote",
                HealthSources.NICE_WHTR + if (waistNote.isNotEmpty()) "; ${HealthSources.IDF_WAIST}" else "",
            )
        }
    }

    private fun diabetesInsight(input: HealthInput, bmi: BmiResult, whtr: RatioResult?, waist: RatioResult?): Insight? {
        val earlier = input.ethnicity?.earlierDiabetesRisk == true
        val fromAge = if (earlier) 25 else 40
        if (input.age < fromAge) return null
        val heavier = bmi.category >= BmiCategory.OVERWEIGHT ||
            (whtr != null && whtr.level >= Level.INCREASED) ||
            (waist != null && waist.level >= Level.INCREASED)
        if (!heavier) return null
        val why = if (earlier) {
            "For people of ${background(input.ethnicity!!)} background, type 2 diabetes risk starts from age 25 rather than 40, and"
        } else {
            "Over 40,"
        }
        return Insight(
            "diabetes", InsightKind.CHECK, "Worth a type 2 diabetes check",
            "$why carrying extra weight, especially around the waist, raises it further. Type 2 diabetes often has no symptoms early on. " +
                "Ask your GP about an HbA1c blood test, and use the Diabetes UK \"Know your risk\" tool.",
            HealthSources.DIABETES_UK,
        )
    }

    private fun vitaminD(input: HealthInput): Insight = if (input.ethnicity?.darkerSkin == true) {
        Insight(
            "vitamin_d", InsightKind.SUGGESTION, "Vitamin D all year",
            "Darker skin makes less vitamin D from sunlight. The NHS suggests 10 micrograms (400 IU) a day all year round, not just in winter, " +
                "for people of African, African-Caribbean and South Asian background. It matters for bones and muscles.",
            HealthSources.NHS_VITAMIN_D,
        )
    } else {
        Insight(
            "vitamin_d", InsightKind.INFO, "Vitamin D in winter",
            "Where winter sun is weak (such as the UK from October to March), the NHS suggests 10 micrograms (400 IU) of vitamin D a day. " +
                "Little time outdoors, or covering up, means it's worth taking all year.",
            HealthSources.NHS_VITAMIN_D,
        )
    }

    private fun dietInsights(input: HealthInput): List<Insight> = buildList {
        when (input.dietType) {
            DietType.VEGAN -> add(
                Insight(
                    "b12", InsightKind.SUGGESTION, "B12 needs a supplement or fortified foods",
                    "Vitamin B12 comes reliably only from animal foods. On a vegan diet, take a B12 supplement or eat fortified foods " +
                        "(some plant milks, cereals, nutritional yeast) every day. Low B12 causes tiredness and, over time, nerve damage.",
                    HealthSources.NHS_VEG,
                ),
            )
            DietType.VEGETARIAN, DietType.EGGETARIAN, DietType.JAIN -> add(
                Insight(
                    "b12", InsightKind.INFO, "Keep an eye on B12",
                    "Milk, curd, paneer" + (if (input.dietType == DietType.EGGETARIAN) " and eggs" else "") + " give B12, but many vegetarians still run low. " +
                        "If you have little dairy, add fortified foods or a supplement, and ask for a B12 test if you feel unusually tired.",
                    HealthSources.NHS_VEG,
                ),
            )
            else -> Unit
        }
        if (input.sex == Sex.FEMALE && input.age in 14..50 && input.dietType in PLANT_BASED) {
            add(
                Insight(
                    "iron", InsightKind.SUGGESTION, "Help your body absorb iron",
                    "Women need about 14.8 mg of iron a day until menopause, and iron from plants is absorbed less well. Have dal, chana, rajma, greens and " +
                        "fortified cereals with something rich in vitamin C (lemon, amla, tomato, peppers), and keep tea and coffee an hour away from meals.",
                    HealthSources.NHS_IRON,
                ),
            )
        }
    }

    private fun ageInsights(input: HealthInput): List<Insight> = buildList {
        if (input.workoutDaysPerWeek < 2) {
            add(
                Insight(
                    "strength", InsightKind.SUGGESTION, "Strength work twice a week",
                    "UK guidelines advise muscle-strengthening activity on at least 2 days a week, on top of 150 minutes of moderate activity. " +
                        "Your profile has ${input.workoutDaysPerWeek} training ${if (input.workoutDaysPerWeek == 1) "day" else "days"}. Even two short sessions make a difference.",
                    HealthSources.CMO_ACTIVITY,
                ),
            )
        }
        if (input.age >= 40) {
            add(
                Insight(
                    "muscle", InsightKind.INFO, "Protect your muscle",
                    "From around 40, muscle and strength fall each decade unless you work to keep them. Keep up strength training, " +
                        "and spread protein across the day (some at every meal) rather than in one big serving.",
                    HealthSources.CMO_ACTIVITY,
                ),
            )
        }
        if (input.sex == Sex.FEMALE && input.age >= 50) {
            add(
                Insight(
                    "bones", InsightKind.SUGGESTION, "Look after your bones",
                    "After menopause, bone density falls faster. Strength training and impact (brisk walking, stairs, low jumps if your joints allow), " +
                        "700 mg of calcium a day (milk, curd, paneer, ragi, tofu) and vitamin D all help keep bones strong.",
                    HealthSources.NHS_BONES,
                ),
            )
        }
        if (input.age >= 65) {
            add(
                Insight(
                    "older", InsightKind.INFO, "Balance and muscle come first",
                    "After 65, being underweight or losing muscle is a bigger risk than a BMI a little above the healthy range. " +
                        "Add balance work (standing on one leg, tai chi, yoga) on 2 days a week, and avoid long periods of sitting.",
                    HealthSources.CMO_ACTIVITY,
                ),
            )
        }
    }
}
