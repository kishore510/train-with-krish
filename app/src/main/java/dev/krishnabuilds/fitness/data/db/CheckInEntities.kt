package dev.krishnabuilds.fitness.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

enum class CheckInStatus {
    /** Looked at, with a write-up perhaps, but no decision yet. */
    OPEN,
    /** The new target was applied to the profile. */
    APPLIED,
    /** Kept the old target (or there was nothing to change). */
    KEPT,
}

/**
 * One weekly check-in per profile and week. [facts] and [advice] are JSON
 * ([dev.krishnabuilds.fitness.domain.checkin.CheckInFacts] and
 * [dev.krishnabuilds.fitness.domain.checkin.CheckInAdvice]), so a past check-in reads
 * exactly as it did, even after later weigh-ins change the trend.
 */
@Entity(
    tableName = "check_ins",
    foreignKeys = [ForeignKey(entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["profileId", "weekStart"], unique = true)],
)
data class CheckInEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    /** Monday of the week reviewed. */
    val weekStart: LocalDate,
    val status: CheckInStatus,
    val kcalChange: Int,
    val facts: String,
    /** Claude's write-up, once asked for; null means the built-in one. */
    val advice: String? = null,
    val updatedAt: Instant,
)

@Dao
interface CheckInDao {
    @Upsert
    suspend fun upsert(checkIn: CheckInEntity): Long

    @Query("SELECT * FROM check_ins WHERE profileId = :profileId AND weekStart = :weekStart")
    suspend fun get(profileId: Long, weekStart: LocalDate): CheckInEntity?

    @Query("SELECT * FROM check_ins WHERE profileId = :profileId AND weekStart = :weekStart")
    fun observe(profileId: Long, weekStart: LocalDate): Flow<CheckInEntity?>

    @Query("SELECT * FROM check_ins WHERE profileId = :profileId AND status != 'OPEN' ORDER BY weekStart DESC LIMIT :limit")
    fun observeHistory(profileId: Long, limit: Int): Flow<List<CheckInEntity>>
}
