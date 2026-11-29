package dev.krishnabuilds.fitness.data.repo

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.krishnabuilds.fitness.ai.WorkoutPlanInput
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.SetLog
import dev.krishnabuilds.fitness.data.db.WorkoutDao
import dev.krishnabuilds.fitness.data.db.WorkoutPlanEntity
import dev.krishnabuilds.fitness.data.db.WorkoutSessionEntity
import dev.krishnabuilds.fitness.domain.exercise.ExerciseLibrary
import dev.krishnabuilds.fitness.domain.plan.PlanJson
import dev.krishnabuilds.fitness.domain.plan.WorkoutRules
import dev.krishnabuilds.fitness.domain.plan.WorkoutSession
import dev.krishnabuilds.fitness.domain.workout.Progress
import dev.krishnabuilds.fitness.domain.workout.StarterWorkouts
import dev.krishnabuilds.fitness.domain.workout.TrainingDays
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Reads the bundled library once, on first use. */
@Singleton
class ExerciseLibraryProvider @Inject constructor(@ApplicationContext private val context: Context) {
    val library: ExerciseLibrary by lazy {
        context.assets.open(ExerciseLibrary.ASSET).bufferedReader().use { ExerciseLibrary.parse(it.readText()) }
    }
}

fun Profile.workoutRules(library: ExerciseLibrary) = WorkoutRules(
    library = library.byId,
    equipment = equipment,
    sessionsPerWeek = workoutDaysPerWeek,
    maxMinutes = workoutMinutes,
    limitations = limitations,
    hasHealthNotes = healthNotes.isNotBlank(),
)

fun Profile.workoutPlanInput(library: ExerciseLibrary, history: List<String>) =
    WorkoutPlanInput(workoutRules(library), goal, healthNotes, history)

@Singleton
class WorkoutRepository @Inject constructor(
    private val dao: WorkoutDao,
    private val libraryProvider: ExerciseLibraryProvider,
    private val clock: Clock,
) {
    val library: ExerciseLibrary get() = libraryProvider.library

    fun plansFrom(profileId: Long, day: LocalDate): Flow<List<WorkoutPlanEntity>> = dao.observePlansFrom(profileId, day)
    fun sessionsBetween(profileId: Long, from: LocalDate, to: LocalDate): Flow<List<WorkoutSessionEntity>> = dao.observeRange(profileId, from, to)
    fun sessionOn(profileId: Long, day: LocalDate): Flow<WorkoutSessionEntity?> = dao.observeDay(profileId, day)
    suspend fun sessionOnNow(profileId: Long, day: LocalDate): WorkoutSessionEntity? = dao.day(profileId, day)
    fun session(id: Long): Flow<WorkoutSessionEntity?> = dao.observeSession(id)
    suspend fun sessionNow(id: Long): WorkoutSessionEntity? = dao.session(id)
    suspend fun setsSince(profileId: Long, from: LocalDate): List<SetLog> = dao.setsSince(profileId, from)
    fun sets(sessionId: Long): Flow<List<SetLog>> = dao.observeSets(sessionId)

    /** Saves the sessions that passed. [dates] is the whole 7-day block (rest days included). */
    suspend fun savePlan(profileId: Long, dates: List<LocalDate>, sessions: Map<LocalDate, WorkoutSession>): Long {
        val plan = WorkoutPlanEntity(profileId = profileId, startDate = dates.min(), endDate = dates.max(), createdAt = Instant.now(clock))
        return dao.replaceWithPlan(plan, sessions.map { (d, s) -> WorkoutSessionEntity.from(s, 0, profileId, d) })
    }

    /**
     * A built-in week from [start], made on the phone ([StarterWorkouts]): for when
     * there's no AI set up. Returns how many sessions were saved.
     */
    suspend fun planStarterWeek(profile: Profile, start: LocalDate): Int {
        val block = (0L until 7).map { start.plusDays(it) }
        val dates = TrainingDays.dates(start, profile.workoutDaysPerWeek)
        val sessions = StarterWorkouts.week(profile.workoutRules(library), profile.goal, dates)
        if (sessions.isNotEmpty()) savePlan(profile.id, block, sessions)
        return sessions.size
    }

    /** Replaces a day with a changed version, keeping the first plan so it can be restored. */
    suspend fun adjust(row: WorkoutSessionEntity, with: WorkoutSession, label: String) {
        val original = row.original ?: PlanJson.strict.encodeToString(WorkoutSession.serializer(), row.toSession())
        dao.update(row.replacedWith(with).copy(adjusted = label, original = original))
    }

    suspend fun backToPlan(row: WorkoutSessionEntity) {
        val json = row.original ?: return
        val planned = PlanJson.strict.decodeFromString(WorkoutSession.serializer(), json)
        dao.update(row.replacedWith(planned).copy(adjusted = null, original = null))
    }

    /** Marks the session started (only the first time), at [at] or now. */
    suspend fun start(id: Long, at: Instant = Instant.now(clock)) = dao.markStarted(id, at)

    suspend fun finish(id: Long, note: String) = dao.markCompleted(id, Instant.now(clock), note.trim())

    suspend fun reopen(id: Long) {
        val row = dao.session(id) ?: return
        dao.markCompleted(id, null, row.note)
    }

    suspend fun logSet(log: SetLog): Long = dao.insertSet(log.copy(doneAt = Instant.now(clock)))

    suspend fun undoSet(id: Long) = dao.deleteSet(id)

    /** One line per recently trained move, for the next plan to progress from. */
    suspend fun history(profileId: Long, today: LocalDate): List<String> =
        Progress.summary(dao.setsSince(profileId, today.minusDays(HISTORY_DAYS)).map { it.toLogged() }, library.byId)

    /** The weight to prefill for each of [ids]: the heaviest set on the last day it was done. */
    suspend fun lastWeights(profileId: Long, ids: List<String>): Map<String, Double> {
        if (ids.isEmpty()) return emptyMap()
        val logs = dao.recentSetsFor(profileId, ids.distinct()).map { it.toLogged() }
        return ids.distinct().mapNotNull { id -> Progress.lastWeight(logs, id)?.let { id to it } }.toMap()
    }

    private companion object {
        const val HISTORY_DAYS = 28L
    }
}
