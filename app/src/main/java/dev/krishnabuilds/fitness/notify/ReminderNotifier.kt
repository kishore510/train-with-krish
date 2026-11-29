package dev.krishnabuilds.fitness.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.krishnabuilds.fitness.MainActivity
import dev.krishnabuilds.fitness.R
import dev.krishnabuilds.fitness.domain.reminders.ReminderType
import javax.inject.Inject
import javax.inject.Singleton

/** Posts reminders. One channel per type, so each can be tuned or muted in Android's settings. */
@Singleton
class ReminderNotifier @Inject constructor(@ApplicationContext private val context: Context) {

    fun canPost(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun ensureChannels() {
        val nm = context.getSystemService(NotificationManager::class.java)
        ReminderType.entries.forEach { type ->
            if (nm.getNotificationChannel(channelId(type)) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(channelId(type), context.getString(channelName(type)), NotificationManager.IMPORTANCE_DEFAULT),
                )
            }
        }
    }

    fun show(due: DueReminder) {
        if (!canPost()) return
        ensureChannels()
        val id = notificationId(due.profileId, due.type)
        val builder = NotificationCompat.Builder(context, channelId(due.type))
            .setSmallIcon(R.drawable.ic_stat_reminder)
            .setContentTitle(due.title)
            .setContentText(due.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(due.body))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openIntent(due, id))
        when (due.type) {
            ReminderType.WATER -> {
                builder.addAction(0, "+250 ml", action(due, id, ReminderActionReceiver.ACTION_ADD_WATER))
                builder.addAction(0, "Snooze 15 min", action(due, id, ReminderActionReceiver.ACTION_SNOOZE))
            }
            ReminderType.MEAL -> {
                if (due.mealId != null) builder.addAction(0, "Eaten", action(due, id, ReminderActionReceiver.ACTION_MEAL_EATEN))
                builder.addAction(0, "Snooze 15 min", action(due, id, ReminderActionReceiver.ACTION_SNOOZE))
            }
            ReminderType.WORKOUT -> builder.addAction(0, "Snooze 15 min", action(due, id, ReminderActionReceiver.ACTION_SNOOZE))
            ReminderType.JOURNAL -> MOODS.forEach { (mood, label) ->
                builder.addAction(0, label, action(due, id, ReminderActionReceiver.ACTION_MOOD, tag = "$mood") { putExtra(ReminderActionReceiver.EXTRA_MOOD, mood) })
            }
            // Tapping opens the review; a later nudge would only nag.
            ReminderType.WEEKLY_REVIEW -> builder.setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
        }
        runCatching { NotificationManagerCompat.from(context).notify(id, builder.build()) }
    }

    fun cancel(notificationId: Int) = NotificationManagerCompat.from(context).cancel(notificationId)

    private fun openIntent(due: DueReminder, id: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .setData(Uri.parse("reminder-open://$id"))
            .putExtra(EXTRA_OPEN, due.type.name)
            .putExtra(EXTRA_PROFILE, due.profileId)
            .apply {
                due.mealId?.let { putExtra(EXTRA_MEAL, it) }
                due.sessionId?.let { putExtra(EXTRA_SESSION, it) }
            }
        return PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun action(due: DueReminder, id: Int, action: String, tag: String = "", extra: Intent.() -> Unit = {}): PendingIntent {
        val intent = Intent(context, ReminderActionReceiver::class.java)
            .setAction(action)
            // Each button needs its own data URI: extras alone don't make PendingIntents distinct.
            .setData(Uri.parse("reminder-action://$id/$action/$tag"))
            .putExtra(ReminderActionReceiver.EXTRA_NOTIFICATION, id)
            .putExtra(ReminderReceiver.EXTRA_PROFILE, due.profileId)
            .putExtra(ReminderReceiver.EXTRA_TYPE, due.type.name)
            .apply {
                due.mealId?.let { putExtra(ReminderActionReceiver.EXTRA_MEAL, it) }
                due.targetMinute?.let { putExtra(ReminderReceiver.EXTRA_TARGET_MINUTE, it) }
                extra()
            }
        return PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        const val EXTRA_OPEN = "open"
        const val EXTRA_PROFILE = "open_profile"
        const val EXTRA_MEAL = "open_meal"
        const val EXTRA_SESSION = "open_session"

        private val MOODS = listOf(4 to "🙂 Good", 3 to "😐 Okay", 2 to "🙁 Low")

        fun channelId(type: ReminderType) = "reminder_" + type.name.lowercase()

        private fun channelName(type: ReminderType) = when (type) {
            ReminderType.WATER -> R.string.reminder_channel_water
            ReminderType.MEAL -> R.string.reminder_channel_meal
            ReminderType.WORKOUT -> R.string.reminder_channel_workout
            ReminderType.JOURNAL -> R.string.reminder_channel_journal
            ReminderType.WEEKLY_REVIEW -> R.string.reminder_channel_weekly_review
        }

        fun notificationId(profileId: Long, type: ReminderType): Int = 4_000 + (profileId % 10_000).toInt() * SLOTS + type.ordinal

        /** Room for every type per profile, so ids never overlap between profiles. */
        private const val SLOTS = 8
    }
}
