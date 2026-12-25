package com.yatesv.contacthub.ui

import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.Memories
import com.yatesv.contacthub.data.Phone
import com.yatesv.contacthub.data.Wrapped
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val skies = listOf(
    Color(0xFF2B1055) to Color(0xFF7597DE), Color(0xFF0F2027) to Color(0xFF2C7A7B), Color(0xFF42047E) to Color(0xFFD9418C), Color(0xFF16222A) to Color(0xFF3A6EA5),
    Color(0xFF0B0B2B) to Color(0xFF4B2C83), Color(0xFF3A1C71) to Color(0xFFD76D77), Color(0xFF093028) to Color(0xFF237A57), Color(0xFF200122) to Color(0xFF8E1B5E), Color(0xFF000428) to Color(0xFF1F5FA8))

/** Your year with one person, one card at a time. Opened from their contact page. */
@Composable
fun WrappedScreen(number: String, year: Int) {
    val name = Hub.contacts.cached(number)?.name ?: Phone.pretty(number)
    var w by remember { mutableStateOf<Wrapped?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(number, year) {
        w = withContext(Dispatchers.Default) { runCatching { Memories.wrapped(ContactFacts.lines(number), Hub.contacts.calls(number, 5000), year) }.getOrNull() }; loaded = true
    }
    val x = w
    if (x == null) Box(Modifier.fillMaxSize().background(skies[0].first), contentAlignment = Alignment.Center) {
        if (!loaded) CircularProgressIndicator(color = Color.White) else Text("Not enough texts in $year yet", color = Color.White)
        IconButton({ Nav.back() }, Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)) { Icon(Icons.Default.Close, "Close", tint = Color.White) }
    } else WrappedCards(x, name, Hub.contacts.cached(number)?.photo)
}

private fun month(i: Int) = java.text.DateFormatSymbols.getInstance().months[i]
private fun hour(ms: Long) = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(ms))
private fun date(ms: Long, utc: Boolean = false) = java.text.SimpleDateFormat("MMMM d", java.util.Locale.getDefault()).apply { if (utc) timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(ms))
fun minutesText(m: Int) = when { m < 1 -> "under a minute"; m == 1 -> "1 minute"; m < 60 -> "$m minutes"; m < 120 -> "about an hour"; else -> "about ${(m + 30) / 60} hours" }

@Composable
fun WrappedCards(w: Wrapped, name: String, photo: String?, start: Int = 0) {
    val first = name.substringBefore(' ')
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val soFar = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) == w.year
    // Only cards with something to say
    val cards: List<@Composable () -> Unit> = buildList {
        add { Avatar(name, photo, 128.dp); Gap(24); Small("You & $first"); Big("${w.year}"); Small(if (soFar) "wrapped, so far" else "wrapped") }
        add {
            Small("You two sent"); Count(w.total); Small("messages" + if (w.photos > 0) " and ${"%,d".format(w.photos)} photos" else ""); Gap(28)
            Split(w.mine, w.theirs, first)
        }
        if (w.emojis.isNotEmpty()) add {
            Small("Your emoji of the year"); Gap(8); Text(w.emojis[0].first, fontSize = 110.sp); Small("${"%,d".format(w.emojis[0].second)} times"); Gap(20)
            if (w.emojis.size > 1) Text(w.emojis.drop(1).joinToString("   ") { it.first }, fontSize = 34.sp)
            if (w.myEmoji != null && w.theirEmoji != null && w.myEmoji != w.theirEmoji) { Gap(20); Small("You: ${w.myEmoji}    $first: ${w.theirEmoji}") }
        }
        add {
            val top = w.months.indices.maxBy { w.months[it] }
            Small("Your biggest month was"); Big(month(top)); Gap(24); Months(w.months, top); Gap(24)
            Small("Biggest day: ${date(w.busiestDay, utc = true)}, with ${"%,d".format(w.busiestDayCount)} messages")
        }
        if (w.lateNight >= 5) w.latest?.let { l -> add {
            Text("🌙", fontSize = 72.sp); Gap(12); Count(w.lateNight); Small("texts between midnight and 5 AM"); Gap(28); Small("The latest night was ${date(l.date)}. At ${hour(l.date)}, ${if (l.mine) "you" else first} wrote:")
            if (l.body.isNotBlank()) Quote(l.body)
        } }
        if (w.myReply != null && w.theirReply != null) add {
            Small("When $first texts, you answer in"); Big(minutesText(w.myReply)); Gap(28); Small("$first answers you in"); Big(minutesText(w.theirReply)); Gap(20)
            Small(if (w.myReply == w.theirReply) "Perfectly in sync" else if (w.myReply < w.theirReply) "You're the fast one" else "$first is the fast one")
        }
        if (w.myWord != null && w.theirWord != null) add { Small("Your word"); Big(w.myWord); Gap(28); Small("$first's word"); Big(w.theirWord) }
        if (w.calls > 0) add { Text("📞", fontSize = 72.sp); Gap(12); Big(talkTime(w.talkSeconds)); Small("on the phone, over ${w.calls} call${if (w.calls == 1) "" else "s"}"); Gap(24); Small("Longest: ${talkTime(w.longestCall)}") }
        add { Small("Your year opened on ${date(w.first.date)}"); if (w.first.body.isNotBlank()) Quote(w.first.body) else Small("with a photo"); Gap(28); Small("and your best streak was"); Big("${w.streak} days 🔥") }
        add { Summary(w, name, photo, first) }
    }
    val pager = rememberPagerState(start) { cards.size }
    val layer = rememberGraphicsLayer()
    fun move(by: Int) { val to = pager.currentPage + by; if (to in cards.indices) scope.launch { if (Motion.enabled()) pager.animateScrollToPage(to) else pager.scrollToPage(to) } else if (to >= cards.size) Nav.back() }
    Box(Modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.fillMaxSize().semantics { contentDescription = "${w.year} with $name, ${cards.size} cards" }) { i ->
            val last = i == cards.lastIndex
            Box(Modifier.fillMaxSize()
                // Tap the right side for the next card, the left third to go back
                .pointerInput(i) { detectTapGestures { move(if (it.x < size.width / 3) -1 else 1) } }
                .then(if (last) Modifier.drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawContent() } else Modifier)
                .background(Brush.linearGradient(listOf(skies[i % skies.size].first, skies[i % skies.size].second), Offset.Zero, Offset.Infinite)).stars(i), contentAlignment = Alignment.Center) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) { cards[i]() }
            }
        }
        Column(Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                cards.indices.forEach { i -> Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = if (i <= pager.currentPage) 0.95f else 0.3f))) }
            }
            IconButton({ Nav.back() }, Modifier.align(Alignment.End)) { Icon(Icons.Default.Close, "Close", tint = Color.White) }
        }
        if (pager.currentPage == cards.lastIndex) Button({
            scope.launch {
                runCatching {
                    val bmp = layer.toImageBitmap().asAndroidBitmap()
                    val f = withContext(Dispatchers.IO) { File(ctx.cacheDir, "wrapped").apply { mkdirs() }.resolve("wrapped.png").also { o -> o.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } } }
                    val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share"))
                }.onFailure { Hub.banner.value = "Couldn't make the picture" }
            }
        }, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp), colors = ButtonDefaults.buttonColors(Color.White, Color.Black)) {
            Icon(Icons.Default.Share, null, Modifier.size(18.dp)); Text("Share", Modifier.padding(start = 8.dp))
        }
    }
}

/** A few still stars, different on every card. */
private fun Modifier.stars(seed: Int) = drawBehind {
    val r = java.util.Random(seed * 31L + 7)
    repeat(46) { drawCircle(Color.White, (0.6f + r.nextFloat() * 1.6f) * density, Offset(r.nextFloat() * size.width, r.nextFloat() * size.height), alpha = 0.15f + r.nextFloat() * 0.5f) }
}

@Composable private fun Gap(h: Int) = Spacer(Modifier.height(h.dp))
@Composable private fun Small(t: String) = Text(t, color = Color.White.copy(alpha = 0.88f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
@Composable private fun Big(t: String) = Text(t, Modifier.padding(vertical = 4.dp), color = Color.White, fontSize = if (t.length > 14) 34.sp else if (t.length > 9) 44.sp else 58.sp,
    lineHeight = if (t.length > 14) 40.sp else 62.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
@Composable private fun Quote(t: String) = Text("“${t.trim()}”", Modifier.padding(top = 14.dp).clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 18.dp, vertical = 12.dp),
    color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 5, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)

/** A number that counts up when its card opens. */
@Composable
private fun Count(n: Int) {
    val a = remember { Animatable(if (Motion.enabled()) 0f else 1f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    Big("%,d".format((n * a.value).toInt()))
}

@Composable
private fun Split(mine: Int, theirs: Int, first: String) {
    val part = if (mine + theirs == 0) 0.5f else mine / (mine + theirs).toFloat()
    Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(Color.White.copy(alpha = 0.28f))) { Box(Modifier.fillMaxWidth(part).height(14.dp).background(Color.White)) }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) { Small("You ${"%,d".format(mine)}"); Small("$first ${"%,d".format(theirs)}") }
}

@Composable
private fun Months(m: List<Int>, top: Int) {
    val max = m.max().coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
        m.forEachIndexed { i, n ->
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight((n / max.toFloat()).coerceAtLeast(0.03f)).clip(RoundedCornerShape(5.dp)).background(Color.White.copy(alpha = if (i == top) 1f else 0.4f)))
                }
                Text(month(i).take(1), Modifier.padding(top = 4.dp), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun Summary(w: Wrapped, name: String, photo: String?, first: String) {
    Avatar(name, photo, 84.dp); Gap(12); Small("You & $first"); Big("${w.year}"); Gap(16)
    val rows = buildList {
        add("Messages" to "%,d".format(w.total)); if (w.emojis.isNotEmpty()) add("Top emoji" to w.emojis.take(3).joinToString(" ") { it.first })
        add("Biggest month" to month(w.months.indices.maxBy { w.months[it] })); add("Best streak" to "${w.streak} days")
        if (w.photos > 0) add("Photos" to "%,d".format(w.photos)); if (w.talkSeconds > 0) add("On the phone" to talkTime(w.talkSeconds))
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 20.dp, vertical = 10.dp)) {
        rows.forEach { (k, v) -> Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) { Text(k, Modifier.weight(1f), color = Color.White.copy(alpha = 0.8f)); Text(v, color = Color.White, fontWeight = FontWeight.Bold) } }
    }
    // No app name here: a shared card must not say it came from Orbit
    Gap(40)
}
