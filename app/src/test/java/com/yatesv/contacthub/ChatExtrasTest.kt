package com.yatesv.contacthub

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import com.yatesv.contacthub.data.Reminder
import com.yatesv.contacthub.data.Settings
import com.yatesv.contacthub.engine.SendQueue
import com.yatesv.contacthub.ui.ChatScreen
import com.yatesv.contacthub.ui.HubTheme
import com.yatesv.contacthub.ui.Nav
import com.yatesv.contacthub.ui.ScheduledScreen
import com.yatesv.contacthub.ui.Screen
import com.yatesv.contacthub.ui.SettingsPage
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Scam warning, calendar button, undo bar and reminders, on screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = HubApp::class, qualifiers = "w360dp-h780dp-xhdpi")
class ChatExtrasTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val now = System.currentTimeMillis()
    private fun settle(ms: Long = 1500) = repeat((ms / 50).toInt()) { rule.mainClock.advanceTimeBy(50); Thread.sleep(6) }
    private fun shown(t: String) = rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(t: String) { repeat(40) { if (shown(t)) return; settle(200) }; rule.onNodeWithText(t, substring = true).assertExists() }
    private fun shot(name: String) { System.getenv("ORBIT_SHOTS")?.let { d ->
        val v = rule.activity.window.decorView
        val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b))
        File(d).mkdirs(); File(d, "$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    } }

    @Before fun setUp() {
        Hub.settings.update { Settings(onboarded = true, darkMode = "dark", linkPreviews = "off", smartReplies = false) }
        Nav.stack.clear(); Nav.stack.add(Screen.Tabs); rule.mainClock.autoAdvance = false
        FakePhone.install(listOf(FakePhone.Person("Jake Miller", "3375550101")), listOf(
            FakePhone.Text(1, "3375550101", "crawfish at Paw's tomorrow at 7?", now - 60_000, 1), FakePhone.Text(1, "3375550101", "bet", now - 30_000, 2),
            FakePhone.Text(2, "+639171234567", "Final notice: You have an unpaid toll balance of \$6.99. Pay now to avoid late fees https://ezpass.com-toll.xyz/pay", now - 60_000, 1)))
    }
    @After fun done() { FakePhone.install(); SendQueue.items.value.forEach { SendQueue.cancel(it.id) } }

    @Test fun scamWarningUntilYouSayItsFine() {
        rule.setContent { HubTheme { ChatScreen(com.yatesv.contacthub.data.Phone.convKey(listOf("+639171234567"))) } }
        waitFor("This might be a scam"); shot("scam")
        assertTrue(shown("ezpass.com-toll.xyz"))
        rule.onNodeWithText("It's fine").performClick(); settle(400)
        assertTrue(!shown("This might be a scam"))
    }

    @Test fun calendarButtonAndUndo() {
        rule.setContent { HubTheme { ChatScreen("3375550101") } }
        waitFor("7:00 PM"); assertTrue("friends never get the warning", !shown("might be a scam"))
        SendQueue.add(Hub.app, "3375550101", "never mind i cant", undoMs = 10_000)
        waitFor("Sending in"); shot("undo")
        rule.onNodeWithText("Undo").performClick(); settle(400)
        assertTrue(SendQueue.items.value.isEmpty()); assertTrue("back in the box", shown("never mind i cant"))
    }

    @Test fun remindersAreListed() {
        Hub.orbit.saveReminder(Reminder(41, now + 3_600_000, "3375550101", false, "bring the cooler", "s:1", now)); Hub.orbit.saveReminder(Reminder(42, now + 7_200_000, "3375550101", true))
        val page = mutableStateOf("list")
        rule.setContent { HubTheme { if (page.value == "list") ScheduledScreen() else SettingsPage(page.value) } }; waitFor("bring the cooler"); shot("reminders")
        rule.onAllNodesWithText("Cancel")[0].performClick(); settle(600); assertTrue(!shown("bring the cooler"))
        page.value = "notifications"; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); settle(); shot("calls-settings")
        Hub.orbit.deleteReminder(42)
    }
}
