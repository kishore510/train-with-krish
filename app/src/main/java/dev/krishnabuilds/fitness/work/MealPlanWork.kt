package dev.krishnabuilds.fitness.work

import android.app.NotificationChannel
import android.app.NotificationManager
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
import dev.krishnabuilds.fitness.ai.MealPlanGenerator
import dev.krishnabuilds.fitness.data.prefs.PlanInstructionsStore
import dev.krishnabuilds.fitness.data.repo.MealRepository
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Where a plan generation is, for the Meals screen. */
sealed interface PlanJob {
    data object Idle : PlanJob
    data class Running(val done: Int, val total: Int, val attempt: Int, val singleDay: LocalDate?, val amending: Boolean = false) : PlanJob
    data class Failed(val message: String) : PlanJob
    /** Finished, but [failedDays] never passed the checks; they can be retried one by one. */
    data class Partial(val failedDays: Int) : PlanJob
}

/**
 * A week plan takes minutes to write, so it runs in WorkManager as a foreground job:
 * it carries on if the screen closes or the phone locks. One job per profile.
 */
@Singleton
class MealPlanScheduler @Inject constructor(private val workManager: WorkManager) {

    /**
     * [amend]: change the plan already saved on these days to follow the person's
     * instructions, rather than writing a fresh one. [oneOff] is an extra instruction
     * for this run only (not saved for later plans).
     */
    fun planDays(profileId: Long, start: LocalDate, days: Int, singleDay: Boolean = false, amend: Boolean = false, oneOff: String = "") {
        val request = OneTimeWorkRequestBuilder<MealPlanWorker>()
            .setInputData(
                workDataOf(
                    MealPlanWorker.KEY_PROFILE to profileId,
                    MealPlanWorker.KEY_START to start.toEpochDay(),
                    MealPlanWorker.KEY_DAYS to days,
                    MealPlanWorker.KEY_SINGLE_DAY to singleDay,
                    MealPlanWorker.KEY_AMEND to amend,
                    MealPlanWorker.KEY_ONE_OFF to oneOff.take(PlanInstructionsStore.MAX_CHARS),
                ),
            )
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag(TAG)
            .build()
        workManager.enqueueUniqueWork(name(profileId), ExistingWorkPolicy.KEEP, request)
    }

    /** Plans just [dates] (not necessarily next to each other) into the plan that already covers them. */
    fun fillDays(profileId: Long, dates: List<LocalDate>) {
        if (dates.isEmpty()) return
        val request = OneTimeWorkRequestBuilder<MealPlanWorker>()
            .setInputData(
                workDataOf(
                    MealPlanWorker.KEY_PROFILE to profileId,
                    MealPlanWorker.KEY_START to dates.min().toEpochDay(),
                    MealPlanWorker.KEY_DAYS to dates.size,
                    MealPlanWorker.KEY_DATES to dates.sorted().map { it.toEpochDay() }.toLongArray(),
                ),
            )
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag(TAG)
            .build()
        workManager.enqueueUniqueWork(name(profileId), ExistingWorkPolicy.KEEP, request)
    }

    fun cancel(profileId: Long) {
        workManager.cancelUniqueWork(name(profileId))
    }

    /** Forgets finished jobs, so a dismissed error doesn't come back. */
    fun dismiss() {
        workManager.pruneWork()
    }

    fun observe(profileId: Long): Flow<PlanJob> = workManager.getWorkInfosForUniqueWorkFlow(name(profileId)).map { infos ->
        val info = infos.lastOrNull() ?: return@map PlanJob.Idle
        when (info.state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.BLOCKED -> {
                val p = info.progress
                val start = info.progress.getLong(MealPlanWorker.KEY_START, Long.MIN_VALUE)
                PlanJob.Running(
                    done = p.getInt(MealPlanWorker.KEY_DONE, 0),
                    total = p.getInt(MealPlanWorker.KEY_TOTAL, 0),
                    attempt = p.getInt(MealPlanWorker.KEY_ATTEMPT, 1),
                    singleDay = if (p.getBoolean(MealPlanWorker.KEY_SINGLE_DAY, false) && start != Long.MIN_VALUE) LocalDate.ofEpochDay(start) else null,
                    amending = p.getBoolean(MealPlanWorker.KEY_AMEND, false),
                )
            }
            WorkInfo.State.FAILED -> PlanJob.Failed(info.outputData.getString(MealPlanWorker.KEY_ERROR) ?: "Plan generation failed.")
            WorkInfo.State.SUCCEEDED -> info.outputData.getInt(MealPlanWorker.KEY_FAILED_DAYS, 0).let { if (it > 0) PlanJob.Partial(it) else PlanJob.Idle }
            WorkInfo.State.CANCELLED -> PlanJob.Idle
        }
    }

    private fun name(profileId: Long) = "meal-plan-$profileId"

    companion object {
        const val TAG = "meal-plan"
    }
}

@HiltWorker
class MealPlanWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val profiles: ProfileRepository,
    private val meals: MealRepository,
    private val generator: MealPlanGenerator,
    private val instructions: PlanInstructionsStore,
    private val clock: Clock,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val profile = profiles.get(inputData.getLong(KEY_PROFILE, 0)) ?: return fail("That profile no longer exists.")
        val start = LocalDate.ofEpochDay(inputData.getLong(KEY_START, LocalDate.now(clock).toEpochDay()))
        val listed = inputData.getLongArray(KEY_DATES)?.map { LocalDate.ofEpochDay(it) }
        val dates = listed ?: (0 until inputData.getInt(KEY_DAYS, 7)).map { start.plusDays(it.toLong()) }
        // Filling given days keeps the rest of the plan, like a single day does.
        val intoPlan = inputData.getBoolean(KEY_SINGLE_DAY, false) || listed != null
        val singleDay = inputData.getBoolean(KEY_SINGLE_DAY, false)
        val amend = inputData.getBoolean(KEY_AMEND, false)
        val oneOff = inputData.getString(KEY_ONE_OFF).orEmpty()
        // Can be refused if the job starts while the app is in the background; it then
        // runs as normal background work.
        runCatching { setForeground(foregroundInfo(0, dates.size)) }

        val input = profile.mealPlanInput(LocalDate.now(clock)).withInstructions(instructions.get(profile.id) + oneOff)
        val current = if (amend) dates.associateWith { d -> meals.dayNow(profile.id, d).filter { !it.fromNutritionist }.map { it.toMeal() } } else emptyMap()
        return try {
            val result = generator.generateDays(input, dates, current) { done, total, attempt ->
                setProgressAsync(
                    workDataOf(
                        KEY_DONE to done, KEY_TOTAL to total, KEY_ATTEMPT to attempt, KEY_START to start.toEpochDay(),
                        KEY_SINGLE_DAY to singleDay, KEY_AMEND to amend,
                    ),
                )
            }
            if (result.days.isEmpty()) {
                return fail("Couldn't make a plan that passes your rules. " + (result.failed.values.firstOrNull()?.firstOrNull()?.toString() ?: ""))
            }
            if (intoPlan) {
                val plan = meals.planCovering(profile.id, start)
                if (plan != null) result.days.forEach { (d, day) -> meals.saveDay(plan.id, profile.id, d, day.meals) }
                else meals.savePlan(profile.id, dates, result.days, input.rules.dailyKcal, input.rules.dailyProteinG)
            } else {
                meals.savePlan(profile.id, dates, result.days, input.rules.dailyKcal, input.rules.dailyProteinG)
            }
            Result.success(workDataOf(KEY_FAILED_DAYS to result.failed.size))
        } catch (e: AiException) {
            fail(e.message ?: "Plan generation failed.")
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(0, inputData.getInt(KEY_DAYS, 7))

    private fun fail(message: String) = Result.failure(Data.Builder().putString(KEY_ERROR, message).build())

    private fun foregroundInfo(done: Int, total: Int): ForegroundInfo {
        ensureChannel(applicationContext)
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_plan)
            .setContentTitle(applicationContext.getString(R.string.plan_notification_title))
            .setContentText(applicationContext.getString(R.string.plan_notification_body))
            .setProgress(total, done, done == 0)
            .setOngoing(true)
            .setSilent(true)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val KEY_PROFILE = "profileId"
        const val KEY_START = "start"
        const val KEY_DAYS = "days"
        const val KEY_SINGLE_DAY = "singleDay"
        const val KEY_AMEND = "amend"
        const val KEY_ONE_OFF = "oneOff"
        const val KEY_DATES = "dates"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_ATTEMPT = "attempt"
        const val KEY_ERROR = "error"
        const val KEY_FAILED_DAYS = "failedDays"
        const val CHANNEL_ID = "plans"
        private const val NOTIFICATION_ID = 2001

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, context.getString(R.string.plan_channel_name), NotificationManager.IMPORTANCE_LOW),
                )
            }
        }
    }
}
