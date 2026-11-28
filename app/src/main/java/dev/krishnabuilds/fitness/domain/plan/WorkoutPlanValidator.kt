package dev.krishnabuilds.fitness.domain.plan

import dev.krishnabuilds.fitness.domain.exercise.Exercise
import dev.krishnabuilds.fitness.domain.exercise.ExerciseKind
import dev.krishnabuilds.fitness.domain.profile.BodyArea
import dev.krishnabuilds.fitness.domain.profile.Equipment
import java.time.LocalDate
import java.time.format.DateTimeParseException

data class WorkoutRules(
    val library: Map<String, Exercise>,
    val equipment: Set<Equipment>,
    val sessionsPerWeek: Int,
    val maxMinutes: Int,
    /** Areas to protect. Non-empty means a conservative plan. */
    val limitations: Set<BodyArea> = emptySet(),
    /** Health notes present: also conservative, even with no area selected. */
    val hasHealthNotes: Boolean = false,
) {
    val conservative: Boolean get() = limitations.isNotEmpty() || hasHealthNotes
}

object WorkoutPlanValidator {

    const val SCHEMA_VERSION = 1
    val SETS = 1..6
    val REST_SEC = 0..300
    val DURATION_SEC = 5..600
    const val MIN_WARMUP = 2
    const val MIN_COOLDOWN = 2
    const val CONSERVATIVE_MAX_RPE = 7
    const val MINUTES_SLACK = 10
    const val MAX_MAIN = 10
    const val MAX_WARMUP_COOLDOWN = 8
    private val REPS = Regex("""^\d{1,2}(-\d{1,2})?(/side)?$""")

    fun parseAndValidate(json: String, rules: WorkoutRules): Validated<WorkoutPlan> =
        when (val parsed = PlanJson.parse(WorkoutPlan.serializer(), json)) {
            is Validated.Invalid -> parsed
            is Validated.Valid -> validate(parsed.value, rules)
        }

    fun validate(plan: WorkoutPlan, rules: WorkoutRules): Validated<WorkoutPlan> {
        val v = ViolationCollector()
        v.check(plan.schemaVersion == SCHEMA_VERSION, "schemaVersion") { "must be $SCHEMA_VERSION" }
        val weekStart = parseDate(plan.weekStart)
        v.check(weekStart != null, "weekStart") { "\"${plan.weekStart}\" is not a yyyy-MM-dd date" }
        v.check(plan.sessions.size == rules.sessionsPerWeek, "sessions") {
            "must have ${rules.sessionsPerWeek} sessions, has ${plan.sessions.size}"
        }
        val dates = plan.sessions.map { it.date }
        v.check(dates.toSet().size == dates.size, "sessions") { "two sessions share a date" }
        plan.sessions.forEachIndexed { i, s ->
            val date = parseDate(s.date)
            v.check(date != null, "sessions[$i].date") { "\"${s.date}\" is not a yyyy-MM-dd date" }
            if (date != null && weekStart != null) {
                v.check(!date.isBefore(weekStart) && date.isBefore(weekStart.plusDays(7)), "sessions[$i].date") {
                    "must be within the week starting $weekStart"
                }
            }
            validateSessionInto(s, "sessions[$i]", rules, v)
        }
        return v.result(plan)
    }

    fun validateSession(session: WorkoutSession, rules: WorkoutRules): Validated<WorkoutSession> {
        val v = ViolationCollector()
        validateSessionInto(session, "session", rules, v)
        return v.result(session)
    }

    private fun validateSessionInto(s: WorkoutSession, p: String, rules: WorkoutRules, v: ViolationCollector) {
        v.check(s.title.isNotBlank(), "$p.title") { "is empty" }
        v.check(s.estimatedMinutes in 5..(rules.maxMinutes + MINUTES_SLACK), "$p.estimatedMinutes") {
            "${s.estimatedMinutes} min is over the ${rules.maxMinutes} min limit"
        }
        v.check(s.warmup.size >= MIN_WARMUP, "$p.warmup") { "needs at least $MIN_WARMUP warm-up moves" }
        v.check(s.main.isNotEmpty(), "$p.main") { "is empty" }
        v.check(s.main.size <= MAX_MAIN, "$p.main") { "has ${s.main.size} moves; use at most $MAX_MAIN" }
        v.check(s.cooldown.size >= MIN_COOLDOWN, "$p.cooldown") { "needs at least $MIN_COOLDOWN cool-down moves" }
        v.check(s.warmup.size <= MAX_WARMUP_COOLDOWN, "$p.warmup") { "has ${s.warmup.size} moves; use at most $MAX_WARMUP_COOLDOWN" }
        v.check(s.cooldown.size <= MAX_WARMUP_COOLDOWN, "$p.cooldown") { "has ${s.cooldown.size} moves; use at most $MAX_WARMUP_COOLDOWN" }
        val repeated = s.main.groupingBy { it.exerciseId }.eachCount().filterValues { it > 1 }.keys
        v.check(repeated.isEmpty(), "$p.main") { "lists ${repeated.joinToString { "\"$it\"" }} more than once; give one entry with more sets" }
        s.warmup.forEachIndexed { i, item -> validateItem(item, "$p.warmup[$i]", ExerciseKind.WARMUP, rules, v) }
        s.main.forEachIndexed { i, item -> validateItem(item, "$p.main[$i]", ExerciseKind.MAIN, rules, v) }
        s.cooldown.forEachIndexed { i, item -> validateItem(item, "$p.cooldown[$i]", ExerciseKind.COOLDOWN, rules, v) }
    }

    private fun validateItem(item: ExerciseItem, p: String, kind: ExerciseKind, rules: WorkoutRules, v: ViolationCollector) {
        val ex = rules.library[item.exerciseId]
        if (ex == null) {
            v.violations += Violation("$p.exerciseId", "\"${item.exerciseId}\" is not in the exercise library. Use only the given ids.")
        } else {
            v.check(ex.kind == kind, "$p.exerciseId") { "\"${ex.id}\" is a ${ex.kind} move, not $kind" }
            v.check(ex.isAvailableWith(rules.equipment), "$p.exerciseId") {
                "\"${ex.id}\" needs ${ex.equipment.joinToString { it.label }}, which this profile doesn't have"
            }
            val clash = ex.stresses intersect rules.limitations
            v.check(clash.isEmpty(), "$p.exerciseId") {
                "\"${ex.id}\" loads ${clash.joinToString { it.label.lowercase() }}, which this profile needs to protect"
            }
        }
        v.check(item.sets in SETS, "$p.sets") { "${item.sets} is outside ${SETS.first}–${SETS.last}" }
        v.check((item.reps == null) != (item.durationSec == null), p) { "needs exactly one of reps or durationSec" }
        item.reps?.let { v.check(REPS.matches(it), "$p.reps") { "\"$it\" must look like 10, 8-12 or 10/side" } }
        item.durationSec?.let { v.check(it in DURATION_SEC, "$p.durationSec") { "$it s is outside ${DURATION_SEC.first}–${DURATION_SEC.last}" } }
        v.check(item.restSec in REST_SEC, "$p.restSec") { "${item.restSec} s is outside ${REST_SEC.first}–${REST_SEC.last}" }
        item.targetRpe?.let { rpe ->
            val max = if (rules.conservative) CONSERVATIVE_MAX_RPE else 10
            v.check(rpe in 1..max, "$p.targetRpe") { "RPE $rpe is outside 1–$max" }
        }
    }

    private fun parseDate(s: String): LocalDate? = try {
        LocalDate.parse(s)
    } catch (_: DateTimeParseException) {
        null
    }
}
