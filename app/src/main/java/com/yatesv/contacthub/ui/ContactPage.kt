package com.yatesv.contacthub.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.Attachment
import com.yatesv.contacthub.data.Birthdays
import com.yatesv.contacthub.data.CallEntry
import com.yatesv.contacthub.data.ContactExtra
import com.yatesv.contacthub.data.Geo
import com.yatesv.contacthub.data.HubLog
import com.yatesv.contacthub.data.Line
import com.yatesv.contacthub.data.Memories
import com.yatesv.contacthub.data.PastDay
import com.yatesv.contacthub.data.Phone
import com.yatesv.contacthub.data.Social
import com.yatesv.contacthub.data.Stats
import com.yatesv.contacthub.life360.L360Member
import com.yatesv.contacthub.phone.CallManager
import com.yatesv.contacthub.phone.CallRecordingsList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Everything a contact page shows that has to be read from the phone. */
class ContactFacts(
    val extra: ContactExtra, val birthday: String?, val blocked: Boolean, val calls: List<CallEntry>, val media: List<Pair<Long, Attachment>>,
    val messages: Int, val streak: Int, val lastTalked: Long, val years: List<Int>, val past: List<PastDay>,
) {
    /** The birthday typed here, or the one saved in Contacts */
    val bday get() = extra.birthday.ifBlank { birthday.orEmpty() }

    companion object {
        /** The last few people you looked at, so their page (and going back to it) is instant. */
        private val recent = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, ContactFacts>(16, 0.75f, true) {
            override fun removeEldestEntry(e: MutableMap.MutableEntry<String, ContactFacts>?) = size > 12
        })
        fun cached(number: String) = recent[Phone.norm(number)]
        fun update(number: String, f: ContactFacts) { recent[Phone.norm(number)] = f }

        suspend fun lines(number: String): List<Line> {
            val key = Phone.convKey(listOf(number))
            // Messages you deleted from Orbit stay gone
            val deleted = Hub.orbit.hiddenMsgs(key)
            return Memories.merge(Hub.sms.lines(Hub.sms.threadIdFor(key)), Hub.db.dao().local(key).map { Line("l:${it.id}", it.date, it.outgoing, it.body) }).filter { it.key !in deleted }
        }

        suspend fun load(number: String): ContactFacts = withContext(Dispatchers.IO) {
            val key = Phone.norm(number)
            val lines = runCatching { lines(number) }.getOrElse { HubLog.w("Contact", "history failed", it); emptyList() }
            val calls = Hub.contacts.calls(number)
            val tz = java.util.TimeZone.getDefault(); val now = System.currentTimeMillis()
            fun day(t: Long) = (t + tz.getOffset(t)) / 86_400_000L
            ContactFacts(
                Hub.db.dao().extra(key) ?: ContactExtra(key), Hub.contacts.cached(number)?.let { Hub.contacts.birthday(it.id) }, Hub.contacts.isBlocked(number), calls,
                runCatching { Hub.sms.media(Hub.sms.threadIdFor(Phone.convKey(listOf(number)))) }.getOrDefault(emptyList()),
                lines.size, Stats.streak(lines.mapTo(HashSet()) { day(it.date) }, day(now)), maxOf(lines.lastOrNull()?.date ?: 0, calls.maxOfOrNull { it.date } ?: 0),
                Memories.years(lines), Memories.onThisDay(lines, now),
            ).also { update(number, it) }
        }
    }

    fun with(e: ContactExtra = extra, block: Boolean = blocked) = ContactFacts(e, birthday, block, calls, media, messages, streak, lastTalked, years, past)
}

/** Facts for [number]: what's remembered right away, then a fresh read. [set] saves a change on screen and in the cache. */
@Composable
private fun rememberFacts(number: String): Pair<ContactFacts?, (ContactFacts) -> Unit> {
    var facts by remember(number) { mutableStateOf(ContactFacts.cached(number)) }
    LaunchedEffect(number) { facts = ContactFacts.load(number) }
    return facts to { f: ContactFacts -> facts = f; ContactFacts.update(number, f) }
}

private fun nameOf(number: String) = Hub.contacts.cached(number)?.name ?: Phone.pretty(number)

fun daysAgo(t: Long, now: Long = System.currentTimeMillis()): String {
    val tz = java.util.TimeZone.getDefault()
    val d = (now + tz.getOffset(now)) / 86_400_000L - (t + tz.getOffset(t)) / 86_400_000L
    return when { d <= 0 -> "today"; d == 1L -> "yesterday"; d < 14 -> "$d days ago"; d < 60 -> "${d / 7} weeks ago"; d < 730 -> "${d / 30} months ago"; else -> "${d / 365} years ago" }
}

private fun callLine(c: CallEntry) = when (c.type) {
    CallLog.Calls.MISSED_TYPE -> "Missed"; CallLog.Calls.REJECTED_TYPE -> "Declined"; CallLog.Calls.BLOCKED_TYPE -> "Blocked"
    else -> if (c.duration > 0) talkTime(c.duration) else "No answer"
} + " · " + daysAgo(c.date)

private fun placeLine(m: L360Member): String {
    val mock = com.yatesv.contacthub.engine.MockStore.state.value.let { if (it.active) it.here else null }
    val me = Hub.l360.me()
    val dist = if (m.lat == null || m.lng == null) null else if (mock != null) Geo.miles(mock.lat, mock.lng, m.lat, m.lng)
        else if (me?.lat != null && me.lng != null) Geo.miles(me.lat, me.lng, m.lat, m.lng) else null
    return listOfNotNull(m.place.ifBlank { null }, dist?.let { "%.1f mi".format(it) }, if (m.driving) "Driving" else null).joinToString(" · ").ifBlank { "Shared" }
}

private fun directions(ctx: Context, m: L360Member?) {
    // Google Maps if installed, otherwise any maps app or the browser
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${m?.lat},${m?.lng}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .recoverCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${m?.lat},${m?.lng}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/**
 * A person's page, laid out like Settings: grouped rows that say what's in them, so most of the time you don't
 * have to open anything. Long lists (calls, photos, stats…) open on their own page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactScreen(number: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val contact = Hub.contacts.cached(number)
    val name = nameOf(number); val first = name.substringBefore(' ')
    val settings by Hub.settings.flow.collectAsState()
    val members by Hub.l360.members.collectAsState()
    val orbit by Hub.orbit.version.collectAsState()
    val (facts, setFacts) = rememberFacts(number)
    var editSocials by remember { mutableStateOf(false) }
    var editNotes by remember { mutableStateOf(false) }
    val extra = facts?.extra ?: ContactExtra(Phone.norm(number))
    fun save(e: ContactExtra) { facts?.let { setFacts(it.with(e = e)) }; scope.launch { Hub.db.dao().putExtra(e); Hub.changed() } }
    fun open(part: String) = Nav.go(Screen.ContactPart(number, part))

    // Fresh Life360 info when the page opens
    LaunchedEffect(number) {
        if (settings.l360Token.isNotBlank() && settings.l360Enabled && System.currentTimeMillis() - Hub.l360.lastSync > 60_000) Hub.l360.refresh(settings.l360Token)
    }
    // A call just ended and you tapped "Add note": go straight to it
    LaunchedEffect(Unit) { if (com.yatesv.contacthub.engine.CallNotes.pendingFor?.let { Phone.norm(it) == Phone.norm(number) } == true) open("calls") }
    val member = members.let { Hub.l360.memberFor(number, extra.life360Id) }
    val signedIn = settings.l360Token.isNotBlank()
    val ideas = remember(orbit, number) { Hub.orbit.ideas(number).filter { !it.done } }
    val untilBday = facts?.bday?.takeIf { it.isNotBlank() }?.let { Birthdays.daysUntil(it) }

    val scroll = rememberScrollState()
    // The big name has gone under the top bar: show it small up there instead
    var headerH by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val collapsed by remember { derivedStateOf { scroll.value > headerH } }
    val barColor = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(topBar = {
        TopAppBar(title = {
            AnimatedVisibility(collapsed,
                enter = fadeIn(Motion.spec(Motion.Cat.PAGES)) + slideInVertically(Motion.spec(Motion.Cat.PAGES)) { it / 2 },
                exit = fadeOut(Motion.spec(Motion.Cat.PAGES)) + slideOutVertically(Motion.spec(Motion.Cat.PAGES)) { it / 2 }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(name, contact?.photo, 32.dp)
                    Text(name, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }, navigationIcon = { IconButton({ Nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            // See-through over the header, filling in as the header scrolls away under it
            modifier = Modifier.drawBehind { drawRect(barColor, alpha = (scroll.value / headerH.toFloat()).coerceIn(0f, 1f)) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            actions = {
                if (contact != null) IconButton({
                    ctx.startActivity(Intent(Intent.ACTION_EDIT, ContactsContract.Contacts.getLookupUri(contact.id, contact.lookupKey))
                        .putExtra("finishActivityOnSaveCompleted", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Icon(Icons.Default.Edit, "Edit contact") }
                else IconButton({
                    ctx.startActivity(Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE)
                        .putExtra(ContactsContract.Intents.Insert.PHONE, number).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Icon(Icons.Default.PersonAdd, "Save contact") }
            })
    }) { pad ->
        Column(Modifier.padding(bottom = pad.calculateBottomPadding()).fillMaxSize().verticalScroll(scroll)) {
            // Header: soft tinted backdrop from their photo/color, big photo, name, quick actions
            Box(Modifier.fillMaxWidth()) {
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(memberColor(name).copy(alpha = 0.35f), MaterialTheme.colorScheme.background))))
                if (contact?.photo != null) AsyncImage(contact.photo, null, Modifier.matchParentSize().blur(40.dp).graphicsLayer { alpha = 0.35f }, contentScale = ContentScale.Crop)
                Column(Modifier.fillMaxWidth().padding(top = pad.calculateTopPadding(), bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    // Photo shrinks and fades a little as you scroll down
                    Avatar(name, contact?.photo, 104.dp, sharedKey = Phone.convKey(listOf(number)), modifier = Modifier.graphicsLayer {
                        val shrink = (scroll.value / 600f).coerceIn(0f, 0.35f)
                        scaleX = 1f - shrink; scaleY = 1f - shrink; alpha = 1f - shrink; translationY = scroll.value * 0.3f
                    })
                    Text(name, Modifier.padding(start = 24.dp, end = 24.dp, top = 10.dp).onGloballyPositioned { headerH = (it.positionInParent().y + it.size.height).toInt() },
                        style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                    val under = listOfNotNull(Phone.pretty(number).takeIf { it != name }, facts?.lastTalked?.takeIf { it > 0 }?.let { "talked ${daysAgo(it)}" }).joinToString("  ·  ")
                    Text(under, Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Copy number") { copy(ctx, Phone.pretty(number)); Hub.banner.value = "Number copied" }.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuickAction(Icons.AutoMirrored.Filled.Chat, "message") { Nav.go(Screen.Chat(Phone.convKey(listOf(number)))) }
                        QuickAction(Icons.Default.Call, "call") { CallManager.place(ctx, number) }
                        QuickAction(Icons.Default.Videocam, "video") { CallManager.place(ctx, number, video = true) }
                        QuickAction(Icons.Default.Directions, "directions", enabled = member?.lat != null) { directions(ctx, member) }
                    }
                }
            }

            Column(Modifier.animateContentSize(Motion.spec(Motion.Cat.LISTS))) {
                // Only when it matters: a birthday coming up, with what you saved for it
                if (untilBday != null && untilBday <= 14) SettingsGroup {
                    PageRow(if (untilBday == 0) "It's $first's birthday 🎉" else "$first's birthday ${if (untilBday == 1) "is tomorrow" else "is in $untilBday days"}", null, Icons.Default.Cake, Color(0xFFEC407A),
                        subtitle = if (ideas.isEmpty()) "Add a gift idea" else "Ideas: " + ideas.joinToString(", ") { it.text }) { open("ideas") }
                }

                val media = facts?.media.orEmpty()
                SettingsGroup {
                    val onMap = member?.lat != null && member.lng != null
                    PageRow("Location", when { member != null && onMap -> placeLine(member); member != null -> "Not sharing"; signedIn -> "Link"; else -> "Set up" }, Icons.Default.LocationOn, Color(0xFF7B61FF)) {
                        if (signedIn) open("location") else Nav.go(Screen.SettingsPage("life360"))
                    }
                    PageRow("Calls", facts?.let { f -> f.calls.maxByOrNull { it.date }?.let(::callLine) ?: "None yet" }, Icons.Default.Call, Color(0xFF34A853)) { open("calls") }
                    PageRow("Photos & videos", facts?.let { if (media.isEmpty()) "None yet" else "%,d".format(media.size) }, Icons.Default.PhotoLibrary, Color(0xFF1E88E5)) { open("photos") }
                    if (media.isNotEmpty()) PhotoStrip(media.map { it.second })
                }

                SettingsGroup {
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        SocialButton(Social.INSTAGRAM, extra.instagram) { Nav.go(Screen.SocialSearch(number, Social.INSTAGRAM)) }
                        SocialButton(Social.SNAPCHAT, extra.snapchat) { Nav.go(Screen.SocialSearch(number, Social.SNAPCHAT)) }
                        SocialButton(Social.TIKTOK, extra.tiktok) { Nav.go(Screen.SocialSearch(number, Social.TIKTOK)) }
                    }
                    TextButton({ editSocials = true }, Modifier.padding(start = 6.dp)) { Text("Type or paste a username") }
                }

                if (facts != null && facts.messages > 0) Section("You & $first") {
                    facts.years.firstOrNull()?.let { y ->
                        PageRow("Wrapped", "Your $y", Icons.Default.AutoAwesome, Color(0xFFD81B60), own = true) { Nav.go(Screen.Wrapped(number, y)) }
                    }
                    PageRow("On this day", facts.past.firstOrNull()?.let { (if (it.exact) "" else "About ") + if (it.yearsAgo == 1) "1 year ago" else "${it.yearsAgo} years ago" } ?: "Nothing today",
                        Icons.Default.History, Color(0xFFF4511E), own = facts.past.any { it.exact }) { open("memories") }
                    PageRow("Stats", "%,d texts".format(facts.messages) + if (facts.streak > 1) " · ${facts.streak} 🔥" else "", Icons.Default.BarChart, Color(0xFF00897B)) { open("stats") }
                }

                Section("Remember") {
                    PageRow("Birthday", facts?.let { if (it.bday.isBlank()) "Add" else birthdayText(it.bday).substringBefore(" · turns") }, Icons.Default.Cake, Color(0xFFEC407A)) { editNotes = true }
                    PageRow("Gift & plan ideas", when (ideas.size) { 0 -> "Add"; 1 -> ideas[0].text; else -> "${ideas.size} ideas" }, Icons.Default.CardGiftcard, Color(0xFFFB8C00)) { open("ideas") }
                    PageRow("Notes", if (extra.notes.isBlank()) "Add" else null, Icons.AutoMirrored.Filled.StickyNote2, Color(0xFFFBC02D), subtitle = extra.notes.takeIf { it.isNotBlank() }) { editNotes = true }
                }

                Section("Options") {
                    NudgeRow(number)
                    SwitchRow("Priority contact", "Comes through Do Not Disturb and shows on the widget", extra.priority) { save(extra.copy(priority = it)) }
                    SwitchRow("Block", if (facts?.blocked == true) "Calls and texts are blocked" else "Stop calls and texts from this number", facts?.blocked == true) {
                        if (Hub.contacts.setBlocked(number, it)) facts?.let { f -> setFacts(f.with(block = it)) } else Hub.banner.value = "Make Orbit your default phone app to block numbers."
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
    if (editSocials) SocialsDialog(extra, onDone = { editSocials = false }) { save(it); editSocials = false }
    if (editNotes) NotesDialog(extra, facts?.birthday, onDone = { editNotes = false }) { save(it); editNotes = false }
}

/** The newest four photos, right in the row's group. */
@Composable
private fun PhotoStrip(items: List<Attachment>) {
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.take(4).forEach { a ->
            Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .mediaBounds(a.uri).clickable(onClickLabel = "Open") { MediaViewer.gallery = items.asReversed(); MediaViewer.show(a) }) {
                AsyncImage(a.uri, "Photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (a.mime.startsWith("video")) Icon(Icons.Default.PlayCircle, "Video", Modifier.align(Alignment.Center).size(26.dp), tint = Color.White)
            }
        }
        repeat(4 - items.take(4).size) { Spacer(Modifier.weight(1f)) }
    }
}

private val partTitles = mapOf("location" to "Location", "calls" to "Calls", "photos" to "Photos & videos", "stats" to "Stats", "memories" to "On this day", "ideas" to "Gift & plan ideas")

/** One part of a contact page, in full. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactPartScreen(number: String, part: String) {
    val (facts, setFacts) = rememberFacts(number)
    Scaffold(topBar = {
        TopAppBar(title = { Column { Text(partTitles[part].orEmpty()); Text(nameOf(number), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) } },
            navigationIcon = { IconButton({ Nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
            when (part) {
                "location" -> LocationPart(number, facts?.extra ?: ContactExtra(Phone.norm(number))) { e -> facts?.let { setFacts(it.with(e = e)) } }
                "calls" -> CallsPart(number, facts)
                "photos" -> if (facts != null) { if (facts.media.isEmpty()) EmptyState(Icons.Default.PhotoLibrary, "No photos yet", "Pictures you send each other show up here.") else PhotoGrid(facts.media) }
                "stats" -> StatsPart(number, facts)
                "memories" -> if (facts != null) MemoriesPart(number, facts)
                "ideas" -> IdeasPart(number, facts)
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun LocationPart(number: String, extra: ContactExtra, onExtra: (ContactExtra) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by Hub.settings.flow.collectAsState()
    val members by Hub.l360.members.collectAsState()
    val member = members.let { Hub.l360.memberFor(number, extra.life360Id) }
    var refreshing by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf(false) }
    if (member?.lat != null && member.lng != null) HubCard {
        Life360Card(member, refreshing,
            onOpen = {
                val i = ctx.packageManager.getLaunchIntentForPackage("com.life360.android.safetymapd") ?: Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.life360.android.safetymapd"))
                runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Hub.banner.value = "Couldn't open Life360" }
            },
            onRefresh = { scope.launch { refreshing = true; Hub.l360.requestUpdate(settings.l360Token, member); Hub.l360.refresh(settings.l360Token); refreshing = false } },
            onLink = { link = true })
    } else {
        EmptyState(Icons.Default.LocationOn, if (member == null) "Not linked yet" else "Not sharing right now",
            if (member == null) "Pick who they are in your Life360 circle." else "${member.name} has location sharing off or no signal.")
        SettingsGroup { PageRow(if (member == null) "Link a Life360 member" else "Link someone else") { link = true } }
    }
    member?.let { TrailCard(it.id) }
    if (link) AlertDialog(
        onDismissRequest = { link = false },
        title = { Text("Link Life360 member") },
        text = {
            fun pick(id: String) { val e = extra.copy(life360Id = id); onExtra(e); scope.launch { Hub.db.dao().putExtra(e); Hub.changed() }; link = false }
            Column {
                TextButton({ pick("") }) { Text("Match automatically by phone number") }
                members.filter { it.id != Hub.l360.meId }.forEach { m -> TextButton({ pick(m.id) }) { Text(m.name + if (m.id == extra.life360Id) "  ✓" else "") } }
                if (members.isEmpty()) Text("Sign in to Life360 in Settings first.")
            }
        },
        confirmButton = { TextButton({ link = false }) { Text("Close") } },
    )
}

@Composable
private fun CallsPart(number: String, facts: ContactFacts?) {
    CallNotesSection(number)
    CallRecordingsList(number)
    val calls = facts?.calls ?: return
    if (calls.isEmpty()) { EmptyState(Icons.Default.Call, "No calls yet", "Calls with ${nameOf(number)} show up here."); return }
    var shown by remember { mutableIntStateOf(30) }
    SectionTitle("History")
    HubCard {
        calls.take(shown).forEach { CallRow(it, showName = false) }
        if (calls.size > shown) TextButton({ shown += 50 }) { Text("Show more") }
    }
}

/** Every photo, split up by month. */
@Composable
private fun PhotoGrid(media: List<Pair<Long, Attachment>>) {
    val fmt = remember { java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault()) }
    var shown by remember { mutableIntStateOf(90) }
    val all = remember(media) { media.map { it.second }.asReversed() }
    media.take(shown).groupBy { fmt.format(java.util.Date(it.first)) }.forEach { (month, items) ->
        SectionTitle(month)
        Column(Modifier.padding(horizontal = 12.dp)) {
            items.chunked(3).forEach { row ->
                Row(Modifier.padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { (_, a) ->
                        Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .mediaBounds(a.uri).clickable(onClickLabel = "Open") { MediaViewer.gallery = all; MediaViewer.show(a) }) {
                            AsyncImage(a.uri, "Photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            if (a.mime.startsWith("video")) Icon(Icons.Default.PlayCircle, "Video", Modifier.align(Alignment.Center).size(28.dp), tint = Color.White)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    if (media.size > shown) TextButton({ shown += 90 }, Modifier.padding(horizontal = 12.dp)) { Text("Show more") }
}

@Composable
private fun StatsPart(number: String, facts: ContactFacts?) {
    if (facts == null) return
    HubCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stat("%,d".format(facts.messages), "messages"); Stat("${facts.streak} 🔥", "day streak")
            Stat("${facts.calls.size}", "calls"); Stat(talkTime(facts.calls.sumOf { it.duration }), "talk time")
        }
    }
    if (facts.messages > 0) RelationshipCard(number)
    if (facts.years.isNotEmpty()) Section("Wrapped") { facts.years.forEach { y -> PageRow("Your $y", null, Icons.Default.AutoAwesome, Color(0xFFD81B60)) { Nav.go(Screen.Wrapped(number, y)) } } }
}

@Composable
private fun MemoriesPart(number: String, facts: ContactFacts) {
    val key = Phone.convKey(listOf(number))
    val fmt = remember { java.text.SimpleDateFormat("EEEE, MMMM d, yyyy", java.util.Locale.getDefault()) }
    val clock = remember { java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()) }
    if (facts.past.isEmpty()) { EmptyState(Icons.Default.History, "Nothing from this day yet", "Check back tomorrow. This looks through past years of texts with ${nameOf(number)} still on your phone."); return }
    if (facts.past.none { it.exact }) Note("Nothing on this exact day, so here's the closest one from each year.")
    facts.past.forEach { p ->
        SectionTitle(if (p.yearsAgo == 1) "1 year ago" else "${p.yearsAgo} years ago")
        SettingsGroup {
            Text(fmt.format(java.util.Date(p.date)), Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val tz = java.util.TimeZone.getDefault(); fun day(t: Long) = (t + tz.getOffset(t)) / 86_400_000L
            val photos = facts.media.filter { day(it.first) == day(p.date) }.map { it.second }
            if (photos.isNotEmpty()) PhotoStrip(photos)
            p.lines.filter { it.body.isNotBlank() }.take(10).forEach { l ->
                Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open in chat") { Nav.openAt(key, l.key, l.body, l.date) }.padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = if (l.mine) Arrangement.End else Arrangement.Start) {
                    Column(Modifier.clip(RoundedCornerShape(16.dp)).background(if (l.mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 12.dp, vertical = 7.dp)) {
                        val color = if (l.mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        Text(l.body, color = color, maxLines = 6, overflow = TextOverflow.Ellipsis)
                        Text(clock.format(java.util.Date(l.date)), style = MaterialTheme.typography.labelSmall, color = color.copy(alpha = 0.7f))
                    }
                }
            }
            val more = p.lines.size - p.lines.filter { it.body.isNotBlank() }.take(10).size
            TextButton({ p.lines.first().let { Nav.openAt(key, it.key, it.body, it.date) } }, Modifier.padding(start = 6.dp, bottom = 4.dp)) { Text(if (more > 0) "Open that day · $more more" else "Open that day") }
        }
    }
}

@Composable
private fun IdeasPart(number: String, facts: ContactFacts?) {
    val v by Hub.orbit.version.collectAsState()
    val ideas = remember(v, number) { Hub.orbit.ideas(number).sortedBy { it.done } }
    var text by remember { mutableStateOf("") }
    fun add() { if (text.isNotBlank()) { Hub.orbit.addIdea(number, text); text = "" } }
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), placeholder = { Text("Something they'd like, or a plan") }, singleLine = true,
        shape = RoundedCornerShape(16.dp), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add() }),
        trailingIcon = { TextButton({ add() }, enabled = text.isNotBlank()) { Text("Add") } })
    if (ideas.isEmpty()) EmptyState(Icons.Default.CardGiftcard, "No ideas yet", "Write it down when they mention it. Only you see this.")
    else SettingsGroup {
        ideas.forEachIndexed { i, idea ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 56.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().clickable { Hub.orbit.setIdeaDone(number, idea.time, !idea.done) }.padding(start = 6.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(idea.done, { Hub.orbit.setIdeaDone(number, idea.time, it) })
                Text(idea.text, Modifier.weight(1f).padding(vertical = 12.dp), textDecoration = if (idea.done) TextDecoration.LineThrough else null,
                    color = if (idea.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                IconButton({ Hub.orbit.deleteIdea(number, idea.time) }) { Icon(Icons.Default.Close, "Delete idea", Modifier.size(18.dp)) }
            }
        }
    }
    Note(if (facts?.bday.isNullOrBlank()) "Add their birthday and Orbit reminds you of these a week before." else "Orbit reminds you of these a week before their birthday: ${birthdayText(facts!!.bday).substringBefore(" ·")}.")
}
