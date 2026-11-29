package dev.krishnabuilds.fitness.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.ProfileDao
import dev.krishnabuilds.fitness.domain.reminders.QuietHours
import dev.krishnabuilds.fitness.domain.reminders.ReminderType
import dev.krishnabuilds.fitness.domain.reminders.minuteOfDay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sets one alarm per profile and reminder type: the next time it should fire. When
 * it fires, [ReminderReceiver] shows it (or skips it) and asks for the next one, so
 * each reminder is a chain of single alarms. Exact alarms when Android allows them,
 * otherwise inexact ones (a few minutes late), and the Reminders screen says so.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val planner: ReminderPlanner,
    private val profiles: ProfileDao,
    private val clock: Clock,
) {
    private val alarms: AlarmManager = context.getSystemService(AlarmManager::class.java)
    private val lock = Mutex()

    fun canScheduleExact(): Boolean = alarms.canScheduleExactAlarms()

    /** Re-arms every reminder of every profile. Safe to call any time: after a
     *  reboot, a clock change, an update, a settings change or on app start. */
    suspend fun rescheduleAll() = lock.withLock {
        val quiet = planner.quietHours()
        val now = LocalDateTime.now(clock)
        profiles.all().forEach { arm(it, quiet, now) }
    }

    suspend fun reschedule(profileId: Long) = lock.withLock {
        val profile = profiles.get(profileId) ?: return@withLock ReminderType.entries.forEach { cancel(profileId, it) }
        arm(profile, planner.quietHours(), LocalDateTime.now(clock))
    }

    /** After [type] fired at [firedAt]: sets the one after it. */
    suspend fun scheduleNext(profileId: Long, type: ReminderType, firedAt: LocalDateTime) = lock.withLock {
        val profile = profiles.get(profileId) ?: return@withLock cancel(profileId, type)
        val after = maxOf(firedAt, LocalDateTime.now(clock))
        val cfg = planner.configs(profileId).getValue(type)
        val at = planner.next(profile, cfg, planner.quietHours(), after)
        if (at == null) cancel(profileId, type) else set(profileId, type, at, if (type == ReminderType.MEAL) at.toLocalTime().minuteOfDay() + cfg.leadMinutes else null, snooze = false)
    }

    /** Shows the same reminder again in 15 minutes, without changing the chain. */
    fun snooze(profileId: Long, type: ReminderType, targetMinute: Int?) {
        set(profileId, type, LocalDateTime.now(clock).plus(SNOOZE), targetMinute, snooze = true)
    }

    private suspend fun arm(profile: Profile, quiet: QuietHours, now: LocalDateTime) {
        planner.configs(profile.id).forEach { (type, cfg) ->
            val at = planner.next(profile, cfg, quiet, now)
            if (at == null) cancel(profile.id, type) else set(profile.id, type, at, if (type == ReminderType.MEAL) at.toLocalTime().minuteOfDay() + cfg.leadMinutes else null, snooze = false)
        }
    }

    private fun set(profileId: Long, type: ReminderType, at: LocalDateTime, targetMinute: Int?, snooze: Boolean) {
        val millis = at.atZone(clock.zone).toInstant().toEpochMilli()
        val intent = fireIntent(profileId, type, snooze)
            .putExtra(ReminderReceiver.EXTRA_AT, millis)
            .apply { if (targetMinute != null) putExtra(ReminderReceiver.EXTRA_TARGET_MINUTE, targetMinute) }
        val pending = PendingIntent.getBroadcast(context, requestCode(profileId, type, snooze), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (canScheduleExact()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
        }
    }

    private fun cancel(profileId: Long, type: ReminderType) {
        val pending = PendingIntent.getBroadcast(
            context, requestCode(profileId, type, false), fireIntent(profileId, type, false),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
        ) ?: return
        alarms.cancel(pending)
        pending.cancel()
    }

    private fun fireIntent(profileId: Long, type: ReminderType, snooze: Boolean) = Intent(context, ReminderReceiver::class.java)
        .setAction(ReminderReceiver.ACTION_FIRE)
        // A distinct data URI per alarm, so PendingIntents never collide.
        .setData(Uri.parse("reminder://$profileId/${type.name}" + if (snooze) "/snooze" else ""))
        .putExtra(ReminderReceiver.EXTRA_PROFILE, profileId)
        .putExtra(ReminderReceiver.EXTRA_TYPE, type.name)
        .putExtra(ReminderReceiver.EXTRA_SNOOZE, snooze)

    private fun requestCode(profileId: Long, type: ReminderType, snooze: Boolean): Int =
        (profileId % 100_000).toInt() * 16 + type.ordinal * 2 + if (snooze) 1 else 0

    companion object {
        val SNOOZE: Duration = Duration.ofMinutes(15)
    }
}
