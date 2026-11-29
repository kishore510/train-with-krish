package dev.krishnabuilds.fitness.data.repo

import dev.krishnabuilds.fitness.data.db.CycleDao
import dev.krishnabuilds.fitness.data.db.CycleLog
import dev.krishnabuilds.fitness.domain.cycle.Flow
import dev.krishnabuilds.fitness.domain.cycle.Symptom
import kotlinx.coroutines.flow.Flow as KFlow
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CycleRepository @Inject constructor(
    private val dao: CycleDao,
    private val clock: Clock,
) {
    /** Oldest first. */
    fun logs(profileId: Long): KFlow<List<CycleLog>> = dao.observeAll(profileId)

    fun day(profileId: Long, day: LocalDate): KFlow<CycleLog?> = dao.observeDay(profileId, day)

    suspend fun all(profileId: Long): List<CycleLog> = dao.all(profileId)

    /**
     * Logs a whole period at once, from [start] for [days] days (never past [today]).
     * Days already logged keep their symptoms and any heavier flow.
     */
    suspend fun logPeriod(profileId: Long, start: LocalDate, days: Int, today: LocalDate, flow: Flow = Flow.MEDIUM) {
        (0 until days).map { start.plusDays(it.toLong()) }.filter { !it.isAfter(today) }.forEach { d ->
            val existing = dao.onDay(profileId, d)
            val keep = existing?.flow?.takeIf { it >= flow }
            dao.upsert(
                CycleLog(
                    id = existing?.id ?: 0, profileId = profileId, day = d, flow = keep ?: flow,
                    symptoms = existing?.symptoms ?: emptySet(), loggedAt = Instant.now(clock),
                ),
            )
        }
    }

    /** Sets one day's log; nothing logged (no flow, no symptoms) removes the day. */
    suspend fun set(profileId: Long, day: LocalDate, flow: Flow, symptoms: Set<Symptom>) {
        val existing = dao.onDay(profileId, day)
        if (flow == Flow.NONE && symptoms.isEmpty()) {
            existing?.let { dao.delete(it.id) }
            return
        }
        dao.upsert(CycleLog(id = existing?.id ?: 0, profileId = profileId, day = day, flow = flow, symptoms = symptoms, loggedAt = Instant.now(clock)))
    }
}
