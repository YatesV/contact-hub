package com.yatesv.contacthub.data

import android.content.Context
import org.json.JSONObject

/** Text you typed in a chat but haven't sent. Kept on this phone, so it's still there after leaving the chat or closing Orbit. */
object Drafts {
    private const val MAX = 200
    @Volatile private var cache: Map<String, String>? = null

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("drafts", Context.MODE_PRIVATE)

    fun all(ctx: Context): Map<String, String> = cache ?: synchronized(this) {
        cache ?: runCatching {
            val o = JSONObject(prefs(ctx).getString("all", "{}")!!)
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrDefault(emptyMap()).also { cache = it }
    }

    fun get(ctx: Context, key: String): String = all(ctx)[key].orEmpty()

    /** Saves (or, when blank, forgets) the draft. Returns true if anything changed. */
    @Synchronized fun set(ctx: Context, key: String, text: String): Boolean {
        val now = all(ctx)
        val keep = if (text.isBlank()) "" else text
        if (key.isBlank() || now[key].orEmpty() == keep) return false
        // Newest last, so the oldest go first if there are ever too many
        val next = LinkedHashMap(now).apply { remove(key); if (keep.isNotEmpty()) put(key, keep) }
        while (next.size > MAX) next.remove(next.keys.first())
        cache = next
        prefs(ctx).edit().putString("all", JSONObject(next as Map<*, *>).toString()).apply()
        return true
    }
}
