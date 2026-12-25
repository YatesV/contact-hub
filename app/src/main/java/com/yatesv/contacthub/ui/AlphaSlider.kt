package com.yatesv.contacthub.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Splits a name-sorted list into letters for the sticky headers and the A-Z strip. */
object AlphaIndex {
    /** "Élodie" files under E; numbers, symbols and other alphabets go under #. */
    fun letter(name: String): Char {
        val c = java.text.Normalizer.normalize(name.trim().take(1), java.text.Normalizer.Form.NFD).firstOrNull()?.uppercaseChar() ?: '#'
        return if (c in 'A'..'Z') c else '#'
    }

    /** A to Z, then #. Order inside a letter stays as it was. */
    fun <T> sections(list: List<T>, name: (T) -> String): List<Pair<Char, List<T>>> =
        list.groupBy { letter(name(it)) }.toList().sortedBy { (c, _) -> if (c == '#') '\uFFFF' else c }

    /** Where each letter's header sits in the scrolling list, with [above] rows before the first one. */
    fun <T> starts(sections: List<Pair<Char, List<T>>>, above: Int): List<Int> {
        var at = above
        return sections.map { (_, people) -> at.also { at += people.size + 1 } }
    }
}

/** The strip of letters on the right: tap or drag to jump. Each letter ticks, and a big one shows next to your finger. */
@Composable
fun AlphaSlider(letters: List<Char>, modifier: Modifier = Modifier, onLetter: (Int) -> Unit) {
    val view = LocalView.current
    val density = LocalDensity.current
    val pick by rememberUpdatedState(onLetter)
    val count by rememberUpdatedState(letters.size)
    var at by remember { mutableIntStateOf(0) }
    var touching by remember { mutableStateOf(false) }
    var height by remember { mutableIntStateOf(1) }
    val bubble by animateFloatAsState(if (touching) 1f else 0f, Motion.popSpec(Motion.Cat.BUTTONS), label = "letter")
    // Short screens: shrink the letters instead of cutting the alphabet off
    val rowDp = with(density) { (height / letters.size.coerceAtLeast(1)).toDp() }
    val font = minOf(11f, rowDp.value * 0.78f / density.fontScale).coerceAtLeast(5f)
    Box(modifier.fillMaxHeight().width(30.dp)
        // Screen readers move by heading or use search instead
        .clearAndSetSemantics { }
        .onSizeChanged { height = it.height.coerceAtLeast(1) }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                fun go(y: Float, first: Boolean) {
                    if (count == 0) return
                    val i = (y / size.height * count).toInt().coerceIn(0, count - 1)
                    if (first || i != at) { at = i; Haptics.tap(view); pick(i) }
                }
                touching = true
                try {
                    go(down.position.y, true)
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        c.consume()
                        if (!c.pressed) break
                        go(c.position.y, false)
                    }
                } finally { touching = false }
            }
        }) {
        Column(Modifier.fillMaxHeight().align(Alignment.CenterEnd).width(26.dp), verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) {
            letters.forEachIndexed { i, c ->
                Text(c.toString(), fontSize = font.sp, lineHeight = font.sp, fontWeight = if (touching && i == at) FontWeight.Black else FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary)
            }
        }
        if (bubble > 0.01f) {
            val y = ((at + 0.5f) / letters.size.coerceAtLeast(1) * height).toInt() - with(density) { 28.dp.roundToPx() }
            Box(Modifier.offset { IntOffset(-64.dp.roundToPx(), y) }.wrapContentSize(Alignment.TopStart, unbounded = true).size(56.dp)
                .graphicsLayer { scaleX = bubble; scaleY = bubble; alpha = bubble.coerceIn(0f, 1f); transformOrigin = TransformOrigin(1f, 0.5f) }
                .clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                Text(letters.getOrNull(at)?.toString().orEmpty(), color = MaterialTheme.colorScheme.onPrimary, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
