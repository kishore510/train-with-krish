package dev.krishnabuilds.fitness.data.repo

import dev.krishnabuilds.fitness.data.db.BodyMeasurement
import dev.krishnabuilds.fitness.data.db.BodyMeasurementDao
import dev.krishnabuilds.fitness.data.db.Measure
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.domain.health.BodyReport
import dev.krishnabuilds.fitness.domain.health.HealthInput
import dev.krishnabuilds.fitness.domain.health.HealthInsights
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BodyRepository @Inject constructor(
    private val dao: BodyMeasurementDao,
    private val clock: Clock,
) {
    /** Newest first. */
    fun measurements(profileId: Long): Flow<List<BodyMeasurement>> = dao.observeAll(profileId)

    /**
     * Saves [m], replacing whatever was logged for the same day (one row per day). An
     * entry with nothing in it deletes that day instead.
     */
    suspend fun save(m: BodyMeasurement) {
        val existing = dao.onDay(m.profileId, m.day)
        // Moving an entry to another day frees its old day.
        if (m.id != 0L && existing != null && existing.id != m.id) dao.delete(existing.id)
        if (m.isEmpty) {
            if (m.id != 0L) dao.delete(m.id)
            return
        }
        val id = if (m.id != 0L) m.id else existing?.id ?: 0L
        dao.upsert(m.copy(id = id, loggedAt = Instant.now(clock)))
    }

    suspend fun delete(m: BodyMeasurement) = dao.delete(m.id)

    companion object {
        /** Tape readings older than this don't feed the ratios: they may no longer be true. */
        const val FRESH_DAYS = 90L

        /** The newest value of each measure in [all] (newest first), with its day. */
        fun latest(all: List<BodyMeasurement>): Map<Measure, Pair<LocalDate, Double>> =
            Measure.entries.mapNotNull { m -> all.firstNotNullOfOrNull { e -> m.of(e)?.let { e.day to it } }?.let { m to it } }.toMap()

        /**
         * For each of [measures] that was ever logged: the newest value and its change since
         * the first reading (null with only one reading). [all] is newest first.
         */
        fun tape(all: List<BodyMeasurement>, measures: List<Measure>): List<TapeReading> = measures.mapNotNull { m ->
            val readings = all.mapNotNull { e -> m.of(e)?.let { e.day to it } }
            val (day, value) = readings.firstOrNull() ?: return@mapNotNull null
            val first = readings.last()
            TapeReading(m, day, value, if (readings.size > 1) Math.round((value - first.second) * 10) / 10.0 else null, first.first)
        }

        /** The body report for [profile], from its weight and the fresh tape readings. */
        fun report(profile: Profile, all: List<BodyMeasurement>, today: LocalDate): BodyReport {
            val fresh = latest(all).filterValues { (day, _) -> !day.isBefore(today.minusDays(FRESH_DAYS)) }.mapValues { it.value.second }
            return HealthInsights.report(
                HealthInput(
                    sex = profile.sex,
                    age = profile.age(today),
                    heightCm = profile.heightCm,
                    weightKg = profile.weightKg,
                    ethnicity = profile.ethnicity,
                    goal = profile.goal,
                    dietType = profile.diet.dietType,
                    workoutDaysPerWeek = profile.workoutDaysPerWeek,
                    waistCm = fresh[Measure.WAIST],
                    hipCm = fresh[Measure.HIP],
                    neckCm = fresh[Measure.NECK],
                ),
            )
        }
    }
}

/** One measure's newest reading, and its change since [sinceDay] (its first reading). */
data class TapeReading(val measure: Measure, val day: LocalDate, val value: Double, val change: Double?, val sinceDay: LocalDate)
