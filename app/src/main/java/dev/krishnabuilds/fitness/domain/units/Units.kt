package dev.krishnabuilds.fitness.domain.units

import kotlin.math.abs
import kotlin.math.roundToInt

enum class WeightUnit(val label: String) { KG("kg"), LB("lb") }

/** For tape measurements: waist, chest, arms and so on. */
enum class LengthUnit(val label: String) { CM("cm"), IN("in") }

enum class HeightUnit(val label: String) { CM("cm"), FT_IN("ft & in") }

/**
 * How body numbers are shown and typed. Everything is stored metric; these only
 * convert at the edges, so switching units never changes what was logged.
 */
data class BodyUnits(
    val weight: WeightUnit = WeightUnit.KG,
    val length: LengthUnit = LengthUnit.CM,
    val height: HeightUnit = HeightUnit.CM,
) {
    fun weightOf(kg: Double): Double = if (weight == WeightUnit.LB) kg * LB_PER_KG else kg
    fun kgOf(v: Double): Double = if (weight == WeightUnit.LB) v / LB_PER_KG else v
    fun lengthOf(cm: Double): Double = if (length == LengthUnit.IN) cm / CM_PER_IN else cm
    fun cmOf(v: Double): Double = if (length == LengthUnit.IN) v * CM_PER_IN else v

    /** "76.4 kg" or "168.4 lb". */
    fun weight(kg: Double): String = "${one(weightOf(kg))} ${weight.label}"
    /** "−1.2 kg", "+0.4 lb", "0 kg". */
    fun weightChange(kg: Double): String = "${signed(weightOf(kg))} ${weight.label}"
    /** "86.5 cm" or "34 in": whole numbers lose the ".0". */
    fun length(cm: Double): String = "${trim(lengthOf(cm))} ${length.label}"
    fun lengthChange(cm: Double): String = "${signed(lengthOf(cm), trimmed = true)} ${length.label}"

    /** "175 cm" or "5 ft 9 in". */
    fun height(cm: Double): String = when (height) {
        HeightUnit.CM -> "${trim(cm)} cm"
        HeightUnit.FT_IN -> feetInches(cm).let { (ft, inch) -> "$ft ft $inch in" }
    }

    companion object {
        const val LB_PER_KG = 2.20462262
        const val CM_PER_IN = 2.54

        /** Whole feet and the inches left over, rounded to the nearest inch. */
        fun feetInches(cm: Double): Pair<Int, Int> {
            val total = (cm / CM_PER_IN).roundToInt()
            return total / 12 to total % 12
        }

        fun cmOfFeetInches(ft: Int, inch: Double): Double = (ft * 12 + inch) * CM_PER_IN

        /** Parses "81,5" or "81.5", rounded to one decimal; null when it isn't a number. */
        fun parse(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.let { Math.round(it * 10) / 10.0 }

        fun one(v: Double): String = "%.1f".format(v)
        fun trim(v: Double): String = if (abs(v - Math.round(v)) < 0.05) "${Math.round(v)}" else "%.1f".format(v)
        fun signed(v: Double, trimmed: Boolean = false): String {
            val shown = if (trimmed) trim(abs(v)) else one(abs(v))
            return when {
                shown.trimEnd('0', '.').isEmpty() -> shown
                v > 0 -> "+$shown"
                else -> "−$shown"
            }
        }
    }
}
