package com.yatesv.contacthub.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.Category
import com.yatesv.contacthub.data.Msg
import com.yatesv.contacthub.data.Quote
import com.yatesv.contacthub.engine.ActionReceiver
import kotlinx.coroutines.launch

/** Holding down on a chat in the inbox. Drawn over the whole app (see [ConvMenuOverlay]) so it can cover the tab bar. */
object ConvMenu {
    class Request(
        val row: ConvRow,
        /** Where the chat is on screen, so the preview lifts out of it */
        val from: Rect?,
        val snoozed: Boolean,
        val onOpen: () -> Unit,
        val onSnooze: () -> Unit,
        val onFolder: () -> Unit,
    )
    var open by mutableStateOf<Request?>(null)
}

@Composable
fun ConvMenuOverlay() {
    val req = ConvMenu.open ?: return
    // Something else took you to another screen (a tapped notification): the menu goes too
    val openedOn = remember(req) { Nav.top }
    if (Nav.top != openedOn) { LaunchedEffect(req) { if (ConvMenu.open === req) ConvMenu.open = null }; return }
    key(req) { ConvMenuContent(req) }
}

/** The chat lifts up with its last few messages; the actions sit underneath. */
@Composable
private fun ConvMenuContent(req: ConvMenu.Request) {
    val r = req.row
    val scope = rememberCoroutineScope()
    val appear = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appear.animateTo(1f, Motion.popSpec(Motion.Cat.MENUS)) }
    fun close(then: () -> Unit = {}) {
        if (closing) return
        closing = true
        scope.launch {
            appear.animateTo(0f, tween(Motion.ms(150, Motion.Cat.MENUS)))
            if (ConvMenu.open === req) ConvMenu.open = null
            then()
        }
    }
    // Runs right away (not tied to this menu, which is on its way out)
    fun act(block: suspend () -> Unit) { Hub.scope.launch { block() }; close() }
    BackHandler { close() }

    var msgs by remember { mutableStateOf(ChatCache.map[r.key]?.msgs.orEmpty().takeLast(4)) }
    LaunchedEffect(r.key) { runCatching { ChatData0.load(r.key, 20) }.getOrNull()?.let { msgs = it.msgs.takeLast(4) } }

    val density = LocalDensity.current
    val bars = WindowInsets.systemBars
    val topPad = bars.getTop(density) + with(density) { 12.dp.roundToPx() }
    val bottomPad = bars.getBottom(density) + with(density) { 12.dp.roundToPx() }
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.32f * appear.value.coerceIn(0f, 1f)) }
        .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close") { close() }) {
        Column(
            Modifier.layout { m, c ->
                val p = m.measure(c.copy(minWidth = 0, minHeight = 0, maxHeight = (c.maxHeight - topPad - bottomPad).coerceAtLeast(0)))
                // Starts where the chat was, moved just enough for the whole menu to fit
                val y = (req.from?.top?.toInt() ?: ((c.maxHeight - p.height) / 2)).coerceIn(topPad, maxOf(topPad, c.maxHeight - bottomPad - p.height))
                layout(c.maxWidth, c.maxHeight) { p.place(0, y) }
            }.padding(horizontal = 14.dp).verticalScroll(rememberScrollState()),
        ) {
            // ---- Preview
            Surface(
                onClick = { ConvMenu.open = null; req.onOpen() },
                shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 14.dp,
                // Shadows don't show on black: a thin edge keeps it apart from the list in dark mode
                border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().graphicsLayer {
                    val v = appear.value; scaleX = 0.94f + 0.06f * v; scaleY = 0.94f + 0.06f * v; alpha = (v * 1.6f).coerceIn(0f, 1f)
                },
            ) {
                Column(Modifier.animateContentSize(Motion.spec(Motion.Cat.MENUS)).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(r.name, r.photo, 36.dp, group = r.isGroup && r.photo == null)
                        Text(r.name, Modifier.weight(1f).padding(horizontal = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(shortTime(r.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(10.dp))
                    if (msgs.isEmpty()) Text(InboxData.preview(r), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    msgs.forEach { MiniBubble(it) }
                }
            }
            Spacer(Modifier.height(10.dp))
            // ---- Actions
            Surface(
                shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 14.dp,
                modifier = Modifier.width(236.dp).graphicsLayer {
                    val v = appear.value; scaleX = 0.7f + 0.3f * v; scaleY = 0.7f + 0.3f * v; alpha = (v * 1.4f).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(0f, 0f)
                },
            ) {
                Column(Modifier.animateContentSize(Motion.spec(Motion.Cat.MENUS))) {
                    MenuRow(if (r.meta.pinned) "Unpin" else "Pin", Icons.Default.PushPin) { act { InboxData.updateMeta(r.key) { it.copy(pinned = !it.pinned) } } }
                    if (r.unread) MenuRow("Mark as read", Icons.Default.DoneAll) { act { ActionReceiver.markRead(r.key) } }
                    MenuRow(if (r.meta.muted) "Unmute" else "Mute", if (r.meta.muted) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff) {
                        act { InboxData.updateMeta(r.key) { it.copy(muted = !it.muted) } }
                    }
                    MenuRow(if (req.snoozed) "Change snooze" else "Snooze", Icons.Default.Snooze) { close(req.onSnooze) }
                    MenuRow(if (r.meta.archived) "Unarchive" else "Archive", if (r.meta.archived) Icons.Default.Unarchive else Icons.Default.Archive) {
                        act { InboxData.updateMeta(r.key) { it.copy(archived = !it.archived) } }
                    }
                    if (!more) MenuRow("More", Icons.Default.MoreHoriz, divider = false) { more = true }
                    else {
                        MenuRow("Move to folder", Icons.Default.Folder) { close(req.onFolder) }
                        val canBlock = !r.isGroup && r.addresses.isNotEmpty()
                        MenuRow(if (r.meta.hidden) "Unhide" else "Hide chat", if (r.meta.hidden) Icons.Default.Visibility else Icons.Default.VisibilityOff, divider = canBlock) {
                            act { InboxData.updateMeta(r.key) { it.copy(hidden = !it.hidden) } }
                        }
                        if (canBlock) {
                            val blocked = remember { r.category == Category.SPAM && runCatching { Hub.contacts.isBlocked(r.addresses[0]) }.getOrDefault(false) }
                            MenuRow(if (blocked) "Unblock" else "Block", Icons.Default.Block, divider = false, danger = !blocked) {
                                act {
                                    if (!Hub.contacts.setBlocked(r.addresses[0], !blocked)) Hub.banner.value = "Make Orbit your default phone app to block numbers."
                                    Hub.changed()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(label: String, icon: ImageVector, divider: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().clickable { Haptics.tap(view); onClick() }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = tint)
        Text(label, Modifier.padding(start = 14.dp), color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (divider) HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
}

/** One message in the preview: the chat's own colors, trimmed to a few lines. */
@Composable
private fun MiniBubble(m: Msg) {
    val style = LocalChatStyle.current
    val body = remember(m.body) { com.yatesv.contacthub.data.Looks.label(Quote.split(m.body).second.trim(), m.outgoing) }
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = if (m.outgoing) Arrangement.End else Arrangement.Start) {
        Text(body.ifBlank { "📷 Photo" }, color = if (m.outgoing) style.sentText else style.recvText, maxLines = 3, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.widthIn(max = 250.dp).clip(style.bubble(m.outgoing, true, true)).background(if (m.outgoing) style.sent else style.recv)
                .padding(horizontal = 12.dp, vertical = 7.dp))
    }
}
