package com.yatesv.contacthub.phone

import android.app.KeyguardManager
import android.content.Context
import android.provider.CallLog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.Birthdays
import com.yatesv.contacthub.data.CallEntry
import com.yatesv.contacthub.data.Games
import com.yatesv.contacthub.data.Geo
import com.yatesv.contacthub.data.Looks
import com.yatesv.contacthub.data.Msg
import com.yatesv.contacthub.data.Quote
import com.yatesv.contacthub.data.Settings
import com.yatesv.contacthub.ui.ChatData0
import com.yatesv.contacthub.ui.Motion
import com.yatesv.contacthub.ui.numberKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What you'd want to know before picking up: where you two left off. */
data class CallBrief(val texts: List<Msg>, val facts: List<String>) {
    val empty get() = texts.isEmpty() && facts.isEmpty()
}

object CallBriefs {
    /**
     * Whether anything private may show while the phone rings. A locked phone in someone else's hands
     * shouldn't tell them more than your notifications already do, so it follows the phone's own setting for those.
     */
    fun mayShow(s: Settings, hiddenChat: Boolean, locked: Boolean, lockScreenShowsContent: Boolean): Boolean =
        s.callTexts && !hiddenChat && !s.hidePreviews && (!locked || (lockScreenShowsContent && !s.appLock))

    /** The short lines on top, most useful first. [msgs] oldest first, [calls] newest first. */
    fun facts(msgs: List<Msg>, calls: List<CallEntry>, private: Boolean, known: Boolean, birthday: Boolean = false, place: String = "", note: String = "",
              now: Long = System.currentTimeMillis()): List<String> = buildList {
        if (birthday) add("🎂 It's their birthday")
        val last = msgs.lastOrNull(); val call = calls.firstOrNull()
        if (private) {
            Games.views(msgs, false, com.yatesv.contacthub.engine.LiveGames.games.value.values).values.lastOrNull { it.role == Games.Role.PLAY }?.let { add("${it.state.kind.emoji} It's your turn in ${it.state.kind.title.lowercase()}") }
            if (last != null) add(if (last.outgoing) "💬 You texted ${Geo.ago(last.date, now)}" else "💬 Texted you ${Geo.ago(last.date, now)}")
        }
        if (call != null) add(when {
            call.type == CallLog.Calls.MISSED_TYPE -> "📞 You missed their call ${Geo.ago(call.date, now)}"
            call.duration > 0 -> "📞 Talked ${Geo.ago(call.date, now)}" + if (call.duration >= 60) " for ${call.duration / 60} min" else ""
            else -> "📞 Last call ${Geo.ago(call.date, now)}"
        })
        if (private && place.isNotBlank()) add("📍 $place")
        if (private && note.isNotBlank()) add("📝 ${note.lineSequence().first().take(80)}")
        if (!known && call == null && last == null) add("👋 Never called or texted you before")
    }.take(4)

    /** How many lines and texts fit in [room] dp: the top line and their latest text first, then the rest by turns. */
    fun fit(room: Float, facts: Int, texts: Int): Pair<Int, Int> {
        var f = 0; var t = 0
        fun height(f: Int, t: Int) = 26 + f * 22 + t * 34 + if (f > 0 && t > 0) 6 else 0
        while (true) {
            val line = f < facts && height(f + 1, t) <= room; val text = t < texts && height(f, t + 1) <= room
            if (line && (f <= t || !text)) f++ else if (text) t++ else return f to t
        }
    }

    suspend fun load(ctx: Context, number: String): CallBrief = withContext(Dispatchers.IO) {
        if (number.isBlank()) return@withContext CallBrief(emptyList(), emptyList())
        val key = numberKey(number); val s = Hub.settings.value; val dao = Hub.db.dao()
        val hidden = runCatching { dao.meta(key)?.hidden == true }.getOrDefault(true)
        val locked = ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false
        val shows = android.provider.Settings.Secure.getInt(ctx.contentResolver, "lock_screen_allow_private_notifications", 0) == 1
        val private = mayShow(s, hidden, locked, shows)
        val msgs = runCatching { ChatData0.load(key, 12).msgs }.getOrDefault(emptyList())
        val calls = runCatching { Hub.contacts.calls(number, 5) }.getOrDefault(emptyList())
        val extra = runCatching { dao.extra(key) }.getOrNull()
        val place = if (!private || !s.l360Enabled) "" else Hub.l360.memberFor(number, extra?.life360Id.orEmpty())
            ?.takeIf { System.currentTimeMillis() - it.updated < 3_600_000 }?.let { if (it.driving) "Driving right now" else it.place.takeIf { p -> p.isNotBlank() }?.let { p -> "At $p" } }.orEmpty()
        // A hidden chat stays hidden: not even "never texted you"
        CallBrief(
            if (private) msgs.takeLast(3) else emptyList(),
            facts(if (hidden) emptyList() else msgs, calls, private, known = hidden || Hub.contacts.cached(number) != null,
                birthday = extra?.birthday?.let { Birthdays.isToday(it) } == true, place = place, note = if (private) Hub.orbit.callNotes(number).firstOrNull()?.text.orEmpty() else ""))
    }
}

/** The card itself. Takes the room it gets: on a small screen the older texts drop out first. */
@Composable
internal fun CallBriefCard(b: CallBrief?, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val scale = LocalDensity.current.fontScale
        val room = maxHeight.value / scale
        val (nf, nt) = CallBriefs.fit(room, b?.facts?.size ?: 0, b?.texts?.size ?: 0)
        val facts = b?.facts.orEmpty().take(nf); val texts = b?.texts.orEmpty().takeLast(nt)
        AnimatedVisibility(facts.isNotEmpty() || texts.isNotEmpty(), enter = fadeIn(Motion.spec(Motion.Cat.CALLS)) + scaleIn(Motion.spec(Motion.Cat.CALLS), 0.92f)) {
            Column(Modifier.widthIn(max = 340.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.13f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp)).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                facts.forEach { Text(it, color = Color.White.copy(alpha = 0.92f), fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (facts.isNotEmpty() && texts.isNotEmpty()) Box(Modifier.padding(top = 2.dp))
                texts.forEach { m ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.outgoing) Alignment.CenterEnd else Alignment.CenterStart) {
                        Text(Looks.label(Quote.split(m.body).second.trim(), m.outgoing).replace('\n', ' ').ifBlank { "📷 Photo" },
                            Modifier.widthIn(max = 250.dp).clip(RoundedCornerShape(15.dp)).background(if (m.outgoing) Color(Hub.settings.value.accent).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.2f)).padding(horizontal = 12.dp, vertical = 6.dp),
                            color = Color.White, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
