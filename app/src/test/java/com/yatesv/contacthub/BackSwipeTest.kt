package com.yatesv.contacthub

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.yatesv.contacthub.ui.AppRoot
import com.yatesv.contacthub.ui.HubTheme
import com.yatesv.contacthub.ui.Nav
import com.yatesv.contacthub.ui.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The back swipe scrubs the screen transition. Whatever the finger does (quick double swipes,
 * letting go early, swiping during an animation), the screen shown must end up matching Nav.top,
 * or the next back press closes the app while a chat is still on screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = HubApp::class)
class BackSwipeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val chatKey = "3375550101"

    private fun settle(ms: Long = 1500) { repeat((ms / 50).toInt()) { rule.mainClock.advanceTimeBy(50); Thread.sleep(5) } }
    private fun onUi(block: () -> Unit) { rule.runOnUiThread(block); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); rule.mainClock.advanceTimeByFrame() }
    private val dispatcher get() = rule.activity.onBackPressedDispatcher
    private fun ev(p: Float) = BackEventCompat(10f, 500f, p, BackEventCompat.EDGE_LEFT)

    private fun start(stack: List<Screen>, transition: String = "slide") {
        Hub.settings.update { it.copy(motion = "ios", transition = transition) }
        Nav.stack.clear(); Nav.stack.addAll(stack); Nav.backSwipe = false
        rule.mainClock.autoAdvance = false
        rule.setContent { HubTheme { AppRoot() } }
        settle()
    }

    private fun shown(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun chatShown() = shown("Text message")

    private fun swipe(vararg progress: Float, commit: Boolean) {
        onUi { dispatcher.dispatchOnBackStarted(ev(0f)) }
        progress.forEach { p -> onUi { dispatcher.dispatchOnBackProgressed(ev(p)) } }
        onUi { if (commit) dispatcher.onBackPressed() else dispatcher.dispatchOnBackCancelled() }
    }

    @Test fun swipeBackFromChat() {
        start(listOf(Screen.Tabs, Screen.Chat(chatKey)))
        assertTrue(chatShown())
        swipe(0.2f, 0.5f, commit = true); settle()
        assertEquals(Screen.Tabs, Nav.top)
        assertFalse("chat still on screen after going back", chatShown())
        assertFalse(Nav.backSwipe)
    }

    @Test fun letGoEarlyStaysInChat() {
        start(listOf(Screen.Tabs, Screen.Chat(chatKey)))
        swipe(0.2f, 0.4f, commit = false); settle()
        assertEquals(Screen.Chat(chatKey), Nav.top)
        assertTrue(chatShown())
        assertFalse(Nav.backSwipe)
    }

    /** The reported bug: a second swipe while the first one's slide was still finishing. */
    @Test fun quickSecondSwipeDoesNotStrandTheChat() {
        start(listOf(Screen.Tabs, Screen.Contact(chatKey), Screen.Chat(chatKey)))
        swipe(0.3f, 0.6f, commit = true)
        settle(60) // first slide still running
        swipe(0.1f, commit = false)
        settle()
        assertEquals(Screen.Contact(chatKey), Nav.top)
        assertEquals(2, Nav.stack.size)
        assertFalse("chat shown while Nav says contact page: next back would close the app", chatShown())
        assertFalse(Nav.backSwipe)
    }

    @Test fun twoQuickCommittedSwipesLandOnInbox() {
        start(listOf(Screen.Tabs, Screen.Contact(chatKey), Screen.Chat(chatKey)))
        swipe(0.5f, commit = true)
        settle(60)
        swipe(0.5f, commit = true)
        settle()
        assertEquals(listOf<Screen>(Screen.Tabs), Nav.stack.toList())
        assertFalse(chatShown())
        assertFalse(Nav.backSwipe)
    }

    @Test fun tapBackDuringSwipeAnimationStillSettles() {
        start(listOf(Screen.Tabs, Screen.Contact(chatKey), Screen.Chat(chatKey)))
        swipe(0.5f, commit = true)
        settle(60)
        onUi { Nav.back() } // e.g. the top-bar arrow while the slide is finishing
        settle()
        assertEquals(Screen.Tabs, Nav.top)
        assertFalse(chatShown())
    }

    @Test fun foldTransitionSwipeBackAndDoubleSwipe() {
        start(listOf(Screen.Tabs, Screen.Contact(chatKey), Screen.Chat(chatKey)), transition = "fold")
        swipe(0.3f, 0.6f, commit = true); settle(60)
        swipe(0.5f, commit = true); settle()
        assertEquals(listOf<Screen>(Screen.Tabs), Nav.stack.toList())
        assertFalse(chatShown())
        assertFalse(Nav.backSwipe)
    }

    @Test fun foldTransitionLetGoEarly() {
        start(listOf(Screen.Tabs, Screen.Chat(chatKey)), transition = "fold")
        swipe(0.3f, commit = false); settle()
        assertEquals(Screen.Chat(chatKey), Nav.top)
        assertTrue(chatShown())
    }

    /** Every page style has to land on the right page, whether you tap, swipe back or let go early. */
    @Test fun everyPageStyleLandsRight() {
        start(listOf(Screen.Tabs))
        com.yatesv.contacthub.ui.pageStyles.map { it.first }.forEach { style ->
            Hub.settings.update { it.copy(transition = style) }; settle(100)
            onUi { Nav.go(Screen.Chat(chatKey)) }; settle()
            assertTrue("$style: chat didn't open", chatShown())
            assertFalse("$style: the page underneath was never removed", shown("Search"))
            swipe(0.2f, 0.4f, commit = false); settle()
            assertTrue("$style: letting go early left the chat", chatShown())
            assertEquals(Screen.Chat(chatKey), Nav.top)
            swipe(0.3f, 0.7f, commit = true); settle()
            assertFalse("$style: chat still there after swiping back", chatShown())
            assertTrue("$style: inbox missing after swiping back", shown("Search"))
            onUi { Nav.go(Screen.Chat(chatKey)) }; settle(100); onUi { Nav.back() }; settle()
            assertFalse("$style: chat still there after a quick back", chatShown())
        }
        Hub.settings.update { it.copy(transition = "fold") }
    }
}
