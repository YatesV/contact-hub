package com.yatesv.contacthub

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.yatesv.contacthub.data.ConvMeta
import com.yatesv.contacthub.data.Games
import com.yatesv.contacthub.data.Msg
import com.yatesv.contacthub.data.Settings
import com.yatesv.contacthub.engine.AppState
import com.yatesv.contacthub.engine.LiveGames
import com.yatesv.contacthub.engine.LiveLock
import com.yatesv.contacthub.engine.SendQueue
import com.yatesv.contacthub.ui.ChatCache
import com.yatesv.contacthub.ui.ChatScreen
import com.yatesv.contacthub.ui.GameHost
import com.yatesv.contacthub.ui.HubTheme
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/** Stands in for a relay: keeps the newest thing in each place and hands it to whoever asks for that place. */
class FakeRelay(private val picky: Boolean = false) : okhttp3.mockwebserver.Dispatcher() {
    private val server = okhttp3.mockwebserver.MockWebServer().also { it.dispatcher = this; it.start() }
    val url = "ws://127.0.0.1:${server.port}"
    val places = java.util.concurrent.ConcurrentHashMap<String, JSONObject>(); val left = CopyOnWriteArrayList<JSONObject>()
    private val asking = java.util.concurrent.ConcurrentHashMap<okhttp3.WebSocket, String>()
    @Volatile var down = false
    val listeners get() = asking.size
    fun put(e: JSONObject) {
        left += e; val p = e.getString("pubkey"); if (places[p]?.let { it.getLong("created_at") >= e.getLong("created_at") } == true) return
        places[p] = e; asking.filterValues { p in it }.keys.forEach { it.send(JSONArray().put("EVENT").put("g").put(e).toString()) }
    }
    override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest) = if (down) okhttp3.mockwebserver.MockResponse().setResponseCode(500) else okhttp3.mockwebserver.MockResponse().withWebSocketUpgrade(object : okhttp3.WebSocketListener() {
        @Volatile var known = !picky
        override fun onOpen(webSocket: okhttp3.WebSocket, response: okhttp3.Response) { if (picky) webSocket.send("[\"AUTH\",\"abc123\"]") }
        override fun onMessage(webSocket: okhttp3.WebSocket, text: String) {
            val m = JSONArray(text)
            when (m.getString(0)) {
                "AUTH" -> known = m.getJSONObject(1).getJSONArray("tags").toString().let { "abc123" in it && "127.0.0.1" in it }
                "EVENT" -> { val e = m.getJSONObject(1); if (known) put(e); webSocket.send(JSONArray().put("OK").put(e.getString("id")).put(known).put(if (known) "" else "auth-required: who are you").toString()) }
                "REQ" -> if (!known) webSocket.send("[\"CLOSED\",\"g\",\"auth-required: who are you\"]") else {
                    val who = m.getJSONObject(2).getJSONArray("authors").toString(); asking[webSocket] = who
                    places.filterKeys { it in who }.values.forEach { webSocket.send(JSONArray().put("EVENT").put("g").put(it).toString()) }; webSocket.send("[\"EOSE\",\"g\"]")
                }
            }
        }
        override fun onClosing(webSocket: okhttp3.WebSocket, code: Int, reason: String) { asking.remove(webSocket); webSocket.close(1000, null) }
        override fun onFailure(webSocket: okhttp3.WebSocket, t: Throwable, response: okhttp3.Response?) { asking.remove(webSocket) }
    })
    fun close() { runCatching { server.shutdown() } }
}

/** The friend's side, with the same locks as the web page. */
class Friend(private val relay: FakeRelay, val key: String, private val who: Char) {
    private var at = System.currentTimeMillis() / 1000; private val codes = ArrayList<String>()
    fun leave(vararg code: String, got: String = "") { codes.addAll(0, code.toList()); relay.put(JSONObject(LiveLock.turn(LiveLock.side(key, who), LiveLock.seal(key, body(codes.take(3), got)), ++at).second)) }
    /** Everything Orbit has said so far: turns, and "got name.turn". */
    fun heard(): List<String> { val other = LiveLock.side(key, if (who == 'a') 'b' else 'a').pub; return relay.left.filter { it.getString("pubkey") == other }.flatMap { val o = JSONObject(LiveLock.unseal(key, it.getString("content"))!!); List(o.getJSONArray("c").length()) { i -> o.getJSONArray("c").getString(i) } + "got ${o.getString("g")}" } }
    companion object { fun body(codes: List<String>, got: String = "") = JSONObject().put("c", JSONArray(codes)).put("g", got).toString() }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = HubApp::class, qualifiers = "w360dp-h640dp-xxhdpi")
class LiveGamesTest {
    @get:Rule val rule = createComposeRule()
    private val jake = "3375550101"; private val key = "abc123def456"; private val now = System.currentTimeMillis()
    private lateinit var relay: FakeRelay; private lateinit var friend: Friend
    private fun c(t: String) = Games.sign(t)
    private fun until(what: String, ms: Long = 6000, ok: () -> Boolean) { val end = System.currentTimeMillis() + ms; while (!ok()) { assertTrue("never: $what", System.currentTimeMillis() < end); Thread.sleep(20) } }
    private fun settle(ms: Long = 1200) { Snapshot.sendApplyNotifications(); repeat((ms / 50).toInt()) { rule.mainClock.advanceTimeBy(50); Thread.sleep(4) } }
    private fun shown(t: String) = rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(t: String) { repeat(25) { if (shown(t)) return; settle(200) }; assertTrue("\"$t\" never showed", shown(t)) }
    private fun notes() = shadowOf(Hub.app.getSystemService(android.app.NotificationManager::class.java)).allNotifications.map { "${it.extras.getCharSequence("android.title")} ${it.extras.getCharSequence("android.text")}" }.filter { "turn" in it || "won" in it }
    private fun take(code: String, k: String = key, got: String = "") = LiveGames.take(Hub.app, k, LiveLock.seal(k, Friend.body(listOf(code), got)), System.currentTimeMillis())
    /** The friend's first link arrives, with a key in it. */
    private fun learned(code: String, mine: Boolean, k: String? = key) { val l = listOf(Msg("s:1", Games.text(code, null, k), now, mine)); LiveGames.learn(Hub.app, jake, l, Games.views(l, false)) }

    @Before fun before() {
        rule.mainClock.autoAdvance = false; relay = FakeRelay(); friend = Friend(relay, key, 'a'); LiveGames.relays = listOf(relay.url); LiveGames.answerMs = 1500
        Hub.app.getSharedPreferences("games", 0).edit().clear().commit(); LiveGames.forget(); SendQueue.items.value = emptyList(); Hub.settings.update { Settings(onboarded = true) }
        FakePhone.install(listOf(FakePhone.Person("Jake Miller", jake)), emptyList()); shadowOf(Hub.app.getSystemService(android.app.NotificationManager::class.java)).setNotificationsEnabled(true)
        runBlocking { Hub.contacts.all() }
    }
    @After fun after() {
        AppState.foreground = false; LiveGames.forget(); relay.close(); LiveGames.relays = listOf("ws://127.0.0.1:9"); LiveGames.answerMs = 7000; GameHost.open = null; Hub.openConv = ""; ChatCache.map.clear(); SendQueue.items.value = emptyList()
        Hub.app.getSharedPreferences("games", 0).edit().clear().commit(); Hub.app.getSystemService(android.app.NotificationManager::class.java).cancelAll()
        runBlocking { Hub.db.dao().putMeta(ConvMeta(jake)) }
    }

    /** The same numbers are in docs/play/test.mjs, so the web page and Orbit find and open the same things. */
    @Test fun locksMatchTheWebPage() {
        assertEquals("e907831f80848d1069a5371b402410364bdf1c5f8307b0084c55f1ce2dca821525f66a4a85ea8b71e482a74f382d2ce5ebeee8fdb2172f477df4900d310536c0", LiveLock.sign(ByteArray(32), java.math.BigInteger.valueOf(3), ByteArray(32)))
        assertEquals("02aff80feadd7840c171f56cf0728f058e894146ec4e5057d98a63ca6ad77f66", LiveLock.side(key, 'a').pub); assertEquals("c352477127d8e1646c2ba8c3044055376c1d9600b5525c62d8bfe82b6571da51", LiveLock.side(key, 'b').pub)
        val sealed = "uKd3ihpeiTveVz6DG3sYBSgImQBQ/e3FENZqSQHiiOBptiz3sqttrQRZk8xzEg=="
        assertEquals("{\"c\":[\"x\"],\"g\":\"\"}", LiveLock.unseal(key, sealed)); assertNull(LiveLock.unseal("abc123def457", sealed)); assertNull(LiveLock.unseal(key, "")); assertNull(LiveLock.unseal(key, "!!"))
        val e = LiveLock.turn(LiveLock.side(key, 'a'), sealed, now / 1000).second; listOf("abcde", "3375550101", key).forEach { assertFalse(it in e) }
    }

    @Test fun everyGamePlaysLive() {
        val all = javaClass.getResource("/games.txt")!!.readText().trim().lines().map { it.split(' ') }.filter { it[1] == "open" }.map { it[0] }
        Games.Kind.entries.filter { !it.drawn }.forEach { k ->
            val one = all.first { it[0] == k.id && it.split('.')[2] == "1" }; val id = one.split('.')[1]
            learned(one, mine = true); assertFalse(k.title, LiveGames.games.value["${k.id}$id"]!!.myTurn)
            // Basketball and anagrams end with the second turn, the rest have one here
            val two = all.firstOrNull { it.startsWith("${k.id}1.$id.2.") } ?: return@forEach
            assertEquals(k.title, setOf("${k.id}$id"), take(two)); assertTrue(k.title, LiveGames.games.value["${k.id}$id"]!!.myTurn)
        }
    }

    @Test fun onlyTheRealNextTurnCounts() {
        learned(c("f1.abcde.1.3"), mine = true); assertEquals(0, LiveGames.games.value["fabcde"]!!.me); val none = emptySet<String>()
        listOf("hello", "", c("f1.abcde.1.3"), c("f1.abcde.2.43"), c("f1.abcde.3.334"), c("f1.zzzzz.2.33"), "f1.abcde.2.33.x").forEach { assertEquals(it, none, take(it)) }
        listOf("fabcde.99", "fabcde.2", "fabcde.3", "x", "fzzzzz.1").forEach { assertEquals(it, none, take("", got = it)) }
        assertEquals("someone else's key", none, take(c("f1.abcde.2.33"), "zzzzzzzzzzzz")); assertEquals("a game on a key we never gave out", none, take(c("f1.qqqqq.1.3"), "zzzzzzzzzzzz"))
        listOf("{}", "not json", "[]", "{\"c\":5}").forEach { assertEquals(none, LiveGames.take(Hub.app, key, LiveLock.seal(key, it), now)) }; assertEquals("not locked with the key", none, LiveGames.take(Hub.app, key, Friend.body(listOf(c("f1.abcde.2.33"))), now)); assertFalse(LiveGames.around(key))
        assertEquals(setOf("fabcde"), take(c("f1.abcde.2.33"))); assertTrue(LiveGames.games.value["fabcde"]!!.myTurn); assertTrue(LiveGames.around(key))
        assertEquals("the same one again", none, take(c("f1.abcde.2.33")))
        // A new game from them on the same key
        assertEquals(setOf("p2wjsg"), take(c("p1.2wjsg.1.63.62.hAS5-gTX20"))); assertEquals(jake, LiveGames.games.value["p2wjsg"]!!.chat); assertEquals(1, LiveGames.games.value["p2wjsg"]!!.me)
        // Still there after Orbit restarts
        LiveGames.forget(); LiveGames.load(Hub.app); assertEquals(setOf("fabcde", "p2wjsg"), LiveGames.games.value.keys); assertTrue(LiveGames.games.value["fabcde"]!!.live)
    }

    @Test fun theFirstTurnIsATextWithTheKeyAndUndoTakesItAllBack() {
        val code = c("f1.abcde.1.3"); assertFalse(LiveGames.send(Hub.app, jake, code, "+13375550199", 0))
        val k = LiveGames.chatKey(Hub.app, jake); assertEquals(12, k.length); assertNotEquals(k, LiveGames.chatKey(Hub.app, "3375550102"))
        assertTrue(relay.left.isEmpty()); assertEquals(k, Games.keyIn(SendQueue.items.value.single().body)); assertTrue("~n" in SendQueue.items.value.single().body)
        val them = Friend(relay, k, 'b'); until("posted") { code in them.heard() }; assertEquals(code, LiveGames.games.value["fabcde"]!!.code)
        // Undone: it never leaves the phone
        SendQueue.items.value = emptyList(); val n = relay.left.size
        LiveGames.send(Hub.app, jake, c("f1.bbbbb.1.3"), "", 600); assertTrue(SendQueue.undo(SendQueue.items.value.last().id)); Thread.sleep(1200)
        assertEquals(n, relay.left.size); assertNull(LiveGames.games.value["fbbbbb"])
    }

    @Test fun aGroupOrSwitchedOffStaysOnTexts() {
        LiveGames.send(Hub.app, "$jake,3375550102", c("f1.abcde.1.3"), "+13375550199", 60_000); LiveGames.setOn(Hub.app, false)
        LiveGames.send(Hub.app, jake, c("f1.abcde.1.3"), "+13375550199", 60_000); learned(c("f1.ccccc.1.3"), false); Thread.sleep(400)
        assertEquals(listOf(false, true), SendQueue.items.value.map { "~n" in it.body }); assertTrue(SendQueue.items.value.none { "~k" in it.body }); assertTrue(relay.left.isEmpty()); assertTrue(LiveGames.games.value.isEmpty())
    }

    private fun playsLive() {
        learned(c("f1.abcde.1.3"), mine = true); take(c("f1.abcde.2.33")); AppState.foreground = true; LiveGames.wake(Hub.app)
        until("listening") { relay.listeners == 1 }
        assertTrue(LiveGames.send(Hub.app, jake, c("f1.abcde.3.334"), "", 0)); assertEquals("a text stands by", 1, SendQueue.items.value.size)
        until("posted") { c("f1.abcde.3.334") in friend.heard() }; friend.leave(c("f1.abcde.2.33"), got = "fabcde.3")
        until("no text needed") { SendQueue.items.value.isEmpty() }; assertTrue(LiveGames.games.value["fabcde"]!!.live)
        // And their next turn comes by itself, with word back that it's here
        Hub.openConv = jake; friend.leave(c("f1.abcde.4.3342")); until("told them") { "got fabcde.4" in friend.heard() }; assertTrue(LiveGames.games.value["fabcde"]!!.myTurn); assertTrue(notes().isEmpty())
    }
    @Test fun pickedUpMeansNoText() = playsLive()
    @Test fun relaysThatAskWhoYouAreWorkToo() { relay.close(); relay = FakeRelay(picky = true); friend = Friend(relay, key, 'a'); LiveGames.relays = listOf(relay.url, "ws://127.0.0.1:9"); playsLive() }

    @Test fun nobodyThereOrNoInternetMeansAText() {
        learned(c("f1.abcde.1.3"), mine = true); take(c("f1.abcde.2.33"))
        assertTrue(LiveGames.send(Hub.app, jake, c("f1.abcde.3.334"), "", 0)); val id = SendQueue.items.value.single().id; assertTrue(id in LiveGames.backups)
        until("marked as a text") { !LiveGames.games.value["fabcde"]!!.live }; Thread.sleep(600)
        assertTrue("not taken back", SendQueue.items.value.any { it.id == id && it.notBefore <= System.currentTimeMillis() }); assertFalse("next one doesn't wait", LiveGames.around(key))
    }

    @Test fun aTurnWhileOrbitIsClosed() {
        learned(c("f1.abcde.1.3"), mine = true); friend.leave(c("f1.abcde.2.33"))
        runBlocking { LiveGames.poll(Hub.app) }
        assertEquals(listOf("🔴 Four in a row: your turn Jake played. Tap to take your turn"), notes()); assertTrue("got fabcde.2" in friend.heard())
        val n = relay.left.size; runBlocking { LiveGames.poll(Hub.app) }; assertEquals("told once", n, relay.left.size)
        LiveGames.seen(Hub.app, "fabcde"); assertTrue(notes().isEmpty())
        // Hidden chats give nothing away, muted ones stay quiet and let the text do it
        runBlocking { Hub.db.dao().putMeta(ConvMeta(jake, hidden = true)) }; learned(c("f1.hhhhh.1.3"), true); friend.leave(c("f1.hhhhh.2.33")); runBlocking { LiveGames.poll(Hub.app) }
        assertEquals(listOf("It's your turn Open Orbit to see your game"), notes())
        runBlocking { Hub.db.dao().putMeta(ConvMeta(jake, muted = true)) }; learned(c("f1.mmmmm.1.3"), true); friend.leave(c("f1.mmmmm.2.33")); runBlocking { LiveGames.poll(Hub.app) }
        assertEquals(1, notes().size); assertFalse("got fmmmmm.2" in friend.heard()); assertTrue(LiveGames.games.value["fmmmmm"]!!.myTurn)
    }

    @Test fun theChatShowsWhereTheGameReallyIs() {
        FakePhone.install(listOf(FakePhone.Person("Jake Miller", jake)), listOf(FakePhone.Text(1, jake, Games.text(c("f1.abcde.1.3"), null, key), now - 60_000, 2)))
        rule.setContent { HubTheme { ChatScreen(jake) } }
        waitFor("Waiting for Jake"); until("learned") { settle(100); LiveGames.games.value.containsKey("fabcde") }
        take(c("f1.abcde.2.33")); waitFor("Your turn"); assertFalse(shown("Waiting for Jake"))
        rule.onAllNodesWithText("Play")[1].performClick(); settle(300); assertEquals(GameHost.Open(jake, c("f1.abcde.2.33"), "Jake", false), GameHost.open); GameHost.open = null
        // A new game with no text at all still has somewhere to tap
        take(c("d1.ddddd.1.281.301.301.gAYn")); waitFor("Darts"); rule.onNodeWithText("Darts").performClick(); settle(300); assertEquals(c("d1.ddddd.1.281.301.301.gAYn"), GameHost.open!!.code)
    }
}
