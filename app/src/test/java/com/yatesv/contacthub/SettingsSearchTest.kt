package com.yatesv.contacthub

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.yatesv.contacthub.data.Settings
import com.yatesv.contacthub.ui.HubTheme
import com.yatesv.contacthub.ui.Motion
import com.yatesv.contacthub.ui.Nav
import com.yatesv.contacthub.ui.Screen
import com.yatesv.contacthub.ui.SettingFocus
import com.yatesv.contacthub.ui.SettingsHome
import com.yatesv.contacthub.ui.SettingsIndex
import com.yatesv.contacthub.ui.SettingsPage
import com.yatesv.contacthub.ui.SettingsPlace
import com.yatesv.contacthub.ui.SettingsSearch
import com.yatesv.contacthub.ui.settingsPages
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Every setting can be found by searching, and every search result leads somewhere real. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = HubApp::class, qualifiers = "w360dp-h780dp-xxhdpi")
class SettingsSearchTest {
    @get:Rule val rule = createComposeRule()
    private fun settle(ms: Long = 1000) = repeat((ms / 50).toInt()) { rule.mainClock.advanceTimeBy(50); Thread.sleep(3) }

    @Before @After fun reset() { SettingsSearch.query = ""; SettingFocus.title = null; Nav.stack.clear(); Nav.stack.add(Screen.Tabs); Hub.settings.update { Settings(onboarded = true) } }

    private fun titles(): Set<String> = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.TestTag), useUnmergedTree = true).fetchSemanticsNodes()
        .map { it.config[SemanticsProperties.TestTag] }.filter { it.startsWith("setting:") }.map { it.removePrefix("setting:") }.toSet()

    @Test fun searchKnowsEveryRowOnEveryPage() {
        // Lists of your own things, and pages that are one thing found by the page's name
        val skip = setOf("setup", "licenses", "reports", "updatehistory", "arrivals", "recordings")
        // Extra controls that only show under the setting they belong to, and longer explanations
        val under = setOf("Corner roundness", "Darken wallpaper", "Wallpaper colors", "How to hide it", "Provider", "Fold intensity", "Same as everything",
            "What the hiding choices do", "What other people see", "How RCS works here", "Two modes", "Call recording", "What can break", "Not in this version",
            "Test vibration", "Test send sound", "Test screen effects")
        val page = mutableStateOf("look")
        rule.mainClock.autoAdvance = false
        rule.setContent { HubTheme { androidx.compose.runtime.key(page.value) { SettingsPage(page.value) } } }
        val problems = mutableListOf<String>()
        settingsPages.keys.filter { it !in skip }.forEach { id ->
            page.value = id; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); settle(300)
            val shown = titles(); val listed = SettingsIndex.rows.filter { it.page == id }.map { it.title }.toSet(); val pages = settingsPages.values.map { it.title }.toSet()
            (listed - shown).forEach { problems += "$id: search lists \"$it\" but the page doesn't have it" }
            (shown - listed - pages - under).forEach { problems += "$id: \"$it\" can't be found by searching" }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun switchesInResultsWork() = SettingsIndex.rows.forEach { e ->
        e.toggle?.let { t ->
            assertEquals(e.title, true, t.get(t.set(Settings(), true)))
            assertEquals(e.title, false, t.get(t.set(Settings(), false)))
        }
    }

    @Test fun findsWhatPeopleType() {
        fun first(q: String) = SettingsIndex.find(q).firstOrNull()?.title
        assertEquals("Dark mode", first("dark"))
        assertEquals("Blur behind menus", first("blur"))
        assertEquals("Page style", first("fold"))
        assertEquals("App icon", first("logo"))
        assertEquals("Lock & hidden", first("lock &"))
        assertEquals("App lock", first("app lock"))
        assertTrue(SettingsIndex.find("bounce").any { it.title == "Style" && it.page == "motion" })
        assertTrue(SettingsIndex.find("zzzz").isEmpty()); assertTrue(SettingsIndex.find("  ").isEmpty())
    }

    @Test fun typingFindsAndTappingOpensIt() {
        rule.mainClock.autoAdvance = false
        rule.setContent { HubTheme { SettingsHome() } }; settle()
        rule.onNodeWithContentDescription("Search settings").performTextInput("restore from"); settle(300)
        rule.onNodeWithText("Restore from file").performClick(); settle(200)
        assertEquals(Screen.SettingsPage("backup"), Nav.top)
        assertEquals("Restore from file", SettingFocus.title)
    }

    /** The setting has to be on screen, not just on the page, and the glow has to end. */
    @Test fun resultScrollsIntoView() {
        rule.mainClock.autoAdvance = false
        SettingFocus.title = "Reset animations"
        rule.setContent { HubTheme { SettingsPage("motion") } }
        settle(3500)
        rule.onNodeWithTag("setting:Reset animations").assertIsDisplayed()
        assertNull(SettingFocus.title)
    }

    @Test fun flippingASwitchFromSearch() {
        rule.mainClock.autoAdvance = false
        rule.setContent { HubTheme { SettingsHome() } }; settle()
        SettingsSearch.query = "tab names"; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); settle(300)
        val was = Hub.settings.value.navLabels
        rule.onNodeWithContentDescription("Tab names").performClick(); settle(200)
        assertEquals(!was, Hub.settings.value.navLabels)
    }

    /** Give one part its own feel, then hand it back, the way you'd do it by hand. */
    @Test fun aPartsOwnFeelByHand() {
        rule.mainClock.autoAdvance = false
        rule.setContent { HubTheme { SettingsPage("motion:lists") } }; settle(300)
        rule.onNodeWithText("Same as everything").performClick(); settle(300)
        rule.onNodeWithText("Playful").performClick(); settle(300)
        assertEquals("playful", Motion.feel(Motion.Cat.LISTS).style)
        assertEquals("ios", Motion.feel(Motion.Cat.ALL).style)
        rule.onNodeWithText("Same as everything").performClick(); settle(300)
        assertTrue(!Motion.isOwn(Motion.Cat.LISTS))
    }

    /** Back from a page inside Animations: you should be where you tapped, not at the top. */
    @Test fun goingBackKeepsYourPlace() {
        SettingsPlace.startOver()
        rule.mainClock.autoAdvance = false
        val page = mutableStateOf("motion")
        rule.setContent { HubTheme { androidx.compose.runtime.key(page.value) { SettingsPage(page.value) } } }; settle(300)
        fun show(p: String) { page.value = p; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); settle(300) }
        rule.runOnIdle { kotlinx.coroutines.runBlocking { SettingsPlace.of("motion").scroll { scrollBy(900f) } } }; settle(100)
        val was = SettingsPlace.of("motion").value
        assertTrue(was > 300)
        show("motion:menus"); show("motion")
        assertEquals(was, SettingsPlace.of("motion").value)
        Nav.go(Screen.SettingsPage("motion"))
        assertEquals("opening it again starts at the top", 0, SettingsPlace.of("motion").value)
    }
}
