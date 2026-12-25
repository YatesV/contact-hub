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
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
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
import com.yatesv.contacthub.R
import com.yatesv.contacthub.data.Games
import com.yatesv.contacthub.data.Games.Kind
import com.yatesv.contacthub.data.Games.Role
import com.yatesv.contacthub.data.Phone
import com.yatesv.contacthub.engine.GameLog
import com.yatesv.contacthub.data.Games.name
import com.yatesv.contacthub.engine.LiveGames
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
    pictures[kind]?.let { androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(it), null, modifier); return }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    fun DrawScope.words(text: String, center: Offset, size: Float, color: Color) {
        val m = measurer.measure(text, androidx.compose.ui.text.TextStyle(color = color, fontWeight = FontWeight.ExtraBold, fontSize = (size / density / fontScale).sp), maxLines = 1)
        drawText(m, center - Offset(m.size.width / 2f, m.size.height / 2f))
    }
    Canvas(modifier) {
        when (kind) {
            Kind.FOUR -> {
                val b = remember0(s?.moves ?: "3342442")
                val c = minOf(size.width / 8.2f, size.height / 6.9f); val o = Offset((size.width - c * 7.5f) / 2, (size.height - c * 6.4f) / 2)
                val deep = c * 0.55f; val box = Size(c * 7.4f, c * 6.4f); val at = o - Offset(c * 0.2f, c * 0.2f)
                // A thick board seen a little from the right: its side, then its face with see-through holes
                drawOval(Color.Black.copy(alpha = 0.35f), Offset(at.x + c * 0.3f, at.y + box.height - c * 0.15f), Size(box.width + deep, c * 0.7f))
                for (k in 6 downTo 1) drawRoundRect(Color(0xFF1B2478), at + Offset(deep * k / 6, -deep * 0.35f * k / 6), box, CornerRadius(c * 0.45f))
                drawRoundRect(Brush.linearGradient(listOf(Color(0xFF7D97FF), Color(0xFF4A62EE), Color(0xFF2C3AB8)), at, at + Offset(box.width, box.height)), at, box, CornerRadius(c * 0.45f))
                for (x in 0..6) for (y in 0..5) {
                    val p = Offset(o.x + (x + 0.5f) * c, o.y + (5.5f - y) * c); val who = b[x].getOrNull(y); val r = c * 0.4f
                    drawCircle(Color(0xFF101750), r, p)
                    val hole = Path().apply { addOval(androidx.compose.ui.geometry.Rect(p, r)) }
                    clipPath(hole) {
                        if (who == null) drawCircle(Color(0xFF070A20), r, p + Offset(-c * 0.09f, c * 0.05f))
                        else { drawCircle(darks[who], r, p + Offset(c * 0.02f, 0f)); disc(p + Offset(-c * 0.06f, c * 0.03f), r * 0.96f, who) }
                    }
                }
            }
            Kind.PONG -> {
                val cups = s?.cups ?: listOf(63, 63); val h = size.height; val w = size.width
                fun top(x0: Float, x1: Float, y: Float, d: Float) = Path().apply { moveTo(w * x0, y); lineTo(w * x1, y); lineTo(w * x1, y + d); lineTo(w * x0, y + d); close() }
                val table = Path().apply { moveTo(w * 0.17f, h * 0.2f); lineTo(w * 0.83f, h * 0.2f); lineTo(w, h * 0.93f); lineTo(0f, h * 0.93f); close() }
                drawPath(top(0f, 1f, h * 0.93f, h * 0.07f), Color(0xFF072A22))
                drawPath(table, Brush.verticalGradient(listOf(Color(0xFF2BA57F), Color(0xFF0C4A3B)))); drawPath(table, Color.White.copy(alpha = 0.75f), style = Stroke(3f))
                val r = minOf(h * 0.095f, w * 0.042f); val at = listOf(-1f to 2f, 0f to 2f, 1f to 2f, -0.5f to 1f, 0.5f to 1f, 0f to 0f); val bit = listOf(3, 4, 5, 1, 2, 0)
                // Back row first, so nearer cups stand in front
                at.forEachIndexed { i, (dx, dy) ->
                    for (side in 0..1) {
                        val k = 1f - dy * 0.07f; val p = Offset(w * (if (side == 0) 0.3f else 0.7f) + dx * r * 2.15f * k, h * 0.7f - dy * r * 1.5f)
                        if (cups[side] shr bit[i] and 1 == 1) cup(p, r * k, side) else drawOval(Color.White.copy(alpha = 0.25f), p + Offset(-r * 0.7f, r * 1.1f), Size(r * 1.4f, r * 0.62f), style = Stroke(2f))
                    }
                }
            }
            Kind.DARTS -> {
                val r = size.height * 0.46f; val c = Offset(if (s == null) size.width / 2 else r + size.width * 0.05f, size.height * 0.48f); val sx = 0.94f
                drawOval(Color.Black.copy(alpha = 0.4f), c + Offset(-r * sx + r * 0.16f, -r + r * 0.18f), Size(r * 2 * sx, r * 2))
                for (k in 6 downTo 1) drawOval(Color(0xFF2A2F42), c + Offset(-r * sx + r * 0.022f * k, -r + r * 0.008f * k), Size(r * 2 * sx, r * 2))
                scale(sx, 1f, c) {
                    drawCircle(Color(0xFF16181F), r, c)
                    for (i in 0 until 20) {
                        val a = (i - 0.5f) * 18f - 90f; val dark = i % 2 == 0
                        fun wedge(k: Float, col: Color) = drawArc(col, a, 18f, true, c - Offset(r * k, r * k), Size(r * k * 2, r * k * 2))
                        val lit = if (dark) Color(0xFFE63950) else Color(0xFF12A36B); val base = if (dark) Color(0xFF1B1D26) else Color(0xFFF3E6C8)
                        wedge(0.9f, lit); wedge(0.82f, base); wedge(0.58f, lit); wedge(0.5f, base)
                    }
                    drawCircle(Color(0xFF12A36B), r * 0.11f, c); drawCircle(Color(0xFFE63950), r * 0.055f, c)
                    drawCircle(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent, Color.Black.copy(alpha = 0.25f)), c - Offset(r, r), c + Offset(r, r)), r, c)
                }
                // One stuck near the middle, tail toward you
                val tip = c + Offset(r * 0.05f, -r * 0.28f); val tail = tip + Offset(r * 0.5f, r * 0.34f); val whose = s?.last ?: 0
                drawLine(Color.Black.copy(alpha = 0.35f), tip + Offset(r * 0.04f, r * 0.06f), tail + Offset(r * 0.02f, r * 0.2f), r * 0.06f, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(Color(0xFFD7DCE8), tip, tip + (tail - tip) * 0.4f, r * 0.03f); drawLine(Color(0xFF8B93A7), tip + (tail - tip) * 0.3f, tip + (tail - tip) * 0.75f, r * 0.075f, androidx.compose.ui.graphics.StrokeCap.Round)
                fun fin(a: Offset, b: Offset, col: Color) = drawPath(Path().apply { val f = tip + (tail - tip) * 0.72f; moveTo(f.x, f.y); lineTo(tail.x + a.x * r, tail.y + a.y * r); lineTo(tail.x + b.x * r, tail.y + b.y * r); close() }, col)
                fin(Offset(-0.05f, 0.15f), Offset(0.1f, 0.05f), darks[whose]); fin(Offset(0.02f, -0.17f), Offset(0.12f, 0.04f), players[whose])
                s?.left?.forEachIndexed { i, n -> words("$n", Offset(size.width * 0.78f, size.height * (0.3f + 0.42f * i)), size.height * 0.27f, players[i]) }
            }
            Kind.WORDS -> {
                if (s != null && s.winner != null) s.scores.forEachIndexed { i, n -> words("%,d".format(n), Offset(size.width / 2, size.height * (0.3f + 0.4f * i)), size.height * 0.27f, players[i]) }
                else {
                    val t = minOf(size.height * 0.4f, size.width * 0.225f); val gap = t * 0.14f; val deep = t * 0.14f; val o = Offset((size.width - t * 4 - gap * 3) / 2, (size.height - t * 2 - gap - deep) / 2)
                    (if (s == null) "WORDHUNT" else "????????").forEachIndexed { i, ch ->
                        // Raised blocks; the first word stands up higher
                        val lit = s == null && i < 4; val p = o + Offset((i % 4) * (t + gap), (i / 4) * (t + gap) - if (lit) deep * 0.6f else 0f); val d = if (lit) deep * 1.6f else deep
                        drawRoundRect(Color.Black.copy(alpha = 0.3f), p + Offset(t * 0.05f, d + t * 0.07f), Size(t, t), CornerRadius(t * 0.22f))
                        drawRoundRect(if (lit) Color(0xFF11813D) else Color(0xFF94683A), p, Size(t, t + d), CornerRadius(t * 0.22f))
                        drawRoundRect(Brush.verticalGradient(if (lit) listOf(Color(0xFFB4FFCB), Color(0xFF3DDC7A)) else listOf(Color(0xFFFFF3D6), Color(0xFFE6C48C)), p.y, p.y + t), p, Size(t, t), CornerRadius(t * 0.22f))
                        words("$ch", p + Offset(t / 2, t / 2), t * 0.6f, Color(0xFF3A2813))
                    }
                }
            }
            else -> {}
        }
    }
}

/** The games that aren't drawn from their link: pictures taken from the games themselves. */
private val pictures = mapOf(
    Kind.POOL to R.drawable.game_pool,
    Kind.GOLF to R.drawable.game_golf,
    Kind.HOOPS to R.drawable.game_hoops,
    Kind.ARCHERY to R.drawable.game_archery,
    Kind.SEA to R.drawable.game_sea,
    Kind.KNOCK to R.drawable.game_knock,
    Kind.CHESS to R.drawable.game_chess,
    Kind.CHECKERS to R.drawable.game_checkers,
    Kind.REVERSI to R.drawable.game_reversi,
    Kind.MANCALA to R.drawable.game_mancala,
    Kind.DOTS to R.drawable.game_dots,
    Kind.FIVE to R.drawable.game_five,
    Kind.FILLER to R.drawable.game_filler,
    Kind.ANAGRAMS to R.drawable.game_anagrams,
)

private val darks = listOf(Color(0xFFA3142C), Color(0xFFB87400))
private val lights = listOf(Color(0xFFFFC0C6), Color(0xFFFFF3B8))
private fun DrawScope.disc(p: Offset, r: Float, who: Int) {
    drawCircle(Brush.linearGradient(listOf(lights[who], players[who], darks[who]), p - Offset(r, r), p + Offset(r, r)), r, p)
    drawCircle(Brush.linearGradient(listOf(darks[who].copy(alpha = 0.7f), players[who], lights[who]), p - Offset(r, r) * 0.7f, p + Offset(r, r) * 0.7f), r * 0.66f, p)
}
/** A cup standing on the table; [p] = the middle of its rim. */
private fun DrawScope.cup(p: Offset, r: Float, who: Int) {
    val h = r * 1.75f; val b = r * 0.72f; val flat = 0.42f
    drawOval(Color.Black.copy(alpha = 0.3f), p + Offset(-b * 0.6f, h - b * flat), Size(b * 2.9f, b * flat * 2.2f))
    val body = Path().apply { moveTo(p.x - r, p.y); lineTo(p.x - b, p.y + h); quadraticTo(p.x, p.y + h + b * flat * 1.5f, p.x + b, p.y + h); lineTo(p.x + r, p.y); close() }
    drawPath(body, Brush.horizontalGradient(0f to darks[who], 0.28f to lights[who], 0.5f to players[who], 1f to darks[who], startX = p.x - r, endX = p.x + r))
    drawOval(Color.White, p - Offset(r * 1.04f, r * flat * 1.04f), Size(r * 2.08f, r * flat * 2.08f))
    drawOval(Color(0xFF8D97B0), p - Offset(r * 0.86f, r * flat * 0.86f), Size(r * 1.72f, r * flat * 1.72f))
    drawOval(Color(0xFF3F9BE8), p + Offset(-r * 0.78f, -r * flat * 0.5f), Size(r * 1.56f, r * flat * 1.3f))
}
private fun remember0(moves: String): List<List<Int>> = Games.board(moves) ?: List(7) { emptyList() }
private fun DrawScope.drawText(m: androidx.compose.ui.text.TextLayoutResult, at: Offset) = with(androidx.compose.ui.text.TextPainter) { drawContext.canvas.save(); drawContext.canvas.translate(at.x, at.y); paint(drawContext.canvas, m); drawContext.canvas.restore() }

/** A turn that came in live has no text of its own to tap, so it waits here, above the text box. */
@Composable
fun LiveGameBar(live: List<Games.Live>, cards: Map<String, Games.View>, them: String, onOpen: (GameHost.Open) -> Unit) {
    val g = live.filter { it.live && it.state != null }.sortedByDescending { it.at }.firstOrNull { l ->
        val s = l.state!!; val noCard = cards.values.none { it.state.kind == s.kind && it.state.id == s.id }
        if (s.winner != null) s.last != l.me && !l.seen else l.myTurn || (noCard && System.currentTimeMillis() - l.at < 86_400_000L)
    } ?: return
    val s = g.state!!; val role = Games.role(s, g.me); val src = remember { MutableInteractionSource() }
    val status = when (role) { Role.PLAY -> "Your turn"; Role.WON -> "You won"; Role.LOST -> "$them won"; Role.TIE -> "It's a tie"; else -> "Waiting for $them" }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).pressScale(src, 0.97f).clip(RoundedCornerShape(18.dp)).background(nightSky)
        .clickable(src, null, onClickLabel = "Open the game") { onOpen(GameHost.Open(g.chat, g.code, them, s.last == g.me)) }.padding(start = 10.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        GameArt(s, Modifier.size(58.dp, 44.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(s.kind.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(status, color = Color.White.copy(alpha = 0.72f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PlayPill(if (role == Role.PLAY) "Play" else if (role == Role.WAITING) "Open" else "See it", calm = role != Role.PLAY)
    }
}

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
    var live by remember { mutableStateOf(LiveGames.on(ctx)) }
    LaunchedEffect(Unit) { up = GameLog.pageIsUp(ctx) }
    ModalBottomSheet(onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Play a game", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                if (won + lost > 0) Text("You $won, $them $lost", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
            Kind.entries.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { k ->
                        val src = remember { MutableInteractionSource() }
                        Column(Modifier.weight(1f).pressScale(src, 0.95f).clip(RoundedCornerShape(18.dp)).background(nightSky)
                            .clickable(src, null, onClickLabel = k.how) { onDismiss(); GameHost.open = GameHost.Open(key, "new-${k.id}", them, false) }.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            GameArt(null, Modifier.fillMaxWidth().height(66.dp), k)
                            Spacer(Modifier.height(7.dp))
                            Text(k.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 0.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            if (!Phone.isGroupKey(key)) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .toggleable(live, role = androidx.compose.ui.semantics.Role.Switch) { live = it; LiveGames.setOn(ctx, it) }.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Play live", style = MaterialTheme.typography.bodyMedium)
                    Text("After the first text, turns go straight to them. Moves pass through public relays, locked so only you two can read them", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.material3.Switch(live, null)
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
        if (!LiveGames.send(ctx, g.key, code, GameLog.replyTo(ctx), Hub.settings.value.undoSeconds * 1000L)) close()
    }
    BackHandler { close() }
    // Live turns go into the open page. It can't reach the internet itself.
    var web by remember(g) { mutableStateOf<WebView?>(null) }
    LaunchedEffect(g) {
        Games.decode(g.code)?.let { LiveGames.seen(ctx, it.name) }
        LiveGames.events.collect { e -> if (e.chat == g.key) { web?.evaluateJavascript("window.orbitLive&&orbitLive.${e.js}", null); LiveGames.games.value.filterValues { it.chat == g.key && it.state?.winner != null }.keys.forEach { LiveGames.seen(ctx, it) } } }
    }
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
    val info = remember(g) { JSONObject().put("them", if (g.them == "them") "" else g.them).put("waiting", g.waiting).put("live", !Phone.isGroupKey(g.key) && LiveGames.on(ctx)).put("top", top.toInt()).put("bottom", bottom.toInt()).toString() }
    Box(Modifier.fillMaxSize().graphicsLayer { val v = shown.value; alpha = v.coerceIn(0f, 1f); translationY = (1f - v) * size.height * 0.12f; val k = 0.94f + 0.06f * v; scaleX = k; scaleY = k }.background(Night)) {
        androidx.compose.runtime.key(g) {
            AndroidView(modifier = Modifier.fillMaxSize(), factory = { c ->
                WebView(c).apply {
                    web = this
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
            }, onRelease = { web = null; it.destroy() })
        }
    }
}
