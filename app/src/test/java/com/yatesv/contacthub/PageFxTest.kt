package com.yatesv.contacthub

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import com.yatesv.contacthub.data.Settings
import com.yatesv.contacthub.ui.HubTheme
import com.yatesv.contacthub.ui.pageLayer
import com.yatesv.contacthub.ui.pageStyles
import com.yatesv.contacthub.ui.pageTransition
import com.yatesv.contacthub.ui.recedeBehind
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Smoothness: while something moves, only the drawing may change. Rebuilding a page on every frame is what makes it stutter. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = HubApp::class)
class PageFxTest {
    @get:Rule val rule = createComposeRule()
    private fun frames(n: Int) = repeat(n) { rule.mainClock.advanceTimeByFrame() }

    @Test fun pagesAreNotRebuiltWhileTheyMove() {
        val style = mutableStateOf("cards"); val open = mutableStateOf(false)
        var built = 0; var showing = 0
        rule.mainClock.autoAdvance = false
        rule.setContent { HubTheme {
            val s = Settings(motion = "ios", transition = style.value)
            AnimatedContent(open.value, transitionSpec = { pageTransition(s, targetState, false) }, label = "t") { o ->
                androidx.compose.runtime.DisposableEffect(Unit) { showing++; onDispose { showing-- } }
                Box(Modifier.fillMaxSize().pageLayer(this, s, open.value)) { SideEffect { built++ }; if (o) Box(Modifier.fillMaxSize()) }
            }
        } }
        frames(5)
        // Fold is left exactly as it was, so it isn't held to this
        pageStyles.map { it.first }.filter { it != "fold" }.forEach { st ->
            rule.runOnUiThread { style.value = st; open.value = !open.value }; Snapshot.sendApplyNotifications()
            frames(4); built = 0
            frames(14)
            assertTrue("$st: rebuilt $built times in 14 frames", built <= 3)
            frames(120)
            assertTrue("$st: $showing pages still alive after it finished", showing == 1)
        }
    }

    @Test fun blurringTheChatBehindAMenuDoesNotRebuildIt() {
        val menu = mutableStateOf(false); var built = 0
        rule.mainClock.autoAdvance = false
        rule.setContent { HubTheme { Box(Modifier.fillMaxSize().recedeBehind(menu.value, 0.85f)) { SideEffect { built++ } } } }
        frames(5)
        rule.runOnUiThread { menu.value = true }; Snapshot.sendApplyNotifications()
        frames(3); built = 0
        frames(10)
        assertTrue("rebuilt $built times in 10 frames", built <= 1)
    }
}
