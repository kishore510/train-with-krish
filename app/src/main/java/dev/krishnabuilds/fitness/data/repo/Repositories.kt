package dev.krishnabuilds.fitness.data.repo

import dev.krishnabuilds.fitness.data.db.JournalDao
import dev.krishnabuilds.fitness.data.db.JournalEntry
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.ProfileDao
import dev.krishnabuilds.fitness.data.db.WaterDao
import dev.krishnabuilds.fitness.data.db.WaterLog
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import dev.krishnabuilds.fitness.domain.today.Streaks
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProfileRepository @Inject constructor(
    private val dao: ProfileDao,
    private val settings: SettingsStore,
    private val clock: Clock,
) {
    val profiles: Flow<List<Profile>> = dao.observeAll()

    /** The selected profile, falling back to the first one; null before setup. */
    val activeProfile: Flow<Profile?> = combine(profiles, settings.settings) { list, s ->
        list.firstOrNull { it.id == s.activeProfileId } ?: list.firstOrNull()
    }.distinctUntilChanged()

    suspend fun get(id: Long): Profile? = dao.get(id)

    suspend fun setActive(id: Long) = settings.setActiveProfile(id)

    /** Saves and returns the id. A brand-new profile becomes the active one. */
    suspend fun save(profile: Profile): Long {
        val isNew = profile.id == 0L
        val toSave = if (isNew) profile.copy(createdAt = Instant.now(clock)) else profile
        val result = dao.upsert(toSave)
        val id = if (isNew) result else profile.id
        if (isNew) settings.setActiveProfile(id)
        return id
    }

    suspend fun delete(profile: Profile) {
        dao.delete(profile)
        val remaining = profiles.first()
        settings.setActiveProfile(remaining.firstOrNull()?.id)
    }
}

@Singleton
class WaterRepository @Inject constructor(private val dao: WaterDao, private val clock: Clock) {
    fun totalFor(profileId: Long, day: LocalDate): Flow<Int> = dao.observeTotal(profileId, day)

    suspend fun add(profileId: Long, amountMl: Int): Long {
        val now = Instant.now(clock)
        return dao.insert(WaterLog(profileId = profileId, amountMl = amountMl, loggedAt = now, day = LocalDate.now(clock)))
    }

    suspend fun undo(logId: Long) = dao.delete(logId)

    suspend fun latest(profileId: Long): WaterLog? = dao.latest(profileId)
}

@Singleton
class JournalRepository @Inject constructor(
    private val dao: JournalDao,
    private val waterDao: WaterDao,
    private val clock: Clock,
) {
    fun entriesFor(profileId: Long, day: LocalDate): Flow<List<JournalEntry>> = dao.observeDay(profileId, day)

    suspend fun add(entry: JournalEntry): Long =
        dao.insert(entry.copy(loggedAt = Instant.now(clock), day = LocalDate.now(clock)))

    /** Days in a row with anything logged (water or journal). */
    fun streak(profileId: Long, today: LocalDate): Flow<Int> {
        val from = today.minusDays(STREAK_LOOKBACK_DAYS)
        return combine(dao.observeActiveDays(profileId, from), waterDao.observeActiveDays(profileId, from)) { j, w ->
            Streaks.current((j + w).map { it.toEpochDay() }.toSet(), today.toEpochDay())
        }
    }

    private companion object {
        const val STREAK_LOOKBACK_DAYS = 400L
    }
}
