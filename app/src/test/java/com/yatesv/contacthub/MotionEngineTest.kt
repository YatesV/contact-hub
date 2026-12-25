package com.yatesv.contacthub

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import com.yatesv.contacthub.data.Settings
import com.yatesv.contacthub.data.migrated
import com.yatesv.contacthub.ui.Motion
import com.yatesv.contacthub.ui.Motion.Cat
import com.yatesv.contacthub.ui.MotionSetup
import com.yatesv.contacthub.ui.bubbleFrame
import com.yatesv.contacthub.ui.bubbleStyles
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Styles, speeds and per-part settings for animations. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = HubApp::class)
class MotionEngineTest {
    private val base = Settings(motion = "ios", transition = "slide")

    @Test fun speedMakesEverythingFasterByThatMuch() {
        val fast = base.copy(motionSpeed = 2f)
        // Twice the speed = four times the stiffness, same bounce
        assertEquals(Motion.spring(Cat.LISTS, base)!!.stiffness * 4, Motion.spring(Cat.LISTS, fast)!!.stiffness, 0.1f)
        assertEquals(Motion.spring(Cat.LISTS, base)!!.damping, Motion.spring(Cat.LISTS, fast)!!.damping, 0f)
        assertEquals(130, Motion.ms(260, Cat.MENUS, fast))
    }

    @Test fun aPartWithItsOwnFeelLeavesTheRestAlone() {
        val s = Motion.with(base, Cat.LISTS, Motion.feel(Cat.ALL, base).copy(style = "playful", speed = 1.5f))
        assertTrue(Motion.isOwn(Cat.LISTS, s)); assertFalse(Motion.isOwn(Cat.TABS, s))
        assertEquals("playful", Motion.feel(Cat.LISTS, s).style)
        assertEquals(1.5f, Motion.feel(Cat.LISTS, s).speed, 0.001f)
        assertEquals("ios", Motion.feel(Cat.TABS, s).style)
        // Changing everything doesn't touch it, and "Same as everything" hands it back
        val t = s.copy(motion = "smooth")
        assertEquals("playful", Motion.feel(Cat.LISTS, t).style)
        assertEquals("smooth", Motion.feel(Cat.LISTS, Motion.with(t, Cat.LISTS, null)).style)
    }

    @Test fun offMeansOff() {
        Cat.entries.forEach { assertNull(Motion.spring(it, base.copy(motion = "off"))); assertEquals(0, Motion.ms(300, it, base.copy(motion = "off"))) }
        val s = Motion.with(base, Cat.MENUS, Motion.feel(Cat.ALL, base).copy(style = "off"))
        assertFalse(Motion.on(Cat.MENUS, s)); assertTrue(Motion.on(Cat.LISTS, s))
    }

    @Test fun pagesOnlyWobbleIfYouPickThat() {
        val s = base.copy(motion = "playful")
        assertTrue(Motion.spring(Cat.PAGES, s)!!.damping >= 0.9f)
        assertTrue(Motion.spring(Cat.LISTS, s)!!.damping < 0.5f)
        val own = Motion.with(s, Cat.PAGES, Motion.feel(Cat.ALL, s))
        assertTrue(Motion.spring(Cat.PAGES, own)!!.damping < 0.5f)
    }

    /** The old springs stopped 1% short and jumped the rest: about 10 pixels on a page sliding across the screen. */
    @Test fun nothingJumpsAtTheEnd() {
        val screen = 1080f
        Motion.presets.keys.forEach { style ->
            val a = TargetBasedAnimation(Motion.spec<Float>(Cat.LISTS, base.copy(motion = style)), Float.VectorConverter, 0f, 1f)
            val frame = 1_000_000_000L / 120
            val before = a.getValueFromNanos(a.durationNanos - frame)
            assertTrue("$style jumps ${(1f - before) * screen} px on its last frame", kotlin.math.abs(1f - before) * screen < 1.5f)
            assertTrue("$style takes ${a.durationNanos / 1_000_000} ms", a.durationNanos < 2_000_000_000L)
        }
    }

    @Test fun oldPerPartCurvesCarryOver() {
        val overrides = """{"menus":{"p":"0.500,0.900","d":300}}"""
        val old = Settings(designVersion = 3, motion = "curve", curveOverrides = overrides, foldIntensity = 0.4f)
        val s = old.migrated()
        assertEquals("curve", Motion.feel(Cat.MENUS, s).style)
        assertEquals("0.500,0.900", Motion.feel(Cat.MENUS, s).points)
        assertEquals(300, Motion.feel(Cat.MENUS, s).ms)
        assertFalse(Motion.isOwn(Cat.BUBBLES, s))
        assertEquals(0.4f, s.menuBlur, 0f)
        assertEquals(s, s.migrated())   // only once
        // They never did anything unless "My curve" was on, so they must not start now
        assertFalse(Motion.isOwn(Cat.MENUS, old.copy(motion = "ios").migrated()))
        // A backup from an older build has none of the new settings in it
        val restored = Settings.fromJson(JSONObject("""{"motion":"bouncy","designVersion":3,"foldIntensity":0.5}""")).migrated()
        assertEquals(1f, restored.motionSpeed, 0f); assertEquals("bouncy", restored.motionLast); assertEquals(0.5f, restored.menuBlur, 0.001f)
    }

    @Test fun settingsSurviveSaving() {
        val s = Motion.with(base.copy(motionSpeed = 1.35f, tabAnim = "push", bubbleAnim = "pop", menuBlur = 0.3f, pressDepth = 2f, highRefresh = false, motionLast = "fluid"), Cat.CALLS,
            Motion.Feel("custom", 0.8f, 0.5f, 380f, "0.5,0.5", 400))
        assertEquals(s, Settings.fromJson(JSONObject(s.toJson().toString())))
    }

    @Test fun setupsSaveApplyAndReset() {
        val jelly = Motion.with(base.copy(motion = "playful", transition = "cards", motionSpeed = 1.2f, pressDepth = 2f, accent = 5), Cat.TABS, Motion.feel(Cat.ALL, base))
        val saved = MotionSetup.save(jelly, "Jelly")
        assertTrue(MotionSetup.matches(saved, MotionSetup.list(saved).single()))
        val reset = MotionSetup.reset(saved)
        assertEquals("fold", reset.transition); assertEquals("ios", reset.motion); assertEquals("{}", reset.motionParts)
        assertEquals("other settings stay", 5, reset.accent)
        assertEquals("saved setups stay", 1, MotionSetup.list(reset).size)
        assertFalse(MotionSetup.matches(reset, MotionSetup.list(reset).single()))
        val back = MotionSetup.apply(Settings.fromJson(JSONObject(reset.toJson().toString())), MotionSetup.list(reset).single())
        assertEquals("cards", back.transition); assertEquals("playful", back.motion); assertTrue(Motion.isOwn(Cat.TABS, back)); assertEquals(2f, back.pressDepth, 0f)
        assertEquals("same name replaces", 1, MotionSetup.list(MotionSetup.save(back, "Jelly")).size)
        assertTrue(MotionSetup.list(MotionSetup.delete(back, "Jelly")).isEmpty())
    }

    @Test fun bubblesAlwaysEndUpInPlace() = bubbleStyles.forEach { (style, _) ->
        for (mine in listOf(true, false)) {
            val end = bubbleFrame(style, 1f, mine)
            assertEquals(1f, end.alpha, 0f); assertEquals(0f, end.x, 0f); assertEquals(0f, end.y, 0f); assertEquals(1f, end.scale, 0.0001f)
            // Bouncy styles go past the end; see-through and size have to stay sensible
            listOf(-0.1f, 0f, 0.5f, 1.4f).forEach { v -> bubbleFrame(style, v, mine).let { assertTrue(it.alpha in 0f..1f); assertTrue(it.scale >= 0f) } }
        }
    }
}
