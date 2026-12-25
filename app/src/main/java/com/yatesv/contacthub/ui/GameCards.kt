package com.yatesv.contacthub.ui

import android.annotation.SuppressLint
import android.view.HapticFeedbackConstants
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.webkit.WebViewAssetLoader
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.Games
import com.yatesv.contacthub.data.Games.Kind
import com.yatesv.contacthub.data.Games.Role
import com.yatesv.contacthub.data.Phone
import com.yatesv.contacthub.engine.GameLog
import com.yatesv.contacthub.engine.SendQueue
import kotlinx.coroutines.launch
import org.json.JSONObject

private val Night = Color(0xFF0B0D17)
private val Red = Color(0xFFFF5D6C)
private val Gold = Color(0xFFFFC93C)
private val players = listOf(Red, Gold)
private val nightSky = Brush.verticalGradient(listOf(Color(0xFF2F3A86), Color(0xFF12152E)))

/** The game that's open on top of everything. [code] = the turn to open, or "new-x" to start one. */
object GameHost {
    data class Open(val key: String, val code: String, val them: String, val waiting: Boolean)
    var open by mutableStateOf<Open?>(null)
}

// ---------------- In the chat ----------------

/** A game in a chat: what the board looks like now and whose turn it is. Older turns shrink to one line. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun GameCard(v: Games.View, them: String, modifier: Modifier = Modifier, onOpen: () -> Unit, onLong: () -> Unit) {
    val s = v.state
    val src = remember { MutableInteractionSource() }
    val status = when (v.role) {
        Role.PLAY -> "Your turn"
        Role.WAITING -> "Waiting for $them"
        Role.WATCH -> if (s.winner != null) "Game over" else "Their game"
        Role.WON -> "You won"
        Role.LOST -> if (them == "them") "They won" else "$them won"
        Role.TIE -> "It's a tie"
        Role.OLD -> "Turn ${s.turn}"
    }
    val tap = Modifier.pressScale(src, 0.96f).clip(RoundedCornerShape(20.dp))
        .combinedClickable(src, null, onClickLabel = if (v.role == Role.PLAY) "Play" else "Open the game", onLongClick = onLong, onLongClickLabel = "React, reply and more", onClick = onOpen)
    if (v.role == Role.OLD) {
        Row(modifier.then(tap).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(s.kind.emoji, fontSize = 15.sp)
            Text("  ${s.kind.title} · $status", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    Column(modifier.then(tap).width(238.dp).background(nightSky).border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))) {
        GameArt(s, Modifier.fillMaxWidth().height(138.dp).padding(12.dp).semantics { contentDescription = s.kind.title })
        Row(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.28f)).padding(start = 14.dp, end = 10.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.kind.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(status, color = if (v.role == Role.WON) Gold else Color.White.copy(alpha = 0.72f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (v.role == Role.PLAY) PlayPill("Play") else if (v.role in listOf(Role.WON, Role.LOST, Role.TIE)) PlayPill("See it", calm = true)
        }
    }
}

@Composable
private fun PlayPill(text: String, calm: Boolean = false) {
    val glow = if (calm || !Motion.on(Motion.Cat.BUBBLES)) null else rememberInfiniteTransition(label = "play").animateFloat(1f, 1.07f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "p")
    Text(text, Modifier.graphicsLayer { val k = glow?.value ?: 1f; scaleX = k; scaleY = k }.clip(CircleShape)
        .background(if (calm) Color.White.copy(alpha = 0.16f) else Color(0xFF3D7BFF)).padding(horizontal = 15.dp, vertical = 7.dp),
        color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
}

/** A small picture of the game as it stands. With no [s], the picture for starting a [kind]. */
@Composable
fun GameArt(s: Games.State?, modifier: Modifier = Modifier, kind: Kind = s?.kind ?: Kind.FOUR) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    fun DrawScope.words(text: String, center: Offset, size: Float, color: Color) {
        val m = measurer.measure(text, androidx.compose.ui.text.TextStyle(color = color, fontWeight = FontWeight.ExtraBold, fontSize = (size / density / fontScale).sp), maxLines = 1)
        drawText(m, center - Offset(m.size.width / 2f, m.size.height / 2f))
    }
    Canvas(modifier) {
        when (kind) {
            Kind.FOUR -> {
                val b = remember0(s?.moves ?: "3342442")
                val c = minOf(size.width / 7.5f, size.height / 6.4f); val o = Offset((size.width - c * 7) / 2, (size.height - c * 6) / 2)
                drawRoundRect(Brush.linearGradient(listOf(Color(0xFF5B7CFF), Color(0xFF2733A8))), o - Offset(c * 0.2f, c * 0.2f), Size(c * 7.4f, c * 6.4f), CornerRadius(c * 0.45f))
                for (x in 0..6) for (y in 0..5) {
                    val p = Offset(o.x + (x + 0.5f) * c, o.y + (5.5f - y) * c); val who = b[x].getOrNull(y)
                    drawCircle(who?.let { players[it] } ?: Color(0xFF0A0F2C), c * 0.4f, p)
                    if (who != null) drawCircle(Color.White.copy(alpha = 0.35f), c * 0.26f, p, style = Stroke(c * 0.05f))
                }
            }
            Kind.PONG -> {
                val cups = s?.cups ?: listOf(63, 63)
                val table = Path().apply { moveTo(size.width * 0.22f, 0f); lineTo(size.width * 0.78f, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
                drawPath(table, Brush.verticalGradient(listOf(Color(0xFF1D7A5F), Color(0xFF0D4A3C)))); drawPath(table, Color.White.copy(alpha = 0.7f), style = Stroke(3f))
                val r = minOf(size.height * 0.1f, size.width * 0.045f); val at = listOf(0f to 0f, -0.5f to 1f, 0.5f to 1f, -1f to 2f, 0f to 2f, 1f to 2f)
                listOf(0, 1).forEach { side ->
                    val cx = size.width * if (side == 0) 0.33f else 0.67f
                    at.forEachIndexed { i, (dx, dy) ->
                        val p = Offset(cx + dx * r * 2.1f, size.height * 0.8f - dy * r * 1.75f)
                        if (cups[side] shr i and 1 == 1) { drawCircle(Color.Black.copy(alpha = 0.3f), r, p + Offset(2f, 5f)); drawCircle(players[side], r, p); drawCircle(Color.White, r * 0.82f, p); drawCircle(Color(0xFF3F9BE8), r * 0.7f, p) }
                        else drawCircle(Color.White.copy(alpha = 0.18f), r * 0.8f, p, style = Stroke(2f))
                    }
                }
            }
            Kind.DARTS -> {
                val r = size.height * 0.5f; val c = Offset(if (s == null) size.width / 2 else r + size.width * 0.04f, size.height / 2)
                drawCircle(Color(0xFF16181F), r, c)
                for (i in 0 until 20) {
                    val a = (i - 0.5f) * 18f - 90f; val dark = i % 2 == 0
                    fun wedge(k: Float, col: Color) = drawArc(col, a, 18f, true, c - Offset(r * k, r * k), Size(r * k * 2, r * k * 2))
                    val lit = if (dark) Color(0xFFE63950) else Color(0xFF12A36B); val base = if (dark) Color(0xFF1B1D26) else Color(0xFFF3E6C8)
                    wedge(0.9f, lit); wedge(0.82f, base); wedge(0.58f, lit); wedge(0.5f, base)
                }
                drawCircle(Color(0xFF12A36B), r * 0.11f, c); drawCircle(Color(0xFFE63950), r * 0.055f, c)
                s?.left?.forEachIndexed { i, n -> words("$n", Offset(size.width * 0.78f, size.height * (0.3f + 0.42f * i)), size.height * 0.27f, players[i]) }
            }
            Kind.WORDS -> {
                if (s != null && s.winner != null) s.scores.forEachIndexed { i, n -> words("%,d".format(n), Offset(size.width / 2, size.height * (0.3f + 0.4f * i)), size.height * 0.27f, players[i]) }
                else {
                    val t = size.height * 0.44f; val gap = size.height * 0.05f; val o = Offset((size.width - t * 4 - gap * 3) / 2, (size.height - t * 2 - gap) / 2)
                    (if (s == null) "WORDHUNT" else "????????").forEachIndexed { i, ch ->
                        val p = o + Offset((i % 4) * (t + gap), (i / 4) * (t + gap)); val lit = s == null && i < 4
                        drawRoundRect(Brush.verticalGradient(if (lit) listOf(Color(0xFF8DFFB0), Color(0xFF3DDC7A)) else listOf(Color(0xFFF8E7C4), Color(0xFFDCB97F)), p.y, p.y + t), p, Size(t, t), CornerRadius(t * 0.22f))
                        words("$ch", p + Offset(t / 2, t / 2), t * 0.6f, Color(0xFF3A2813))
                    }
                }
            }
        }
    }
}

private fun remember0(moves: String): List<List<Int>> = Games.board(moves) ?: List(7) { emptyList() }
private fun DrawScope.drawText(m: androidx.compose.ui.text.TextLayoutResult, at: Offset) = with(androidx.compose.ui.text.TextPainter) { drawContext.canvas.save(); drawContext.canvas.translate(at.x, at.y); paint(drawContext.canvas, m); drawContext.canvas.restore() }

// ---------------- Picking one ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamePicker(key: String, them: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val (won, lost) = remember(key) { GameLog.tally(ctx, key) }
    var up by remember { mutableStateOf<Boolean?>(true) }
    var mine by remember { mutableStateOf(GameLog.replyTo(ctx)) }
    var edit by remember { mutableStateOf(false) }
    if (edit) ReplyNumberDialog(mine, { edit = false }) { mine = it; GameLog.setReplyTo(ctx, it); edit = false }
    LaunchedEffect(Unit) { up = GameLog.pageIsUp(ctx) }
    ModalBottomSheet(onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Play a game", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                if (won + lost > 0) Text("You $won, $them $lost", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
            Kind.entries.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { k ->
                        val src = remember { MutableInteractionSource() }
                        Column(Modifier.weight(1f).pressScale(src, 0.95f).clip(RoundedCornerShape(22.dp)).background(nightSky)
                            .clickable(src, null, onClickLabel = "Start") { onDismiss(); GameHost.open = GameHost.Open(key, "new-${k.id}", them, false) }.padding(14.dp)) {
                            GameArt(null, Modifier.fillMaxWidth().height(92.dp), k)
                            Spacer(Modifier.height(10.dp))
                            Text(k.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(k.how, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, lineHeight = 16.sp, minLines = 2)
                        }
                    }
                }
            }
            Text(if (up == false) "The web page for people without Orbit isn't online yet. Until it is, only friends with Orbit can play."
                else "No Orbit? They tap the link and play in their browser, on iPhone too.",
                style = MaterialTheme.typography.bodySmall, color = if (up == false) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            // A group has no single number to text back
            if (!Phone.isGroupKey(key)) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClickLabel = "Change") { edit = true }.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (mine.isBlank()) "Add your number so they can text their turn back in one tap" else "Their turn gets texted back to ${Phone.pretty(mine)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(if (mine.isBlank()) "Add" else "Change", Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Your number goes in the links of games you send, so it's yours to fix or leave out. */
@Composable
private fun ReplyNumberDialog(now: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf(if (now.isBlank()) "" else Phone.pretty(now)) }
    val full = Games.full(text, GameLog.country(ctx))
    androidx.compose.material3.AlertDialog(onDismiss, title = { Text("Your number") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("It goes in the game links you send, so a friend without Orbit gets a button that texts their turn back to you. Leave it empty to keep it out.")
                androidx.compose.material3.OutlinedTextField(text, { text = it }, singleLine = true, isError = text.isNotBlank() && full == null,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone),
                    supportingText = { if (text.isNotBlank() && full == null) Text("Type the whole number. Outside the US, start with + and the country code") })
            }
        },
        confirmButton = { androidx.compose.material3.TextButton({ onSave(full.orEmpty()) }, enabled = text.isBlank() || full != null) { Text("Save") } },
        dismissButton = { androidx.compose.material3.TextButton(onDismiss) { Text("Cancel") } })
}

// ---------------- Playing ----------------

/** What the game page can ask Orbit for. Called on a WebView thread. */
class GameBridge(private val web: WebView, private val info: String, private val onSend: (String) -> Unit, private val onClose: () -> Unit) {
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    @JavascriptInterface fun info(): String = info
    @JavascriptInterface fun send(code: String) { main.post { onSend(code) } }
    @JavascriptInterface fun close() { main.post(onClose) }
    @JavascriptInterface fun buzz(kind: String) {
        main.post {
            if (Hub.settings.value.haptics) web.performHapticFeedback(when (kind) {
                "tick" -> HapticFeedbackConstants.CLOCK_TICK
                "light" -> HapticFeedbackConstants.VIRTUAL_KEY
                "win" -> HapticFeedbackConstants.LONG_PRESS
                else -> HapticFeedbackConstants.CONFIRM
            })
        }
    }
}

/** The page is inside the app and it's the only thing that can load: no internet, no other sites. */
private class GameClient(private val assets: WebViewAssetLoader, private val onGone: () -> Unit) : WebViewClient() {
    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
        assets.shouldInterceptRequest(request.url) ?: WebResourceResponse("text/plain", "utf-8", 404, "Not here", emptyMap(), "".byteInputStream())
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean { onGone(); return true }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
fun GameOverlay() {
    val g = GameHost.open ?: return
    val ctx = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val shown = remember(g) { Animatable(if (Motion.on(Motion.Cat.PAGES)) 0f else 1f) }
    var closing by remember(g) { mutableStateOf(false) }
    LaunchedEffect(g) { shown.animateTo(1f, Motion.spec(Motion.Cat.PHOTOS)) }
    fun close() {
        if (closing) return
        closing = true
        scope.launch { shown.animateTo(0f, tween(180)); if (GameHost.open == g) GameHost.open = null }
    }
    fun send(code: String) {
        if (closing || Games.decode(code) == null) return
        Haptics.confirm(view); SendSound.play()
        SendQueue.add(ctx, g.key, Games.text(code, if (Phone.isGroupKey(g.key)) null else GameLog.replyTo(ctx)), undoMs = Hub.settings.value.undoSeconds * 1000L)
        close()
    }
    BackHandler { close() }
    // The game is always dark: light clock and battery icons while it's up
    val window = remember(ctx) { generateSequence(ctx) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<android.app.Activity>().firstOrNull()?.window }
    DisposableEffect(window) {
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        val was = bars?.isAppearanceLightStatusBars == true; val wasNav = bars?.isAppearanceLightNavigationBars == true
        bars?.isAppearanceLightStatusBars = false; bars?.isAppearanceLightNavigationBars = false
        onDispose { bars?.isAppearanceLightStatusBars = was; bars?.isAppearanceLightNavigationBars = wasNav }
    }
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val top = with(density) { insets.getTop(this).toDp().value }; val bottom = with(density) { insets.getBottom(this).toDp().value }
    val info = remember(g) { JSONObject().put("them", if (g.them == "them") "" else g.them).put("waiting", g.waiting).put("top", top.toInt()).put("bottom", bottom.toInt()).toString() }
    Box(Modifier.fillMaxSize().graphicsLayer { val v = shown.value; alpha = v.coerceIn(0f, 1f); translationY = (1f - v) * size.height * 0.12f; val k = 0.94f + 0.06f * v; scaleX = k; scaleY = k }.background(Night)) {
        androidx.compose.runtime.key(g) {
            AndroidView(modifier = Modifier.fillMaxSize(), factory = { c ->
                WebView(c).apply {
                    setBackgroundColor(Night.toArgb())
                    overScrollMode = android.view.View.OVER_SCROLL_NEVER
                    isVerticalScrollBarEnabled = false
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.textZoom = 100
                    addJavascriptInterface(GameBridge(this, info, ::send, ::close), "Orbit")
                    webViewClient = GameClient(WebViewAssetLoader.Builder().addPathHandler("/", WebViewAssetLoader.AssetsPathHandler(c)).build()) {
                        GameHost.open = null; Hub.banner.value = "The game stopped. Open it again to keep playing."
                    }
                    loadUrl("https://${WebViewAssetLoader.DEFAULT_DOMAIN}/play/index.html#${g.code}")
                }
            }, onRelease = { it.destroy() })
        }
    }
}
