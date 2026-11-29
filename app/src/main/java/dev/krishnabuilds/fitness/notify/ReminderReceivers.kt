package dev.krishnabuilds.fitness.notify

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.krishnabuilds.fitness.data.db.JournalEntry
import dev.krishnabuilds.fitness.data.repo.JournalRepository
import dev.krishnabuilds.fitness.data.repo.MealRepository
import dev.krishnabuilds.fitness.data.repo.WaterRepository
import dev.krishnabuilds.fitness.domain.reminders.ReminderType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/** What the receivers need from Hilt. Receivers get it through an entry point, so
 *  they don't depend on Hilt rewriting their onReceive. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderEntryPoint {
    fun scheduler(): ReminderScheduler
    fun planner(): ReminderPlanner
    fun notifier(): ReminderNotifier
    fun water(): WaterRepository
    fun meals(): MealRepository
    fun journal(): JournalRepository
    fun clock(): Clock
}

private fun Context.reminders(): ReminderEntryPoint = EntryPointAccessors.fromApplication(applicationContext, ReminderEntryPoint::class.java)

/** Runs [block] off the main thread and keeps the receiver alive until it ends. */
private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    receiverScope.launch {
        try {
            block()
        } finally {
            pending.finish()
        }
    }
}

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

private fun Intent.type(): ReminderType? = getStringExtra(ReminderReceiver.EXTRA_TYPE)?.let { n -> ReminderType.entries.firstOrNull { it.name == n } }
private fun Intent.targetMinute(): Int? = if (hasExtra(ReminderReceiver.EXTRA_TARGET_MINUTE)) getIntExtra(ReminderReceiver.EXTRA_TARGET_MINUTE, 0) else null

/** An alarm fired: show the reminder unless a skipping rule says not to, then set the next one. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE) return
        val profileId = intent.getLongExtra(EXTRA_PROFILE, -1)
        val type = intent.type() ?: return
        val snooze = intent.getBooleanExtra(EXTRA_SNOOZE, false)
        val deps = context.reminders()
        runAsync {
            deps.planner().due(profileId, type, intent.targetMinute(), snooze)?.let { deps.notifier().show(it) }
            if (!snooze) {
                val firedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(intent.getLongExtra(EXTRA_AT, 0)), deps.clock().zone)
                deps.scheduler().scheduleNext(profileId, type, firedAt)
            }
        }
    }

    companion object {
        const val ACTION_FIRE = "dev.krishnabuilds.fitness.reminder.FIRE"
        const val EXTRA_PROFILE = "profile"
        const val EXTRA_TYPE = "type"
        const val EXTRA_AT = "at"
        const val EXTRA_SNOOZE = "snooze"
        const val EXTRA_TARGET_MINUTE = "target_minute"
    }
}

/** Notification buttons. Each writes to Room directly, so nothing needs the app open. */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val deps = context.reminders()
        val profileId = intent.getLongExtra(ReminderReceiver.EXTRA_PROFILE, -1)
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION, 0)
        runAsync {
            when (intent.action) {
                ACTION_ADD_WATER -> deps.water().add(profileId, GLASS_ML)
                ACTION_MEAL_EATEN -> intent.getLongExtra(EXTRA_MEAL, -1).takeIf { it > 0 }?.let { deps.meals().setEaten(it, true) }
                ACTION_SNOOZE -> intent.type()?.let { deps.scheduler().snooze(profileId, it, intent.targetMinute()) }
                ACTION_MOOD -> deps.journal().add(
                    JournalEntry(profileId = profileId, day = LocalDate.now(deps.clock()), loggedAt = deps.clock().instant(), mood = intent.getIntExtra(EXTRA_MOOD, 3)),
                )
                else -> return@runAsync
            }
            deps.notifier().cancel(notificationId)
        }
    }

    companion object {
        const val ACTION_ADD_WATER = "dev.krishnabuilds.fitness.reminder.ADD_WATER"
        const val ACTION_MEAL_EATEN = "dev.krishnabuilds.fitness.reminder.MEAL_EATEN"
        const val ACTION_SNOOZE = "dev.krishnabuilds.fitness.reminder.SNOOZE"
        const val ACTION_MOOD = "dev.krishnabuilds.fitness.reminder.MOOD"
        const val EXTRA_NOTIFICATION = "notification"
        const val EXTRA_MEAL = "meal"
        const val EXTRA_MOOD = "mood"
        const val GLASS_ML = 250
    }
}

/** Alarms don't survive a reboot, and their times are wrong after a clock or time
 *  zone change; an app update clears them too. Each of these re-arms everything. */
class RearmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        val deps = context.reminders()
        runAsync { deps.scheduler().rescheduleAll() }
    }

    private companion object {
        val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}
