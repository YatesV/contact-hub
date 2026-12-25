package com.yatesv.contacthub.engine

import android.content.Context
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.ConvMeta
import com.yatesv.contacthub.data.Phone
import kotlin.math.abs

/**
 * Replying from another app (Samsung Messages, Google Messages, a PC) means you've seen the chat, so
 * Orbit marks it read up to that reply.
 *
 * Messages Orbit sends by itself (scheduled, auto-reply) must never do that, and they can look like
 * they came from Google Messages because Orbit sends through it. So Orbit notes the time of every
 * send, and anything that went out around then is assumed to be Orbit's. When in doubt the chat stays unread.
 */
object OutsideReplies {
    private const val NEAR_MS = 3 * 60_000L
    private const val KEEP = 50

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("orbitsends", Context.MODE_PRIVATE)

    /** Call before sending (the other app can show the message before Orbit hears it went), and again after. */
    @Synchronized fun orbitSending(ctx: Context, key: String, at: Long = System.currentTimeMillis()) {
        prefs(ctx).edit().putString(key, (orbitSends(ctx, key) + at).takeLast(KEEP).joinToString(",")).apply()
    }

    fun orbitSends(ctx: Context, key: String): List<Long> =
        prefs(ctx).getString(key, null).orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    /** Time of the newest message in [sent] that Orbit didn't send, or 0. */
    fun newest(sent: List<Long>, byOrbit: List<Long>): Long =
        sent.filter { s -> byOrbit.none { abs(it - s) <= NEAR_MS } }.maxOrNull() ?: 0

    /** You replied at [at]: everything up to then is read. Newer messages stay unread. True if that changed anything. */
    suspend fun markReadUpTo(key: String, at: Long): Boolean {
        val dao = Hub.db.dao()
        val m = dao.meta(key) ?: ConvMeta(key)
        if (at <= m.lastRead) return false
        dao.putMeta(m.copy(lastRead = at))
        return true
    }

    /** You replied from the laptop page, which was showing everything up to [seen]. A text that landed after that stays unread. */
    suspend fun repliedFromLaptop(ctx: Context, key: String, seen: Long) {
        if (seen <= 0) return
        val texts = Hub.sms.messages(Hub.sms.threadIdFor(key), 80, Phone.isGroupKey(key)).filter { !it.outgoing }.map { it.date }
        val rcs = Hub.db.dao().local(key).filter { !it.outgoing }.map { it.date }
        val newest = (texts + rcs).maxOrNull() ?: 0
        if (newest > seen) {
            if (markReadUpTo(key, seen)) Hub.changed()
        } else {
            ActionReceiver.markRead(key)
            // Texts can be stamped a little ahead of this phone's clock: cover those too
            if (markReadUpTo(key, newest)) Hub.changed()
            Notifier.cancel(ctx, key)
        }
    }
}
