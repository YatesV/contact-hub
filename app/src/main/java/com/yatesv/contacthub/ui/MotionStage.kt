package com.yatesv.contacthub.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.yatesv.contacthub.data.Settings
import com.yatesv.contacthub.phone.CallButton
import com.yatesv.contacthub.phone.rememberAnswerSwipe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay

private val PhoneW = 104.dp
private val PhoneH = 184.dp
/** The mini phone is laid out as if it were this wide, then drawn small, so distances and corners keep their real proportions. */
private val RealW = 290.dp

fun speedText(v: Float) = "%.2f".format(java.util.Locale.US, v).trimEnd('0').trimEnd('.') + "×"

/** "Bouncy · 1.2×" */
fun feelText(cat: Motion.Cat, s: Settings): String {
    val f = Motion.feel(cat, s)
    val name = Motion.labels[f.style] ?: "iOS"
    return when (f.style) { "off" -> name; "curve" -> "$name · ${f.ms} ms"; else -> "$name · ${speedText(f.speed)}" }
}

/**
 * A little phone that plays the part of Orbit you're changing, with the app's real animation code, next
 * to a graph of the movement. Stays on screen while you scroll the settings under it.
 */
@Composable
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
fun MotionStage(cat: Motion.Cat, s: Settings) {
    val view = LocalView.current
    var replay by remember { mutableIntStateOf(0) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(24.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        val again = { replay++; Haptics.tap(view) }
        Box(Modifier.size(PhoneW, PhoneH).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.background)
            .border(2.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .clearAndSetSemantics { contentDescription = "Preview: ${cat.label}"; onClick("Replay") { again(); true } }) {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density * (PhoneW / RealW), 1f), LocalSharedScope provides null, LocalScreenScope provides null) {
                Box(Modifier.fillMaxSize()) { Scene(cat, s, replay) }
            }
            // Nothing in the little phone can be pressed; a tap anywhere plays it again
            Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { again() })
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f).height(PhoneH)) {
            val fold = cat == Motion.Cat.PAGES && s.transition == "fold"
            Text(cat.label, style = MaterialTheme.typography.titleMedium)
            Text(when { !Motion.enabled(s) -> "Animations are off"; cat == Motion.Cat.PAGES -> pageText(s); else -> feelText(cat, s) },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (fold) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                Text("Fold has its own timing, so it always plays the same.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else MotionGraph(cat, s, Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp))
            Row(Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClick = again).padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Refresh, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Replay", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** "Fold (3D)", or "Cards · iOS" for the styles that follow your feel. */
fun pageText(s: Settings): String {
    val name = pageStyles.firstOrNull { it.first == s.transition }?.second ?: "Fold (3D)"
    return if (s.transition == "fold" || s.transition == "none") name else "$name · ${Motion.labels[Motion.feel(Motion.Cat.PAGES, s).style]}"
}

/** Where the movement is over the first second. The dashed line is where it ends up; above it is bounce. */
@Composable
private fun MotionGraph(cat: Motion.Cat, s: Settings, modifier: Modifier) {
    val line = MaterialTheme.colorScheme.primary
    val goal = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val feel = Motion.feel(cat, s)
    val points = remember(cat, feel, s.motion, s.transition) { Motion.graph(cat, s, seconds = 1f) }
    Canvas(modifier.semantics { contentDescription = "Graph of the movement over one second" }) {
        val top = 1.5f
        fun y(v: Float) = size.height * (1f - v / top).coerceIn(0f, 1.02f)
        drawLine(goal, Offset(0f, y(1f)), Offset(size.width, y(1f)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
        val path = Path()
        points.forEachIndexed { i, v -> val x = size.width * i / points.lastIndex; if (i == 0) path.moveTo(x, y(v)) else path.lineTo(x, y(v)) }
        drawPath(path, line, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/**
 * Runs [play] over and over while the preview is showing, starting again whenever a setting changes.
 * With animations off it only plays when you ask.
 */
@Composable
private fun Loop(s: Settings, cat: Motion.Cat, replay: Int, play: suspend CoroutineScope.() -> Unit) {
    val feel = Motion.feel(cat, s); val moving = Motion.enabled(s)
    LaunchedEffect(cat, feel, moving, replay, s.transition, s.foldIntensity, s.tabAnim, s.bubbleAnim, s.menuStyle, s.menuBlur, s.pressDepth, s.animatedReactions) {
        delay(140)   // while a slider is still moving, wait for it to rest
        if (!moving) { if (replay > 0) play(); return@LaunchedEffect }
        while (true) play()
    }
}

@Composable
private fun Scene(cat: Motion.Cat, s: Settings, replay: Int) {
    when (cat) {
        Motion.Cat.ALL -> EverythingScene(s, replay)
        Motion.Cat.PAGES -> PagesScene(s, replay)
        Motion.Cat.TABS -> TabsScene(s, replay)
        Motion.Cat.BUBBLES -> BubblesScene(s, replay)
        Motion.Cat.REACTIONS -> ReactionsScene(s, replay)
        Motion.Cat.MENUS -> MenusScene(s, replay)
        Motion.Cat.LISTS -> ListsScene(s, replay)
        Motion.Cat.BUTTONS -> ButtonsScene(s, replay)
        Motion.Cat.PHOTOS -> PhotosScene(s, replay)
        Motion.Cat.CALLS -> CallsScene(s, replay)
    }
}

// ---------------- What's on the little phone ----------------

private data class Line(val id: Int, val text: String, val mine: Boolean)
private val talk = listOf(Line(0, "You around?", false), Line(1, "Yeah, what's up", true), Line(2, "Pizza at 7?", false))
private val people = listOf("Alex" to 0xFF3D7BFF, "Mom" to 0xFFEC407A, "Sam" to 0xFF00BFA5, "Work" to 0xFFFF9800, "Riley" to 0xFF8E24AA, "Dad" to 0xFF546E7A)

@Composable
private fun Face(color: Long, size: Dp = 40.dp) = Box(Modifier.size(size).clip(CircleShape).background(Color(color)))

@Composable
private fun Header(title: String, face: Boolean = false) =
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (face) { Face(people[0].second, 34.dp); Spacer(Modifier.width(12.dp)) }
        Text(title, style = MaterialTheme.typography.titleLarge)
    }

@Composable
private fun PersonRow(name: String, color: Long, modifier: Modifier = Modifier) =
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Face(color); Spacer(Modifier.width(14.dp))
        Column {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Box(Modifier.padding(top = 5.dp).size(120.dp, 8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)))
        }
    }

@Composable
private fun MiniList(title: String, from: Int = 0) = Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Header(title)
    repeat(people.size) { i -> people[(i + from) % people.size].let { PersonRow(it.first, it.second) } }
}

@Composable
private fun MiniBubble(m: Line, modifier: Modifier = Modifier) {
    val st = LocalChatStyle.current
    Text(m.text, modifier.clip(st.bubble(m.mine, true, true)).background(if (m.mine) st.sent else st.recv).padding(horizontal = 16.dp, vertical = 10.dp),
        color = if (m.mine) st.sentText else st.recvText, fontSize = 17.sp)
}

/** A chat. Messages past the first three arrive with the real arrival animation. [heart] puts a reaction on the last one. */
@Composable
private fun MiniChat(lines: List<Line> = talk, heart: Boolean = false) = Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Header("Alex", face = true)
    LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp), reverseLayout = true, userScrollEnabled = false,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
        items(lines.asReversed(), key = { it.id }) { m ->
            Box(Modifier.fillMaxWidth().animateItem(null, Motion.spec(Motion.Cat.BUBBLES), null), contentAlignment = if (m.mine) Alignment.CenterEnd else Alignment.CenterStart) {
                EnterAnim(isNew = m.id > 2, outgoing = m.mine, onShown = {}) {
                    Box {
                        MiniBubble(m)
                        if (heart && m.id == lines.last().id) Box(Modifier.align(Alignment.TopEnd).offset(14.dp, (-14).dp)) { PopIn("heart") { Text("❤️", fontSize = 26.sp) } }
                    }
                }
            }
        }
    }
    Box(Modifier.padding(14.dp).fillMaxWidth().height(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh))
}

// ---------------- One scene for each part ----------------

/** The real change from one page to another, on a small screen. */
@Composable
private fun PageFlip(open: Boolean, s: Settings, chat: @Composable () -> Unit) {
    AnimatedContent(open, Modifier.fillMaxSize(), label = "mini pages", transitionSpec = { pageTransition(s, forward = targetState, swipe = false) }) { o ->
        Box(Modifier.fillMaxSize().pageLayer(this, s, forward = open).background(MaterialTheme.colorScheme.background)) { if (o) chat() else MiniList("Messages") }
    }
}

@Composable
private fun PagesScene(s: Settings, replay: Int) {
    var open by remember { mutableStateOf(false) }
    Loop(s, Motion.Cat.PAGES, replay) { open = true; delay(1500); open = false; delay(1300) }
    PageFlip(open, s) { MiniChat() }
}

/** Opens a chat, gets a text, reacts to it, goes back. */
@Composable
private fun EverythingScene(s: Settings, replay: Int) {
    var open by remember { mutableStateOf(false) }
    var step by remember { mutableIntStateOf(0) }
    Loop(s, Motion.Cat.ALL, replay) {
        step = 0; open = true; delay(1000); step = 1; delay(900); step = 2; delay(1300)
        open = false; delay(1200)
    }
    PageFlip(open, s) { MiniChat(if (step >= 1) talk + Line(3, "I'm in 🍕", true) else talk, heart = step >= 2) }
}

@Composable
private fun TabsScene(s: Settings, replay: Int) {
    var tab by remember { mutableIntStateOf(0) }
    val names = listOf("Messages", "Contacts", "Phone", "Settings")
    val icons = listOf(Icons.AutoMirrored.Filled.Chat, Icons.Default.Contacts, Icons.Default.Phone, Icons.Default.Settings)
    Loop(s, Motion.Cat.TABS, replay) { for (t in listOf(1, 2, 0)) { tab = t; delay(1100) } }
    Column(Modifier.fillMaxSize()) {
        AnimatedContent(tab, Modifier.weight(1f).fillMaxWidth(), label = "mini tabs", transitionSpec = { tabTransition(s, if (targetState > initialState) 1 else -1) }) { t -> MiniList(names[t], from = t * 2) }
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            icons.forEachIndexed { i, icon ->
                val size = animateFloatAsState(if (i == tab) 1.25f else 1f, Motion.popSpec(Motion.Cat.TABS, s), label = "mini tab")
                Icon(icon, null, Modifier.size(28.dp).graphicsLayer { scaleX = size.value; scaleY = size.value },
                    tint = if (i == tab) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun BubblesScene(s: Settings, replay: Int) {
    var lines by remember { mutableStateOf(talk) }
    Loop(s, Motion.Cat.BUBBLES, replay) {
        lines = talk; delay(500)
        lines = lines + Line(3, "I'm in 🍕", true); delay(1000)
        lines = lines + Line(4, "Bring Sam!", false); delay(1500)
    }
    MiniChat(lines)
}

@Composable
private fun ReactionsScene(s: Settings, replay: Int) {
    var on by remember { mutableStateOf(false) }
    Loop(s, Motion.Cat.REACTIONS, replay) { on = false; delay(450); on = true; delay(1500) }
    MiniChat(heart = on)
}

@Composable
private fun MenusScene(s: Settings, replay: Int) {
    val menu = remember { Animatable(0f) }
    var up by remember { mutableStateOf(false) }
    val sheet = s.menuStyle == "sheet"
    Loop(s, Motion.Cat.MENUS, replay) {
        up = true; menu.animateTo(1f, Motion.popSpec(Motion.Cat.MENUS, s)); delay(1000)
        up = false; menu.animateTo(0f, androidx.compose.animation.core.tween(Motion.ms(150, Motion.Cat.MENUS, s))); delay(800)
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().recedeBehind(up && !sheet, s.menuBlur)) { MiniChat() }
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.28f * menu.value.coerceIn(0f, 1f)) })
        val rows = @Composable { listOf("Reply", "Copy", "Star", "Delete").forEach { Text(it, Modifier.padding(horizontal = 18.dp, vertical = 11.dp), fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurface) } }
        if (sheet) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().graphicsLayer { translationY = (1f - menu.value).coerceAtLeast(0f) * size.height }
            .clip(RoundedCornerShape(26.dp, 26.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(vertical = 16.dp)) { rows() }
        else Column(Modifier.align(Alignment.CenterStart).padding(start = 16.dp).graphicsLayer { val v = menu.value; alpha = (v * 3f).coerceIn(0f, 1f) }) {
            MiniBubble(talk[2], Modifier.graphicsLayer { val v = 1f + 0.06f * menu.value; scaleX = v; scaleY = v; transformOrigin = TransformOrigin(0f, 0.5f) })
            Column(Modifier.padding(top = 10.dp).width(170.dp).graphicsLayer { val v = menu.value.coerceAtLeast(0f); scaleX = v; scaleY = v; transformOrigin = TransformOrigin(0f, 0f) }
                .clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(vertical = 6.dp)) { rows() }
        }
    }
}

@Composable
private fun ListsScene(s: Settings, replay: Int) {
    var rows by remember { mutableStateOf(people.take(5)) }
    Loop(s, Motion.Cat.LISTS, replay) {
        rows = people.take(5); delay(900)
        rows = listOf(people[4]) + people.take(4); delay(1100)              // a new text moves a chat to the top
        rows = rows.filter { it != people[1] } + people[5]; delay(1300)     // one gets archived
    }
    Column(Modifier.fillMaxSize()) {
        Header("Messages")
        LazyColumn(Modifier.fillMaxSize(), userScrollEnabled = false) { items(rows, key = { it.first }) { PersonRow(it.first, it.second, listItemMotion()) } }
    }
}

@Composable
private fun ButtonsScene(s: Settings, replay: Int) {
    val call = remember { MutableInteractionSource() }; val send = remember { MutableInteractionSource() }
    Loop(s, Motion.Cat.BUTTONS, replay) {
        for (src in listOf(call, send)) {
            val p = PressInteraction.Press(Offset.Zero)
            src.emit(p); delay(420); src.emit(PressInteraction.Release(p)); delay(900)
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.pressScale(call, 0.9f).size(110.dp).clip(CircleShape).background(Color(0xFF30A46C)), contentAlignment = Alignment.Center) { Icon(Icons.Default.Call, null, Modifier.size(48.dp), tint = Color.White) }
        Spacer(Modifier.height(48.dp))
        Text("Send", Modifier.pressScale(send, 0.9f).clip(CircleShape).background(MaterialTheme.colorScheme.primary).padding(horizontal = 46.dp, vertical = 18.dp),
            color = MaterialTheme.colorScheme.onPrimary, fontSize = 22.sp)
    }
}

@Composable
private fun PhotosScene(s: Settings, replay: Int) {
    val open = remember { Animatable(0f) }
    Loop(s, Motion.Cat.PHOTOS, replay) {
        open.animateTo(1f, Motion.spec(Motion.Cat.PHOTOS, s)); delay(1000)
        open.animateTo(0f, Motion.spec(Motion.Cat.PHOTOS, s)); delay(900)
    }
    val sky = Brush.verticalGradient(listOf(Color(0xFFFF9E6D), Color(0xFFEC407A), Color(0xFF5E35B1)))
    BoxWithConstraints(Modifier.fillMaxSize()) {
        MiniChat(talk.take(2))
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = open.value.coerceIn(0f, 1f)) })
        // From its place in the chat to the full width of the screen
        val v = open.value; val w = maxWidth; val h = maxHeight
        Box(Modifier.offset(lerp(14.dp, 0.dp, v), lerp(120.dp, (h - w * 1.2f) / 2, v)).size(lerp(130.dp, w, v).coerceAtLeast(1.dp), lerp(150.dp, w * 1.2f, v).coerceAtLeast(1.dp))
            .clip(RoundedCornerShape(lerp(20.dp, 0.dp, v).coerceAtLeast(0.dp))).background(sky))
    }
}

@Composable
private fun CallsScene(s: Settings, replay: Int) {
    var ringing by remember { mutableStateOf(true) }
    val swipe = rememberAnswerSwipe()
    Loop(s, Motion.Cat.CALLS, replay) { ringing = true; delay(1500); ringing = false; delay(1700) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF24304A), Color(0xFF0B0E16))))) {
        Column(Modifier.align(Alignment.TopCenter).padding(top = 54.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Face(people[0].second, 92.dp)
            Text("Alex", Modifier.padding(top = 16.dp), color = Color.White, fontSize = 28.sp)
            Text(if (ringing) "Incoming call" else "0:01", color = Color.White.copy(alpha = 0.7f), fontSize = 18.sp)
        }
        CallButton(ringing, ended = false, swipe, {}, {}, {}, Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp))
    }
}
