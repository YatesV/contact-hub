package com.yatesv.contacthub

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTextInput
import com.yatesv.contacthub.data.ContactExtra
import com.yatesv.contacthub.data.Settings
import com.yatesv.contacthub.ui.ContactPartScreen
import com.yatesv.contacthub.ui.ContactScreen
import com.yatesv.contacthub.ui.HubTheme
import com.yatesv.contacthub.ui.Nav
import com.yatesv.contacthub.ui.Screen
import com.yatesv.contacthub.ui.WrappedScreen
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Calendar

/** The contact page and everything that opens from it. Set ORBIT_SHOTS to a folder to save pictures of each screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = HubApp::class, qualifiers = "w360dp-h780dp-xhdpi")
class ContactPageTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val jake = "3375550101"
    private fun settle(ms: Long = 1500) = repeat((ms / 50).toInt()) { rule.mainClock.advanceTimeBy(50); Thread.sleep(6) }
    private fun shot(name: String) { System.getenv("ORBIT_SHOTS")?.let { d ->
        val v = rule.activity.window.decorView
        val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b))
        File(d).mkdirs(); File(d, "$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    } }

    @Before fun setUp() {
        Nav.stack.clear(); Nav.stack.add(Screen.Tabs)
        Hub.settings.update { Settings(onboarded = true, darkMode = System.getenv("ORBIT_DARK") ?: "dark") }
        val now = System.currentTimeMillis(); val day = 86_400_000L
        val texts = ArrayList<FakePhone.Text>()
        val say = listOf("you coming over later? 😂", "bet 🔥", "crawfish tonight at 7", "lol ok ❤️", "pull up", "crawfish again?? 😂😂", "say less 🔥")
        repeat(160) { i -> texts += FakePhone.Text(1, jake, say[i % say.size], now - i * day / 3 - (i % 5) * 600_000L, 1 + (i * 7 % 3) % 2) }
        repeat(8) { i -> texts += FakePhone.Text(1, jake, "up late $i", Calendar.getInstance().apply { timeInMillis = now - (i + 2) * day; set(Calendar.HOUR_OF_DAY, 2); set(Calendar.MINUTE, 10 + i) }.timeInMillis, 1 + i % 2) }
        val then = Calendar.getInstance().apply { add(Calendar.YEAR, -1); set(Calendar.HOUR_OF_DAY, 12) }.timeInMillis
        texts += FakePhone.Text(1, jake, "we should do this every year", then, 1); texts += FakePhone.Text(1, jake, "for real", then + 60_000, 2)
        FakePhone.install(listOf(FakePhone.Person("Jake Miller", jake)), texts)
        runBlocking { Hub.db.dao().putExtra(ContactExtra(jake, instagram = "jakem", notes = "Allergic to shrimp somehow", birthday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 5) }.let { "%02d-%02d".format(it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH)) })) }
        Hub.orbit.ideas(jake).forEach { Hub.orbit.deleteIdea(jake, it.time) }
        Hub.orbit.addIdea(jake, "Fishing reel"); rule.mainClock.autoAdvance = false
    }
    @After fun done() { FakePhone.install(); Nav.stack.clear(); Nav.stack.add(Screen.Tabs) }

    @Test fun pageSaysWhatsInside() {
        rule.setContent { HubTheme { ContactScreen(jake) } }; settle(); shot("contact-top")
        rule.onNodeWithText("Jake's birthday is in 5 days").assertExists(); rule.onNodeWithText("Ideas: Fishing reel").assertExists()
        fun up() { rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.25f, durationMillis = 400) }; settle(1200) }
        up(); shot("contact-middle")
        rule.onNodeWithText("1 year ago").assertExists()
        rule.onNodeWithText("Allergic to shrimp somehow").assertExists()
        rule.onNodeWithTag("setting:Stats").performClick()
        assertEquals(Screen.ContactPart(jake, "stats"), Nav.top)
        up(); up(); shot("contact-bottom")
    }

    @Test fun everyPartOpens() {
        val part = mutableStateOf("calls")
        rule.setContent { HubTheme { androidx.compose.runtime.key(part.value) { ContactPartScreen(jake, part.value) } } }
        for (p in listOf("calls", "photos", "stats", "memories", "location", "ideas")) {
            part.value = p; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); settle(); shot("part-$p")
            if (p == "memories") rule.onNodeWithText("we should do this every year").performClick().also { assertTrue(Nav.top is Screen.Chat) }
        }
        rule.onNodeWithText("Something they'd like, or a plan").performTextInput("Concert tickets"); settle(200)
        rule.onNodeWithText("Concert tickets").performImeAction(); settle(300)
        assertEquals(listOf("Fishing reel", "Concert tickets"), Hub.orbit.ideas(jake).map { it.text })
        rule.onNodeWithText("Fishing reel").performClick(); settle(200)
        assertTrue(Hub.orbit.ideas(jake).first { it.text == "Fishing reel" }.done)
    }

    @Test fun someoneNewDoesntCrash() {
        rule.setContent { HubTheme { ContactScreen("3375559999") } }; settle(); shot("contact-new")
        rule.onNodeWithText("You & (337)", substring = true).assertDoesNotExist()
    }

    @Test fun wrappedCards() {
        val year = Calendar.getInstance().apply { timeInMillis = System.currentTimeMillis() - 20 * 86_400_000L }.get(Calendar.YEAR)
        rule.setContent { HubTheme { WrappedScreen(jake, year) } }; settle(); shot("wrapped-0")
        rule.onNodeWithText("You & Jake").assertExists()
        for (i in 1..9) { rule.onRoot().performClick(); settle(1500); shot("wrapped-$i") }
    }
}
