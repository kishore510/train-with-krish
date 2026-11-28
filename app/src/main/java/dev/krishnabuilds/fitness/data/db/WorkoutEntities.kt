package dev.krishnabuilds.fitness.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.krishnabuilds.fitness.domain.exercise.ExerciseKind
import dev.krishnabuilds.fitness.domain.plan.ExerciseItem
import dev.krishnabuilds.fitness.domain.plan.WorkoutSession
import dev.krishnabuilds.fitness.domain.workout.LoggedSet
import java.time.Instant
import java.time.LocalDate

/** One generated week of workouts. Rest days have no session row. */
@Entity(
    tableName = "workout_plans",
    foreignKeys = [ForeignKey(entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("profileId", "endDate")],
)
data class WorkoutPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val createdAt: Instant,
) {
    val dates: List<LocalDate> get() = generateSequence(startDate) { it.plusDays(1) }.takeWhile { !it.isAfter(endDate) }.toList()
}

/** One training day. The blocks hold library ids, never invented moves. */
@Entity(
    tableName = "workout_sessions",
    foreignKeys = [ForeignKey(entity = WorkoutPlanEntity::class, parentColumns = ["id"], childColumns = ["planId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("planId"), Index("profileId", "day")],
)
data class WorkoutSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planId: Long,
    val profileId: Long,
    val day: LocalDate,
    val title: String,
    val estimatedMinutes: Int,
    val warmup: List<ExerciseItem>,
    val main: List<ExerciseItem>,
    val cooldown: List<ExerciseItem>,
    val startedAt: Instant? = null,
    val completedAt: Instant? = null,
    val note: String = "",
    /** Set when the person changed this day ("20-minute version", "No equipment"). */
    val adjusted: String? = null,
    /** The session as first planned (JSON), kept while [adjusted] is set so "Back to plan" can restore it. */
    val original: String? = null,
) {
    val done: Boolean get() = completedAt != null
    val started: Boolean get() = startedAt != null

    fun toSession(): WorkoutSession = WorkoutSession(day.toString(), title, estimatedMinutes, warmup, main, cooldown)

    /** Same row and day, new content. */
    fun replacedWith(s: WorkoutSession): WorkoutSessionEntity =
        copy(title = s.title, estimatedMinutes = s.estimatedMinutes, warmup = s.warmup, main = s.main, cooldown = s.cooldown)

    fun items(block: ExerciseKind): List<ExerciseItem> = when (block) {
        ExerciseKind.WARMUP -> warmup
        ExerciseKind.MAIN -> main
        ExerciseKind.COOLDOWN -> cooldown
    }

    companion object {
        fun from(s: WorkoutSession, planId: Long, profileId: Long, day: LocalDate) = WorkoutSessionEntity(
            planId = planId, profileId = profileId, day = day, title = s.title, estimatedMinutes = s.estimatedMinutes,
            warmup = s.warmup, main = s.main, cooldown = s.cooldown,
        )
    }
}

/**
 * One set someone did. Tied to the profile, not the plan, so history survives a
 * re-planned week: [sessionId] is kept for grouping only, without a foreign key.
 */
@Entity(
    tableName = "set_logs",
    foreignKeys = [ForeignKey(entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("sessionId"), Index("profileId", "exerciseId")],
)
data class SetLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val sessionId: Long,
    val day: LocalDate,
    val exerciseId: String,
    val block: ExerciseKind,
    val itemIndex: Int,
    val setIndex: Int,
    val reps: Int? = null,
    val durationSec: Int? = null,
    val weightKg: Double? = null,
    val rpe: Int? = null,
    val doneAt: Instant,
) {
    fun toLogged() = LoggedSet(exerciseId, day, reps, durationSec, weightKg, rpe)
}
