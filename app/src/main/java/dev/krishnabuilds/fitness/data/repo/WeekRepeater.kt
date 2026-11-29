package dev.krishnabuilds.fitness.data.repo

import dev.krishnabuilds.fitness.data.db.MealDao
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.WorkoutDao
import dev.krishnabuilds.fitness.domain.plan.MealRepeat
import dev.krishnabuilds.fitness.domain.plan.PlanJson
import dev.krishnabuilds.fitness.domain.plan.WorkoutSession
import dev.krishnabuilds.fitness.domain.plan.WorkoutRepeat
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/** What repeating a week did, for a one-line message and any follow-up planning. */
data class MealRepeatOutcome(
    val start: LocalDate,
    val copiedDays: Int,
    /** New days the AI still has to plan (they failed the checks or had nothing to copy). */
    val toPlan: List<LocalDate>,
    val portionChangePct: Int,
    val kcal: Int,
) {
    val message: String get() = buildString {
        if (copiedDays == 0) {
            append("Nothing from last week fits your rules now")
            return@buildString
        }
        append("Repeated $copiedDays day${if (copiedDays == 1) "" else "s"}")
        if (abs(portionChangePct) >= 1) append(" · portions ${if (portionChangePct > 0) "+" else "−"}${abs(portionChangePct)} % to $kcal kcal")
        if (toPlan.isNotEmpty()) append(" · ${toPlan.size} to re-plan")
    }
}

sealed interface WorkoutRepeatOutcome {
    data class Repeated(val start: LocalDate, val sessions: Int, val progressed: Int) : WorkoutRepeatOutcome {
        val message: String get() = "Repeated $sessions session${if (sessions == 1) "" else "s"}" +
            if (progressed > 0) " · $progressed move${if (progressed == 1) "" else "s"} a step harder" else ""
    }
    /** The week no longer fits the profile (days, equipment, protected areas…). */
    data class NeedsFreshPlan(val reason: String) : WorkoutRepeatOutcome
    data object NothingToRepeat : WorkoutRepeatOutcome
}

/**
 * Copies the last 7 planned days on to the next 7, adjusted to the profile as it is
 * now (see [MealRepeat] and [WorkoutRepeat]). Works offline; only days that no
 * longer pass the checks need the AI.
 */
@Singleton
class WeekRepeater @Inject constructor(
    private val mealDao: MealDao,
    private val meals: MealRepository,
    private val workoutDao: WorkoutDao,
    private val workouts: WorkoutRepository,
    private val clock: Clock,
) {

    /** Repeats the 7 days ending [lastDay] from the day after. AI meals only. */
    suspend fun repeatMeals(profile: Profile, lastDay: LocalDate): MealRepeatOutcome {
        val sourceStart = lastDay.minusDays(6)
        val newStart = lastDay.plusDays(1)
        val source = mealDao.range(profile.id, sourceStart, lastDay)
            .filter { !it.fromNutritionist }
            .groupBy { it.day }
            .mapValues { (_, rows) -> rows.sortedBy { it.position }.map { it.toMeal() } }
        val input = profile.mealPlanInput(LocalDate.now(clock))
        val result = MealRepeat.repeat(source, sourceStart, newStart, input.rules)
        val dates = (0L until 7).map { newStart.plusDays(it) }
        if (result.days.isNotEmpty()) meals.savePlan(profile.id, dates, result.days, input.rules.dailyKcal, input.rules.dailyProteinG)
        return MealRepeatOutcome(newStart, result.days.size, result.toPlan.keys.sorted(), result.portionChangePct, input.rules.dailyKcal)
    }

    /** Repeats the 7-day block ending [lastDay], progressed from what was logged. */
    suspend fun repeatWorkouts(profile: Profile, lastDay: LocalDate): WorkoutRepeatOutcome {
        val sourceStart = lastDay.minusDays(6)
        val newStart = lastDay.plusDays(1)
        val rows = workoutDao.range(profile.id, sourceStart, lastDay)
        if (rows.isEmpty()) return WorkoutRepeatOutcome.NothingToRepeat
        // A day changed for one time only ("20-minute version") repeats as first planned.
        val source = rows.associate { r ->
            r.day to (r.original?.let { PlanJson.strict.decodeFromString(WorkoutSession.serializer(), it).copy(date = r.day.toString()) } ?: r.toSession())
        }
        val logs = workouts.setsSince(profile.id, sourceStart).filter { !it.day.isAfter(lastDay) }.map { it.toLogged() }
        val result = WorkoutRepeat.repeat(source, sourceStart, newStart, profile.workoutRules(workouts.library), logs)
        if (!result.ok) return WorkoutRepeatOutcome.NeedsFreshPlan(result.problems.first().message)
        workouts.savePlan(profile.id, (0L until 7).map { newStart.plusDays(it) }, result.sessions)
        return WorkoutRepeatOutcome.Repeated(newStart, result.sessions.size, result.progressed)
    }
}
