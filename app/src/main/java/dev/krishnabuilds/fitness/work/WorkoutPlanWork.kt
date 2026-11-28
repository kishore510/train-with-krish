package dev.krishnabuilds.fitness.work

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.krishnabuilds.fitness.R
import dev.krishnabuilds.fitness.ai.AiException
import dev.krishnabuilds.fitness.ai.WorkoutPlanGenerator
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.data.repo.WorkoutRepository
import dev.krishnabuilds.fitness.data.repo.workoutPlanInput
import dev.krishnabuilds.fitness.domain.workout.TrainingDays
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Writes a week of workouts in the background, one job per profile (see [MealPlanScheduler]). */
@Singleton
class WorkoutPlanScheduler @Inject constructor(private val workManager: WorkManager) {

    fun planWeek(profileId: Long, start: LocalDate) {
        val request = OneTimeWorkRequestBuilder<WorkoutPlanWorker>()
            .setInputData(workDataOf(WorkoutPlanWorker.KEY_PROFILE to profileId, WorkoutPlanWorker.KEY_START to start.toEpochDay()))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag(TAG)
            .build()
        workManager.enqueueUniqueWork(name(profileId), ExistingWorkPolicy.KEEP, request)
    }

    fun cancel(profileId: Long) {
        workManager.cancelUniqueWork(name(profileId))
    }

    fun dismiss() {
        workManager.pruneWork()
    }

    fun observe(profileId: Long): Flow<PlanJob> = workManager.getWorkInfosForUniqueWorkFlow(name(profileId)).map { infos ->
        val info = infos.lastOrNull() ?: return@map PlanJob.Idle
        when (info.state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.BLOCKED -> PlanJob.Running(
                done = info.progress.getInt(WorkoutPlanWorker.KEY_DONE, 0),
                total = info.progress.getInt(WorkoutPlanWorker.KEY_TOTAL, 0),
                attempt = info.progress.getInt(WorkoutPlanWorker.KEY_ATTEMPT, 1),
                singleDay = null,
            )
            WorkInfo.State.FAILED -> PlanJob.Failed(info.outputData.getString(WorkoutPlanWorker.KEY_ERROR) ?: "Workout planning failed.")
            WorkInfo.State.SUCCEEDED -> info.outputData.getInt(WorkoutPlanWorker.KEY_FAILED_DAYS, 0).let { if (it > 0) PlanJob.Partial(it) else PlanJob.Idle }
            WorkInfo.State.CANCELLED -> PlanJob.Idle
        }
    }

    private fun name(profileId: Long) = "workout-plan-$profileId"

    companion object {
        const val TAG = "workout-plan"
    }
}

@HiltWorker
class WorkoutPlanWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val profiles: ProfileRepository,
    private val workouts: WorkoutRepository,
    private val generator: WorkoutPlanGenerator,
    private val clock: Clock,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val profile = profiles.get(inputData.getLong(KEY_PROFILE, 0)) ?: return fail("That profile no longer exists.")
        val today = LocalDate.now(clock)
        val start = LocalDate.ofEpochDay(inputData.getLong(KEY_START, today.toEpochDay()))
        val block = (0L until 7).map { start.plusDays(it) }
        val dates = TrainingDays.dates(start, profile.workoutDaysPerWeek)
        runCatching { setForeground(foregroundInfo()) }

        val input = profile.workoutPlanInput(workouts.library, workouts.history(profile.id, today))
        return try {
            val result = generator.generateSessions(input, dates) { done, total, attempt ->
                setProgressAsync(workDataOf(KEY_DONE to done, KEY_TOTAL to total, KEY_ATTEMPT to attempt))
            }
            if (result.sessions.isEmpty()) {
                return fail("Couldn't make workouts that pass your rules. " + (result.failed.values.firstOrNull()?.firstOrNull()?.toString() ?: ""))
            }
            workouts.savePlan(profile.id, block, result.sessions)
            Result.success(workDataOf(KEY_FAILED_DAYS to result.failed.size))
        } catch (e: AiException) {
            fail(e.message ?: "Workout planning failed.")
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo()

    private fun fail(message: String) = Result.failure(Data.Builder().putString(KEY_ERROR, message).build())

    private fun foregroundInfo(): ForegroundInfo {
        MealPlanWorker.ensureChannel(applicationContext)
        val notification = NotificationCompat.Builder(applicationContext, MealPlanWorker.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_plan)
            .setContentTitle(applicationContext.getString(R.string.workout_notification_title))
            .setContentText(applicationContext.getString(R.string.workout_notification_body))
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setSilent(true)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val KEY_PROFILE = "profileId"
        const val KEY_START = "start"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_ATTEMPT = "attempt"
        const val KEY_ERROR = "error"
        const val KEY_FAILED_DAYS = "failedDays"
        private const val NOTIFICATION_ID = 2002
    }
}
