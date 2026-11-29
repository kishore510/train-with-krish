package dev.krishnabuilds.fitness.domain.cycle

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** Bleeding on a day. Spotting is logged but never starts a period on its own. */
enum class Flow(val label: String) {
    NONE("None"),
    SPOTTING("Spotting"),
    LIGHT("Light"),
    MEDIUM("Medium"),
    HEAVY("Heavy"),
    ;

    val isPeriod: Boolean get() = this >= LIGHT
}

@Serializable
enum class Symptom(val label: String, val emoji: String) {
    CRAMPS("Cramps", "😣"),
    BLOATING("Bloating", "🎈"),
    HEADACHE("Headache", "🤕"),
    CRAVINGS("Cravings", "🍫"),
    LOW_MOOD("Low mood", "😔"),
    TENDER_BREASTS("Tender breasts", "💢"),
    POOR_SLEEP("Poor sleep", "😴"),
    LOW_ENERGY("Low energy", "🪫"),
    BACK_PAIN("Back pain", "🦴"),
}

/** One day's log, as the maths needs it. */
data class CycleDay(val day: LocalDate, val flow: Flow, val symptoms: Set<Symptom> = emptySet())

/** A period: consecutive bleeding days (a single missed day in between still counts). */
data class Period(val start: LocalDate, val end: LocalDate, val heavyDays: Int) {
    val days: Int get() = ChronoUnit.DAYS.between(start, end).toInt() + 1
}

/** Rough phases, labelled as estimates on screen. No fertile window is shown: this is not a contraception tool. */
enum class Phase(val label: String, val blurb: String) {
    PERIOD("Period", "Energy can dip; gentler training is fine if you feel it."),
    FOLLICULAR("After your period", "Often a good time for harder sessions."),
    MID("Mid-cycle", "Many people feel at their strongest around now."),
    LUTEAL("Second half", "Hunger and water retention can rise towards the end."),
    LATE_LUTEAL("Before your period", "Weight often goes up 0.5–2 kg from water. It's not fat."),
}

data class CycleStatus(
    val periods: List<Period>,
    /** Start-to-start lengths of complete cycles, newest last. */
    val cycleLengths: List<Int>,
    /** Average of the last few plausible cycles, or [DEFAULT_CYCLE] with too little data. */
    val avgCycle: Int,
    val avgPeriod: Int,
    /** True when the average comes from at least two logged cycles. */
    val fromData: Boolean,
    /** Day of the current cycle (1 is the first period day); null before any period is logged. */
    val cycleDay: Int?,
    val phase: Phase?,
    val nextStart: LocalDate?,
    /** Days past the predicted start with no period logged; 0 when not late. */
    val daysLate: Int,
    val onPeriod: Boolean,
) {
    companion object {
        const val DEFAULT_CYCLE = 28
        const val DEFAULT_PERIOD = 5
    }
}

/**
 * The cycle maths. Predictions use the average of the last [RECENT] cycles, ignoring
 * lengths outside [PLAUSIBLE] (usually a period that wasn't logged).
 */
object Cycles {
    const val RECENT = 6
    val PLAUSIBLE = 15..60
    /** The luteal phase is fairly steady at about two weeks, so mid-cycle is counted back from the next period. */
    const val LUTEAL_DAYS = 14
    const val LATE_LUTEAL_DAYS = 5

    fun periods(days: List<CycleDay>): List<Period> {
        val bleeding = days.filter { it.flow.isPeriod }.sortedBy { it.day }
        val out = mutableListOf<Period>()
        var start: LocalDate? = null
        var end: LocalDate? = null
        var heavy = 0
        for (d in bleeding) {
            if (start != null && end != null && ChronoUnit.DAYS.between(end, d.day) <= 2) {
                end = d.day
            } else {
                if (start != null && end != null) out += Period(start, end, heavy)
                start = d.day; end = d.day; heavy = 0
            }
            if (d.flow == Flow.HEAVY) heavy++
        }
        if (start != null && end != null) out += Period(start, end, heavy)
        return out
    }

    fun status(days: List<CycleDay>, today: LocalDate): CycleStatus {
        val periods = periods(days.filter { !it.day.isAfter(today) })
        val lengths = periods.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.start, b.start).toInt() }
        val recent = lengths.filter { it in PLAUSIBLE }.takeLast(RECENT)
        val fromData = recent.size >= 2
        val avgCycle = if (recent.isNotEmpty()) recent.average().roundToInt() else CycleStatus.DEFAULT_CYCLE
        val avgPeriod = periods.takeLast(RECENT).map { it.days }.takeIf { it.isNotEmpty() }?.average()?.roundToInt() ?: CycleStatus.DEFAULT_PERIOD
        val last = periods.lastOrNull()
        val cycleDay = last?.let { ChronoUnit.DAYS.between(it.start, today).toInt() + 1 }
        val nextStart = last?.start?.plusDays(avgCycle.toLong())
        // Logged as bleeding today, or inside the last logged period.
        val onPeriod = last != null && !today.isAfter(last.end) && !today.isBefore(last.start)
        val late = if (nextStart != null && today.isAfter(nextStart)) ChronoUnit.DAYS.between(nextStart, today).toInt() else 0
        val phase = if (last != null && cycleDay != null) phaseOf(cycleDay, avgCycle, maxOf(avgPeriod, last.days), onPeriod) else null
        return CycleStatus(periods, lengths, avgCycle, avgPeriod, fromData, cycleDay, phase, nextStart, late, onPeriod)
    }

    fun phaseOf(cycleDay: Int, avgCycle: Int, periodDays: Int, onPeriod: Boolean): Phase {
        val ovulation = avgCycle - LUTEAL_DAYS
        return when {
            onPeriod || cycleDay <= periodDays && cycleDay <= 7 -> Phase.PERIOD
            cycleDay < ovulation - 1 -> Phase.FOLLICULAR
            cycleDay <= ovulation + 1 -> Phase.MID
            cycleDay > avgCycle - LATE_LUTEAL_DAYS -> Phase.LATE_LUTEAL
            else -> Phase.LUTEAL
        }
    }

    /**
     * Whether a day falls where the scales often read high from water: the last
     * [LATE_LUTEAL_DAYS] days before a period, or its first two days. Uses logged
     * periods for the past and the prediction for days after the last one.
     */
    fun waterRetentionLikely(day: LocalDate, s: CycleStatus): Boolean {
        val starts = s.periods.map { it.start } + listOfNotNull(s.nextStart)
        return starts.any { start ->
            val d = ChronoUnit.DAYS.between(day, start)
            d in -1L..LATE_LUTEAL_DAYS.toLong()
        }
    }

    /** A rough day: cramps with heavy flow, or three or more symptoms. */
    fun roughDay(d: CycleDay?): Boolean =
        d != null && ((Symptom.CRAMPS in d.symptoms && d.flow == Flow.HEAVY) || d.symptoms.size >= 3)
}

/** Notes for the cycle screen; [CHECK] ones are worth raising with a GP. */
data class CycleNote(val id: String, val check: Boolean, val title: String, val body: String)

object CycleNotes {
    fun of(s: CycleStatus, today: CycleDay?): List<CycleNote> = buildList {
        val recent = s.cycleLengths.takeLast(3)
        if (recent.size >= 2 && recent.any { it < 21 || it > 35 }) {
            add(
                CycleNote(
                    "cycle_irregular", true, "Worth raising with your GP",
                    "Some of your recent cycles were ${recent.joinToString(", ")} days. Cycles under 21 or over 35 days now and then are common, " +
                        "but if it keeps happening a GP can check for causes such as thyroid problems or PCOS.",
                ),
            )
        }
        val lastPeriod = s.periods.lastOrNull()
        if (lastPeriod != null && (lastPeriod.days > 7 || lastPeriod.heavyDays >= 3)) {
            add(
                CycleNote(
                    "period_heavy", true, "Long or heavy periods",
                    "Your last period " + (if (lastPeriod.days > 7) "lasted ${lastPeriod.days} days" else "had ${lastPeriod.heavyDays} heavy days") +
                        ". Periods over 7 days or regularly heavy ones (changing protection every 1–2 hours) are worth a GP visit: they can lead to low iron.",
                ),
            )
        }
        if (s.daysLate >= 7) {
            add(
                CycleNote(
                    "late", false, "Later than usual",
                    "Your period is ${s.daysLate} days past the estimate. Stress, illness, travel, hard training and big changes in eating can all shift a cycle. " +
                        "If it's unusual for you, or you're worried, talk to your GP or a pharmacist.",
                ),
            )
        }
        if (s.phase == Phase.PERIOD) {
            add(
                CycleNote(
                    "iron", false, "Iron during your period",
                    "You lose some iron with each period. Lean on dal, chana, rajma, palak, tofu and fortified cereals, with lemon, amla or tomato alongside, " +
                        "and keep tea and coffee away from meals.",
                ),
            )
        }
        if (Cycles.roughDay(today)) {
            add(
                CycleNote(
                    "rough_day", false, "Go easier today",
                    "You've logged a rough day. Moving still helps cramps for many people: try a walk or the \"Easier today\" option on your workout, " +
                        "and lighter weights. A heat pad and enough water help too.",
                ),
            )
        }
        if (s.phase == Phase.LATE_LUTEAL) {
            add(
                CycleNote(
                    "water", false, "The scales may jump this week",
                    "Before a period many people hold 0.5–2 kg of water. It goes once your period starts. The weekly review knows this and won't cut calories for it.",
                ),
            )
        }
    }
}
