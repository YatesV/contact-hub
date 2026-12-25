package com.yatesv.contacthub.engine

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.Games
import com.yatesv.contacthub.data.Games.name
import com.yatesv.contacthub.data.Msg
import com.yatesv.contacthub.data.Phone
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Games without texting every turn. The first link you send has a random key in it; after that each side leaves its
 * newest turns in a place only that key can find and open, on public relays that need no account (see LiveRelay.kt).
 * Only game codes ever go there, locked: no names, numbers or texts. Whatever comes back has to be a valid next turn of
 * that game, or it's ignored. When the other phone doesn't answer within a few seconds, the turn goes out as a normal
 * text. The browser's side is docs/play/live.js.
 */
object LiveGames {
    /** For the open game page: a call on window.orbitLive in docs/play/ui.js. */
    data class Event(val chat: String, val js: String)

    internal var relays = listOf("wss://nos.lol", "wss://relay.primal.net", "wss://offchain.pub")
    internal var answerMs = 7000L
    private const val HOUR = 3_600_000L
    private val waits = longArrayOf(1, 3, 5, 10, 15, 15, 30, 30, 30, 60, 60, 60, 60, 60, 60, 60, 60)

    /** By game name, newest turn each. */
    val games = MutableStateFlow<Map<String, Games.Live>>(emptyMap())
    val events = MutableSharedFlow<Event>(extraBufferCapacity = 32)
    /** Texts that only go out if the live turn isn't picked up. They have no Undo: the turn may already be there. */
    val backups: MutableSet<Long> = ConcurrentHashMap.newKeySet()
    /** When the other phone was last heard on a key. */
    private val heard = ConcurrentHashMap<String, Long>()
    private val answers = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private var loaded = false
    @Volatile private var line: LiveRelay? = null
    private var lineFor = emptySet<String>()

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("games", Context.MODE_PRIVATE)

    fun on(ctx: Context) = !prefs(ctx).getBoolean("liveOff", false)
    fun setOn(ctx: Context, on: Boolean) { prefs(ctx).edit().putBoolean("liveOff", !on).apply(); if (on) wake(ctx) else stop() }

    @Synchronized fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        games.value = runCatching {
            val j = JSONObject(prefs(ctx).getString("live", "{}")!!)
            j.keys().asSequence().associateWith { n -> j.getJSONObject(n).let { Games.Live(it.getString("chat"), it.getString("key"), it.getString("code"), it.getInt("me"), it.getLong("at"), it.optBoolean("live"), it.optBoolean("seen")) } }
        }.getOrDefault(emptyMap())
    }

    @Synchronized private fun put(ctx: Context, name: String, g: Games.Live) {
        load(ctx)
        val old = System.currentTimeMillis() - 7 * 24 * HOUR
        games.value = (games.value + (name to g)).entries.filter { it.value.at > old }.sortedByDescending { it.value.at }.take(40).associate { it.toPair() }
        val j = JSONObject()
        games.value.forEach { (n, v) -> j.put(n, JSONObject().put("chat", v.chat).put("key", v.key).put("code", v.code).put("me", v.me).put("at", v.at).put("live", v.live).put("seen", v.seen)) }
        prefs(ctx).edit().putString("live", j.toString()).apply()
    }

    /** The key for new games in a chat, the same one each time. */
    @Synchronized fun chatKey(ctx: Context, chat: String): String = prefs(ctx).getString("key:$chat", null) ?: run {
        val abc = "abcdefghijklmnopqrstuvwxyz0123456789"; val r = java.security.SecureRandom()
        String(CharArray(12) { abc[r.nextInt(36)] }).also { prefs(ctx).edit().putString("key:$chat", it).putBoolean("made:$it", true).apply() }
    }

    /** 'a' = this phone made the key, 'b' = it came in a link. The other side is the other one. */
    private fun mine(ctx: Context, key: String) = if (prefs(ctx).getBoolean("made:$key", false)) 'a' else 'b'
    private fun theirs(ctx: Context, key: String) = if (mine(ctx, key) == 'a') 'b' else 'a'

    private fun chatOf(ctx: Context, key: String): String? = games.value.values.firstOrNull { it.key == key }?.chat
        ?: prefs(ctx).all.entries.firstOrNull { it.key.startsWith("key:") && it.value == key }?.key?.removePrefix("key:")

    /** Picks up live games from the texts of a chat: a friend's first link, or a turn that came as a text after all. */
    fun learn(ctx: Context, chat: String, msgs: List<Msg>, views: Map<String, Games.View>) {
        if (!on(ctx) || Phone.isGroupKey(chat)) return
        load(ctx)
        var changed = false
        val since = System.currentTimeMillis() - 72 * HOUR
        for (m in msgs) {
            val v = views[m.key] ?: continue
            // Still in the queue: it could be undone
            if (v.role == Games.Role.OLD || v.me < 0 || m.key.startsWith("q:") || m.date < since) continue
            val s = Games.find(m.body) ?: continue; val key = Games.keyIn(m.body); val g = games.value[s.name]; val cur = g?.state
            if (key != null && !m.outgoing && prefs(ctx).getString("key:$chat", null) != key) prefs(ctx).edit().putString("key:$chat", key).apply()
            if (cur == null) { if (key != null) { put(ctx, s.name, Games.Live(chat, key, s.code, v.me, m.date)); changed = true } }
            else if (g.chat == chat && (Games.later(cur, s) || (s.code == cur.code && g.live) || (key != null && !m.outgoing && key != g.key && !Games.later(s, cur)))) {
                put(ctx, s.name, g.copy(key = key ?: g.key, code = s.code, live = false, at = maxOf(g.at, m.date))); changed = true
            }
        }
        if (changed && AppState.foreground) wake(ctx)
    }

    /** Whether they're there right now, so a turn can go straight to them. */
    fun around(key: String) = System.currentTimeMillis() - (heard[key] ?: 0) < 10 * 60_000

    /** Sends your turn. True = it went live, and the game can stay open for theirs. */
    fun send(ctx: Context, chat: String, code: String, replyTo: String, undoMs: Long): Boolean {
        val s = Games.decode(code) ?: return false
        if (!on(ctx) || Phone.isGroupKey(chat)) { SendQueue.add(ctx, chat, Games.text(code, replyTo.takeUnless { Phone.isGroupKey(chat) }), undoMs = undoMs); return false }
        load(ctx)
        val key = games.value[s.name]?.key ?: chatKey(ctx, chat)
        val mine = Games.Live(chat, key, code, s.last, System.currentTimeMillis(), seen = true)
        val body = Games.text(code, replyTo, key)
        if (!around(key)) {
            val item = SendQueue.add(ctx, chat, body, undoMs = undoMs)
            // It's in the link too, but someone with the game already open sees it right away. Not before it's too late to undo.
            Hub.scope.launch {
                delay((undoMs - 150).coerceAtLeast(0))
                if (undoMs > 0 && SendQueue.items.value.none { it.id == item.id }) return@launch
                delay(300); put(ctx, s.name, mine); score(ctx, mine); post(ctx, key, s.name, code)
                if (AppState.foreground) wake(ctx) else later(ctx)
            }
            return false
        }
        // The text waits a few seconds and is dropped if they pick it up. It's in the saved queue, so it still goes if Orbit is closed.
        put(ctx, s.name, mine.copy(live = true)); score(ctx, mine)
        val item = SendQueue.add(ctx, chat, body, undoMs = answerMs); backups += item.id
        val answer = CompletableDeferred<Unit>(); answers["${s.name}.${s.turn}"] = answer
        Hub.scope.launch {
            val sent = post(ctx, key, s.name, code)
            val got = sent && withTimeoutOrNull(answerMs - 500) { answer.await() } != null
            answers.remove("${s.name}.${s.turn}")
            if (got) SendQueue.undo(item.id)
            else { games.value[s.name]?.takeIf { it.code == code }?.let { put(ctx, s.name, it.copy(live = false)) }; heard.remove(key); events.emit(Event(chat, "texted()")) }
            delay(answerMs); backups -= item.id
        }
        return true
    }

    /** You've looked at a game. */
    fun seen(ctx: Context, name: String) { games.value[name]?.takeIf { !it.seen }?.let { put(ctx, name, it.copy(seen = true)) }; NotificationManagerCompat.from(ctx).cancel(noteId(name)) }

    private fun noteId(name: String) = "game$name".hashCode()
    private fun score(ctx: Context, g: Games.Live) { val s = g.state ?: return; if (s.winner != null) GameLog.record(ctx, g.chat, listOf(Games.View(s, Games.role(s, g.me), s, "", g.me))) }

    // ---------------- What comes in ----------------

    /** What the other side left for us. Returns the games it moved. Nothing in it is trusted. */
    internal fun take(ctx: Context, key: String, sealed: String, left: Long): Set<String> {
        val o = LiveLock.unseal(key, sealed)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return emptySet()
        load(ctx)
        val time = minOf(left, System.currentTimeMillis()); val moved = LinkedHashSet<String>()
        Regex("([fdpw][a-z0-9]{5})\\.([0-9]{1,3})").matchEntire(o.optString("g"))?.let { m ->
            val (name, turn) = m.destructured; val g = games.value[name] ?: return@let
            if (g.key != key || turn.toInt() !in 1..(g.state?.turn ?: 0) || (turn.toInt() - 1) % 2 != g.me) return@let
            heard.merge(key, time, ::maxOf); answers["$name.$turn"]?.complete(Unit)
            events.tryEmit(Event(g.chat, "got('$name',$turn)"))
        }
        val codes = o.optJSONArray("c") ?: return emptySet()
        for (i in minOf(codes.length(), 3) - 1 downTo 0) turn(ctx, key, codes.optString(i), time)?.let { moved += it }
        return moved
    }

    private fun turn(ctx: Context, key: String, code: String, time: Long): String? {
        val s = Games.decode(code) ?: return null; val g = games.value[s.name]
        val next = if (g != null) {
            val cur = g.state ?: return null
            if (g.key != key || s.last == g.me || !Games.later(cur, s)) return null
            g.copy(code = s.code, at = System.currentTimeMillis(), live = true, seen = false)
        } else {
            // A new game they started: only on a key you gave out or got, and always from its first turn
            if (s.turn != 1) return null
            Games.Live(chatOf(ctx, key) ?: return null, key, s.code, 1, System.currentTimeMillis(), live = true)
        }
        heard.merge(key, time, ::maxOf); answers["${s.name}.${s.turn - 1}"]?.complete(Unit)
        put(ctx, s.name, next); score(ctx, next)
        return s.name
    }

    /** Shows a turn that came in and tells the other phone it's here. */
    internal suspend fun arrived(ctx: Context, name: String) {
        val g = games.value[name] ?: return; val s = g.state ?: return
        val open = AppState.foreground && com.yatesv.contacthub.ui.GameHost.open?.key == g.chat
        val told = open || (AppState.foreground && Hub.openConv == g.chat) || notify(ctx, name, g, s)
        if (open) events.emit(Event(g.chat, "turn('${s.code}')"))
        if (told) post(ctx, g.key, name, null, s.turn)
    }

    private suspend fun notify(ctx: Context, name: String, g: Games.Live, s: Games.State): Boolean {
        val meta = Hub.db.dao().meta(g.chat)
        if (meta?.muted == true || !NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return false
        val hidden = meta?.hidden == true; val private = hidden || Hub.settings.value.hidePreviews; val who = Notifier.displayName(g.chat).substringBefore(' ')
        val end = when (Games.role(s, g.me)) { Games.Role.WON -> "You won"; Games.Role.LOST -> "$who won"; Games.Role.TIE -> "It's a tie"; else -> null }
        OrbitNotes.show(ctx, noteId(name), if (private) "It's your turn" else "${s.kind.emoji} ${s.kind.title}: ${end ?: "your turn"}", if (private) "Open Orbit to see your game" else if (end != null) "Tap to see how it ended" else "$who played. Tap to take your turn",
            if (hidden) android.app.PendingIntent.getActivity(ctx, noteId(name), android.content.Intent(ctx, com.yatesv.contacthub.ui.MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK), android.app.PendingIntent.FLAG_IMMUTABLE)
            else OrbitNotes.openChat(ctx, g.chat))
        return true
    }

    // ---------------- The relay ----------------

    /** Leaves your newest turn, or word that you have theirs, in your place. It holds one turn each of the last three games. */
    internal suspend fun post(ctx: Context, key: String, name: String, code: String?, got: Int = 0): Boolean = withContext(Dispatchers.IO) {
        val side = LiveLock.side(key, mine(ctx, key))
        val event = synchronized(this@LiveGames) {
            val was = runCatching { JSONObject(prefs(ctx).getString("slot:$key", "{}")!!) }.getOrDefault(JSONObject())
            val old = was.optJSONArray("c").let { a -> List(a?.length() ?: 0) { a!!.optString(it) } }
            val now = JSONObject().put("at", maxOf(System.currentTimeMillis() / 1000, was.optLong("at") + 1))
                .put("c", JSONArray(if (code == null) old else (listOf(code) + old.filter { Games.decode(it)?.name != name }).take(3))).put("g", if (got > 0) "$name.$got" else was.optString("g"))
            prefs(ctx).edit().putString("slot:$key", now.toString()).apply()
            LiveLock.turn(side, LiveLock.seal(key, JSONObject().put("c", now.getJSONArray("c")).put("g", now.getString("g")).toString()), now.getLong("at"))
        }
        line?.publish(side.pub, event) ?: LiveRelay(relays, emptySet(), side) { _, _, _ -> }.let { r -> r.publish(side.pub, event).also { r.close() } }
    }

    private fun active(): List<Games.Live> { val now = System.currentTimeMillis(); return games.value.values.filter { g -> now - g.at < (if (g.state?.winner == null) 72 else 12) * HOUR }.sortedByDescending { it.at } }
    private fun places(ctx: Context): Map<String, String> = active().map { it.key }.distinct().take(8).associateBy { LiveLock.side(it, theirs(ctx, it)).pub }

    /** Looks once at what's been left. */
    suspend fun poll(ctx: Context) = withContext(Dispatchers.IO) {
        load(ctx); val at = places(ctx); if (at.isEmpty() || !on(ctx)) return@withContext
        val moved = ConcurrentHashMap.newKeySet<String>()
        val r = LiveRelay(relays, at.keys, at.values.first().let { LiveLock.side(it, mine(ctx, it)) }) { place, sealed, left -> moved += take(ctx, at.getValue(place), sealed, left) }
        r.caughtUp(); r.close()
        moved.forEach { arrived(ctx, it) }
    }

    /** Orbit is on the screen: listen for as long as it is. */
    fun wake(ctx: Context) {
        val app = ctx.applicationContext
        Hub.scope.launch(Dispatchers.IO) {
            load(app); if (!on(app)) return@launch
            val at = places(app)
            synchronized(LiveGames) {
                // Already listening to the right places
                if (line != null && lineFor == at.keys) return@launch
                line?.close(); line = null; lineFor = at.keys
                if (at.isEmpty()) return@launch
                line = LiveRelay(relays, at.keys, at.values.first().let { LiveLock.side(it, mine(app, it)) }) { place, sealed, left ->
                    // Catching up can bring the same turn from every relay: only the first one moves the game
                    take(app, at.getValue(place), sealed, left).forEach { n -> val code = games.value[n]?.code; Hub.scope.launch { delay(300); if (games.value[n]?.code == code) arrived(app, n) } }
                }
            }
            runCatching { WorkManager.getInstance(app).cancelUniqueWork("livegames") }
        }
    }

    @Synchronized private fun stop() { line?.close(); line = null; lineFor = emptySet() }

    /** Orbit left the screen: look now and then while it's their turn. */
    fun sleep(ctx: Context) { stop(); later(ctx) }

    internal fun later(ctx: Context, step: Int = 0) {
        val now = System.currentTimeMillis()
        if (step >= waits.size || !on(ctx) || active().none { it.state?.winner == null && !it.myTurn && now - it.at < 12 * HOUR }) return
        runCatching {
            WorkManager.getInstance(ctx).enqueueUniqueWork("livegames", if (step == 0) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<LiveGamesWorker>().setInputData(workDataOf("step" to step)).setInitialDelay(waits[step], TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
        }
    }

    internal fun forget() { loaded = false; games.value = emptyMap(); heard.clear(); backups.clear(); stop() }
}

/** Looks for their turn while Orbit is closed, less often the longer it takes. */
class LiveGamesWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        if (AppState.foreground) return Result.success()
        LiveGames.poll(applicationContext)
        LiveGames.later(applicationContext, inputData.getInt("step", 0) + 1)
        return Result.success()
    }
}
