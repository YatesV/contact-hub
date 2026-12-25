package com.yatesv.contacthub.phone

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yatesv.contacthub.ui.Haptics
import com.yatesv.contacthub.ui.Motion
import com.yatesv.contacthub.ui.pressScaleModifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val Red = Color(0xFFE5484D)
internal val Green = Color(0xFF30A46C)

/** Size of the call button, and how far above its resting place it waits while the phone rings. */
internal val CallButtonSize = 78.dp
internal val RingLift = 144.dp
private val Reach = 104.dp

/** How far the ringing button has been dragged: -1 is all the way up (answer), 1 is all the way down (decline). */
@Stable
internal class AnswerSwipe(private val scope: CoroutineScope) {
    var pos by mutableFloatStateOf(0f); private set
    /** Already answered or declined: ignore the finger while the call changes over */
    var done by mutableStateOf(false); private set
    private var job: Job? = null

    fun drag(by: Float) { if (!done) { job?.cancel(); pos = (pos + by).coerceIn(-1f, 1f) } }

    fun release(velocityDp: Float, onAnswer: () -> Unit, onDecline: () -> Unit) {
        if (done) return
        val r = result(pos, velocityDp)
        if (r == 0) { settle(0f); return }
        done = true
        settle(r.toFloat())
        if (r < 0) onAnswer() else onDecline()
        // The phone didn't take it (rare): hand the button back instead of leaving it stuck
        scope.launch { delay(2_500); if (done) reset() }
    }

    /** A tap does nothing by itself, so show what does. */
    fun hint() {
        if (done) return
        job?.cancel()
        job = scope.launch {
            animate(pos, -0.28f, animationSpec = tween(140)) { v, _ -> pos = v }
            animate(pos, 0f, animationSpec = Motion.popSpec(Motion.Cat.CALLS)) { v, _ -> pos = v }
        }
    }

    fun reset() { done = false; settle(0f) }

    private fun settle(to: Float) {
        job?.cancel()
        job = scope.launch { animate(pos, to, animationSpec = Motion.spec(Motion.Cat.CALLS)) { v, _ -> pos = v } }
    }

    companion object {
        const val ARM = 0.6f
        /** -1 answer, 1 decline, 0 neither. A quick flick counts early; flicking back cancels. */
        fun result(pos: Float, velocityDp: Float): Int = when {
            pos <= -ARM && velocityDp < 500f -> -1
            pos >= ARM && velocityDp > -500f -> 1
            pos < -0.2f && velocityDp < -600f -> -1
            pos > 0.2f && velocityDp > 600f -> 1
            else -> 0
        }
    }
}

@Composable
internal fun rememberAnswerSwipe(): AnswerSwipe { val scope = rememberCoroutineScope(); return remember { AnswerSwipe(scope) } }

/**
 * One button for the whole call. Ringing: green, drag up to answer or down to decline (so a pocket
 * can't answer by tapping). On the call: it glides down, turns red and its handset tips over into End.
 */
@Composable
internal fun CallButton(ringing: Boolean, ended: Boolean, swipe: AnswerSwipe, onAnswer: () -> Unit, onDecline: () -> Unit, onEnd: () -> Unit, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val density = LocalDensity.current
    val reach = with(density) { Reach.toPx() }
    val lift by animateDpAsState(if (ringing) RingLift else 0.dp, Motion.spec(Motion.Cat.CALLS), label = "lift")
    val end by animateFloatAsState(if (ringing) 0f else 1f, Motion.spec(Motion.Cat.CALLS), label = "end")
    val gone by animateFloatAsState(if (ended) 0f else 1f, Motion.spec(Motion.Cat.CALLS), label = "gone")
    // Breathes up and down until you touch it
    val bob by if (ringing && Motion.on(Motion.Cat.CALLS)) rememberInfiniteTransition(label = "bob")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "bob") else remember { mutableStateOf(0f) }
    LaunchedEffect(ringing) { if (!ringing) swipe.reset() }
    val armed = if (!ringing) 0 else if (swipe.pos <= -AnswerSwipe.ARM) -1 else if (swipe.pos >= AnswerSwipe.ARM) 1 else 0
    LaunchedEffect(armed) { if (armed != 0) Haptics.tap(view) }
    fun answer() { Haptics.confirm(view); onAnswer() }
    fun decline() { Haptics.reject(view); onDecline() }

    val red = maxOf(end, swipe.pos.coerceIn(0f, 1f))
    // Flips from green to red around the middle instead of lingering on brown
    val color = ((red - 0.35f) / 0.25f).coerceIn(0f, 1f)
    val src = remember { MutableInteractionSource() }
    Box(
        modifier
            .offset {
                val idle = if (ringing && !swipe.done) (1f - kotlin.math.abs(swipe.pos) * 4f).coerceIn(0f, 1f) * bob * 8.dp.toPx() else 0f
                IntOffset(0, (-lift.toPx() + swipe.pos * reach - idle).toInt())
            }
            .graphicsLayer { scaleX = gone; scaleY = gone; alpha = gone }
            .draggable(rememberDraggableState { swipe.drag(it / reach) }, Orientation.Vertical, enabled = ringing && !swipe.done,
                onDragStopped = { v -> swipe.release(v / density.density, ::answer, ::decline) })
            .semantics {
                contentDescription = if (ringing) "Swipe up to answer, down to decline" else "End call"
                if (ringing) customActions = listOf(CustomAccessibilityAction("Answer") { answer(); true }, CustomAccessibilityAction("Decline") { decline(); true })
            }
            .size(CallButtonSize).then(pressScaleModifier(src)).clip(CircleShape).background(lerp(Green, Red, color))
            .clickable(src, ripple(), enabled = !ended) { if (ringing) swipe.hint() else { Haptics.confirm(view); onEnd() } },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Default.Call, null, Modifier.size(34.dp).graphicsLayer { rotationZ = 135f * red }, tint = Color.White) }
}

/** Little arrows flowing the way to swipe, with what it does. Lights up as you drag that way, fades if you go the other. */
@Composable
internal fun SwipeHint(label: String, up: Boolean, swipe: AnswerSwipe, modifier: Modifier = Modifier) {
    val toward = if (up) -swipe.pos else swipe.pos
    val flow by if (Motion.on(Motion.Cat.CALLS)) rememberInfiniteTransition(label = "flow")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "flow") else remember { mutableStateOf(0.5f) }
    val text = @Composable {
        Text(label, color = Color.White, fontSize = 14.sp, fontWeight = if (toward >= AnswerSwipe.ARM) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
    val arrows = @Composable {
        Box(Modifier.size(28.dp, 26.dp), contentAlignment = Alignment.Center) {
            repeat(2) { i ->
                // The arrow nearest the button lights first
                val order = if (up) 1 - i else i
                val glow = (1f - kotlin.math.abs(flow * 1.6f - 0.3f - order * 0.45f) * 1.6f).coerceIn(0.25f, 1f)
                Icon(if (up) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null,
                    Modifier.size(26.dp).graphicsLayer { translationY = (i - 0.5f) * 10.dp.toPx(); alpha = glow }, tint = if (up) Green else Red)
            }
        }
    }
    // Moves along ahead of the button, so your thumb never covers it
    Column(modifier.graphicsLayer { alpha = (0.85f + toward).coerceIn(0f, 1f); translationY = swipe.pos * Reach.toPx() * if (toward > 0f) 0.9f else 0f }, horizontalAlignment = Alignment.CenterHorizontally) {
        if (up) { text(); arrows() } else { arrows(); text() }
    }
}
