package com.yatesv.contacthub.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.Looks
import com.yatesv.contacthub.data.Settings
import com.yatesv.contacthub.engine.SendQueue

/** A friend's look being shown ([open]) or tried on ([trying]). */
object LookHost {
    var open by mutableStateOf<Looks.Look?>(null)
    var trying by mutableStateOf<Looks.Look?>(null)
}

/** A tiny chat drawn with [s]: real colors, bubbles and font. */
@Composable
fun LookPreview(s: Settings, icon: String, modifier: Modifier = Modifier) = HubTheme(s) {
    val style = LocalChatStyle.current
    Column(modifier.clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.background)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp)).clearAndSetSemantics { contentDescription = "Preview of the look" }) {
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (style.showAvatars) { Avatar("Sam", null, 28.dp); Spacer(Modifier.width(9.dp)) }
            Text("Sam", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleSmall)
            AppIcons.all.firstOrNull { it.id == icon }?.let { Image(painterResource(it.res), null, Modifier.size(26.dp).clip(RoundedCornerShape(8.dp))) }
        }
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            @Composable fun line(text: String, mine: Boolean, first: Boolean, last: Boolean) = Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
                Text(text, Modifier.widthIn(max = 200.dp).clip(style.bubble(mine, first, last)).background(if (mine) style.sent else style.recv).padding(horizontal = 12.dp, vertical = 7.dp),
                    color = if (mine) style.sentText else style.recvText, fontSize = 14.sp)
            }
            line("ok what app is that", false, true, false); line("it looks so good", false, false, true)
            line("it's Orbit", true, true, false); line("here, have mine 🎨", true, false, true)
        }
        Row(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 11.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(MaterialTheme.colorScheme.primary, style.sent, style.recv, MaterialTheme.colorScheme.surfaceContainerHigh).forEach {
                Box(Modifier.size(16.dp).clip(CircleShape).background(it).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
            }
        }
    }
}

/** A look someone sent, in the chat. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LookCard(l: Looks.Look, onOpen: () -> Unit, onLong: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val s = remember(l) { l.on(Settings()) }
    Column(Modifier.pressScale(src, 0.96f).width(238.dp).clip(RoundedCornerShape(22.dp))
        .combinedClickable(src, null, onClickLabel = "Try this look", onLongClick = onLong, onLongClickLabel = "React, reply and more", onClick = onOpen)
        .background(Brush.linearGradient(listOf(Color(0xFF6D4AFF), Color(0xFF3D7BFF), Color(0xFFEC407A)))).padding(4.dp)) {
        LookPreview(s, l.icon)
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 9.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Orbit look", Modifier.weight(1f), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text("Try it", Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.24f)).padding(horizontal = 14.dp, vertical = 6.dp), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
    }
}

/** Settings → Share your look. */
@Composable
fun ShareLookPage() {
    val ctx = LocalContext.current
    val s by Hub.settings.flow.collectAsState()
    val icon = remember { AppIcons.current(ctx) }
    val code = remember(s) { Looks.encode(Looks.of(s, icon)) }
    var sending by remember { mutableStateOf(false) }
    var qr by remember { mutableStateOf(false) }
    var paste by remember { mutableStateOf(false) }
    var before by remember(s) { mutableStateOf(Looks.previous(ctx)) }
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) { LookPreview(s, icon, Modifier.width(270.dp)) }
    Section("Share yours", "Sends your colors, bubbles, font, animations and app icon. Never your chats, photos, name or anything private.") {
        SettingRow("Send to a friend", "They tap it in the chat and their Orbit looks like yours", Icons.AutoMirrored.Filled.Send, onClick = { sending = true })
        SettingRow("Show a QR code", "They point their camera at your screen", Icons.Default.QrCode2, onClick = { qr = true })
        SettingRow("Copy link", "Paste it anywhere", Icons.Default.Link, onClick = { copy(ctx, Looks.link(code)); Hub.banner.value = "Link copied" })
    }
    Section("Got one from a friend?") {
        SettingRow("Use a friend's look", "Paste their link. You can always go back", Icons.Default.ContentPaste, onClick = { paste = true })
        if (before != null) SettingRow("Go back to my old look", "The one you had before trying a friend's", Icons.AutoMirrored.Filled.Undo, onClick = { Looks.goBack(ctx); LookHost.trying = null; before = null })
    }
    if (sending) ForwardDialog({ sending = false }, title = "Send your look to") { key ->
        sending = false
        SendQueue.add(ctx, key, Looks.text(code)); Nav.go(Screen.Chat(key))
    }
    if (qr) AlertDialog({ qr = false }, title = { Text("My look") }, confirmButton = { TextButton({ qr = false }) { Text("Done") } }, text = {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val bmp = remember(code) { Qr.bitmap(Looks.link(code), 900) }
            Box(Modifier.size(264.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp), contentAlignment = Alignment.Center) {
                if (bmp != null) Image(bmp.asImageBitmap(), "QR code with your look", Modifier.fillMaxSize()) else Text("Too much to fit in a QR code. Send the link instead.", color = Color.Black)
            }
            Text("They point their camera at this. If they don't have Orbit yet, the page has a download button.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    })
    if (paste) {
        var typed by remember { mutableStateOf("") }
        val found = remember(typed) { Looks.find(typed) }
        AlertDialog({ paste = false }, title = { Text("Use a friend's look") },
            confirmButton = { TextButton({ paste = false; LookHost.open = found }, enabled = found != null) { Text("Next") } },
            dismissButton = { TextButton({ paste = false }) { Text("Cancel") } },
            text = { OutlinedTextField(typed, { typed = it }, Modifier.fillMaxWidth(), label = { Text("Their link") }, maxLines = 4, isError = typed.isNotBlank() && found == null,
                supportingText = { if (typed.isNotBlank() && found == null) Text("That isn't a whole Orbit look link") }) })
    }
}

/** Shows a friend's look before it changes anything, then a small bar to keep it or go back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LookOverlay() {
    val ctx = LocalContext.current
    val view = LocalView.current
    val s by Hub.settings.flow.collectAsState()
    LookHost.open?.let { l ->
        ModalBottomSheet({ LookHost.open = null }, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).navigationBarsPadding().padding(bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Try this look?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                LookPreview(l.on(s), l.icon, Modifier.width(270.dp))
                Text("Changes your colors, bubbles, font and animations. Your chats, wallpaper and other settings stay the same.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Button({ Haptics.confirm(view); Looks.use(ctx, l); LookHost.trying = l; LookHost.open = null }, Modifier.fillMaxWidth().height(52.dp)) { Text("Try it on") }
                TextButton({ LookHost.open = null }) { Text("Not now") }
            }
        }
    }
    val trying = LookHost.trying
    val last = remember { arrayOf(trying) }.also { if (trying != null) it[0] = trying }[0]
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 6.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(trying != null, enter = slideInVertically(Motion.spec(Motion.Cat.MENUS)) { -it * 2 } + fadeIn(), exit = slideOutVertically(Motion.spec(Motion.Cat.MENUS)) { -it * 2 } + fadeOut()) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 10.dp) {
                Row(Modifier.padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Keep this look?", color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.bodyMedium)
                    TextButton({ Haptics.tap(view); LookHost.trying = null; Looks.goBack(ctx) }) { Text("Go back", color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f)) }
                    TextButton({ Haptics.confirm(view); LookHost.trying = null; last?.let { Looks.keep(ctx, it) } }) { Text("Keep", color = MaterialTheme.colorScheme.inversePrimary, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}
