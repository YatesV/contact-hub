package com.yatesv.contacthub

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.CallLog
import android.telecom.Call
import android.webkit.WebView
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.yatesv.contacthub.data.CallEntry
import com.yatesv.contacthub.data.ConvMeta
import com.yatesv.contacthub.data.Games
import com.yatesv.contacthub.data.Games.Role
import com.yatesv.contacthub.data.Looks
import com.yatesv.contacthub.data.Msg
import com.yatesv.contacthub.data.Settings
import com.yatesv.contacthub.engine.GameLog
import com.yatesv.contacthub.engine.SendQueue
import com.yatesv.contacthub.phone.CallBriefs
import com.yatesv.contacthub.phone.CallScreen
import com.yatesv.contacthub.phone.CallUi
import com.yatesv.contacthub.ui.AppIcons
import com.yatesv.contacthub.ui.ChatCache
import com.yatesv.contacthub.ui.ChatScreen
import com.yatesv.contacthub.ui.GameBridge
import com.yatesv.contacthub.ui.GameHost
import com.yatesv.contacthub.ui.GameOverlay
import com.yatesv.contacthub.ui.HubTheme
import com.yatesv.contacthub.ui.LookHost
import com.yatesv.contacthub.ui.LookOverlay
import com.yatesv.contacthub.ui.Motion
import com.yatesv.contacthub.ui.SettingsPage
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Reading game links. The samples come from the web page's own test (docs/play/test.mjs), so both agree on every one. */
class GamesTest {
    private fun code(t: String) = Games.sign(t)
    private fun msg(key: String, t: String, mine: Boolean, sender: String = "") = Msg(key, Games.text(code(t)), key.filter { it.isDigit() }.toLong(), mine, sender)

    @Test fun agreesWithTheWebPage() {
        val lines = javaClass.getResource("/games.txt")!!.readText().trim().lines()
        assertTrue(lines.size > 100); assertEquals("every game", Games.Kind.entries.map { it.id }.toSet(), lines.filter { !it.endsWith("bad") }.map { it[0] }.toSet())
        lines.forEach { l ->
            val (c, want) = l.split(' '); val s = Games.decode(c)
            if (want == "bad") assertNull(l, s) else { assertNotNull(l, s); assertEquals(l, if (want == "open") null else want.toInt(), s!!.winner) }
        }
    }

    @Test fun survivesTheTripThroughATextButNotDamage() {
        val c = code("w1.abcde.1.12.1200-0-"); val t = Games.text(c)
        assertEquals("🔤 Word hunt: your turn\nhttps://yatesv.github.io/contact-hub/play/#$c", t)
        assertEquals(c, Games.find(t)!!.code); assertEquals(c, Games.find("haha beat this $t ok?")!!.code)
        assertEquals("haha beat this\nok?", Games.extra("haha beat this\n$t\nok?"))
        assertNull(Games.find(t.dropLast(1))); assertNull(Games.find(t.replace("1200", "9900"))); assertNull(Games.find("https://evil.example/play/#$c"))
        assertEquals("🔤 Word hunt: your turn", Games.label(t)); assertEquals("🔤 Word hunt", Games.label(t, mine = true)); assertEquals("hi", Games.label("hi"))
    }

    /** The same link is read in docs/play/test.mjs. */
    @Test fun friendsWithoutOrbitCanTextTheirTurnBack() {
        val c = code("f1.abcde.1.3"); val t = Games.text(c, "+13375550101")
        assertEquals("🔴 Four in a row: your turn\nhttps://yatesv.github.io/contact-hub/play/#$c~n657ggid5l", t)
        // With a live key too, in any order of being cut off
        val both = Games.text(c, "+13375550101", "abc123def456")
        assertTrue(both, both.endsWith("#$c~kabc123def456~n657ggid5l")); assertEquals(c, Games.find(both)!!.code); assertEquals("", Games.extra(both)); assertEquals("abc123def456", Games.keyIn(both))
        assertNull(Games.keyIn(t)); assertNull(Games.keyIn(Games.text(c, null, "abc123def456").dropLast(1))); assertNull(Games.keyIn("https://evil.example/#$c~kabc123def456"))
        assertEquals(c, Games.find(t)!!.code); assertEquals("", Games.extra(t)); assertEquals("🔴 Four in a row: your turn", Games.label(t))
        listOf(null, "", "911", "hello", "+0123456789").forEach { assertEquals(Games.text(c), Games.text(c, it)) }
        assertEquals("+13375550101", Games.full("(337) 555-0101", "us")); assertEquals("+13375550101", Games.full("+1 337-555-0101", "gb")); assertEquals("+447911123456", Games.full("+44 7911 123456", "us"))
        // Not sure which country = no number, instead of a stranger's
        listOf("0612345678" to "fr", "3375550101" to "gb", "555-0101" to "us", "" to "us", "AMAZON" to "us").forEach { (n, k) -> assertNull(n, Games.full(n, k)) }
    }

    @Test fun whoseTurnItIs() {
        // I start, they answer, I answer
        val a = msg("s:1", "f1.abcde.1.3", true); val b = msg("s:2", "f1.abcde.2.33", false); val c = msg("s:3", "f1.abcde.3.334", true)
        fun role(vararg m: Msg, group: Boolean = false) = Games.views(m.toList(), group)[m.last().key]!!.role
        assertEquals(Role.WAITING, role(a)); assertEquals(Role.PLAY, role(a, b)); assertEquals(Role.WAITING, role(a, b, c)); assertEquals(Role.PLAY, role(b))
        val v = Games.views(listOf(a, b), false); assertEquals(Role.OLD, v["s:1"]!!.role); assertEquals(2, v["s:1"]!!.latest.turn)
        // Their "Liked …" of my own turn isn't their move
        assertEquals(Role.WAITING, Games.views(listOf(a, msg("s:9", "f1.abcde.1.3", false)), false)["s:1"]!!.role)
        val won = msg("s:5", "f1.abcde.7.0101010", true)
        assertEquals(Role.WON, role(won)); assertEquals(Role.LOST, role(won.copy(outgoing = false)))
        // In a group, whoever answers first plays; everyone else watches
        assertEquals(Role.PLAY, role(a.copy(outgoing = false), group = true)); assertEquals(Role.WATCH, role(a.copy(outgoing = false), b, group = true))
        assertTrue(Games.views(listOf(Msg("s:1", "hi", 1, false)), false).isEmpty())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = HubApp::class, qualifiers = "w360dp-h640dp-xxhdpi")
class PlayTogetherTest {
    @get:Rule val rule = createComposeRule()
    private val now = System.currentTimeMillis()
    private val jake = "3375550101"
    private val min = 60_000L
    private fun settle(ms: Long = 1200) { Snapshot.sendApplyNotifications(); repeat((ms / 50).toInt()) { rule.mainClock.advanceTimeBy(50); Thread.sleep(4) } }
    private fun shown(t: String) = rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(t: String) { repeat(25) { if (shown(t)) return; settle(200) }; assertTrue("\"$t\" never showed", shown(t)) }
    /** Taps don't reach a bottom sheet's own window in these tests, so its button is pressed the way TalkBack does. */
    private fun press(t: String) { rule.onNodeWithText(t).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) }
    private fun text(body: String, ago: Long, type: Int) = FakePhone.Text(1, jake, body, now - ago * min, type)
    private fun phone(vararg t: FakePhone.Text, known: Boolean = true) = FakePhone.install(if (known) listOf(FakePhone.Person("Jake Miller", jake)) else emptyList(), t.toList())
    private fun locked(on: Boolean, notificationsShow: Boolean) {
        shadowOf(Hub.app.getSystemService(android.app.KeyguardManager::class.java)).setKeyguardLocked(on)
        android.provider.Settings.Secure.putInt(Hub.app.contentResolver, "lock_screen_allow_private_notifications", if (notificationsShow) 1 else 0)
    }

    @Before fun before() { rule.mainClock.autoAdvance = false; clean() }
    @After fun clean() {
        GameHost.open = null; LookHost.open = null; LookHost.trying = null; ChatCache.map.clear(); SendQueue.items.value = emptyList()
        Hub.settings.update { Settings(onboarded = true) }; locked(false, false)
        Hub.app.getSharedPreferences("looks", 0).edit().clear().commit(); Hub.app.getSharedPreferences("games", 0).edit().clear().commit()
    }

    // ---------------- Games ----------------

    private fun game(t: String) = Games.text(Games.sign(t))

    @Test fun playingAGameInAChat() {
        phone(text(game("f1.abcde.1.3"), 30, 2), text(game("f1.abcde.2.33"), 5, 1), text(game("f1.zzzzz.7.0101010"), 90, 2))
        rule.setContent { HubTheme { ChatScreen(jake); GameOverlay() } }
        waitFor("Your turn"); assertTrue("older turns shrink", shown("Turn 1")); assertTrue(shown("You won")); assertFalse("no bare link", shown("yatesv.github.io"))
        assertEquals(1 to 0, GameLog.tally(Hub.app, jake))
        rule.onNodeWithText("Turn 1", substring = true).performClick(); settle(600)
        assertEquals("tapping an old turn opens the newest", GameHost.Open(jake, Games.sign("f1.abcde.2.33"), "Jake", false), GameHost.open)
    }

    @Test fun theNewerGamesInAChat() {
        val lines = javaClass.getResource("/games.txt")!!.readText().trim().lines().map { it.split(' ') }
        fun pick(g: Char, end: String) = lines.first { it[0][0] == g && it[1] == end }[0]
        val chess = pick('c', "open"); val golf = lines.first { it[0][0] == 'g' && it[1] in "01" }
        phone(text(Games.text(golf[0]), 60, 2), text(Games.text(chess), 5, if (Games.decode(chess)!!.last == 0) 1 else 2))
        rule.setContent { HubTheme { ChatScreen(jake) } }
        waitFor("Your turn"); assertTrue(shown("Chess")); assertTrue(shown("Mini golf")); assertFalse("no bare link", shown("yatesv.github.io"))
        // Every kind has its own name and symbol, and a label that's read back
        Games.Kind.entries.forEach { k -> val t = Games.text(pick(k.id, "open")); assertEquals("${k.emoji} ${k.title}: your turn", Games.label(t)); assertEquals("", Games.extra(t)) }
    }

    @Test fun yourNumberIsYoursToChange() {
        GameLog.setReplyTo(Hub.app, "+13375550199"); assertEquals("+13375550199", GameLog.replyTo(Hub.app))
        phone(text("hey", 5, 1))
        val group = mutableStateOf(false)
        rule.setContent { HubTheme { com.yatesv.contacthub.ui.GamePicker(if (group.value) "$jake,3375550102" else jake, "Jake") { } } }; settle()
        waitFor("texted back to (337) 555-0199")
        GameLog.setReplyTo(Hub.app, ""); assertEquals("left out for good, not found again", "", GameLog.replyTo(Hub.app))
        group.value = true; settle(); assertFalse("no single number for a group", shown("texted back to"))
    }

    @Test fun waitingAndTurnsThatAreYours() {
        phone(text(game("d1.abcde.1.281.301.301.gAYn"), 5, 2))
        rule.setContent { HubTheme { ChatScreen(jake) } }
        waitFor("Waiting for Jake"); rule.onNodeWithText("Waiting for Jake").performClick(); settle(300)
        assertTrue(GameHost.open!!.waiting)
    }

    @Test fun startingOneFromTheTray() {
        phone(text("hey", 5, 1))
        rule.setContent { HubTheme { ChatScreen(jake) } }; settle()
        rule.onNodeWithContentDescription("Photos and more").performClick(); settle(1500)
        // Nine buttons now: all of them have to fit
        listOf("Photos", "Camera", "Video", "GIF", "Games", "Location", "Contact", "Send later", "Photos later").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.onNodeWithText("Games").performClick(); settle(1500)
        waitFor("Cup pong"); press("Cup pong"); settle(600)
        assertEquals(GameHost.Open(jake, "new-p", "Jake", false), GameHost.open)
    }

    @Test fun theGamesPageIsInsideTheApp() {
        listOf("index.html", "more.js", "core.js", "games.js", "boards.js", "action.js", "live.js", "ui.js", "words.txt", "words-license.txt").forEach { f ->
            assertEquals(f, java.io.File("../docs/play/$f").readText(), Hub.app.assets.open("play/$f").bufferedReader().readText())
        }
    }

    @Test fun sendingATurnPutsItInTheChat() {
        val good = Games.sign("f1.abcde.1.3"); val sent = mutableListOf<String>(); var closed = 0
        val web = WebView(Hub.app); val b = GameBridge(web, "{}", { sent += it }, { closed++ })
        rule.runOnUiThread { b.send(good); b.close(); b.buzz("tick") }; shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(listOf(good), sent); assertEquals(1, closed)
        GameHost.open = GameHost.Open(jake, "new-f", "Jake", false)
        rule.setContent { HubTheme { GameOverlay() } }; settle()
        assertNotNull(GameHost.open)
    }

    // ---------------- Looks ----------------

    private val mine = Settings(preset = "imessage", darkMode = "amoled", styleAccent = 0xFFFF2D92.toInt(), sentColor = 0xFF8E24AA.toInt(), bubbleShape = "tail", bubbleRadius = 26, font = "cursive",
        motion = "playful", transition = "cards", myName = "Secret Name", pinHash = "PINPIN", l360Token = "TOKEN", aiKey = "KEYKEY", wallpaper = "content://photo", autoReplyText = "private words", fontScale = 1.4f)

    @Test fun aLookCarriesTheLookAndNothingElse() {
        val s = Motion.with(mine, Motion.Cat.BUBBLES, Motion.feel(Motion.Cat.ALL, mine).copy(style = "bouncy", speed = 1.4f))
        val code = Looks.encode(Looks.of(s, "Neon")); val l = Looks.decode(code)!!
        val raw = java.util.zip.Inflater(true).run { setInput(java.util.Base64.getUrlDecoder().decode(code.drop(1).substringBeforeLast('.'))); val b = ByteArray(9000); String(b, 0, inflate(b)) }
        listOf("Secret", "PINPIN", "TOKEN", "KEYKEY", "photo", "private", "fontScale").forEach { assertFalse(it, it in raw) }
        assertEquals("Neon", l.icon)
        val friend = Settings(myName = "Kayla", pinHash = "HERS", l360Token = "HERS", wallpaper = "content://hers", fontScale = 1.2f, bubbleAnim = "pop", onboarded = true)
        val after = l.on(friend)
        assertEquals("imessage", after.preset); assertEquals(mine.sentColor, after.sentColor); assertEquals("cursive", after.font); assertEquals("bouncy", Motion.feel(Motion.Cat.BUBBLES, after).style)
        assertEquals("things left at normal are part of the look too", "rise", after.bubbleAnim)
        assertEquals(friend.copy(preset = after.preset), after.let { a -> val j = a.toJson(); val f = friend.toJson(); Looks.keys.forEach { j.put(it, f.get(it)) }; Settings.fromJson(j).copy(preset = a.preset) })
        assertTrue("short enough to scan: ${Looks.link(code).length}", Looks.link(code).length < 700)
        assertEquals(l.values.toString(), Looks.find(Looks.text(code))!!.values.toString()); assertEquals(l.values.toString(), Looks.find(" $code ")!!.values.toString())
    }

    private fun pack(json: String): String {
        val d = java.util.zip.Deflater(9, true).apply { setInput(json.toByteArray()); finish() }; val b = ByteArray(60_000); val n = d.deflate(b)
        return Games.sign("1" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(b.copyOf(n)))
    }

    @Test fun aBadLookCantBreakAnything() {
        val l = Looks.decode(pack("""{"preset":"evil","bubbleRadius":999999,"motionSpeed":0,"springStiffness":-4,"sentColor":1122867,"pinHash":"x","appLock":true,"onboarded":false,"engine":"sms","icon":"../x",
            "transition":"boom","curvePoints":"9999,1","menuBlur":"a lot","showAvatars":"yes","motionParts":"{\"pages\":{\"style\":\"custom\",\"speed\":0,\"b\":0,\"s\":1e9},\"nope\":{\"style\":\"ios\"},\"tabs\":{\"style\":\"x\"}}"}"""))!!
        assertEquals("Orbit", l.icon); listOf("preset", "pinHash", "appLock", "onboarded", "engine", "transition", "curvePoints", "menuBlur", "showAvatars").forEach { assertFalse(it, l.values.has(it)) }
        val s = l.on(Settings(onboarded = true))
        assertEquals(28, s.bubbleRadius); assertEquals(0.5f, s.motionSpeed); assertEquals(40f, s.springStiffness); assertEquals("not see-through", 0xFF112233.toInt(), s.sentColor)
        val pages = Motion.feel(Motion.Cat.PAGES, s); assertTrue("$pages", pages.speed >= 0.5f && pages.damping > 0.3f && pages.stiffness <= 1500f)
        assertEquals(setOf("pages"), JSONObject(s.motionParts).keys().asSequence().toSet())
        assertNull("unpacks into something huge", Looks.decode(pack("{\"x\":\"" + "a".repeat(40_000) + "\"}")))
        listOf("", "1", "1.a", "hello", Games.sign("1!!!"), Games.sign("1AAAA"), pack("[]"), pack("{}").dropLast(1)).forEach { assertNull(it, Looks.decode(it)) }
    }

    @Test fun tryingAFriendsLookAndGoingBack() {
        val before = Settings(onboarded = true, preset = "samsung", bubbleRadius = 12)
        Hub.settings.update { before }
        val body = Looks.text(Looks.encode(Looks.of(mine, "Sunset")))
        phone(text(body, 5, 1))
        rule.setContent { HubTheme { ChatScreen(jake); LookOverlay() } }
        waitFor("Try it"); assertFalse(shown("yatesv.github.io"))
        rule.onNodeWithText("Orbit look").performClick(); settle(1500)
        assertEquals("nothing changes until you say so", "samsung", Hub.settings.value.preset)
        press("Try it on"); settle(1500)
        assertEquals("imessage", Hub.settings.value.preset); assertEquals("Orbit", AppIcons.current(Hub.app)); assertTrue(shown("Keep this look?"))
        rule.onNodeWithText("Go back").performClick(); settle(800)
        assertEquals("samsung", Hub.settings.value.preset); assertEquals(12, Hub.settings.value.bubbleRadius); assertNull(Looks.previous(Hub.app))
        // Two in a row, then back: still your own, not the first friend's
        Looks.use(Hub.app, Looks.of(mine, "Sunset")); Looks.use(Hub.app, Looks.of(Settings(preset = "google"), "Mono")); Looks.goBack(Hub.app)
        assertEquals("samsung", Hub.settings.value.preset)
        Looks.use(Hub.app, Looks.of(mine, "Sunset")); Looks.keep(Hub.app, Looks.of(mine, "Sunset")); assertEquals("Sunset", AppIcons.current(Hub.app))
        Looks.goBack(Hub.app); assertEquals("Orbit", AppIcons.current(Hub.app)); assertEquals("samsung", Hub.settings.value.preset)
    }

    /** The paste box itself can't be typed into here (no text box inside a dialog can in these tests), so this is what it runs on. */
    @Test fun pastingALink() {
        val code = Looks.encode(Looks.of(mine, "Neon"))
        listOf("https://example.com/nope", "", "1", Looks.link(code).dropLast(2)).forEach { assertNull(it, Looks.find(it)) }
        listOf(Looks.link(code), "  $code\n", "look at this " + Looks.text(code)).forEach { assertEquals("Neon", Looks.find(it)!!.icon) }
        rule.setContent { HubTheme { SettingsPage("share") } }; settle()
        listOf("Send to a friend", "Show a QR code", "Use a friend's look").forEach { assertTrue(it, shown(it)) }; assertFalse(shown("Go back to my old look"))
    }

    @Test fun theWebPageAndTheQrCodeCanOpenOrbit() {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("orbit://look?c=" + Looks.encode(Looks.of(mine, "Neon")))).addCategory(Intent.CATEGORY_BROWSABLE)
        val r = Hub.app.packageManager.resolveActivity(i.setPackage(Hub.app.packageName), 0)
        assertEquals(ComponentName(Hub.app, com.yatesv.contacthub.ui.MainActivity::class.java).className, r!!.activityInfo.name)
        assertNotNull(Looks.decode(i.data!!.getQueryParameter("c")!!))
    }

    // ---------------- Know before you answer ----------------

    @Test fun lockedPhonesOnlyShowWhatNotificationsWould() {
        val s = Settings()
        assertTrue(CallBriefs.mayShow(s, false, locked = false, lockScreenShowsContent = false))
        assertFalse(CallBriefs.mayShow(s, false, locked = true, lockScreenShowsContent = false))
        assertTrue(CallBriefs.mayShow(s, false, locked = true, lockScreenShowsContent = true))
        assertFalse(CallBriefs.mayShow(s.copy(appLock = true), false, locked = true, lockScreenShowsContent = true))
        listOf(s.copy(hidePreviews = true), s.copy(callTexts = false)).forEach { assertFalse(CallBriefs.mayShow(it, false, false, true)) }
        assertFalse(CallBriefs.mayShow(s, hiddenChat = true, locked = false, lockScreenShowsContent = true))
    }

    @Test fun theLinesOnTop() {
        fun call(type: Int, secs: Long) = listOf(CallEntry(1, jake, now - 3 * 60 * min, secs, type, null))
        fun facts(msgs: List<Msg> = emptyList(), calls: List<CallEntry> = emptyList(), private: Boolean = true, known: Boolean = true, note: String = "") = CallBriefs.facts(msgs, calls, private, known, note = note, now = now)
        assertEquals(listOf("💬 Texted you 5 min ago", "📞 Talked 3 hr ago for 12 min", "📝 owes me \$20"), facts(listOf(Msg("s:1", "yo", now - 5 * min, false)), call(CallLog.Calls.INCOMING_TYPE, 740), note = "owes me \$20\nmore"))
        assertEquals(listOf("📞 You missed their call 3 hr ago"), facts(listOf(Msg("s:1", "yo", now, false)), call(CallLog.Calls.MISSED_TYPE, 0), private = false, note = "secret"))
        assertEquals("🔴 It's your turn in four in a row", facts(listOf(Msg("s:1", game("f1.abcde.1.3"), now, false))).first())
        assertEquals(listOf("👋 Never called or texted you before"), facts(known = false)); assertTrue(facts().isEmpty())
    }

    @Test fun theLatestTextAndTheTopLineGetTheRoomFirst() {
        assertEquals(0 to 0, CallBriefs.fit(40f, 4, 3)); assertEquals(1 to 0, CallBriefs.fit(60f, 4, 3)); assertEquals(1 to 1, CallBriefs.fit(90f, 4, 3))
        assertEquals(4 to 3, CallBriefs.fit(400f, 4, 3)); assertEquals(0 to 2, CallBriefs.fit(100f, 0, 3)); assertEquals(0 to 0, CallBriefs.fit(400f, 0, 0))
    }

    @Test fun textsShowWhileItRingsAndLeaveWhenYouAnswer() {
        phone(text("you coming tonight?", 9, 1), text("yeah, what time", 8, 2), text("like 7. bring the speaker", 6, 1))
        val c = mutableStateOf(CallUi(jake, Call.STATE_RINGING, 0, muted = false, speaker = false, onHold = false, outgoing = false))
        rule.setContent { HubTheme { CallScreen(c.value) } }
        waitFor("bring the speaker"); assertTrue(shown("Texted you 6 min ago"))
        listOf("Answer", "Decline", "Text instead", "Remind me").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        c.value = c.value.copy(state = Call.STATE_ACTIVE, connectedAt = now); settle(); assertFalse(shown("bring the speaker"))
    }

    @Test fun hiddenChatsAndLockedPhonesStayQuiet() {
        phone(text("secret plan", 6, 1))
        locked(true, false); assertFalse(runBlocking { CallBriefs.load(Hub.app, jake) }.toString().let { "secret" in it || "Texted" in it })
        locked(true, true); assertTrue("secret plan" in runBlocking { CallBriefs.load(Hub.app, jake) }.toString())
        locked(false, false)
        runBlocking { Hub.db.dao().putMeta(ConvMeta(jake, hidden = true)) }
        try { assertTrue(runBlocking { CallBriefs.load(Hub.app, jake) }.empty) } finally { runBlocking { Hub.db.dao().putMeta(ConvMeta(jake)) } }
    }
}
