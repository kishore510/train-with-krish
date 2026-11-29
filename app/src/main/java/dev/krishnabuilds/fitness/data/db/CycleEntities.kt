package dev.krishnabuilds.fitness.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import dev.krishnabuilds.fitness.domain.cycle.CycleDay
import dev.krishnabuilds.fitness.domain.cycle.Flow
import dev.krishnabuilds.fitness.domain.cycle.Symptom
import java.time.Instant
import java.time.LocalDate

/**
 * One day of cycle tracking: bleeding and symptoms. One row per profile and day.
 * Never sent anywhere: not to Claude, and not in any prompt.
 */
@Entity(
    tableName = "cycle_logs",
    foreignKeys = [ForeignKey(entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("profileId", "day", unique = true)],
)
data class CycleLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val day: LocalDate,
    val flow: Flow,
    val symptoms: Set<Symptom>,
    val loggedAt: Instant,
) {
    val isEmpty: Boolean get() = flow == Flow.NONE && symptoms.isEmpty()
    fun toDay() = CycleDay(day, flow, symptoms)
}

@Dao
interface CycleDao {
    @Upsert
    suspend fun upsert(log: CycleLog): Long

    @Query("SELECT * FROM cycle_logs WHERE profileId = :profileId ORDER BY day")
    fun observeAll(profileId: Long): kotlinx.coroutines.flow.Flow<List<CycleLog>>

    @Query("SELECT * FROM cycle_logs WHERE profileId = :profileId ORDER BY day")
    suspend fun all(profileId: Long): List<CycleLog>

    @Query("SELECT * FROM cycle_logs WHERE profileId = :profileId AND day = :day")
    fun observeDay(profileId: Long, day: LocalDate): kotlinx.coroutines.flow.Flow<CycleLog?>

    @Query("SELECT * FROM cycle_logs WHERE profileId = :profileId AND day = :day")
    suspend fun onDay(profileId: Long, day: LocalDate): CycleLog?

    @Query("DELETE FROM cycle_logs WHERE id = :id")
    suspend fun delete(id: Long)
}
