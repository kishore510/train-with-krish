package dev.krishnabuilds.fitness.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.krishnabuilds.fitness.MainActivity
import dev.krishnabuilds.fitness.R
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The rest timer as an ongoing notification with a live countdown, so it can be
 * followed from the lock screen. It removes itself when the rest ends; the player
 * buzzes when the app is open.
 */
@Singleton
class RestTimerNotifier @Inject constructor(@ApplicationContext private val context: Context) {

    fun show(endsAtMillis: Long, nowMillis: Long, next: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        ensureChannel()
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_plan)
            .setContentTitle(context.getString(R.string.rest_notification_title))
            .setContentText("Next: $next")
            .setWhen(endsAtMillis)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setTimeoutAfter((endsAtMillis - nowMillis).coerceAtLeast(1_000))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(open)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
    }

    fun cancel() {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    private fun ensureChannel() {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, context.getString(R.string.rest_channel_name), NotificationManager.IMPORTANCE_LOW))
        }
    }

    private companion object {
        const val CHANNEL_ID = "rest"
        const val NOTIFICATION_ID = 3001
    }
}
