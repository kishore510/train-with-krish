package dev.krishnabuilds.fitness.data.repo

import dev.krishnabuilds.fitness.data.db.DayTotal
import dev.krishnabuilds.fitness.data.db.JournalDao
import dev.krishnabuilds.fitness.data.db.JournalEntry
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.ProfileDao
import dev.krishnabuilds.fitness.data.db.WaterDao
import dev.krishnabuilds.fitness.data.db.WaterLog
import dev.krishnabuilds.fitness.data.photos.PhotoStore
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import dev.krishnabuilds.fitness.domain.progress.WeightPoint
import dev.krishnabuilds.fitness.domain.today.Streaks
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProfileRepository @Inject constructor(
    private val dao: ProfileDao,
    private val settings: SettingsStore,
    private val photos: PhotoStore,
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
        // Rows cascade with the profile; the photo files don't, so they go first.
        photos.deleteAllFor(profile.id)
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

    fun dailyTotals(profileId: Long, from: LocalDate, to: LocalDate): Flow<List<DayTotal>> = dao.observeDailyTotals(profileId, from, to)
}

@Singleton
class JournalRepository @Inject constructor(
    private val dao: JournalDao,
    private val waterDao: WaterDao,
    private val profileDao: ProfileDao,
    private val clock: Clock,
) {
    fun entriesFor(profileId: Long, day: LocalDate): Flow<List<JournalEntry>> = dao.observeDay(profileId, day)

    fun entriesSince(profileId: Long, from: LocalDate): Flow<List<JournalEntry>> = dao.observeSince(profileId, from)

    /** Every logged weight, oldest first. */
    fun weights(profileId: Long): Flow<List<WeightPoint>> =
        dao.observeWeights(profileId).map { rows -> rows.map { WeightPoint(it.day, it.weightKg) } }

    /** A quick entry from Today: always for today, stamped now. */
    suspend fun add(entry: JournalEntry): Long =
        dao.insert(entry.copy(loggedAt = Instant.now(clock), day = LocalDate.now(clock)))

    suspend fun get(id: Long): JournalEntry? = dao.get(id)

    /**
     * Saves a full entry: new ones (id 0) are stamped now and keep the [JournalEntry.day]
     * chosen, so a missed day can be filled in later. Edits keep their time stamp.
     * The profile's weight follows the latest logged weight, so targets use it.
     */
    suspend fun save(entry: JournalEntry): Long {
        val id = if (entry.id == 0L) dao.insert(entry.copy(loggedAt = Instant.now(clock))) else entry.id.also { dao.update(entry) }
        syncProfileWeight(entry.profileId)
        return id
    }

    suspend fun delete(entry: JournalEntry) {
        dao.delete(entry.id)
        syncProfileWeight(entry.profileId)
    }

    private suspend fun syncProfileWeight(profileId: Long) {
        val latest = dao.latestWeight(profileId) ?: return
        val profile = profileDao.get(profileId) ?: return
        if (profile.weightKg != latest) profileDao.upsert(profile.copy(weightKg = latest))
    }

    /** Days in a row with anything logged (water or journal). */
    fun streak(profileId: Long, today: LocalDate): Flow<Int> {
        val from = today.minusDays(STREAK_LOOKBACK_DAYS)
        return combine(dao.observeActiveDays(profileId, from), waterDao.observeActiveDays(profileId, from)) { j, w ->
            Streaks.current((j + w).map { it.toEpochDay() }.toSet(), today.toEpochDay())
        }
    }

    /** The current and the longest run of days with anything logged. */
    fun streaks(profileId: Long, today: LocalDate): Flow<StreakInfo> {
        val from = today.minusDays(STREAK_LOOKBACK_DAYS)
        return combine(dao.observeActiveDays(profileId, from), waterDao.observeActiveDays(profileId, from)) { j, w ->
            val days = (j + w).map { it.toEpochDay() }.toSet()
            StreakInfo(Streaks.current(days, today.toEpochDay()), Streaks.best(days))
        }
    }

    private companion object {
        const val STREAK_LOOKBACK_DAYS = 400L
    }
}

data class StreakInfo(val current: Int, val best: Int)
