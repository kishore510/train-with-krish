package dev.krishnabuilds.fitness.domain.checkin

import dev.krishnabuilds.fitness.domain.plan.Validated
import dev.krishnabuilds.fitness.domain.plan.Violation
import dev.krishnabuilds.fitness.domain.profile.Goal
import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs

/** What a suggestion is about, so the screen can give it an icon. */
enum class SuggestionArea { MEALS, TRAINING, WATER, SLEEP, RECOVERY, HABITS }

@Serializable
data class Suggestion(val area: SuggestionArea, val text: String)

/** The words around the rules' decision: Claude's, or the built-in ones when offline. Mirrors `checkin.v1.json`. */
@Serializable
data class CheckInAdvice(
    val headline: String,
    val explanation: String,
    val suggestions: List<Suggestion>,
)

/**
 * Checks Claude's write-up in code. The numbers belong to the rules, so any calorie
 * figure in the text must be one the rules produced (the old target, the new one, or
 * the change); anything else, such as "try 1,400 kcal", is rejected.
 */
object AdviceValidator {
    const val HEADLINE_MAX = 80
    const val EXPLANATION_MAX = 700
    const val SUGGESTION_MAX = 200
    const val MAX_SUGGESTIONS = 4

    private val kcalNumber = Regex("""(\d[\d,]*)\s*(?:kcal|calories|cal)\b""", RegexOption.IGNORE_CASE)

    fun validate(a: CheckInAdvice, facts: CheckInFacts): Validated<CheckInAdvice> {
        val problems = mutableListOf<Violation>()
        fun text(path: String, value: String, max: Int) {
            if (value.isBlank()) problems += Violation(path, "must not be empty")
            if (value.length > max) problems += Violation(path, "is ${value.length} characters; keep it under $max")
        }
        text("headline", a.headline, HEADLINE_MAX)
        text("explanation", a.explanation, EXPLANATION_MAX)
        if (a.suggestions.isEmpty() || a.suggestions.size > MAX_SUGGESTIONS) {
            problems += Violation("suggestions", "must have 1 to $MAX_SUGGESTIONS items, not ${a.suggestions.size}")
        }
        a.suggestions.forEachIndexed { i, s -> text("suggestions[$i].text", s.text, SUGGESTION_MAX) }

        val allowed = setOf(facts.kcalBefore, facts.kcalAfter, abs(facts.kcalChange)).filter { it > 0 }.toSet()
        val all = listOf("headline" to a.headline, "explanation" to a.explanation) +
            a.suggestions.mapIndexed { i, s -> "suggestions[$i].text" to s.text }
        for ((path, value) in all) {
            for (m in kcalNumber.findAll(value)) {
                val n = m.groupValues[1].replace(",", "").toIntOrNull() ?: continue
                if (n !in allowed) {
                    problems += Violation(path, "mentions $n kcal; the only calorie numbers allowed are ${allowed.sorted().joinToString()}")
                }
            }
        }
        return if (problems.isEmpty()) Validated.Valid(a) else Validated.Invalid(problems)
    }
}

/** The built-in write-up, so a check-in works with no AI set up and no network. */
object FallbackAdvice {
    fun of(f: CheckInFacts): CheckInAdvice {
        val rate = f.kgPerWeek?.let { "Your trend moved ${signed(it)} kg a week over the last ${f.trendDays} days." }.orEmpty()
        val change = abs(f.kcalChange)
        val target = "${fmt(f.kcalBefore)} → ${fmt(f.kcalAfter)} kcal a day"
        val (headline, why) = when (f.decision) {
            Decision.NOT_ENOUGH_DATA -> "Log your weight to unlock check-ins" to
                "There are only ${f.weighIns} weigh-ins in the last two weeks, so the trend can't tell yet whether your target is right. Weigh in three or four mornings a week, after the toilet and before breakfast."
            Decision.LOW_ADHERENCE -> "Keep your target; focus on the plan" to
                "$rate You followed about ${f.adherencePct ?: 0} % of the plan last week. Changing the numbers won't help until the plan is followed on most days, so your target stays at ${fmt(f.kcalBefore)} kcal."
            Decision.ON_TRACK -> if (f.waterHold) {
                "Holding steady: likely water, not fat" to
                    "$rate This week ended just before or at the start of your period, when the scales often read 0.5–2 kg high from water. " +
                    "So there's no cut: your target stays at ${fmt(f.kcalBefore)} kcal, and next week's trend will show the real picture."
            } else if (f.recomposition) {
                "Working: your waist is shrinking" to
                    "$rate The scales look flat, but your waist is down ${"%.1f".format(Locale.ROOT, -(f.waistChangeCm ?: 0.0))} cm in ${f.waistChangeDays} days. " +
                    "That's fat going while muscle stays or grows, so there's no cut: your target stays at ${fmt(f.kcalBefore)} kcal."
            } else {
                "On track: keep going" to
                    "$rate That's the pace your goal (${goalName(f.goal)}) calls for, so your target stays at ${fmt(f.kcalBefore)} kcal."
            }
            Decision.CUT -> "Eat $change kcal less a day" to when {
                f.goal == Goal.BUILD_MUSCLE -> "$rate That's faster than muscle can be built, so some of it is likely fat. New target: $target."
                f.goal == Goal.LOSE_FAT -> "$rate You've followed the plan, but weight has been flat for two weeks, so a small cut should restart progress. New target: $target."
                else -> "$rate To hold your weight steady, a small cut. New target: $target."
            }
            Decision.ADD -> "Eat $change kcal more a day" to when {
                f.goal == Goal.LOSE_FAT && (f.pctPerWeek ?: 0.0) < -CheckInRules.MAX_LOSS_PCT ->
                    "$rate That's faster than the safe pace of ${CheckInRules.MAX_LOSS_PCT} % of body weight a week, and fast loss costs muscle. New target: $target."
                f.goal == Goal.BUILD_MUSCLE -> "$rate Weight has been flat for two weeks; muscle needs a small surplus. New target: $target."
                f.goal == Goal.MAINTAIN -> "$rate To hold your weight steady, a little more food. New target: $target."
                else -> "Your target was below the safe minimum for your size. New target: $target."
            }
            Decision.AT_SAFE_MINIMUM -> "Keep your target; it's at the safe minimum" to
                "$rate Weight has been flat, but ${fmt(f.kcalBefore)} kcal is already the lowest target this app will set for you. More steps and strength training are the next lever, not less food."
        }
        val advisory = if (f.advisoryOnly && f.kcalChange != 0) {
            " Your nutritionist's plan sets your calories, so nothing changes here: share this with them."
        } else ""
        return CheckInAdvice(headline, (why.trim() + advisory).trim(), suggestions(f))
    }

    private fun suggestions(f: CheckInFacts): List<Suggestion> = buildList {
        if (f.weighIns < 6) add(Suggestion(SuggestionArea.HABITS, "Weigh in at least three mornings a week, so the trend has enough to go on."))
        if (f.workoutsDue > 0 && f.workoutsDone < f.workoutsDue) {
            add(Suggestion(SuggestionArea.TRAINING, "You did ${f.workoutsDone} of ${f.workoutsDue} workouts. If time is the problem, use \"short on time?\" rather than skipping."))
        }
        if (f.planDays > 0 && f.kcalOnTargetDays * 10 < f.planDays * 8) {
            add(Suggestion(SuggestionArea.MEALS, "Calories were on target on ${f.kcalOnTargetDays} of ${f.planDays} days. Tick meals as you eat them, and swap the ones you skip."))
        }
        f.avgSleepHours?.let { if (it < 7) add(Suggestion(SuggestionArea.SLEEP, "You averaged ${"%.1f".format(Locale.ROOT, it)} h of sleep. Short sleep raises hunger; aim for 7 or more.")) }
        if (f.days > 0 && f.waterDaysMet * 2 < f.days) add(Suggestion(SuggestionArea.WATER, "Water was on target on ${f.waterDaysMet} of ${f.days} days. Turn on water reminders in Profiles → Reminders."))
        if (isEmpty()) add(Suggestion(SuggestionArea.HABITS, "Keep doing what you did last week."))
    }.take(AdviceValidator.MAX_SUGGESTIONS)

    private fun goalName(g: Goal) = when (g) {
        Goal.LOSE_FAT -> "fat loss"
        Goal.BUILD_MUSCLE -> "muscle gain"
        Goal.MAINTAIN -> "maintenance"
    }

    fun fmt(kcal: Int): String = "%,d".format(Locale.UK, kcal)
    fun signed(kg: Double): String = (if (kg > 0) "+" else if (kg < 0) "−" else "") + "%.2f".format(Locale.ROOT, abs(kg))
}
