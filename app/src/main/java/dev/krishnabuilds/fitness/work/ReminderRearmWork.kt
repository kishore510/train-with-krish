package dev.krishnabuilds.fitness.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.krishnabuilds.fitness.notify.ReminderScheduler
import java.util.concurrent.TimeUnit

/** A daily safety net: some phones drop alarms (aggressive battery savers, force
 *  stops). This re-arms every reminder once a day whatever happened. */
@HiltWorker
class ReminderRearmWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val scheduler: ReminderScheduler,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        scheduler.rescheduleAll()
        return Result.success()
    }

    companion object {
        private const val NAME = "reminder-rearm"

        fun enqueue(workManager: WorkManager) {
            val request = PeriodicWorkRequestBuilder<ReminderRearmWorker>(1, TimeUnit.DAYS).build()
            workManager.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
