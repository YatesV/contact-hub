package com.yatesv.contacthub.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.Msg
import com.yatesv.contacthub.data.Otp
import com.yatesv.contacthub.data.Reactions
import kotlinx.coroutines.launch

/** New message: rises from the text box with a spring (old messages just appear). */
@Composable
fun EnterAnim(isNew: Boolean, outgoing: Boolean, fromPending: Boolean = false, onShown: () -> Unit, content: @Composable () -> Unit) {
    // A message that was showing faded while sending just "fills in" with a tiny pop instead of flying in again
    val p = remember { Animatable(if (isNew && Motion.on(Motion.Cat.BUBBLES)) (if (fromPending) 0.85f else 0f) else 1f) }
    LaunchedEffect(Unit) {
        if (p.value < 1f) p.animateTo(1f, Motion.popSpec(Motion.Cat.BUBBLES))
        onShown()
    }
    val style = if (fromPending) "rise" else Hub.settings.value.bubbleAnim
    Box(Modifier.graphicsLayer {
        val f = bubbleFrame(style, p.value, outgoing)
        alpha = f.alpha; scaleX = f.scale; scaleY = f.scale
        translationX = f.x.dp.toPx(); translationY = f.y.dp.toPx()
        transformOrigin = TransformOrigin(if (outgoing) 1f else 0f, 1f)
    }) { content() }
}

/** Reaction pop: scales up with a little overshoot (and a wiggle when "Animated reactions" is on). */
@Composable
fun PopIn(key: String, content: @Composable () -> Unit) {
    val s = Hub.settings.value
    val on = Motion.on(Motion.Cat.REACTIONS)
    val scale = remember(key) { Animatable(if (on) 0f else 1f) }
    val rot = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        if (!on) return@LaunchedEffect
        val c = Motion.Cat.REACTIONS
        if (!s.animatedReactions) { scale.animateTo(1f, Motion.popSpec(c)); return@LaunchedEffect }
        launch { scale.animateTo(1.35f, Motion.popSpec(c)); scale.animateTo(1f, Motion.spec(c)) }
        rot.animateTo(-18f, Motion.spec(c)); rot.animateTo(14f, Motion.spec(c)); rot.animateTo(0f, Motion.popSpec(c))
    }
    Box(Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value; rotationZ = rot.value }) { content() }
}

/**
 * iOS-style long-press: the chat blurs, the bubble lifts in place, reactions float above it
 * and actions show below it.
 */
@Composable
fun IosMessageMenu(
    m: Msg, rect: Rect?, isStarred: Boolean, bubble: Color, bubbleText: Color,
    onDismiss: () -> Unit, onReact: (String) -> Unit, onStar: (Boolean) -> Unit, onCopy: (String) -> Unit,
    onSelect: () -> Unit = {}, onLink: (com.yatesv.contacthub.data.Links.Link) -> Unit = {},
    extra: List<Pair<String, () -> Unit>> = emptyList(),
) {
    val links = remember(m.body) { com.yatesv.contacthub.data.Links.find(m.body).distinctBy { it.target }.take(2) }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, Motion.popSpec(Motion.Cat.MENUS)) }
    val style = LocalChatStyle.current
    val density = LocalDensity.current
    Popup(popupPositionProvider = object : PopupPositionProvider {
        override fun calculatePosition(anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize,
                                       layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize) = IntOffset.Zero
    }, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        BoxWithConstraints(Modifier.fillMaxSize()
            .drawBehind { drawRect(Color.Black, alpha = 0.25f * appear.value.coerceIn(0f, 1f)) }
            .clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss)) {
            val screenH = with(density) { maxHeight.toPx() }
            val screenW = with(density) { maxWidth.toPx() }
            val barH = with(density) { 56.dp.toPx() }
            val gap = with(density) { 10.dp.toPx() }
            val menuH = with(density) { ((if (Otp.find(m.body) != null) 160.dp else 116.dp) + 45.dp * (links.size + extra.size + if (m.body.isNotBlank()) 1 else 0)).toPx() }
            val r = rect ?: Rect(screenW * 0.2f, screenH * 0.4f, screenW * 0.8f, screenH * 0.4f + 120f)
            val bubbleH = r.height.coerceAtMost(screenH * 0.35f)
            // Shift everything so the reactions and the menu both fit on screen
            var top = r.top
            val minTop = barH + gap * 4
            val maxTop = screenH - menuH - bubbleH - gap * 4
            top = top.coerceIn(minTop, maxOf(minTop, maxTop))
            val alignRight = m.outgoing
            val leftPx = r.left
            val dy = with(density) { (top).toDp() }

            // Reactions bar
            Surface(
                shape = RoundedCornerShape(28.dp), shadowElevation = 12.dp, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.offset { IntOffset(if (alignRight) (r.right - with(density) { 300.dp.toPx() }).toInt().coerceAtLeast(16) else leftPx.toInt(), (top - barH - gap).toInt()) }
                    .graphicsLayer { scaleX = appear.value; scaleY = appear.value; alpha = appear.value.coerceIn(0f, 1f); transformOrigin = TransformOrigin(if (alignRight) 1f else 0f, 1f) },
            ) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Reactions.picker.take(7).forEachIndexed { i, e ->
                        val pop = remember { Animatable(0f) }
                        LaunchedEffect(Unit) { kotlinx.coroutines.delay(Motion.ms(i * 25, Motion.Cat.MENUS).toLong()); pop.animateTo(1f, Motion.popSpec(Motion.Cat.MENUS)) }
                        Text(e, fontSize = 28.sp, modifier = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                            .clip(RoundedCornerShape(50)).clickable { onReact(e) }.padding(6.dp))
                    }
                }
            }

            // The lifted bubble
            Box(Modifier.offset { IntOffset(leftPx.toInt(), top.toInt()) }
                .graphicsLayer { val sc = 1f + 0.04f * appear.value; scaleX = sc; scaleY = sc; shadowElevation = 24f * appear.value; shape = style.bubble(m.outgoing, true, true); clip = true }) {
                Text(m.body.ifBlank { "📷 Photo" }, color = bubbleText, fontSize = 16.sp, maxLines = 12,
                    modifier = Modifier.width(with(density) { r.width.toDp() }).widthIn(max = 300.dp).background(bubble).padding(horizontal = 14.dp, vertical = 9.dp))
            }

            // Actions
            Surface(
                shape = RoundedCornerShape(16.dp), shadowElevation = 12.dp, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.width(230.dp)
                    .offset { IntOffset(if (alignRight) (r.right - with(density) { 230.dp.toPx() }).toInt().coerceAtLeast(16) else leftPx.toInt(), (top + bubbleH + gap).toInt()) }
                    .graphicsLayer { scaleX = appear.value; scaleY = appear.value; alpha = appear.value.coerceIn(0f, 1f); transformOrigin = TransformOrigin(if (alignRight) 1f else 0f, 0f) },
            ) {
                // Never taller than the room under the message: scrolls instead of running off the screen
                Column(Modifier.heightIn(max = with(density) { (screenH - top - bubbleH - gap * 3).coerceAtLeast(200.dp.toPx()).toDp() }).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    links.forEach { l ->
                        MenuItem(linkLabel(l), linkIcon(l)) { onLink(l) }
                        HorizontalDivider()
                    }
                    MenuItem("Copy", Icons.Default.ContentCopy) { onCopy(m.body) }
                    if (m.body.isNotBlank()) { HorizontalDivider(); MenuItem("Select text", Icons.Default.TextFields) { onSelect() } }
                    extra.forEach { (label, act) ->
                        HorizontalDivider()
                        MenuItem(label, menuIcon(label)) { act() }
                    }
                    Otp.find(m.body)?.let { code -> HorizontalDivider(); MenuItem("Copy code $code", Icons.Default.Key) { onCopy(code) } }
                    HorizontalDivider()
                    MenuItem(if (isStarred) "Unstar" else "Star", if (isStarred) Icons.Default.StarBorder else Icons.Default.Star) { onStar(!isStarred) }
                    HorizontalDivider()
                    Text(fullTime(m.date) + if (m.rcs) " · RCS" else "", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                }
            }
            @Suppress("UNUSED_EXPRESSION") dy
        }
    }
}

/** "Open example.com", "Call (337) 555-0101", ... */
fun linkLabel(l: com.yatesv.contacthub.data.Links.Link): String = when (l.kind) {
    com.yatesv.contacthub.data.Links.Kind.URL -> "Open " + l.text.removePrefix("https://").removePrefix("http://").removePrefix("www.").take(28)
    com.yatesv.contacthub.data.Links.Kind.EMAIL -> "Email " + l.text.take(28)
    com.yatesv.contacthub.data.Links.Kind.PHONE -> "Call or text " + com.yatesv.contacthub.data.Phone.pretty(l.text)
    com.yatesv.contacthub.data.Links.Kind.GEO -> "Open in Maps"
}

fun linkIcon(l: com.yatesv.contacthub.data.Links.Link): ImageVector = when (l.kind) {
    com.yatesv.contacthub.data.Links.Kind.URL -> Icons.Default.Link
    com.yatesv.contacthub.data.Links.Kind.EMAIL -> Icons.Default.Email
    com.yatesv.contacthub.data.Links.Kind.PHONE -> Icons.Default.Call
    com.yatesv.contacthub.data.Links.Kind.GEO -> Icons.Default.Map
}

@Composable
private fun MenuItem(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(Modifier.clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * What the "live mirror" overlay shows while Google Messages sends: the same chat, still animating,
 * with your message filling in when it's sent. Drawn from Orbit's own copy of the chat.
 */
@Composable
fun ChatMirror(key: String) {
    HubTheme {
        val data = com.yatesv.contacthub.ui.ChatCache.map[key]
        val queue by com.yatesv.contacthub.engine.SendQueue.items.collectAsState()
        val st = LocalChatStyle.current
        val name = InboxData.nameFor(key, com.yatesv.contacthub.engine.Sender.addressesOf(key), null, null)
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.systemBars)) {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(name, Hub.contacts.cached(key.substringBefore(','))?.photo, 40.dp, group = com.yatesv.contacthub.data.Phone.isGroupKey(key))
                Text(name, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 2.dp))
            }
            val real = data?.msgs.orEmpty().takeLast(40)
            val waiting = queue.filter { q -> q.key == key && q.state != "sent" }
            androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = true) {
                items(waiting.size) { i ->
                    val q = waiting.asReversed()[i]
                    val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "s").animateFloat(0.45f, 0.75f,
                        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(600), androidx.compose.animation.core.RepeatMode.Reverse), label = "a")
                    Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp), contentAlignment = Alignment.CenterEnd) {
                        Text(q.body, color = st.sentText, fontSize = 16.sp, modifier = Modifier.widthIn(max = 300.dp)
                            .graphicsLayer { alpha = pulse.value }.clip(st.bubble(true, true, true)).background(st.sent).padding(horizontal = 14.dp, vertical = 9.dp))
                    }
                }
                items(real.size) { i ->
                    val m = real.asReversed()[i]
                    Bubble(m, true, true, com.yatesv.contacthub.data.Phone.isGroupKey(key), data?.reactions?.get(m.key).orEmpty(),
                        showTime = false, starred = false, colorOverride = 0, memberColor = null, mention = false, onClick = {}, onLong = {})
                }
            }
            Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 56.dp, vertical = 10.dp)) {
                Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.background))
            }
        }
    }
}

/** The right icon for each long-press menu action (they all used to show Translate). */
private fun menuIcon(label: String): androidx.compose.ui.graphics.vector.ImageVector {
    val l = label.lowercase()
    return when {
        "remind" in l -> Icons.Default.Alarm
        "calendar" in l -> Icons.Default.Event
        "unpin" in l || "pin" in l -> Icons.Default.PushPin
        "reply" in l -> Icons.AutoMirrored.Filled.Reply
        "forward" in l -> Icons.AutoMirrored.Filled.Forward
        "delete" in l || "remove" in l -> Icons.Default.Delete
        "save" in l || "download" in l -> Icons.Default.Download
        "open" in l -> Icons.AutoMirrored.Filled.OpenInNew
        "share" in l -> Icons.Default.Share
        "translate" in l -> Icons.Default.Translate
        "select" in l -> Icons.Default.Checklist
        "info" in l || "details" in l -> Icons.Default.Info
        else -> Icons.Default.MoreHoriz
    }
}
