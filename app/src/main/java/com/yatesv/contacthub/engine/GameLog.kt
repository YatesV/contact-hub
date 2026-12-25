package com.yatesv.contacthub.engine

import android.content.Context
import com.yatesv.contacthub.data.Games
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Who won what, kept on this phone so the score is still there when the messages are long gone. */
object GameLog {
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("games", Context.MODE_PRIVATE)

    /** Writes down finished games. Each game counts once. */
    fun record(ctx: Context, key: String, views: Collection<Games.View>) {
        val done = views.mapNotNull { v ->
            val r = when (v.role) { Games.Role.WON -> 'w'; Games.Role.LOST -> 'l'; Games.Role.TIE -> 't'; else -> return@mapNotNull null }
            "${v.state.kind.id}${v.state.id}:$r"
        }
        if (done.isEmpty()) return
        val old = prefs(ctx).getStringSet(key, emptySet()).orEmpty()
        val new = old + done.filter { d -> old.none { it.substringBefore(':') == d.substringBefore(':') } }
        if (new.size > old.size) prefs(ctx).edit().putStringSet(key, new).apply()
    }

    /** Your wins and theirs. */
    fun tally(ctx: Context, key: String): Pair<Int, Int> =
        prefs(ctx).getStringSet(key, emptySet()).orEmpty().let { s -> s.count { it.endsWith(":w") } to s.count { it.endsWith(":l") } }

    /** The number friends without Orbit text their turn back to, "" = none. Yours to change; otherwise the SIM's, when there's only one it could be. */
    fun replyTo(ctx: Context): String = prefs(ctx).getString("replyTo", null) ?: HubSms.myNumbers(ctx).singleOrNull()?.let { Games.full(it, country(ctx)) }.orEmpty()
    fun setReplyTo(ctx: Context, number: String) = prefs(ctx).edit().putString("replyTo", number).apply()
    fun country(ctx: Context): String = ctx.getSystemService(android.telephony.TelephonyManager::class.java)?.let { t -> t.simCountryIso.orEmpty().ifBlank { t.networkCountryIso.orEmpty() } }.orEmpty()
        .ifBlank { java.util.Locale.getDefault().country }

    /** False when the page people without Orbit play on is missing, so you know before sending them a dead link. Null = can't tell. */
    suspend fun pageIsUp(ctx: Context): Boolean? = withContext(Dispatchers.IO) {
        if (prefs(ctx).getBoolean("pageUp", false)) return@withContext true
        val code = runCatching {
            (URL(Games.PAGE).openConnection() as HttpURLConnection).run {
                connectTimeout = 5000; readTimeout = 5000; requestMethod = "HEAD"
                try { responseCode } finally { disconnect() }
            }
        }.getOrNull() ?: return@withContext null
        if (code == 200) prefs(ctx).edit().putBoolean("pageUp", true).apply()
        if (code == 200) true else if (code == 404) false else null
    }
}
