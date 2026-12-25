package com.yatesv.contacthub.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.yatesv.contacthub.data.Settings

/** Ways one page can turn into the next. */
val pageStyles = listOf("fold" to "Fold (3D)", "slide" to "iOS slide", "cards" to "Cards", "lift" to "Lift", "up" to "Slide up", "zoom" to "Zoom", "fade" to "Fade", "none" to "None")

/** Ways the bottom tabs can switch. */
val tabStyles = listOf("glide" to "Glide", "push" to "Push", "fade" to "Fade")

/** Ways a new message can arrive. */
val bubbleStyles = listOf("rise" to "Rise", "pop" to "Pop", "slide" to "Slide in", "fade" to "Fade")

/**
 * The change from one page to the next. [swipe] = a back swipe is moving it: everything has to be linear
 * then, so the page stays exactly under your finger. Works with [pageLayer], which adds the dimming,
 * rounded corners and shadow.
 */
fun pageTransition(s: Settings, forward: Boolean, swipe: Boolean): ContentTransform {
    if (!Motion.enabled(s)) return fadeIn(snap()) togetherWith fadeOut(snap())
    // Fold: the fade here gives the timing + see-through; the 3D tilt + blur is added per-screen by Modifier.foldScreen
    if (s.transition == "fold") {
        val f = tween<Float>(FOLD_DURATION_MS, easing = if (swipe) LinearEasing else FastOutSlowInEasing)
        return (fadeIn(f) togetherWith fadeOut(f)).apply { targetContentZIndex = if (forward) 1f else 0f }
    }
    if (!Motion.on(Motion.Cat.PAGES, s)) return fadeIn(snap()) togetherWith fadeOut(snap())
    val move = pageSpec<androidx.compose.ui.unit.IntOffset>(s, swipe)
    val num = pageSpec<Float>(s, swipe)
    // The page on top does the moving; the one underneath stays put behind it, so nothing shows through mid-way.
    // (A page with no exit of its own is kept until the animation in [pageLayer] is done.)
    return when (s.transition) {
        "fade" -> if (forward) fadeIn(num) togetherWith ExitTransition.None
            else EnterTransition.None togetherWith fadeOut(num)
        "zoom" -> if (forward) (scaleIn(num, 0.86f) + fadeIn(num)) togetherWith scaleOut(num, 1.06f)
            else scaleIn(num, 1.06f) togetherWith (scaleOut(num, 0.86f) + fadeOut(num))
        "lift" -> if (forward) (slideInVertically(move) { it / 9 } + scaleIn(num, 0.93f) + fadeIn(num)) togetherWith scaleOut(num, 0.96f)
            else scaleIn(num, 0.96f) togetherWith (slideOutVertically(move) { it / 9 } + scaleOut(num, 0.93f) + fadeOut(num))
        "up" -> if (forward) slideInVertically(move) { it } togetherWith scaleOut(num, 0.93f)
            else scaleIn(num, 0.93f) togetherWith slideOutVertically(move) { it }
        "cards" -> if (forward) slideInHorizontally(move) { it } togetherWith scaleOut(num, 0.9f)
            else scaleIn(num, 0.9f) togetherWith slideOutHorizontally(move) { it }
        // iOS push: the new page slides in from the right, the old one drifts a bit to the left under it
        else -> if (forward) slideInHorizontally(move) { it } togetherWith slideOutHorizontally(move) { -it / 3 }
            else slideInHorizontally(move) { -it / 3 } togetherWith slideOutHorizontally(move) { it }
    }.apply { targetContentZIndex = if (forward) 1f else 0f }
}

private inline fun <reified T> pageSpec(s: Settings, swipe: Boolean): FiniteAnimationSpec<T> =
    if (swipe) tween(BACK_SWIPE_MS, easing = LinearEasing) else Motion.spec(Motion.Cat.PAGES, s)

private class PageLook(val dim: Float, val corner: Float, val shadow: Float)

/** How dark the page underneath gets, how round the moving page's corners are, and its shadow. */
private fun lookOf(style: String) = when (style) {
    "slide" -> PageLook(0.16f, 0f, 14f)
    "cards" -> PageLook(0.34f, 30f, 22f)
    "up" -> PageLook(0.34f, 30f, 22f)
    "lift" -> PageLook(0.26f, 26f, 18f)
    "zoom" -> PageLook(0.22f, 0f, 0f)
    else -> null
}

/** The part of a page change that slides and fades can't do. Only touches the drawing, so pages aren't rebuilt while they move. */
@Composable
fun Modifier.pageLayer(scope: AnimatedVisibilityScope, s: Settings, forward: Boolean, swipe: Boolean = false): Modifier {
    if (!Motion.enabled(s)) return this
    if (s.transition == "fold") return foldScreen(scope, forward, s.foldIntensity)
    val look = if (Motion.on(Motion.Cat.PAGES, s)) lookOf(s.transition) else null
    // 1 = the page you're on, 0 = gone (or not here yet)
    val here = scope.transition.animateFloat({ pageSpec(s, swipe) }, label = "page") { if (it == EnterExitState.Visible) 1f else 0f }
    if (look == null) return this
    val entering = scope.transition.targetState == EnterExitState.Visible
    val onTop = entering == forward
    return if (onTop) graphicsLayer {
        val away = (1f - here.value).coerceIn(0f, 1f)
        if (away <= 0f) { clip = false; shadowElevation = 0f; shape = RectangleShape; return@graphicsLayer }
        // Fully round for most of the way, flattening out as the page lands
        val edge = (away * 5f).coerceAtMost(1f)
        shape = if (look.corner > 0f) RoundedCornerShape((look.corner * edge).dp) else RectangleShape
        clip = look.corner > 0f
        shadowElevation = look.shadow.dp.toPx() * edge
    } else graphicsLayer {
        val away = (1f - here.value).coerceIn(0f, 1f)
        val round = look.corner > 0f && s.transition != "lift" && away > 0f
        shape = if (round) RoundedCornerShape((look.corner * away).dp) else RectangleShape
        clip = round
    }.drawWithContent {
        drawContent()
        val away = (1f - here.value).coerceIn(0f, 1f)
        if (away > 0f) drawRect(Color.Black, alpha = look.dim * away)
    }
}

/** Switching tabs. [dir] = 1 when the new tab is to the right of the old one. */
fun tabTransition(s: Settings, dir: Int): ContentTransform {
    val c = Motion.Cat.TABS
    if (!Motion.on(c, s)) return fadeIn(snap()) togetherWith fadeOut(snap())
    return when (s.tabAnim) {
        "push" -> slideInHorizontally(Motion.spec(c, s)) { it * dir } togetherWith slideOutHorizontally(Motion.spec(c, s)) { -it * dir }
        "fade" -> fadeIn(Motion.spec(c, s)) togetherWith fadeOut(Motion.spec(c, s))
        // Slide a little toward the tab you picked, with a cross-fade
        else -> (slideInHorizontally(Motion.spec(c, s)) { it / 10 * dir } + fadeIn(Motion.spec(c, s)) + scaleIn(Motion.spec(c, s), 0.98f)) togetherWith
            (slideOutHorizontally(Motion.spec(c, s)) { -it / 10 * dir } + fadeOut(Motion.spec(c, s)))
    }
}

/** Where a new message is on its way in: [v] goes from 0 (not here) to 1 (in place). */
data class BubbleFrame(val alpha: Float, val x: Float, val y: Float, val scale: Float)

/** x and y are in dp. A message you send comes from your side, one you get from theirs. */
fun bubbleFrame(style: String, v: Float, outgoing: Boolean): BubbleFrame {
    val seen = v.coerceIn(0f, 1f)
    return when (style) {
        "pop" -> BubbleFrame((v * 2f).coerceIn(0f, 1f), 0f, 0f, (0.3f + 0.7f * v).coerceAtLeast(0f))
        "slide" -> BubbleFrame(seen, (1f - v) * if (outgoing) 90f else -90f, 0f, 1f)
        "fade" -> BubbleFrame(seen, 0f, 0f, 1f)
        else -> BubbleFrame(seen, 0f, (1f - v) * 48f, 0.85f + 0.15f * v)
    }
}
