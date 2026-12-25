package com.yatesv.contacthub.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Height of the last keyboard you used (px), so the tray matches it and swapping between them doesn't move the chat. */
private var lastKeyboard by mutableStateOf(0)

class TrayItem(val label: String, val icon: ImageVector, val color: Color, val onClick: () -> Unit)

/** The panel behind the chat's + button. It sits where the keyboard goes. */
@Stable
class TrayState internal constructor(private val scope: CoroutineScope) {
    var open by mutableStateOf(false); private set
    /** 0 = closed, 1 = fully up */
    internal val shown = Animatable(0f)
    internal val visible by derivedStateOf { open || shown.value > 0f }
    internal var height = 1f
    internal var keyboard: () -> Int = { 0 }

    /** [overKeyboard]: the keyboard is up and about to slide away, so the tray waits fully open behind it. */
    fun open(overKeyboard: Boolean) {
        open = true
        scope.launch { if (overKeyboard) shown.snapTo(1f) else shown.animateTo(1f, Motion.spec(Motion.Cat.MENUS)) }
    }

    fun close() {
        if (!open && shown.targetValue == 0f) return
        open = false
        scope.launch { shown.animateTo(0f, Motion.spec(Motion.Cat.MENUS)) }
    }

    /** You tapped the text box: hold still until the keyboard has covered the tray, then go. */
    fun keyboardComing() {
        if (!open) return
        open = false
        scope.launch {
            withTimeoutOrNull(600) { snapshotFlow { keyboard() }.first { it >= height * 0.95f } }
            if (!open) shown.animateTo(0f, tween(120))
        }
    }

    internal fun drag(dy: Float) { scope.launch { shown.snapTo((shown.value - dy / height).coerceIn(0f, 1f)) } }
    internal fun release(velocity: Float) {
        if (shown.value < 0.75f || velocity > 900f) close() else scope.launch { shown.animateTo(1f, Motion.spec(Motion.Cat.MENUS)) }
    }
}

@Composable
fun rememberTrayState(): TrayState { val scope = rememberCoroutineScope(); return remember { TrayState(scope) } }

/** The + next to the text box; turns into an × while the tray is open. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrayButton(tray: TrayState, onOpen: () -> Unit = {}) {
    val view = LocalView.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val turn by animateFloatAsState(if (tray.open) 45f else 0f, Motion.popSpec(Motion.Cat.MENUS), label = "plus")
    IconButton({
        Haptics.tap(view)
        if (tray.open) tray.close()
        else { onOpen(); tray.open(overKeyboard = ime.getBottom(density) > 0); focus.clearFocus(); keyboard?.hide() }
    }, Modifier.padding(bottom = 2.dp).size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Icon(Icons.Default.Add, if (tray.open) "Close" else "Photos and more", Modifier.graphicsLayer { rotationZ = turn }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Goes under the text box in place of its navigation-bar padding. Takes whatever height the tray
 * needs on top of the keyboard, so while one replaces the other the text box stays still.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatTray(tray: TrayState, items: List<TrayItem>) {
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val imeTarget = WindowInsets.imeAnimationTarget
    val nav = WindowInsets.navigationBars
    val columns = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600) 8 else 4
    // Only while the tray is away: changing height halfway through a swap would nudge the text box
    LaunchedEffect(density) {
        snapshotFlow { if (tray.visible) 0 else imeTarget.getBottom(density) }.collect { if (it > nav.getBottom(density)) lastKeyboard = it }
    }
    // As tall as the keyboard, so the text box stays put. Only big text in three rows needs more than a low keyboard's room
    val rows = (items.size + columns - 1) / columns; val icon = if (rows > 2) 46.dp else 58.dp
    val low = with(density) { maxOf(250.dp.toPx(), 16.dp.toPx() + rows * (icon + 12.dp).toPx() + rows * 16.sp.toPx()) } + nav.getBottom(density)
    val high = with(density) { 380.dp.toPx() }
    // Sideways or in split screen: leave room for the chat
    val most = with(density) { (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.55f).dp.toPx() }
    val full = minOf(most, if (lastKeyboard > 0) lastKeyboard.toFloat().coerceIn(low, maxOf(low, high)) else low + with(density) { 20.dp.toPx() })
    tray.height = full
    tray.keyboard = { ime.getBottom(density) }
    BackHandler(tray.open) { tray.close() }

    Box(Modifier.fillMaxWidth().clipToBounds().layout { m, c ->
        val h = (maxOf(nav.getBottom(this).toFloat(), full * tray.shown.value) - ime.getBottom(this)).coerceAtLeast(0f).toInt()
        val p = m.measure(c.copy(minHeight = full.toInt(), maxHeight = full.toInt()))
        layout(p.width, h) { p.place(0, 0) }
    }) {
        if (tray.visible) Column(Modifier.fillMaxSize()
            .draggable(rememberDraggableState { tray.drag(it) }, Orientation.Vertical, onDragStopped = { v -> tray.release(v) })
            .navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 8.dp, bottom = 4.dp).size(36.dp, 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant))
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp), verticalArrangement = Arrangement.SpaceEvenly) {
                items.chunked(columns).forEachIndexed { row, list ->
                    Row(Modifier.fillMaxWidth()) {
                        list.forEachIndexed { col, item -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { TrayTile(item, row * columns + col, icon) } }
                        repeat(columns - list.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrayTile(item: TrayItem, index: Int, size: androidx.compose.ui.unit.Dp) {
    val view = LocalView.current
    val src = remember { MutableInteractionSource() }
    val pop = remember { Animatable(if (Motion.on(Motion.Cat.MENUS)) 0f else 1f) }
    LaunchedEffect(Unit) { if (pop.value < 1f) { delay(Motion.ms(index * 22, Motion.Cat.MENUS).toLong()); pop.animateTo(1f, Motion.popSpec(Motion.Cat.MENUS)) } }
    Column(
        Modifier.graphicsLayer { val v = pop.value; scaleX = 0.6f + 0.4f * v; scaleY = 0.6f + 0.4f * v; alpha = v.coerceIn(0f, 1f) }
            .pressScale(src, 0.92f).clip(RoundedCornerShape(18.dp)).clickable(src, null) { Haptics.tap(view); item.onClick() }.padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(size).clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(listOf(lerp(item.color, Color.White, 0.16f), item.color))),
            contentAlignment = Alignment.Center) { Icon(item.icon, null, Modifier.size(size * 0.48f), tint = Color.White) }
        Text(item.label, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
