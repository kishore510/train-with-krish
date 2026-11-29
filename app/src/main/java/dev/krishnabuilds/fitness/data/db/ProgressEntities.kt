package dev.krishnabuilds.fitness.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import dev.krishnabuilds.fitness.domain.progress.Pose
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

/**
 * A progress photo. The image is a JPEG in app-private storage
 * (files/progress/[fileName]); it is never uploaded and is excluded from backup.
 */
@Entity(
    tableName = "progress_photos",
    foreignKeys = [ForeignKey(entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("profileId", "pose", "day")],
)
data class ProgressPhoto(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val day: LocalDate,
    val pose: Pose,
    val fileName: String,
    val takenAt: Instant,
    /** The trend weight when the photo was taken, if any was logged. */
    val weightKg: Double? = null,
)

@Dao
interface ProgressPhotoDao {
    @Insert
    suspend fun insert(photo: ProgressPhoto): Long

    @Query("SELECT * FROM progress_photos WHERE profileId = :profileId ORDER BY day DESC, takenAt DESC")
    fun observeAll(profileId: Long): Flow<List<ProgressPhoto>>

    @Query("SELECT * FROM progress_photos WHERE profileId = :profileId AND pose = :pose ORDER BY day DESC, takenAt DESC LIMIT 1")
    suspend fun latest(profileId: Long, pose: Pose): ProgressPhoto?

    @Query("SELECT * FROM progress_photos WHERE id = :id")
    suspend fun get(id: Long): ProgressPhoto?

    @Query("SELECT fileName FROM progress_photos WHERE profileId = :profileId")
    suspend fun fileNames(profileId: Long): List<String>

    @Query("DELETE FROM progress_photos WHERE id = :id")
    suspend fun delete(id: Long)
}
