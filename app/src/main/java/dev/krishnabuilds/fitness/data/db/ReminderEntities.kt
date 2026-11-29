package dev.krishnabuilds.fitness.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import dev.krishnabuilds.fitness.domain.reminders.ReminderConfig
import dev.krishnabuilds.fitness.domain.reminders.ReminderType
import dev.krishnabuilds.fitness.domain.reminders.WeekDays
import kotlinx.coroutines.flow.Flow

/** One reminder of one type for one profile. A missing row means the type's
 *  defaults, switched off. See [ReminderConfig] for what each field means. */
@Entity(
    tableName = "reminders",
    foreignKeys = [ForeignKey(entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["profileId", "type"], unique = true)],
)
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val type: ReminderType,
    val enabled: Boolean,
    val atMinute: Int,
    val untilMinute: Int,
    val everyMinutes: Int,
    val leadMinutes: Int,
    val days: Int = WeekDays.ALL,
) {
    fun toConfig() = ReminderConfig(type, enabled, atMinute, untilMinute, everyMinutes, leadMinutes, days)

    companion object {
        fun from(profileId: Long, c: ReminderConfig, id: Long = 0) =
            ReminderEntity(id, profileId, c.type, c.enabled, c.atMinute, c.untilMinute, c.everyMinutes, c.leadMinutes, c.days)
    }
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders WHERE profileId = :profileId")
    fun observe(profileId: Long): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE profileId = :profileId")
    suspend fun forProfile(profileId: Long): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE profileId = :profileId AND type = :type")
    suspend fun get(profileId: Long, type: ReminderType): ReminderEntity?

    @Upsert
    suspend fun upsert(reminder: ReminderEntity): Long
}

/** Every type for a profile, filling in defaults for types never set. */
fun List<ReminderEntity>.configs(): Map<ReminderType, ReminderConfig> =
    ReminderType.entries.associateWith { t -> firstOrNull { it.type == t }?.toConfig() ?: ReminderConfig.default(t) }
