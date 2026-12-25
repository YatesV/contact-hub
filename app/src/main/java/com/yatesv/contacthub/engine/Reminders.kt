package com.yatesv.contacthub.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.HubLog
import com.yatesv.contacthub.data.Phone
import com.yatesv.contacthub.data.Reminder
import com.yatesv.contacthub.ui.MainActivity
import kotlinx.coroutines.launch

/** "Remind me about this text" and "remind me to call back": a notification at the time you picked. */
object Reminders {
    private fun pi(ctx: Context, id: Int) = PendingIntent.getBroadcast(ctx, id, Intent(ctx, ReminderReceiver::class.java).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun add(ctx: Context, r: Reminder) { Hub.orbit.saveReminder(r); arm(ctx, r) }

    fun cancel(ctx: Context, id: Int) {
        Hub.orbit.deleteReminder(id)
        runCatching { ctx.getSystemService(AlarmManager::class.java).cancel(pi(ctx, id)) }
    }

    private fun arm(ctx: Context, r: Reminder) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        // One that came due while the phone was off goes out now
        val at = maxOf(r.at, System.currentTimeMillis() + 1000)
        runCatching { if (ScheduleAlarm.exact(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(ctx, r.id)) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(ctx, r.id)) }
            .onFailure { HubLog.w("Remind", "couldn't set the alarm", it) }
    }

    /** After a restart, an update or a force stop, Android has forgotten the alarms. */
    fun armAll(ctx: Context) = Hub.orbit.reminders().forEach { arm(ctx, it) }

    internal suspend fun fire(ctx: Context, id: Int) {
        val r = Hub.orbit.reminders().firstOrNull { it.id == id } ?: return
        if (r.at > System.currentTimeMillis() + 60_000) { arm(ctx, r); return }
        Hub.orbit.deleteReminder(id)
        val number = Phone.addresses(r.key).singleOrNull().orEmpty()
        val name = Notifier.displayName(r.key)
        if (r.call) {
            val call = PendingIntent.getBroadcast(ctx, id, Intent(ctx, ActionReceiver::class.java).setAction(ActionReceiver.CALL).putExtra("n", number), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            OrbitNotes.show(ctx, id, "📞 Call $name", "You asked to be reminded.", OrbitNotes.openChat(ctx, r.key, req = id), "Call" to call)
            return
        }
        val private = Hub.settings.value.hidePreviews || Hub.db.dao().meta(r.key)?.hidden == true
        val open = PendingIntent.getActivity(ctx, id, Intent(ctx, MainActivity::class.java).putExtra("conv", r.key).putExtra("jumpKey", r.msgKey).putExtra("jumpBody", r.body).putExtra("jumpDate", r.date)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        OrbitNotes.show(ctx, id, if (private) "⏰ Reminder" else "⏰ $name", if (private) "About a text. Tap to open it." else r.body.ifBlank { "📷 Photo" }, open)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) { com.yatesv.contacthub.data.safely("Remind") {
        val pending = goAsync(); val app = ctx.applicationContext; val id = intent.getIntExtra("id", 0)
        Hub.scope.launch { try { if (!Hub.contacts.ready) runCatching { Hub.contacts.all() }; Reminders.fire(app, id) } finally { pending?.finish() } }
    }
    }
}
