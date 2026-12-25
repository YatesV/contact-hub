package com.yatesv.contacthub.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.HubLog
import kotlinx.coroutines.launch

/**
 * Wakes the phone at the exact minute the next scheduled text is due. Background jobs (WorkManager) can be put off
 * for a long time while the phone sleeps; they stay on as a second chance. Whichever gets there first takes the text, so it never sends twice.
 */
object ScheduleAlarm {
    private fun pi(ctx: Context) = PendingIntent.getBroadcast(ctx, 7302, Intent(ctx, ScheduleAlarmReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun exact(ctx: Context) = android.os.Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Sets the alarm for the next waiting text, or clears it when there are none. */
    suspend fun arm(ctx: Context) {
        val app = ctx.applicationContext
        val am = app.getSystemService(AlarmManager::class.java)
        val next = Hub.db.dao().nextScheduledAt()
        runCatching {
            when {
                next == null -> am.cancel(pi(app))
                exact(app) -> am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi(app))
                else -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi(app))
            }
        }.onFailure { HubLog.w("Schedule", "couldn't set the alarm", it) }
    }
}

class ScheduleAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) { com.yatesv.contacthub.data.safely("Schedule") {
        val app = ctx.applicationContext
        // Stay awake long enough for the send queue to hand it over
        runCatching { app.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "orbit:schedule").acquire(30_000) }
        val pending = goAsync()
        Hub.scope.launch { try { ScheduleWorker.sendDue(app) } finally { pending?.finish() } }
    }
    }
}
