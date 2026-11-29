package dev.krishnabuilds.fitness.data.repo

import dev.krishnabuilds.fitness.ai.CheckInContext
import dev.krishnabuilds.fitness.data.db.CheckInDao
import dev.krishnabuilds.fitness.data.db.CheckInEntity
import dev.krishnabuilds.fitness.data.db.CheckInStatus
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.ProfileDao
import dev.krishnabuilds.fitness.domain.checkin.CheckInAdvice
import dev.krishnabuilds.fitness.domain.checkin.CheckInFacts
import dev.krishnabuilds.fitness.domain.checkin.CheckInInput
import dev.krishnabuilds.fitness.domain.checkin.CheckInRules
import dev.krishnabuilds.fitness.domain.progress.Adherence
import dev.krishnabuilds.fitness.domain.progress.MealTally
import dev.krishnabuilds.fitness.domain.progress.Reading
import dev.krishnabuilds.fitness.domain.progress.WeightTrend
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject
import javax.inject.Singleton

/** A stored check-in, decoded. */
data class CheckIn(val entity: CheckInEntity, val facts: CheckInFacts, val advice: CheckInAdvice?)

/**
 * The weekly check-in: gathers last week's logs, runs [CheckInRules], and stores the
 * outcome. Nothing changes the profile until the person taps Apply.
 */
@Singleton
class CheckInRepository @Inject constructor(
    private val dao: CheckInDao,
    private val profileDao: ProfileDao,
    private val journal: JournalRepository,
    private val water: WaterRepository,
    private val meals: MealRepository,
    private val nutritionist: NutritionistPlanRepository,
    private val workouts: WorkoutRepository,
    private val clock: Clock,
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    fun observe(profileId: Long, weekStart: LocalDate): Flow<CheckInEntity?> = dao.observe(profileId, weekStart)

    fun history(profileId: Long): Flow<List<CheckInEntity>> = dao.observeHistory(profileId, HISTORY)

    fun decode(e: CheckInEntity): CheckIn = CheckIn(
        e,
        json.decodeFromString(CheckInFacts.serializer(), e.facts),
        e.advice?.let { runCatching { json.decodeFromString(CheckInAdvice.serializer(), it) }.getOrNull() },
    )

    /** The rules' verdict on [weekStart]'s week, from the logs as they are now. */
    suspend fun compute(profile: Profile, weekStart: LocalDate): CheckInContext {
        val today = LocalDate.now(clock)
        val weekEnd = weekStart.plusDays(6)
        val base = profile.targets(today)
        val template = nutritionist.template(profile.id).first()?.takeIf { it.active }
        val targets = template?.applyGoals(base) ?: base

        val mealRows = meals.mealsBetween(profile.id, weekStart, weekEnd).first()
        val tally = mealRows.groupBy { it.day }.mapValues { (_, ms) -> MealTally(ms.size, ms.count { it.eaten }, ms.filter { it.eaten }.sumOf { it.kcal }) }
        val waterByDay = water.dailyTotals(profile.id, weekStart, weekEnd).first().associate { it.day to it.totalMl }
        val sessions = workouts.sessionsBetween(profile.id, weekStart, weekEnd).first()
            .groupBy { it.day }.mapValues { (_, ss) -> ss.any { it.completedAt != null } }
        val entries = journal.entriesSince(profile.id, weekStart).first().filter { !it.day.isAfter(weekEnd) }
        val readings = entries.map { Reading(it.day, it.mood, it.energy, it.sleepHours) }
        val days = Adherence.days(weekStart, weekEnd, today, tally, waterByDay, sessions, readings, targets.kcal, targets.waterMl)

        val facts = CheckInRules.decide(
            CheckInInput(
                weekStart = weekStart,
                goal = profile.goal,
                weightKg = profile.weightKg,
                bmr = base.bmr,
                tdee = base.tdee,
                kcalTarget = targets.kcal,
                nutritionistSetsKcal = template != null,
                trend = WeightTrend.of(journal.weights(profile.id).first()),
                week = Adherence.summary(days),
            ),
        )
        val notes = entries.sortedWith(compareBy({ it.day }, { it.loggedAt })).map { it.note }.filter { it.isNotBlank() }
        return CheckInContext(facts, profile.healthNotes, notes)
    }

    /** Keeps Claude's write-up with the open check-in, so leaving the screen doesn't lose it. */
    suspend fun saveAdvice(profileId: Long, facts: CheckInFacts, advice: CheckInAdvice) =
        store(profileId, facts, advice, CheckInStatus.OPEN)

    /**
     * Applies the new target: the change goes into the profile's running adjustment, so
     * it follows weight and goal changes from then on. A nutritionist's plan, or no
     * change, only records the check-in.
     */
    suspend fun decide(profileId: Long, facts: CheckInFacts, advice: CheckInAdvice?, apply: Boolean): Profile? {
        val profile = profileDao.get(profileId) ?: return null
        val canApply = apply && !facts.advisoryOnly && facts.kcalChange != 0
        val updated = if (canApply) {
            val today = LocalDate.now(clock)
            var p = profile.copy(kcalAdjustment = profile.kcalAdjustment + facts.kcalChange)
            // The safety floor or rounding can swallow part of the change; correct once.
            val miss = facts.kcalAfter - p.targets(today).kcal
            if (miss != 0) p = p.copy(kcalAdjustment = p.kcalAdjustment + miss)
            profileDao.upsert(p)
            p
        } else profile
        store(profileId, facts, advice, if (canApply) CheckInStatus.APPLIED else CheckInStatus.KEPT)
        return updated
    }

    private suspend fun store(profileId: Long, facts: CheckInFacts, advice: CheckInAdvice?, status: CheckInStatus) {
        val existing = dao.get(profileId, facts.weekStartDate)
        dao.upsert(
            CheckInEntity(
                id = existing?.id ?: 0,
                profileId = profileId,
                weekStart = facts.weekStartDate,
                status = status,
                kcalChange = if (status == CheckInStatus.APPLIED) facts.kcalChange else 0,
                facts = json.encodeToString(CheckInFacts.serializer(), facts),
                advice = advice?.let { json.encodeToString(CheckInAdvice.serializer(), it) } ?: existing?.advice,
                updatedAt = Instant.now(clock),
            ),
        )
    }

    companion object {
        const val HISTORY = 12

        /** The week a check-in on [today] reviews: last Monday to Sunday. */
        fun reviewedWeek(today: LocalDate): LocalDate =
            today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1)
    }
}
