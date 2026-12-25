package com.yatesv.contacthub.ui

import android.os.Build
import android.os.CancellationSignal
import android.view.WindowInsets
import android.view.WindowInsetsAnimationControlListener
import android.view.WindowInsetsAnimationController
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import com.yatesv.contacthub.Hub

/**
 * iMessage-style keyboard: drag a finger down through the chat and, once it reaches the top of the
 * keyboard, the keyboard follows it down. Let go and it either closes or springs back open,
 * depending on how far down it got and which way you were moving. Drag back up to bring it back.
 *
 * Works on Android 11+ (it needs control of the keyboard animation); on older phones it does nothing.
 * Turned off by Settings → Animations → "Drag keyboard closed".
 */
@Composable
fun Modifier.dragKeyboardClosed(): Modifier {
    if (Build.VERSION.SDK_INT < 30 || !Hub.settings.value.keyboardDrag) return this
    val view = LocalView.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val origin = remember { floatArrayOf(0f) }
    return this
        .onGloballyPositioned { origin[0] = it.positionInWindow().y }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val insets = view.rootWindowInsets ?: return@awaitEachGesture
                if (!insets.isVisible(WindowInsets.Type.ime())) return@awaitEachGesture
                val windowH = view.rootView.height.toFloat()
                val drag = KeyboardDrag(view) { focus.clearFocus() }
                var lastY = origin[0] + down.position.y
                var lastT = down.uptimeMillis
                var velocity = 0f
                try {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        val y = origin[0] + ch.position.y
                        val dt = (ch.uptimeMillis - lastT).coerceAtLeast(1)
                        velocity = 0.7f * velocity + 0.3f * ((y - lastY) / dt)   // px/ms, + = moving down
                        lastY = y; lastT = ch.uptimeMillis
                        val shown = drag.shownHeight.takeIf { it > 0 } ?: insets.getInsets(WindowInsets.Type.ime()).bottom
                        val keyboardTop = windowH - shown
                        if (!drag.started && y > keyboardTop && velocity > 0f) drag.start()
                        if (drag.started) {
                            // Keyboard top sits under the finger, never above fully open or below closed
                            drag.moveTo((windowH - y).coerceIn(0f, shown.toFloat()).toInt())
                            // The keyboard has the finger now: the list shouldn't scroll at the same time
                            if (drag.controlling) ch.consume()
                        }
                    }
                } finally {
                    drag.finish(flingDown = velocity > 0.25f, flingUp = velocity < -0.25f)
                }
            }
        }
}

/** Holds the keyboard animation while a finger drags it. */
private class KeyboardDrag(private val view: android.view.View, private val onClosed: () -> Unit) {
    var started = false; private set
    private var controller: WindowInsetsAnimationController? = null
    private val cancel = CancellationSignal()
    private var pending: Int? = null
    private var wantFinish: Boolean? = null
    val controlling get() = controller != null
    val shownHeight get() = if (Build.VERSION.SDK_INT >= 30) controller?.shownStateInsets?.bottom ?: 0 else 0

    fun start() {
        if (Build.VERSION.SDK_INT < 30 || started) return
        started = true
        runCatching {
            view.windowInsetsController?.controlWindowInsetsAnimation(WindowInsets.Type.ime(), -1, null, cancel,
                object : WindowInsetsAnimationControlListener {
                    override fun onReady(c: WindowInsetsAnimationController, types: Int) {
                        controller = c
                        pending?.let { moveTo(it) }
                        wantFinish?.let { end(it) }
                    }
                    override fun onFinished(c: WindowInsetsAnimationController) { controller = null }
                    override fun onCancelled(c: WindowInsetsAnimationController?) { controller = null }
                })
        }
    }

    fun moveTo(bottom: Int) {
        if (Build.VERSION.SDK_INT < 30) return
        val c = controller ?: run { pending = bottom; return }
        if (c.isFinished || c.isCancelled) return
        val b = bottom.coerceIn(c.hiddenStateInsets.bottom, c.shownStateInsets.bottom)
        c.setInsetsAndAlpha(android.graphics.Insets.of(0, 0, 0, b), 1f, 0f)
        pending = b
    }

    fun finish(flingDown: Boolean, flingUp: Boolean) {
        if (!started || Build.VERSION.SDK_INT < 30) return
        val c = controller
        val shown = c?.shownStateInsets?.bottom ?: 0
        val now = pending ?: shown
        val stayOpen = when { flingDown -> false; flingUp -> true; else -> now > shown / 2 }
        if (c == null) { wantFinish = stayOpen; return }
        end(stayOpen)
    }

    /** Glide the rest of the way (finish() alone would jump), then hand the keyboard back. */
    private fun end(stayOpen: Boolean) {
        if (Build.VERSION.SDK_INT < 30) return
        val c = controller ?: return
        if (c.isFinished || c.isCancelled) return
        val from = c.currentInsets.bottom
        val to = if (stayOpen) c.shownStateInsets.bottom else c.hiddenStateInsets.bottom
        if (!Motion.enabled() || from == to) { runCatching { c.finish(stayOpen) }; if (!stayOpen) onClosed(); return }
        android.animation.ValueAnimator.ofInt(from, to).apply {
            duration = (120 + 160L * kotlin.math.abs(to - from) / c.shownStateInsets.bottom.coerceAtLeast(1)).coerceAtMost(280)
            interpolator = android.view.animation.DecelerateInterpolator(1.6f)
            addUpdateListener { a ->
                if (!c.isFinished && !c.isCancelled) runCatching { c.setInsetsAndAlpha(android.graphics.Insets.of(0, 0, 0, a.animatedValue as Int), 1f, a.animatedFraction) }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    if (!c.isFinished && !c.isCancelled) runCatching { c.finish(stayOpen) }
                    if (!stayOpen) onClosed()
                }
            })
            start()
        }
    }
}
