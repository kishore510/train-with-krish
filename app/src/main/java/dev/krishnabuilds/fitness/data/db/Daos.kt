package dev.krishnabuilds.fitness.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles ORDER BY createdAt")
    fun observeAll(): Flow<List<Profile>>

    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun get(id: Long): Profile?

    @Upsert
    suspend fun upsert(profile: Profile): Long

    @Delete
    suspend fun delete(profile: Profile)
}

@Dao
interface WaterDao {
    @Insert
    suspend fun insert(log: WaterLog): Long

    @Query("SELECT COALESCE(SUM(amountMl), 0) FROM water_logs WHERE profileId = :profileId AND day = :day")
    fun observeTotal(profileId: Long, day: LocalDate): Flow<Int>

    @Query("SELECT * FROM water_logs WHERE profileId = :profileId ORDER BY loggedAt DESC LIMIT 1")
    suspend fun latest(profileId: Long): WaterLog?

    @Query("DELETE FROM water_logs WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT DISTINCT day FROM water_logs WHERE profileId = :profileId AND day >= :from")
    fun observeActiveDays(profileId: Long, from: LocalDate): Flow<List<LocalDate>>
}

@Dao
interface JournalDao {
    @Insert
    suspend fun insert(entry: JournalEntry): Long

    @Query("SELECT * FROM journal_entries WHERE profileId = :profileId AND day = :day ORDER BY loggedAt DESC")
    fun observeDay(profileId: Long, day: LocalDate): Flow<List<JournalEntry>>

    @Query("SELECT * FROM journal_entries WHERE profileId = :profileId AND day >= :from ORDER BY loggedAt DESC")
    fun observeSince(profileId: Long, from: LocalDate): Flow<List<JournalEntry>>

    @Query("SELECT DISTINCT day FROM journal_entries WHERE profileId = :profileId AND day >= :from")
    fun observeActiveDays(profileId: Long, from: LocalDate): Flow<List<LocalDate>>
}
