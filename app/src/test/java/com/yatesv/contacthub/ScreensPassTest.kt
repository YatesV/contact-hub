package com.yatesv.contacthub

import android.telecom.Call
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.yatesv.contacthub.data.Category
import com.yatesv.contacthub.data.ConvMeta
import com.yatesv.contacthub.phone.AnswerSwipe
import com.yatesv.contacthub.phone.CallButton
import com.yatesv.contacthub.phone.CallScreen
import com.yatesv.contacthub.phone.CallUi
import com.yatesv.contacthub.phone.rememberAnswerSwipe
import com.yatesv.contacthub.ui.AlphaIndex
import com.yatesv.contacthub.ui.AppRoot
import com.yatesv.contacthub.ui.ConvMenu
import com.yatesv.contacthub.ui.ConvRow
import com.yatesv.contacthub.ui.HubTheme
import com.yatesv.contacthub.ui.InboxData
import com.yatesv.contacthub.ui.Nav
import com.yatesv.contacthub.ui.Screen
import kotlinx.coroutines.runBlocking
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
import org.robolectric.annotation.Config

/** The rules behind the inbox rows, the A-Z list and swiping to answer (no phone needed). */
class ScreensPassLogicTest {
    private fun row(snippet: String, outgoing: Boolean) = ConvRow("k", 1, listOf("k"), "Jake", null, snippet, 0, false, ConvMeta("k"), Category.PERSONAL, false, outgoing = outgoing)

    @Test fun yourOwnMessagesSayYou() {
        assertEquals("You: ok love you", InboxData.preview(row("ok love you", true)))
        assertEquals("ok love you", InboxData.preview(row("ok love you", false)))
        assertEquals("You reacted ❤️ to “hi”", InboxData.preview(row("Reacted ❤️ to “hi”", true)))
        assertEquals("", InboxData.preview(row("", true)))
    }

    @Test fun unreadCountSkipsDoubles() {
        val texts = listOf("hey" to 1_000_000L, "you there" to 1_060_000L)
        assertEquals(2, InboxData.countUnread(texts, emptyList()))
        // Orbit's own copy of the same text is not a third message
        assertEquals(2, InboxData.countUnread(texts, listOf("hey " to 1_002_000L)))
        // The same words much later are
        assertEquals(3, InboxData.countUnread(texts, listOf("hey" to 1_900_000L)))
        assertEquals("an unread chat never shows 0", 1, InboxData.countUnread(emptyList(), emptyList()))
    }

    @Test fun lettersForNames() {
        assertEquals('J', AlphaIndex.letter("jake"))
        assertEquals('E', AlphaIndex.letter("Élodie"))
        assertEquals('A', AlphaIndex.letter("  Amy"))
        assertEquals('#', AlphaIndex.letter("911"))
        assertEquals('#', AlphaIndex.letter("😀 Bob"))
        assertEquals('#', AlphaIndex.letter(""))
    }

    @Test fun lettersGoAToZThenSymbols() {
        val s = AlphaIndex.sections(listOf("22 Pizza", "Amy", "Élodie", "Bob", "adam")) { it }
        assertEquals(listOf('A', 'B', 'E', '#'), s.map { it.first })
        assertEquals(listOf("Amy", "adam"), s[0].second)
        // 4 rows above, then each letter takes a header plus its people
        assertEquals(listOf(4, 7, 9, 11), AlphaIndex.starts(s, 4))
        assertEquals(emptyList<Int>(), AlphaIndex.starts(AlphaIndex.sections(emptyList<String>()) { it }, 1))
    }

    @Test fun outsideReplyRules() {
        val m = 60_000L
        val newest = com.yatesv.contacthub.engine.OutsideReplies::newest
        assertEquals(0L, newest(emptyList(), emptyList()))
        assertEquals("not Orbit's", 50 * m, newest(listOf(20 * m, 50 * m), emptyList()))
        assertEquals("Orbit sent the last one, you sent the one before", 20 * m, newest(listOf(20 * m, 50 * m), listOf(49 * m)))
        assertEquals(0L, newest(listOf(20 * m), listOf(18 * m)))
    }

    @Test fun answerSwipeRules() {
        assertEquals("barely moved", 0, AnswerSwipe.result(-0.1f, 0f))
        assertEquals("not far enough", 0, AnswerSwipe.result(-0.5f, 0f))
        assertEquals(-1, AnswerSwipe.result(-0.7f, 0f))
        assertEquals(1, AnswerSwipe.result(0.7f, 0f))
        assertEquals("quick flick up", -1, AnswerSwipe.result(-0.3f, -900f))
        assertEquals("quick flick down", 1, AnswerSwipe.result(0.3f, 900f))
        assertEquals("changed your mind", 0, AnswerSwipe.result(-0.8f, 900f))
        assertEquals("flick from the middle does nothing", 0, AnswerSwipe.result(0f, -900f))
    }
}

/** The reworked screens, used the way a finger would. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = HubApp::class, qualifiers = "w360dp-h780dp-xxhdpi")
class ScreensPassTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val now = System.currentTimeMillis()
    private val jake = "3375550101"

    @Before fun clean() {
        ConvMenu.open = null; InboxData.cache = null
        Hub.settings.update { it.copy(motion = "ios", transition = "slide") }
    }

    /** Lets the app notice what just changed, plays [ms] of animation, then lets it finish up. */
    private fun settle(ms: Long = 1500) {
        rule.waitForIdle()
        repeat((ms / 50).toInt()) { rule.mainClock.advanceTimeBy(50); Thread.sleep(4) }
        rule.waitForIdle()
    }
    private fun shown(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(text: String) {
        repeat(80) { if (shown(text)) return; settle(100); Thread.sleep(25) }
        rule.onNodeWithText(text).assertExists()
    }

    private fun app(vararg stack: Screen, tab: String = "messages") {
        Nav.stack.clear(); Nav.stack.addAll(stack); Nav.backSwipe = false; Nav.tab = tab
        rule.mainClock.autoAdvance = false
        rule.setContent { HubTheme { AppRoot() } }
        settle()
    }

    private fun phone() = FakePhone.install(
        people = listOf(FakePhone.Person("Jake", jake), FakePhone.Person("Mom", "3375550102")),
        texts = listOf(
            FakePhone.Text(1, jake, "you there", now + 60_000, 1), FakePhone.Text(1, jake, "bring the speaker", now + 120_000, 1),
            FakePhone.Text(1, jake, "bet", now + 30_000, 2), FakePhone.Text(2, "3375550102", "ok love you", now + 90_000, 2),
        ))

    @Test fun inboxCountsUnreadAndMarksYours() {
        phone()
        val rows = runBlocking { InboxData.load() }.associateBy { it.name }
        assertEquals(2, rows.getValue("Jake").unreadCount)
        assertFalse(rows.getValue("Jake").outgoing)
        assertTrue(rows.getValue("Mom").outgoing)
        assertEquals(0, rows.getValue("Mom").unreadCount)
        app(Screen.Tabs)
        waitFor("You: ok love you"); waitFor("bring the speaker"); waitFor("2")
    }

    // ---- Replying from another app

    private val min = 60_000L
    /** Jake texts, something goes out 10 minutes later, and maybe Jake texts again. */
    private fun replied(by: String, after: Boolean = false) = FakePhone.install(listOf(FakePhone.Person("Jake", jake)), listOfNotNull(
        FakePhone.Text(1, jake, "you up?", now + min, 1), FakePhone.Text(1, jake, "yeah", now + 11 * min, 2, by),
        if (after) FakePhone.Text(1, jake, "cool come over", now + 15 * min, 1) else null))
    private fun load() = runBlocking { InboxData.load() }.single { it.name == "Jake" }

    @Test fun replyingInAnotherAppMarksItRead() {
        replied("com.samsung.android.messaging")
        assertFalse(load().unread)
        assertEquals("remembered", now + 11 * min, runBlocking { Hub.db.dao().meta(jake) }!!.lastRead)
        assertFalse(load().unread)
    }

    @Test fun textsAfterYourReplyStayUnread() {
        replied("com.samsung.android.messaging", after = true)
        assertTrue(load().unread)
        assertEquals("only the one after your reply", 1, load().unreadCount)
    }

    /** The catch: a scheduled text or auto-reply going out must not hide a text you haven't seen. */
    @Test fun orbitsOwnSendsLeaveItUnread() {
        replied(Hub.app.packageName)
        assertTrue("sent by Orbit directly", load().unread)
        replied("com.google.android.apps.messaging")
        com.yatesv.contacthub.engine.OutsideReplies.orbitSending(Hub.app, jake, now + 11 * min - 20_000)
        assertTrue("sent by Orbit through Google Messages", load().unread)
    }

    @Test fun replyingFromTheLaptopMarksItRead() {
        FakePhone.install(listOf(FakePhone.Person("Jake", jake)), listOf(FakePhone.Text(1, jake, "you up?", now + min, 1)))
        assertTrue(load().unread)
        runBlocking { com.yatesv.contacthub.engine.OutsideReplies.repliedFromLaptop(Hub.app, jake, 0) }
        assertTrue("the page hadn't loaded the chat", load().unread)
        runBlocking { com.yatesv.contacthub.engine.OutsideReplies.repliedFromLaptop(Hub.app, jake, now + min) }
        assertFalse(load().unread)
    }

    /** A text can land after the page last refreshed: you haven't seen that one. */
    @Test fun textsTheLaptopHadNotShownStayUnread() {
        FakePhone.install(listOf(FakePhone.Person("Jake", jake)), listOf(
            FakePhone.Text(1, jake, "you up?", now + min, 1), FakePhone.Text(1, jake, "nvm", now + 2 * min, 1)))
        assertEquals(2, load().unreadCount)
        runBlocking { com.yatesv.contacthub.engine.OutsideReplies.repliedFromLaptop(Hub.app, jake, now + min) }
        assertTrue(load().unread)
        assertEquals("only the one it hadn't shown", 1, load().unreadCount)
    }

    @Test fun holdingAChatOpensTheMenu() {
        phone(); app(Screen.Tabs); waitFor("bring the speaker")
        rule.onNodeWithText("bring the speaker").performTouchInput { longClick() }; settle()
        assertNotNull(ConvMenu.open)
        listOf("Pin", "Mark as read", "Mute", "Snooze", "Archive", "More").forEach { rule.onNodeWithText(it).assertExists() }
        assertFalse(shown("Hide chat"))
        rule.onNodeWithText("More").performClick(); settle()
        rule.onNodeWithText("Hide chat").assertExists(); rule.onNodeWithText("Move to folder").assertExists()
        rule.onNodeWithText("Pin").performClick(); settle()
        assertNull("menu closes after picking something", ConvMenu.open)
        assertTrue(runBlocking { Hub.db.dao().meta(jake) }!!.pinned)
        assertEquals("the chat didn't open", Screen.Tabs, Nav.top)
    }

    @Test fun backClosesTheMenuNotTheApp() {
        phone(); app(Screen.Tabs); waitFor("bring the speaker")
        rule.onNodeWithText("bring the speaker").performTouchInput { longClick() }; settle()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle()
        assertNull(ConvMenu.open)
        assertFalse(rule.activity.isFinishing)
        assertTrue(shown("Messages"))
        // A notification opening a chat takes the menu with it
        rule.onNodeWithText("bring the speaker").performTouchInput { longClick() }; settle()
        rule.runOnUiThread { Nav.go(Screen.Chat(jake)) }; settle()
        assertNull(ConvMenu.open)
        assertTrue(shown("Text message"))
    }

    @Test fun plusOpensAndClosesTheTray() {
        app(Screen.Tabs, Screen.Chat(jake))
        assertFalse(shown("Camera"))
        rule.onNodeWithContentDescription("Photos and more").performClick(); settle()
        listOf("Photos", "Camera", "Video", "GIF", "Location", "Contact", "Send later", "Photos later").forEach { rule.onNodeWithText(it).assertExists() }
        rule.onNodeWithContentDescription("Close").performClick(); settle()
        assertFalse(shown("Camera"))
        // Back closes the tray first and stays in the chat
        rule.onNodeWithContentDescription("Photos and more").performClick(); settle()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle()
        assertFalse(shown("Camera"))
        assertEquals(Screen.Chat(jake), Nav.top)
        // Swiping the tray down closes it too
        rule.onNodeWithContentDescription("Photos and more").performClick(); settle()
        rule.onNodeWithText("Camera").performTouchInput { down(center); repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(0f, 45f)) }; up() }; settle()
        assertFalse(shown("Camera"))
    }

    /** Pretends the keyboard is [px] tall, the way Android reports it while it slides. */
    private fun keyboard(px: Int) {
        rule.runOnUiThread {
            val v = (rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content)).getChildAt(0)
            val i = androidx.core.view.WindowInsetsCompat.Builder()
                .setInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars(), androidx.core.graphics.Insets.of(0, 0, 0, 72))
                .setInsets(androidx.core.view.WindowInsetsCompat.Type.ime(), androidx.core.graphics.Insets.of(0, 0, 0, px))
                .setVisible(androidx.core.view.WindowInsetsCompat.Type.ime(), px > 0).build()
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(v, i)
        }
        settle(100)
    }
    private fun boxTop() = rule.onNodeWithText("Text message").fetchSemanticsNode().boundsInRoot.top

    @Test fun textBoxStaysPutWhenTheKeyboardAndTraySwap() {
        app(Screen.Tabs, Screen.Chat(jake))
        keyboard(0); val resting = boxTop()
        keyboard(900); settle(500); val raised = boxTop()
        assertEquals("sits right on the keyboard, not a navigation bar above it", 900f - 72f, resting - raised, 3f)
        // Keyboard -> tray
        rule.onNodeWithContentDescription("Photos and more").performClick()
        for (h in listOf(900, 600, 300, 0)) { keyboard(h); assertEquals("while the keyboard leaves ($h)", raised, boxTop(), 3f) }
        assertTrue(shown("Camera"))
        // Tray -> keyboard
        rule.onNodeWithText("Text message").performClick()
        for (h in listOf(0, 300, 600, 900)) { keyboard(h); assertEquals("while the keyboard comes back ($h)", raised, boxTop(), 3f) }
        settle(800)
        assertEquals(raised, boxTop(), 3f)
        assertFalse(shown("Camera"))
        keyboard(0); assertEquals(resting, boxTop(), 3f)
    }

    @Test fun emptyContactSectionsAreOneRowEach() {
        app(Screen.Tabs, Screen.Contact("3375550177")); waitFor("Type or paste a username")
        settle(600)
        // Rows you can use are there even with nothing in them; ones about your history wait until there is some
        listOf("Location", "Calls", "Photos & videos", "Birthday", "Gift & plan ideas", "Notes", "Options").forEach { rule.onNodeWithText(it).assertExists() }
        listOf("Wrapped", "On this day", "Stats").forEach { assertFalse("$it has nothing to show yet", shown(it)) }
    }

    @Test fun contactsHaveLetterHeaders() {
        FakePhone.install(people = ('A'..'T').map { FakePhone.Person("${it}nna", "33755502${it.code}") })
        app(Screen.Tabs, tab = "contacts"); waitFor("Anna")
        assertTrue(shown("A")); assertTrue(shown("B"))
        assertFalse("far down the list, not drawn yet", shown("Tnna"))
    }

    // ---- Calls

    private var answered = 0; private var declined = 0; private var ended = 0
    private val ringing = mutableStateOf(true)
    private fun button() {
        rule.mainClock.autoAdvance = false
        rule.setContent { HubTheme { Box(Modifier.fillMaxSize()) {
            CallButton(ringing.value, false, rememberAnswerSwipe(), { answered++ }, { declined++ }, { ended++ }, Modifier.align(Alignment.BottomCenter))
        } } }
        settle(500)
    }
    private fun dragButton(dy: Float, steps: Int = 10, holdMs: Long = 0) {
        rule.onNodeWithContentDescription("Swipe up to answer, down to decline").performTouchInput {
            down(center); repeat(steps) { moveBy(androidx.compose.ui.geometry.Offset(0f, dy / steps), 16) }
            if (holdMs > 0) { advanceEventTime(holdMs); moveBy(androidx.compose.ui.geometry.Offset.Zero) }
            up()
        }
        settle(400)
    }

    @Test fun swipeUpAnswers() { button(); dragButton(-330f); assertEquals(listOf(1, 0, 0), listOf(answered, declined, ended)) }
    @Test fun swipeDownDeclines() { button(); dragButton(330f); assertEquals(listOf(0, 1, 0), listOf(answered, declined, ended)) }
    @Test fun smallDragAndTapDoNothing() {
        button(); dragButton(-110f, holdMs = 400)
        rule.onNodeWithContentDescription("Swipe up to answer, down to decline").performTouchInput { click() }; settle(600)
        assertEquals(listOf(0, 0, 0), listOf(answered, declined, ended))
    }
    @Test fun afterAnsweringItIsTheEndButton() {
        button(); dragButton(-330f); ringing.value = false; settle()
        rule.onNodeWithContentDescription("End call").performClick(); settle(300)
        assertEquals(listOf(1, 0, 1), listOf(answered, declined, ended))
    }

    @Test fun callScreenThroughAWholeCall() {
        val c = mutableStateOf(CallUi(jake, Call.STATE_RINGING, 0, muted = false, speaker = false, onHold = false, outgoing = false))
        rule.mainClock.autoAdvance = false
        rule.setContent { HubTheme { CallScreen(c.value) } }; settle()
        rule.onNodeWithText("Answer").assertExists(); rule.onNodeWithText("Decline").assertExists(); rule.onNodeWithText("Text instead").assertExists()
        assertFalse(shown("Mute"))
        c.value = c.value.copy(state = Call.STATE_ACTIVE, connectedAt = System.currentTimeMillis()); settle()
        listOf("Mute", "Keypad", "Speaker", "Hold", "Add call", "Record").forEach { rule.onNodeWithText(it).assertExists() }
        assertFalse(shown("Answer"))
        // Keypad: the End button must still be on screen (it used to get squeezed off)
        rule.onAllNodesWithContentDescription("Keypad").onFirst().performClick(); settle()
        rule.onNodeWithText("5").performClick(); settle(300)
        assertEquals("typed digit shows above the pad", 2, rule.onAllNodesWithText("5").fetchSemanticsNodes().size)
        val end = rule.onNodeWithContentDescription("End call").fetchSemanticsNode().boundsInRoot
        val zero = rule.onNodeWithText("0").fetchSemanticsNode().boundsInRoot
        assertTrue("End ($end) overlaps the pad ($zero)", end.top >= zero.bottom && end.height > 200f)
        rule.onNodeWithText("Hide").performClick(); settle()
        rule.onNodeWithText("Mute").assertExists()
        c.value = c.value.copy(state = Call.STATE_DISCONNECTED); settle()
        assertFalse(shown("Mute"))
    }
}
