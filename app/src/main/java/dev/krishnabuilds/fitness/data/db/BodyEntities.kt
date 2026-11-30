package dev.krishnabuilds.fitness.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

/**
 * Tape measurements for one day, in cm (body fat in %). Every one is optional, so a
 * person can track only their waist. One row per profile and day: logging again on
 * the same day updates it.
 */
@Entity(
    tableName = "body_measurements",
    foreignKeys = [ForeignKey(entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("profileId", "day", unique = true)],
)
data class BodyMeasurement(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val day: LocalDate,
    val loggedAt: Instant,
    val waistCm: Double? = null,
    val hipCm: Double? = null,
    val chestCm: Double? = null,
    val neckCm: Double? = null,
    val armLeftCm: Double? = null,
    val armRightCm: Double? = null,
    val thighLeftCm: Double? = null,
    val thighRightCm: Double? = null,
    val calfCm: Double? = null,
    /** From a smart scale or a calliper test; the app's own estimate is never stored. */
    val bodyFatPct: Double? = null,
) {
    val isEmpty: Boolean get() = Measure.entries.all { it.of(this) == null }
}

/** Each measurement, with how to take it. The order is the order on screen. */
enum class Measure(val label: String, val unit: String, val how: String, val of: (BodyMeasurement) -> Double?) {
    WAIST("Waist", "cm", "Halfway between your lowest rib and the top of your hip bone, after breathing out normally.", { it.waistCm }),
    HIP("Hips", "cm", "Around the widest part of your bottom, feet together.", { it.hipCm }),
    CHEST("Chest", "cm", "Around the fullest part, under the armpits, arms relaxed.", { it.chestCm }),
    NECK("Neck", "cm", "Just below the Adam's apple (or the middle of the neck), tape sloping slightly down to the front.", { it.neckCm }),
    ARM_LEFT("Left upper arm", "cm", "Halfway between shoulder and elbow, arm relaxed by your side.", { it.armLeftCm }),
    ARM_RIGHT("Right upper arm", "cm", "Halfway between shoulder and elbow, arm relaxed by your side.", { it.armRightCm }),
    THIGH_LEFT("Left thigh", "cm", "Around the thickest part, just below the buttock, standing with weight on both feet.", { it.thighLeftCm }),
    THIGH_RIGHT("Right thigh", "cm", "Around the thickest part, just below the buttock, standing with weight on both feet.", { it.thighRightCm }),
    CALF("Calf", "cm", "Around the widest part, standing.", { it.calfCm }),
    BODY_FAT("Body fat", "%", "From a smart scale or a professional test, if you have one. Leave empty otherwise.", { it.bodyFatPct }),
    ;

    /** A tape measurement in cm (everything but body fat), so it follows the length unit. */
    val isTape: Boolean get() = this != BODY_FAT

    /** Sensible values in cm (or %), so a typo is caught on save. */
    val range: ClosedFloatingPointRange<Double> get() = when (this) {
        WAIST, HIP, CHEST -> 40.0..220.0
        NECK -> 20.0..70.0
        ARM_LEFT, ARM_RIGHT -> 12.0..70.0
        THIGH_LEFT, THIGH_RIGHT -> 25.0..110.0
        CALF -> 20.0..70.0
        BODY_FAT -> 2.0..70.0
    }

    fun set(m: BodyMeasurement, v: Double?): BodyMeasurement = when (this) {
        WAIST -> m.copy(waistCm = v)
        HIP -> m.copy(hipCm = v)
        CHEST -> m.copy(chestCm = v)
        NECK -> m.copy(neckCm = v)
        ARM_LEFT -> m.copy(armLeftCm = v)
        ARM_RIGHT -> m.copy(armRightCm = v)
        THIGH_LEFT -> m.copy(thighLeftCm = v)
        THIGH_RIGHT -> m.copy(thighRightCm = v)
        CALF -> m.copy(calfCm = v)
        BODY_FAT -> m.copy(bodyFatPct = v)
    }
}

@Dao
interface BodyMeasurementDao {
    @Upsert
    suspend fun upsert(m: BodyMeasurement): Long

    @Query("SELECT * FROM body_measurements WHERE profileId = :profileId ORDER BY day DESC")
    fun observeAll(profileId: Long): Flow<List<BodyMeasurement>>

    @Query("SELECT * FROM body_measurements WHERE profileId = :profileId AND day = :day")
    suspend fun onDay(profileId: Long, day: LocalDate): BodyMeasurement?

    @Query("DELETE FROM body_measurements WHERE id = :id")
    suspend fun delete(id: Long)
}
