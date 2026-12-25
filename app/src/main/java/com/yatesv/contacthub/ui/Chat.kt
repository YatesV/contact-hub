package com.yatesv.contacthub.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.ArrowBackIos
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.ContactExtra
import com.yatesv.contacthub.data.ConvMeta
import com.yatesv.contacthub.data.GroupInfo
import com.yatesv.contacthub.data.HubLog
import com.yatesv.contacthub.data.Msg
import com.yatesv.contacthub.data.Otp
import com.yatesv.contacthub.data.Phone
import com.yatesv.contacthub.data.Reaction
import com.yatesv.contacthub.data.Reactions
import com.yatesv.contacthub.data.Scheduled
import com.yatesv.contacthub.data.Starred
import com.yatesv.contacthub.engine.ActionReceiver
import com.yatesv.contacthub.engine.Notifier
import com.yatesv.contacthub.engine.ScheduleWorker
import com.yatesv.contacthub.engine.Sender
import com.yatesv.contacthub.phone.CallManager
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Calendar

data class ShownReaction(val emoji: String, val fromMe: Boolean, val pending: Boolean, val id: Long)
data class ChatData(val msgs: List<Msg>, val reactions: Map<String, List<ShownReaction>>, val threadId: Long, val hasMore: Boolean = false)

/** Last loaded copy of each chat, so reopening a chat shows instantly while it refreshes. */
object ChatCache {
    val map = java.util.concurrent.ConcurrentHashMap<String, ChatData>()
    private val loading = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    /** Warm a chat in the background so it opens instantly. Safe to call repeatedly; does nothing if already loaded. */
    fun preload(key: String) {
        if (key.isBlank() || map.containsKey(key) || !loading.add(key)) return
        Hub.scope.launch {
            runCatching { ChatData0.load(key) }.getOrNull()?.let { map[key] = it }
            loading.remove(key)
        }
    }
}

object ChatData0 {
    /** Puts together texts from the phone's database and RCS messages, and turns "Liked …" texts into reactions. */
    suspend fun load(key: String, limit: Int = 80): ChatData = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { load0(key, limit) }

    private suspend fun load0(key: String, limit: Int): ChatData {
        val dao = Hub.db.dao()
        val thread = Hub.sms.threadIdFor(key)
        val provider = Hub.sms.messages(thread, limit, group = Phone.isGroupKey(key))
        val locals = dao.local(key)
        val merged = ArrayList(provider)
        // Same text, same direction, within 3 minutes = the same message seen twice
        val byBody = provider.groupBy({ it.outgoing to it.body.trim() }, { it.date })
        for (l in locals) {
            val dup = byBody[l.outgoing to l.body.trim()]?.any { kotlin.math.abs(it - l.date) < 180_000 } == true
            if (!dup) merged += Msg("l:${l.id}", l.body, l.date, l.outgoing, l.sender,
                attachments = com.yatesv.contacthub.data.IncomingMedia.forMessage(Hub.app, "l:${l.id}"), rcs = true,
                status = when (l.source) { "failed" -> 2; "unconfirmed" -> 3; else -> 0 })
        }
        merged.sortBy { it.date }
        // Messages you removed from Orbit
        val removed = Hub.orbit.hiddenMsgs(key)
        if (removed.isNotEmpty()) merged.removeAll { it.key in removed }

        val convert = Hub.settings.value.convertReactions
        val shown = ArrayList<Msg>()
        val reactions = HashMap<String, MutableList<ShownReaction>>()
        fun attach(target: String, before: Long, r: ShownReaction, removed: Boolean = false) {
            val m = shown.lastOrNull { it.date <= before && Reactions.matches(target, it.body) } ?: shown.lastOrNull { Reactions.matches(target, it.body) } ?: return
            val list = reactions.getOrPut(m.key) { mutableListOf() }
            if (removed) list.removeAll { it.emoji == r.emoji && it.fromMe == r.fromMe } else list += r
        }
        for (m in merged) {
            val p = if (convert && m.attachments.isEmpty()) Reactions.parse(m.body) else null
            if (p != null) attach(p.target, m.date, ShownReaction(p.emoji, m.outgoing, false, 0), p.removed)
            else shown += m
        }
        for (r in dao.reactionsFlowOnce(key)) {
            val sr = ShownReaction(r.emoji, r.fromMe, r.pending, r.id)
            if (r.msgKey.startsWith("q:")) attach(r.msgBody, r.date, sr)
            else reactions.getOrPut(r.msgKey) { mutableListOf() }.let { list ->
                if (list.none { it.emoji == sr.emoji && it.fromMe == sr.fromMe }) list += sr
            }
        }
        return ChatData(shown, reactions, thread, hasMore = provider.size >= limit)
    }
}

private suspend fun com.yatesv.contacthub.data.HubDao.reactionsFlowOnce(key: String): List<Reaction> =
    reactionsFor(key)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(key: String, onBack: () -> Unit = { Nav.back() }) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = Hub.db.dao()
    val version by Hub.version.collectAsState()
    val settings by Hub.settings.flow.collectAsState()
    val style = LocalChatStyle.current
    val snack = remember { SnackbarHostState() }
    var data by remember { mutableStateOf(ChatCache.map[key]) }
    var limit by remember(key) { androidx.compose.runtime.mutableIntStateOf(80) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var meta by remember { mutableStateOf(ConvMeta(key)) }
    var group by remember { mutableStateOf<GroupInfo?>(null) }
    var extras by remember { mutableStateOf(emptyMap<String, ContactExtra>()) }
    // The chat box's text lives in a TextFieldState so keyboard GIFs/stickers can be received;
    // `text` reads and writes it like a normal string everywhere else.
    val field = remember { androidx.compose.foundation.text.input.TextFieldState(Nav.drafts.remove(key) ?: com.yatesv.contacthub.data.Drafts.get(ctx, key)) }
    val fieldText = remember(field) { FieldText(field) }
    var text: String by fieldText
    // Unsent text is saved a moment after you stop typing, and right away when you leave
    LaunchedEffect(key, field) {
        androidx.compose.runtime.snapshotFlow { field.text.toString() }.collectLatest { kotlinx.coroutines.delay(400); com.yatesv.contacthub.data.Drafts.set(ctx, key, it) }
    }
    DisposableEffect(key, field) {
        val opened = com.yatesv.contacthub.data.Drafts.get(ctx, key)
        onDispose { com.yatesv.contacthub.data.Drafts.set(ctx, key, field.text.toString()); if (com.yatesv.contacthub.data.Drafts.get(ctx, key) != opened) Hub.changed() }
    }
    var menu by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Msg?>(null) }
    /** Replying to this message (quote goes on top of what you send) */
    var replyTo by remember(key) { mutableStateOf<Msg?>(null) }
    /** Messages ticked in select mode */
    var picked by remember(key) { mutableStateOf(setOf<String>()) }
    var showGames by remember { mutableStateOf(false) }
    var forwardThese by remember { mutableStateOf<List<Msg>?>(null) }
    var deleteThese by remember { mutableStateOf<List<Msg>?>(null) }
    var detailsFor by remember { mutableStateOf<Msg?>(null) }
    var remindFor by remember { mutableStateOf<Msg?>(null) }
    var showGifs by remember { mutableStateOf(false) }
    var editPhoto by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Uri?>(null) }
    var cameraUri by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Uri?>(null) }
    /** A new message came in while you were scrolled up */
    var newBelow by remember(key) { mutableStateOf(false) }
    var showTimes by remember { mutableStateOf(setOf<String>()) }
    var scheduling by remember { mutableStateOf(false) }
    /** Photos picked to schedule (copied into Orbit so they're still readable when it's time) */
    var scheduleFiles by remember { mutableStateOf<List<String>>(emptyList()) }
    var groupDialog by remember { mutableStateOf(false) }
    var colorDialog by remember { mutableStateOf(false) }
    var catchUp by remember { mutableStateOf(false) }
    var snoozing by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    /** Translations you asked for, by message */
    val translations = remember(key) { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    /** Messages you just sent that haven't shown up in the real list yet (shown greyed as "Sending…"). */
    val queue by com.yatesv.contacthub.engine.SendQueue.items.collectAsState()
    var failedTap by remember { mutableStateOf<com.yatesv.contacthub.engine.SendQueue.Item?>(null) }
    /** Where each bubble is on screen, for the iOS-style long-press menu. */
    val bounds = remember { HashMap<String, androidx.compose.ui.geometry.Rect>() }   // plain map: read only when the menu opens, so no recomposition per scroll frame
    /** Messages already on screen when the chat opened (no entrance animation for those). */
    val seen = remember(key) { HashSet<String>() }
    var initialDone by remember(key) { mutableStateOf(false) }
    val view = androidx.compose.ui.platform.LocalView.current
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var typing by remember { mutableStateOf(false) }
    val tray = rememberTrayState()
    val starred by dao.starredFlow().collectAsState(emptyList())
    val addresses = Sender.addressesOf(key)
    /** Every person in this chat is a saved contact (link previews load automatically) */
    val knownChat = addresses.isNotEmpty() && addresses.all { Hub.contacts.cached(it) != null }
    var phoneTap by remember { mutableStateOf<String?>(null) }
    var selectText by remember { mutableStateOf<String?>(null) }
    val isGroup = Phone.isGroupKey(key)
    val name = InboxData.nameFor(key, addresses, meta, group?.name)
    /** What to call them in a game: a first name, never a phone number */
    val firstName = name.substringBefore(' ').takeIf { !isGroup && it.any(Char::isLetter) } ?: "them"
    val chatType = Hub.rcsState(key)

    // "This chat is on screen" only while Orbit is actually in front (Home/screen off clears it, so you still get notified)
    androidx.lifecycle.compose.LifecycleResumeEffect(key) {
        Hub.openConv = key
        onPauseOrDispose { if (Hub.openConv == key) Hub.openConv = "" }
    }
    LaunchedEffect(key, version, limit) {
        meta = dao.meta(key) ?: ConvMeta(key)
        group = dao.allGroups().firstOrNull { it.convKey == key }
        extras = dao.allExtras().associateBy { it.phoneKey }
        if (data != null) kotlinx.coroutines.delay(150)   // coalesce bursts of updates
        val fresh = try { ChatData0.load(key, limit) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }   // left the chat: not a failure
            catch (e: Exception) { HubLog.w("Chat", "load failed", e); null }
        if (fresh != null) { data = fresh; ChatCache.map[key] = fresh }
        else if (data == null) data = ChatData(emptyList(), emptyMap(), 0)
    }
    // Scrolled up to the oldest loaded message: load 200 more
    LaunchedEffect(listState, data?.hasMore) {
        androidx.compose.runtime.snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index to listState.layoutInfo.totalItemsCount }
            .collect { (last, total) -> if (data?.hasMore == true && last != null && total > 0 && last >= total - 5) limit += 200 }
    }
    LaunchedEffect(key) {
        ActionReceiver.markRead(key); Notifier.cancel(ctx, key)
        Sender.retryPendingFor(ctx, key)
    }

    /** Sends files with whatever is typed as the caption, then scrolls to the bottom. */
    fun sendFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val caption = text
        replyTo = null
        text = ""
        // Queued like texts: shows a faded bubble, retries, and survives Orbit being closed
        com.yatesv.contacthub.engine.SendQueue.add(ctx, key, caption, uris = uris.map { it.toString() })
        scope.launch { kotlinx.coroutines.delay(60); runCatching { listState.animateScrollToItem(0) } }
    }
    fun sendFile(f: java.io.File) = sendFiles(listOf(OutFiles.uri(ctx, f)))
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        // One photo: open the editor first (draw/crop). Several: send them as they are.
        if (uris.size == 1 && ctx.contentResolver.getType(uris[0])?.startsWith("image") == true && ctx.contentResolver.getType(uris[0])?.contains("gif") != true) editPhoto = uris[0]
        else sendFiles(uris)
    }
    val pickScheduled = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            scheduleFiles = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                uris.mapNotNull { u -> copyIncoming(ctx, u, ctx.contentResolver.getType(u))?.let { OutFiles.uri(ctx, it).toString() } }
            }
            if (scheduleFiles.isEmpty()) snack.showSnackbar("Couldn't read those files") else scheduling = true
        }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) cameraUri?.let { editPhoto = it } }
    val takeVideo = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { ok -> if (ok) cameraUri?.let { sendFiles(listOf(it)) } }
    val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri != null) scope.launch { contactCard(ctx, uri)?.let { (f, _) -> sendFile(f) } ?: snack.showSnackbar("Couldn't read that contact") }
    }
    fun sendLocation() = scope.launch {
        snack.showSnackbar("Getting your location…", duration = androidx.compose.material3.SnackbarDuration.Short)
        val l = currentLocation(ctx)
        if (l == null) snack.showSnackbar("Couldn't get your location. Is location on?")
        else { com.yatesv.contacthub.engine.SendQueue.add(ctx, key, locationText(l)); runCatching { listState.animateScrollToItem(0) } }
    }
    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res -> if (res.values.any { it }) sendLocation() }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) scope.launch { snack.showSnackbar("Now hold the mic to record") }
    }
    val pickWallpaper = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            scope.launch { InboxData.updateMeta(key) { it.copy(wallpaperUri = uri.toString()) } }
        }
    }
    val pickSound = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        @Suppress("DEPRECATION")
        val uri = res.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        scope.launch { InboxData.updateMeta(key) { it.copy(soundUri = uri?.toString().orEmpty()) } }
    }

    /** React (or un-react) to a message. Sent over RCS in the background, hidden; never as a text. */
    fun reactTo(m: Msg, emoji: String) {
        Hub.scope.launch {
            val existing = dao.findReaction(key, m.key, true, emoji)
            if (existing != null) {
                // Never sent: just forget it. Already sent: remove it in Google Messages too, so they stop seeing it.
                val why = if (existing.pending) null else Sender.removeReaction(ctx, existing)
                if (why == null) { dao.deleteReaction(existing.id); Hub.changed() }
                else scope.launch { runCatching { snack.showSnackbar("Couldn't remove it in Google Messages ($why). It's still showing for them.") } }
                return@launch
            }
            val id = dao.addReaction(Reaction(convKey = key, msgKey = m.key, msgBody = m.body, emoji = emoji, fromMe = true, pending = true))
            Hub.changed()
            val r = Reaction(id, key, m.key, m.body, emoji, true, true)
            val waiting = if (Hub.rcsState(key) != "sms") Sender.trySendReaction(ctx, r) else "this chat is on SMS"
            Hub.changed()
            if (waiting != null) scope.launch { runCatching { snack.showSnackbar("Reaction saved on your phone 🕓 ($waiting). It'll send over RCS later, never as a text.") } }
        }
    }

    fun send() {
        val typed = text.trim()
        if (typed.isEmpty()) return
        val body = typed
        // A real RCS reply when possible; never a "> quote" line (people would see it came from another app)
        val replyBody = replyTo?.body?.let { com.yatesv.contacthub.data.Quote.split(it).second.ifBlank { it } }
        replyTo = null
        text = ""
        // Slide down so what you sent isn't hidden under the keyboard
        scope.launch { kotlinx.coroutines.delay(60); runCatching { listState.animateScrollToItem(0) } }
        Haptics.tap(view)
        SendSound.play()
        Effects.trigger(body)
        // Queued: sends in the background, in order. You can keep typing and sending.
        com.yatesv.contacthub.engine.SendQueue.add(ctx, key, body, replyTo = replyBody, undoMs = settings.undoSeconds * 1000L)
        com.yatesv.contacthub.data.Drafts.set(ctx, key, "")
        if (typing) runCatching { focus.requestFocus() }
    }
    // Keyboard back after Google Messages was used to send (it can close it); buzz if one failed
    var lastFailed by remember { mutableStateOf(0) }
    LaunchedEffect(queue) {
        val mine = queue.filter { it.key == key }
        val failed = mine.count { it.state == "failed" }
        if (failed > lastFailed) Haptics.reject(view)
        lastFailed = failed
        if (typing && mine.none { it.state == "sending" }) runCatching { focus.requestFocus(); keyboard?.show() }
    }

    Scaffold(
        // Above the text box and the keyboard, not behind them
        snackbarHost = { SnackbarHost(snack, Modifier.imePadding().navigationBarsPadding().padding(bottom = 52.dp)) },
        // The bottom edge (navigation bar, keyboard, + tray) is handled under the text box, so it isn't counted twice
        contentWindowInsets = androidx.compose.material3.ScaffoldDefaults.contentWindowInsets
            .only(androidx.compose.foundation.layout.WindowInsetsSides.Horizontal + androidx.compose.foundation.layout.WindowInsetsSides.Top),
        topBar = {
            CenterAlignedTopAppBar(
                expandedHeight = 76.dp,
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.97f)),
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBackIos, "Back", tint = MaterialTheme.colorScheme.primary) } },
                title = {
                    // Photo on top, name underneath: tap for their contact card
                    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable {
                        if (isGroup) groupDialog = true else addresses.firstOrNull()?.let { Nav.go(Screen.Contact(it)) }
                    }.padding(horizontal = 10.dp, vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Avatar(name, group?.photoUri?.ifBlank { null } ?: if (!isGroup) Hub.contacts.cached(addresses.firstOrNull().orEmpty())?.photo else null,
                            40.dp, group = isGroup && group?.photoUri.isNullOrBlank(), sharedKey = key)
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                            Text(name, maxLines = 1, style = MaterialTheme.typography.labelMedium, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 200.dp))
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                actions = {
                    if (!isGroup && addresses.isNotEmpty()) IconButton({ CallManager.place(ctx, addresses[0]) }) { Icon(Icons.Default.Call, "Call", tint = MaterialTheme.colorScheme.primary) }
                    Box {
                        IconButton({ menu = true }) { Icon(Icons.Default.MoreHoriz, "More", tint = MaterialTheme.colorScheme.primary) }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Catch me up") }, { menu = false; catchUp = true }, leadingIcon = { Icon(Icons.Default.AutoAwesome, null) })
                            DropdownMenuItem({ Text("Search in chat") }, { menu = false; searching = true; limit = maxOf(limit, 1000) }, leadingIcon = { Icon(Icons.Default.Search, null) })
                            DropdownMenuItem({ Text(if (Hub.orbit.snoozes().containsKey(key)) "Snoozed · change" else "Snooze chat") }, { menu = false; snoozing = true },
                                leadingIcon = { Icon(Icons.Default.Snooze, null) })
                            if (isGroup) DropdownMenuItem({ Text("Group name, photo & colors") }, { menu = false; groupDialog = true })
                            else DropdownMenuItem({ Text("Contact page") }, { menu = false; addresses.firstOrNull()?.let { Nav.go(Screen.Contact(it)) } })
                            DropdownMenuItem({ Text(if (meta.muted) "Unmute" else "Mute") }, { menu = false; scope.launch { InboxData.updateMeta(key) { it.copy(muted = !it.muted) } } })
                            DropdownMenuItem({ Text(if (meta.pinned) "Unpin" else "Pin") }, { menu = false; scope.launch { InboxData.updateMeta(key) { it.copy(pinned = !it.pinned) } } })
                            DropdownMenuItem({ Text("Chat wallpaper") }, { menu = false; pickWallpaper.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                            if (meta.wallpaperUri.isNotBlank()) DropdownMenuItem({ Text("Remove chat wallpaper") }, { menu = false; scope.launch { InboxData.updateMeta(key) { it.copy(wallpaperUri = "") } } })
                            DropdownMenuItem({ Text("Bubble color for this chat") }, { menu = false; colorDialog = true })
                            // Dual SIM (Orbit mode): which SIM this chat sends from
                            val sims = remember { com.yatesv.contacthub.engine.HubSms.sims(ctx) }
                            if (sims.size > 1 && com.yatesv.contacthub.engine.HubSms.isDefault(ctx)) {
                                val cur = Hub.orbit.simFor(key)
                                DropdownMenuItem({ Text("Send from: ${sims.firstOrNull { it.first == cur }?.second ?: "Default SIM"}") }, {
                                    menu = false
                                    // Cycles Default → SIM 1 → SIM 2 → Default
                                    val order = listOf(-1) + sims.map { it.first }
                                    Hub.orbit.setSim(key, order[(order.indexOf(cur).coerceAtLeast(0) + 1) % order.size])
                                }, leadingIcon = { Icon(Icons.Default.SimCard, null) })
                            }
                            DropdownMenuItem({ Text("Notification sound") }, {
                                menu = false
                                pickSound.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false))
                            })
                            DropdownMenuItem({ Text("Send through: ${when (meta.engine) { "google" -> "Google Messages"; "samsung" -> "Samsung Messages"; else -> "Auto" }}") }, {
                                menu = false
                                val next = when (meta.engine) { "auto" -> "google"; "google" -> "samsung"; else -> "auto" }
                                scope.launch { InboxData.updateMeta(key) { it.copy(engine = next) } }
                            })
                            DropdownMenuItem({ Text(if (meta.hidden) "Unhide chat" else "Hide chat") }, { menu = false; scope.launch { InboxData.updateMeta(key) { it.copy(hidden = !it.hidden) } } })
                        }
                    }
                },
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val wp = meta.wallpaperUri.ifBlank { settings.wallpaper }
            if (wp.isNotBlank()) {
                AsyncImage(wp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = settings.wallpaperDim)))
            }
            val iosMenu = selected != null && settings.menuStyle == "ios"
            // The chat recedes behind the lifted bubble with an animated depth-blur, matching the Fold transition
            Column(Modifier.fillMaxSize().imePadding().recedeBehind(iosMenu, settings.menuBlur)) {
                val real = data?.msgs.orEmpty()
                // Your queued messages show faded (or red if they failed) until the real one appears
                val waiting = queue.filter { q -> q.key == key && real.none { it.outgoing && it.body.trim() == q.body && it.date >= q.created - 60_000 } }
                    .filterNot { it.state == "sent" && System.currentTimeMillis() - it.sentAt > 15_000 }
                    .map { q -> Msg("q:${q.id}", q.body.ifBlank { if (q.uris.isNotEmpty()) "📎 ${q.uris.size} attachment${if (q.uris.size > 1) "s" else ""}" else "" },
                        q.created, true, status = when (q.state) { "failed" -> 2; "unconfirmed" -> 3; "held" -> 4; else -> 1 }) }
                val justSent = queue.filter { it.key == key && it.state == "sent" }.map { it.body }.toSet()
                val msgs = real + waiting
                // Photos/videos of this chat, for swiping through in the full-screen viewer
                androidx.compose.runtime.SideEffect { MediaViewer.gallery = real.flatMap { it.attachments }.filter { MediaViewer.viewable(it) } }
                // Opened from Search / Starred: scroll to that message (loading older ones until it's found)
                LaunchedEffect(data) {
                    val j = Nav.jumps[key] ?: return@LaunchedEffect
                    val rev = msgs.asReversed()
                    val idx = rev.indexOfFirst { it.key == j.msgKey }.takeIf { it >= 0 }
                        ?: rev.indexOfFirst { it.body.trim() == j.body.trim() && kotlin.math.abs(it.date - j.date) < 120_000 }
                    when {
                        idx >= 0 -> { Nav.jumps.remove(key); runCatching { listState.scrollToItem(idx) }; showTimes = showTimes + rev[idx].key }
                        data?.hasMore == true -> limit += 300
                        data != null -> Nav.jumps.remove(key)
                    }
                }
                /** Scrolls the chat to a message, if it's loaded. */
                fun scrollTo(msgKey: String) {
                    val idx = msgs.asReversed().indexOfFirst { it.key == msgKey }
                    if (idx >= 0) scope.launch { listState.animateScrollToItem(idx); showTimes = showTimes + msgKey }
                    else scope.launch { limit = maxOf(limit, 2000); snack.showSnackbar("That message is further back. Loading older messages…") }
                }
                val liveAll by com.yatesv.contacthub.engine.LiveGames.games.collectAsState()
                val live = remember(liveAll, key) { liveAll.values.filter { it.chat == key } }
                val games = remember(msgs, live) { com.yatesv.contacthub.data.Games.views(msgs, isGroup, live) }
                LaunchedEffect(games) { com.yatesv.contacthub.engine.GameLog.record(ctx, key, games.values); com.yatesv.contacthub.engine.LiveGames.learn(ctx, key, msgs, games) }
                // New message at the bottom: scroll to it (unless you've scrolled up to read; then show a button)
                val newestKey = msgs.lastOrNull()?.key
                val newestMine = msgs.lastOrNull()?.outgoing == true
                LaunchedEffect(newestKey) {
                    if (newestKey == null) return@LaunchedEffect
                    if (newestMine || listState.firstVisibleItemIndex <= 3) { runCatching { listState.animateScrollToItem(0) }; newBelow = false } else newBelow = true
                }
                LaunchedEffect(listState.firstVisibleItemIndex) { if (listState.firstVisibleItemIndex == 0) newBelow = false }
                if (picked.isNotEmpty()) SelectionBar(picked.size,
                    onClose = { picked = emptySet() },
                    onCopy = { copy(ctx, msgs.filter { it.key in picked }.joinToString("\n") { it.body }); picked = emptySet(); scope.launch { snack.showSnackbar("Copied") } },
                    onForward = { forwardThese = msgs.filter { it.key in picked }; picked = emptySet() },
                    onStar = { val sel = msgs.filter { it.key in picked }; picked = emptySet(); scope.launch { sel.forEach { dao.star(Starred(it.key, key, it.body, it.date)) }; snack.showSnackbar("Starred ${sel.size}") } },
                    onDelete = { deleteThese = msgs.filter { it.key in picked } },
                )
                ForwardBar(key) { f ->
                    if (f.media.isNotEmpty()) com.yatesv.contacthub.engine.SendQueue.add(ctx, key, f.text, uris = f.media.map { it.toString() })
                    else com.yatesv.contacthub.engine.SendQueue.add(ctx, key, f.text)
                    scope.launch { kotlinx.coroutines.delay(60); runCatching { listState.animateScrollToItem(0) } }
                }
                PinnedBar(key) { p -> scrollTo(p.msgKey) }
                // Someone you don't know, never answered, and a text that looks like a scam
                val scam = remember(real, knownChat) {
                    if (isGroup || knownChat || real.any { it.outgoing } || Hub.orbit.trusted(key)) emptyList()
                    else real.takeLast(10).asReversed().firstNotNullOfOrNull { m -> com.yatesv.contacthub.data.ScamCheck.reasons(m.body, addresses.firstOrNull() ?: key).ifEmpty { null } }.orEmpty()
                }
                var scamClosed by remember(key) { mutableStateOf(false) }
                if (scam.isNotEmpty() && !scamClosed) ScamWarning(scam, onFine = { Hub.orbit.trust(key); scamClosed = true }, onBlock = {
                    val n = addresses.firstOrNull() ?: key
                    Hub.orbit.setSpam(n, true); scamClosed = true
                    Hub.banner.value = if (Hub.contacts.setBlocked(n, true)) "Blocked" else "Marked as spam. Make Orbit your default phone app to block numbers too."
                })
                LaunchedEffect(searching, picked.isNotEmpty()) { if (searching || picked.isNotEmpty()) tray.close() }
                if (searching) ChatSearch(msgs, onOpen = { m -> searching = false; scrollTo(m.key) }, onClose = { searching = false })
                LaunchedEffect(data) {
                    if (data != null && !initialDone) { seen.addAll(real.map { it.key }); initialDone = true }
                }
                val starredKeys = starred.map { it.msgKey }.toSet()
                // Drag left anywhere in the chat to peek at every message's time; it springs back when you let go
                val reveal = remember { androidx.compose.animation.core.Animatable(0f) }
                val swipe = remember { androidx.compose.animation.core.Animatable(0f) }
                var swipeKey by remember { mutableStateOf<String?>(null) }
                var swipeBuzzed by remember { mutableStateOf(false) }
                LaunchedEffect(swipe.value == 0f) { if (swipe.value == 0f) swipeBuzzed = false }
                val maxReveal = with(androidx.compose.ui.platform.LocalDensity.current) { 64.dp.toPx() }
                val lastOutKey = msgs.lastOrNull { it.outgoing }?.key
                val replyMax = maxReveal * 1.3f
                val liveMsgs by androidx.compose.runtime.rememberUpdatedState(msgs)
                val sp = rememberSpeedScroll(settings.scrollSpeed, reverseLayout = true, state = listState)
                LazyColumn(Modifier.weight(1f).fillMaxWidth().dragKeyboardClosed().then(sp.modifier).pointerInput(Unit) {
                    // Drag left: peek at times. Drag a message right: reply to it.
                    var target: String? = null
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { o ->
                            total = 0f
                            val info = listState.layoutInfo
                            val h = info.viewportSize.height
                            target = info.visibleItemsInfo.firstOrNull { it ->
                                val top = h - it.offset - it.size; o.y >= top && o.y < top + it.size
                            }?.key as? String
                        },
                        onDragEnd = {
                            val t = target
                            if (t != null && swipe.value > replyMax * 0.6f) liveMsgs.firstOrNull { it.key == t }?.let { replyTo = it; Haptics.confirm(view); runCatching { focus.requestFocus() } }
                            scope.launch { reveal.animateTo(0f, Motion.spec(Motion.Cat.BUBBLES)) }
                            scope.launch { swipe.animateTo(0f, Motion.spec(Motion.Cat.BUBBLES)) }
                        },
                        onDragCancel = { scope.launch { reveal.animateTo(0f, Motion.spec(Motion.Cat.BUBBLES)) }; scope.launch { swipe.animateTo(0f, Motion.spec(Motion.Cat.BUBBLES)) } },
                    ) { change, dx ->
                        change.consume()
                        total += dx
                        if (total > 0 && target != null && picked.isEmpty()) {
                            swipeKey = target
                            scope.launch { swipe.snapTo((total * 0.7f).coerceIn(0f, replyMax)) }
                            if (swipe.value >= replyMax * 0.6f && !swipeBuzzed) { swipeBuzzed = true; Haptics.tap(view) }
                        } else scope.launch { reveal.snapTo((reveal.value - dx * 0.6f).coerceIn(0f, maxReveal)) }
                    }
                }, state = listState, reverseLayout = true, userScrollEnabled = sp.native, contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)) {
                    val reversed = msgs.asReversed()
                    val timeFmt = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault())
                    items(reversed.size, key = { reversed[it].key }) { i ->
                        val m = reversed[i]
                        val isNew = initialDone && m.key !in seen
                        val older = reversed.getOrNull(i + 1)
                        val newer = reversed.getOrNull(i - 1)
                        val first = older == null || older.outgoing != m.outgoing || older.sender != m.sender || m.date - older.date > 300_000
                        val last = newer == null || newer.outgoing != m.outgoing || newer.sender != m.sender || newer.date - m.date > 300_000
                        Column(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = Motion.spec(Motion.Cat.BUBBLES))
                            .background(if (m.key in picked) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)) {
                            if (older == null || !sameDay(older.date, m.date)) DateChip(m.date)
                            Box(Modifier.fillMaxWidth()) {
                            if (reveal.value > 1f) Text(timeFmt.format(java.util.Date(m.date)),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).graphicsLayer { alpha = reveal.value / maxReveal })
                            if (swipeKey == m.key && swipe.value > 4f) Icon(Icons.AutoMirrored.Filled.Reply, null,
                                Modifier.align(Alignment.CenterStart).padding(start = 12.dp).graphicsLayer { alpha = (swipe.value / (replyMax * 0.6f)).coerceIn(0f, 1f) },
                                tint = MaterialTheme.colorScheme.primary)
                            Box(Modifier.graphicsLayer { translationX = -reveal.value + if (swipeKey == m.key) swipe.value else 0f }) {
                            EnterAnim(isNew, m.outgoing, fromPending = m.outgoing && m.body.trim() in justSent && !m.key.startsWith("q:"), onShown = {
                                seen.add(m.key)
                                if (!m.outgoing) Effects.trigger(m.body)
                            }) { Bubble(
                                m, first, last, isGroup, data?.reactions?.get(m.key).orEmpty(),
                                showTime = style.timestamps == "always" || m.key in showTimes || (style.timestamps == "groups" && last),
                                starred = m.key in starredKeys,
                                colorOverride = meta.bubbleColor,
                                memberColor = if (isGroup && !m.outgoing) memberColor(m.sender, extras[Phone.norm(m.sender)]?.groupColor ?: 0) else null,
                                mention = isGroup && !m.outgoing && settings.myName.isNotBlank() && m.body.contains(settings.myName, true),
                                onClick = {
                                    if (picked.isNotEmpty()) { picked = if (m.key in picked) picked - m.key else picked + m.key }
                                    else if (m.key.startsWith("q:") && m.status in 2..4) failedTap = queue.firstOrNull { "q:${it.id}" == m.key }
                                    else if (m.key.startsWith("l:") && m.status == 3) scope.launch { snack.showSnackbar("Google Messages didn't confirm this one went. Check it there before sending again.") }
                                    else showTimes = if (m.key in showTimes) showTimes - m.key else showTimes + m.key
                                },
                                onLong = { Haptics.long(view); if (picked.isNotEmpty()) picked = if (m.key in picked) picked - m.key else picked + m.key else selected = m },
                                onDouble = { Haptics.confirm(view); reactTo(m, settings.doubleTapEmoji) },
                                doubleEmoji = settings.doubleTapEmoji,
                                onBounds = { bounds[m.key] = it },
                                allowPreview = when (settings.linkPreviews) {
                                    "all" -> true
                                    "contacts" -> m.outgoing || knownChat || (isGroup && Hub.contacts.cached(m.sender) != null)
                                    else -> false
                                },
                                onPhone = { phoneTap = it },
                                translation = translations[m.key],
                                card = games[m.key]?.let { g -> {
                                    val extra = remember(m.body) { com.yatesv.contacthub.data.Games.extra(m.body) }
                                    val them = if (isGroup) Hub.contacts.cached(m.sender)?.name?.substringBefore(' ') ?: "them" else firstName
                                    Column(horizontalAlignment = if (m.outgoing) Alignment.End else Alignment.Start) {
                                        if (extra.isNotBlank()) Text(extra, Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
                                        GameCard(g, them, onLong = { Haptics.long(view); if (picked.isNotEmpty()) picked = if (m.key in picked) picked - m.key else picked + m.key else selected = m }, onOpen = {
                                            Haptics.tap(view)
                                            if (picked.isNotEmpty()) picked = if (m.key in picked) picked - m.key else picked + m.key
                                            else if (m.key.startsWith("q:") && m.status in 2..4) failedTap = queue.firstOrNull { "q:${it.id}" == m.key }
                                            else if (games[g.msgKey]?.role == com.yatesv.contacthub.data.Games.Role.WATCH) showTimes = if (m.key in showTimes) showTimes - m.key else showTimes + m.key
                                            else { keyboard?.hide(); GameHost.open = GameHost.Open(key, g.latest.code, them, waiting = if (g.me >= 0) g.latest.last == g.me else msgs.firstOrNull { it.key == g.msgKey }?.outgoing == true) }
                                        })
                                    }
                                } } ?: remember(m.body) { com.yatesv.contacthub.data.Looks.inMessage(m.body) }?.let { l -> {
                                    val extra = remember(m.body) { com.yatesv.contacthub.data.Looks.extra(m.body) }
                                    Column(horizontalAlignment = if (m.outgoing) Alignment.End else Alignment.Start) {
                                        if (extra.isNotBlank()) Text(extra, Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
                                        LookCard(l, onLong = { Haptics.long(view); if (picked.isNotEmpty()) picked = if (m.key in picked) picked - m.key else picked + m.key else selected = m }, onOpen = {
                                            Haptics.tap(view)
                                            if (picked.isNotEmpty()) picked = if (m.key in picked) picked - m.key else picked + m.key
                                            else if (m.key.startsWith("q:") && m.status in 2..4) failedTap = queue.firstOrNull { "q:${it.id}" == m.key }
                                            else { keyboard?.hide(); LookHost.open = l }
                                        })
                                    }
                                } },
                            ) }
                            }
                            }
                            // Status under your last message
                            if (m.key == lastOutKey) Text(
                                when {
                                    m.status == 1 -> "Sending…"
                                    m.status == 2 -> "Not delivered · tap to retry"
                                    m.status == 3 -> "Couldn't confirm · check Google Messages"
                                    m.status == 4 -> "Waiting to send over RCS"
                                    m.delivered -> "Delivered"
                                    chatType == "sms" || (!m.rcs && m.key.startsWith("s:")) -> "Sent as text message"
                                    else -> "Sent"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (m.status == 2 || m.status == 3) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.End).padding(end = 16.dp, top = 2.dp),
                            )
                        }
                    }
                }

                LiveGameBar(live, games, firstName) { keyboard?.hide(); GameHost.open = it }
                UndoBar(queue.filter { it.key == key && it.id !in com.yatesv.contacthub.engine.LiveGames.backups }) { q ->
                    if (com.yatesv.contacthub.engine.SendQueue.undo(q.id)) { text = if (text.isBlank()) q.body else q.body + "\n" + text; runCatching { focus.requestFocus() } }
                    else Hub.banner.value = "Too late, it's already sending"
                }
                // @mention suggestions in groups
                val mentionQuery = Regex("@(\\w*)$").find(text)?.groupValues?.get(1)
                if (isGroup && mentionQuery != null) {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        addresses.mapNotNull { Hub.contacts.cached(it)?.name }.filter { it.contains(mentionQuery, true) }.forEach { n ->
                            androidx.compose.material3.SuggestionChip({ text = text.dropLast(mentionQuery.length + 1) + "@" + n.substringBefore(' ') + " " }, { Text(n) })
                        }
                    }
                }

                if (newBelow) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.FilledTonalButton({ scope.launch { runCatching { listState.animateScrollToItem(0) } }; newBelow = false }) { Text("↓ New message") }
                }
                replyTo?.let { r -> ReplyBar(r, if (r.outgoing) "yourself" else if (isGroup) Hub.contacts.cached(r.sender)?.name?.substringBefore(' ') ?: Phone.pretty(r.sender) else name.substringBefore(' ')) { replyTo = null } }
                if (text.isEmpty() && replyTo == null) SmartReplyRow(key, real) { r -> text = r; runCatching { focus.requestFocus() } }
                Surface(color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.97f)) {
                    Column {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.Bottom) {
                        TrayButton(tray) { typing = false }
                        Spacer(Modifier.width(8.dp))
                        // Pill-shaped text box with the send arrow inside it
                        Row(Modifier.weight(1f).clip(RoundedCornerShape(20.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.background).heightIn(min = 40.dp, max = 160.dp),
                            verticalAlignment = Alignment.Bottom) {
                            androidx.compose.foundation.text.BasicTextField(
                                state = field,
                                modifier = Modifier.weight(1f).padding(start = 14.dp, end = 6.dp, top = 9.dp, bottom = 9.dp)
                                    .focusRequester(focus).onFocusChanged { if (it.isFocused) { typing = true; tray.keyboardComing() } }
                                    // GIFs, stickers and images sent from the keyboard (Gboard, Samsung Keyboard)
                                    .contentReceiver { content ->
                                        val uris = keyboardMedia(ctx, content)
                                        if (uris.isNotEmpty()) sendFiles(uris)
                                        content.consume { it.uri != null }
                                    },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                    imeAction = if (settings.sendOnEnter) androidx.compose.ui.text.input.ImeAction.Send else androidx.compose.ui.text.input.ImeAction.Default,
                                    capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
                                onKeyboardAction = { default -> if (settings.sendOnEnter) send() else default() },
                                decorator = { inner ->
                                    Box {
                                        if (text.isEmpty()) Text(if (chatType == "rcs") "RCS message" else "Text message",
                                            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        inner()
                                    }
                                },
                            )
                            if (text.isBlank()) Box(Modifier.padding(start = 2.dp)) {
                                VoiceButton(enabled = true, onNeedPermission = { micPerm.launch(android.Manifest.permission.RECORD_AUDIO) }) { f -> sendFile(f) }
                            }
                            androidx.compose.animation.AnimatedVisibility(text.isNotBlank(),
                                enter = androidx.compose.animation.scaleIn(Motion.popSpec(Motion.Cat.BUTTONS)) + androidx.compose.animation.fadeIn(),
                                exit = androidx.compose.animation.scaleOut(Motion.spec(Motion.Cat.BUTTONS)) + androidx.compose.animation.fadeOut()) {
                                Box(Modifier.padding(4.dp).size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                                    .clickable(onClickLabel = "Send") { send() }, contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.ArrowUpward, "Send", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                    fun item(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Long, run: () -> Unit) =
                        TrayItem(label, icon, Color(color)) { tray.close(); run() }
                    ChatTray(tray, listOf(
                        item("Photos", Icons.Default.AddPhotoAlternate, 0xFF2F7CF6) { pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                        item("Camera", Icons.Default.PhotoCamera, 0xFF5B6472) {
                            runCatching { val u = OutFiles.uri(ctx, OutFiles.new(ctx, "cam", "jpg")); cameraUri = u; takePhoto.launch(u) }
                                .onFailure { scope.launch { snack.showSnackbar("Couldn't open the camera") } }
                        },
                        item("Video", Icons.Default.Videocam, 0xFFE5484D) {
                            runCatching { val u = OutFiles.uri(ctx, OutFiles.new(ctx, "vid", "mp4")); cameraUri = u; takeVideo.launch(u) }
                                .onFailure { scope.launch { snack.showSnackbar("Couldn't open the camera") } }
                        },
                        item("GIF", Icons.Default.Gif, 0xFF7C5CFC) { showGifs = true },
                        item("Games", Icons.Default.SportsEsports, 0xFF6D4AFF) { showGames = true },
                        item("Location", Icons.Default.Place, 0xFF1E8E3E) {
                            if (ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                                ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) sendLocation()
                            else locPerm.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
                        },
                        item("Contact", Icons.Default.Person, 0xFF0E8A9C) { runCatching { pickContact.launch(null) } },
                        item("Send later", Icons.Default.Schedule, 0xFFC2620A) {
                            scheduleFiles = emptyList()
                            if (text.isNotBlank()) scheduling = true else scope.launch { snack.showSnackbar("Type a message first, then schedule it") }
                        },
                        item("Photos later", Icons.Default.PermMedia, 0xFFC0387A) { pickScheduled.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                    ))
                    }
                }
            }
        }
    }

    selected?.let { m ->
        val isStarred = m.key in starred.map { it.msgKey }
        val onReact: (String) -> Unit = { emoji -> selected = null; Haptics.confirm(view); reactTo(m, emoji) }
        val onStar: (Boolean) -> Unit = { on ->
            selected = null
            scope.launch { if (on) dao.star(Starred(m.key, key, m.body, m.date)) else dao.unstar(m.key) }
        }
        val onCopy: (String) -> Unit = { s -> selected = null; copy(ctx, s); Haptics.tap(view) }
        val onSelect: () -> Unit = { selected = null; selectText = m.body }
        val onLink: (com.yatesv.contacthub.data.Links.Link) -> Unit = { l ->
            selected = null
            if (l.kind == com.yatesv.contacthub.data.Links.Kind.PHONE) phoneTap = l.text else openLink(ctx, l)
        }
        val pinned = Hub.orbit.pins(key).any { it.msgKey == m.key }
        val extra = buildList<Pair<String, () -> Unit>> {
            if (m.attachments.isNotEmpty()) {
                add("Open" to { selected = null; m.attachments.firstOrNull()?.let { a ->
                    if (MediaViewer.viewable(a)) MediaViewer.show(a) else if (!com.yatesv.contacthub.data.IncomingMedia.open(ctx, a)) Hub.banner.value = "Couldn't open it" } })
                add("Share" to { selected = null; m.attachments.firstOrNull()?.let { com.yatesv.contacthub.data.IncomingMedia.share(ctx, it) } })
                add((if (m.attachments.size > 1) "Save all to phone" else "Save to phone") to {
                    selected = null
                    scope.launch {
                        val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            m.attachments.mapNotNull { com.yatesv.contacthub.data.IncomingMedia.saveToPhone(ctx, it) }
                        }
                        Hub.banner.value = if (saved.isEmpty()) "Couldn't save it" else "Saved to ${saved.first().substringBeforeLast('/')}"
                    }
                })
            } else if (!m.outgoing && m.key.startsWith("l:") && com.yatesv.contacthub.data.IncomingMedia.isPlaceholder(m.body))
                add("See it in Google Messages" to { selected = null; com.yatesv.contacthub.data.IncomingMedia.openInMessages(ctx, key) })
            if (!m.key.startsWith("q:")) add("Reply" to { selected = null; replyTo = m; runCatching { focus.requestFocus() } })
            add("Forward" to { selected = null; forwardThese = listOf(m) })
            if (!m.key.startsWith("q:")) add("Remind me" to { selected = null; remindFor = m })
            com.yatesv.contacthub.data.Plans.find(m.body, m.date)?.let { p -> add("Add ${planLabel(p)} to calendar" to { selected = null; addToCalendar(ctx, p, m.body, name) }) }
            add("Details" to { selected = null; detailsFor = m })
            add("Select" to { selected = null; picked = setOf(m.key) })
            add("Delete" to { selected = null; deleteThese = listOf(m) })
            if (!m.key.startsWith("q:")) add((if (pinned) "Unpin" else "Pin to top") to {
                selected = null
                if (pinned) Hub.orbit.unpin(key, m.key) else Hub.orbit.pin(key, com.yatesv.contacthub.data.PinnedMsg(m.key, m.body, m.date))
            })
            if (m.body.isNotBlank() && !m.outgoing) add((if (translations.containsKey(m.key)) "Hide translation" else "Translate") to {
                selected = null
                if (translations.remove(m.key) == null) scope.launch {
                    translations[m.key] = "Translating…"
                    com.yatesv.contacthub.engine.Ai.translate(m.body)
                        .onSuccess { (t, from) -> translations[m.key] = if (t == m.body) "Already in your language ($from)" else "$t  ·  from $from" }
                        .onFailure { translations.remove(m.key); snack.showSnackbar("Couldn't translate: ${it.message}") }
                }
            })
        }
        if (settings.menuStyle == "ios") {
            IosMessageMenu(m, bounds[m.key], isStarred, if (m.outgoing && meta.bubbleColor != 0) Color(meta.bubbleColor.toLong() and 0xFFFFFFFFL)
                else if (m.outgoing) style.sent else style.recv,
                if (m.outgoing) style.sentText else style.recvText,
                onDismiss = { selected = null }, onReact = onReact, onStar = onStar, onCopy = onCopy, onSelect = onSelect, onLink = onLink, extra = extra)
        } else {
            MessageActions(m, isStarred, onDismiss = { selected = null }, onReact = onReact, onStar = onStar, onCopy = onCopy, onSelect = onSelect, onLink = onLink, extra = extra)
        }
    }
    phoneTap?.let { n -> PhoneActions(n) { phoneTap = null } }
    remindFor?.let { m -> RemindDialog("Remind me about this", { remindFor = null }) { at ->
        remindFor = null
        com.yatesv.contacthub.engine.Reminders.add(ctx, com.yatesv.contacthub.data.Reminder((at / 1000).toInt() xor m.key.hashCode(), at, key, call = false, m.body.take(300), m.key, m.date))
        scope.launch { snack.showSnackbar("I'll remind you ${fullTime(at)}") }
    } }
    if (showGames) GamePicker(key, firstName) { showGames = false }
    forwardThese?.let { list ->
        ForwardDialog(onDismiss = { forwardThese = null }) { target ->
            forwardThese = null
            scope.launch {
                // Copy attachments into Orbit's own files so the other chat (and Google Messages) can read them
                val media = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    list.flatMap { it.attachments }.mapNotNull { a -> copyIncoming(ctx, a.uri, a.mime)?.let { OutFiles.uri(ctx, it) } }
                }
                Forwarding.pending[target] = Forwarding.Pending(list.joinToString("\n") { com.yatesv.contacthub.data.Quote.split(it.body).second }.trim(), media)
                if (target == key) Nav.replace(Screen.Chat(target)) else Nav.go(Screen.Chat(target))
            }
        }
    }
    deleteThese?.let { list ->
        val inPhone = com.yatesv.contacthub.engine.HubSms.isDefault(ctx)
        AlertDialog(
            onDismissRequest = { deleteThese = null },
            title = { Text(if (list.size == 1) "Delete message?" else "Delete ${list.size} messages?") },
            text = { Text(if (inPhone) "They'll be deleted from your phone." else "They'll be removed from Orbit. In Google Messages mode, Google Messages keeps its own copy.") },
            confirmButton = { TextButton({
                deleteThese = null; picked = emptySet()
                scope.launch { snack.showSnackbar(MsgActions.delete(ctx, key, list)) }
            }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ deleteThese = null }) { Text("Cancel") } },
        )
    }
    if (showGifs) GifPicker(onDismiss = { showGifs = false }) { f -> showGifs = false; sendFile(f) }
    editPhoto?.let { u -> PhotoEditor(u, onDismiss = { editPhoto = null }) { f -> editPhoto = null; sendFile(f) } }
    if (catchUp) CatchUpSheet(data?.msgs.orEmpty(), isGroup, name) { catchUp = false }
    if (snoozing) SnoozeDialog(key) { snoozing = false }
    selectText?.let { t -> SelectTextDialog(t) { selectText = null } }

    detailsFor?.let { m -> MessageDetails(m, key, addresses) { detailsFor = null } }

    failedTap?.let { f ->
        when (f.state) {
            // Send was tapped but not confirmed: retrying could send it twice
            "unconfirmed" -> AlertDialog(
                onDismissRequest = { failedTap = null },
                title = { Text("Couldn't confirm it sent") },
                text = { Text(f.error.ifBlank { "Orbit tapped Send in Google Messages but couldn't confirm it went." } +
                    "\n\nIt may have sent. Check Google Messages before sending it again, or it could arrive twice.") },
                confirmButton = { TextButton({
                    runCatching { ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(com.yatesv.contacthub.engine.GOOGLE_MESSAGES)!!.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    failedTap = null }) { Text("Open Google Messages") } },
                dismissButton = { TextButton({ com.yatesv.contacthub.engine.SendQueue.cancel(f.id); failedTap = null }) { Text("Hide") } },
            )
            "held" -> AlertDialog(
                onDismissRequest = { failedTap = null },
                title = { Text("Waiting to send over RCS") },
                text = { Text(f.error.ifBlank { "This goes as soon as Google Messages can be reached." } + "\n\nIt will never be sent as a plain text instead.") },
                confirmButton = { TextButton({ com.yatesv.contacthub.engine.SendQueue.wakeHeld(ctx, key, drive = true); failedTap = null }) { Text("Try now") } },
                dismissButton = { TextButton({ com.yatesv.contacthub.engine.SendQueue.cancel(f.id); failedTap = null }) { Text("Delete") } },
            )
            else -> AlertDialog(
                onDismissRequest = { failedTap = null },
                title = { Text("Not delivered") },
                text = { Text(f.error.ifBlank { "This message didn't send." } + "\n\nMessages after it in this chat are waiting so they don't arrive out of order.") },
                confirmButton = { TextButton({ com.yatesv.contacthub.engine.SendQueue.retry(f.id); failedTap = null }) { Text("Try again") } },
                dismissButton = { TextButton({ com.yatesv.contacthub.engine.SendQueue.cancel(f.id); failedTap = null }) { Text("Delete") } },
            )
        }
    }

    if (scheduling) ScheduleDialog(onDismiss = { scheduling = false; scheduleFiles = emptyList() }) { at, repeat ->
        scheduling = false
        val body = text.trim()
        val files = scheduleFiles
        scheduleFiles = emptyList()
        text = ""
        com.yatesv.contacthub.data.Drafts.set(ctx, key, "")
        scope.launch {
            val id = dao.schedule(Scheduled(convKey = key, addresses = addresses.joinToString(","),
                body = body.ifBlank { if (files.isNotEmpty()) "📎 ${files.size} attachment${if (files.size > 1) "s" else ""}" else "" }, sendAt = at))
            if (files.isNotEmpty()) Hub.orbit.setScheduleFiles(id, files)
            if (repeat.isNotBlank()) Hub.orbit.setRepeat(id, repeat)
            ScheduleWorker.enqueue(ctx, at - System.currentTimeMillis())
            snack.showSnackbar("Scheduled for ${fullTime(at)}" + if (repeat.isNotBlank()) " · ${com.yatesv.contacthub.data.Recurring.label(repeat).lowercase()}" else "")
        }
    }

    if (colorDialog) AlertDialog(
        onDismissRequest = { colorDialog = false },
        title = { Text("Your bubble color here") },
        text = { ColorRow("Color", meta.bubbleColor) { c -> scope.launch { InboxData.updateMeta(key) { it.copy(bubbleColor = c) } }; colorDialog = false } },
        confirmButton = { TextButton({ colorDialog = false }) { Text("Done") } },
    )

    if (groupDialog) GroupDialog(key, addresses, group, extras) { groupDialog = false }
}

private fun sameDay(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) && ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}

@Composable
private fun DateChip(date: Long) {
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        Text(java.text.SimpleDateFormat("EEEE, MMM d", java.util.Locale.getDefault()).format(java.util.Date(date)),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)).padding(horizontal = 10.dp, vertical = 3.dp))
    }
}

private fun isOnlyEmoji(s: String): Boolean {
    val t = s.trim()
    if (t.isEmpty() || t.length > 16) return false
    return t.codePoints().toArray().all { cp ->
        Character.getType(cp) == Character.OTHER_SYMBOL.toInt() || Character.getType(cp) == Character.SURROGATE.toInt() ||
            cp == 0x200D || cp == 0xFE0F || cp in 0x1F3FB..0x1F3FF || cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Bubble(
    m: Msg, first: Boolean, last: Boolean, isGroup: Boolean, reactions: List<ShownReaction>, showTime: Boolean, starred: Boolean,
    colorOverride: Int, memberColor: Color?, mention: Boolean, onClick: () -> Unit, onLong: () -> Unit,
    onBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    onDouble: (() -> Unit)? = null,
    doubleEmoji: String = "❤️",
    /** Load a title + picture for the first link */
    allowPreview: Boolean = false,
    onPhone: (String) -> Unit = {},
    translation: String? = null,
    /** Drawn in place of the bubble: a game or a shared look */
    card: @Composable (() -> Unit)? = null,
) {
    // Double-tap effect: bubble bounces, a big emoji pops, and little dots burst out
    var bursts by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val bounce = remember { androidx.compose.animation.core.Animatable(1f) }
    val pop = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(bursts) {
        if (bursts == 0) return@LaunchedEffect
        launch { bounce.snapTo(0.9f); bounce.animateTo(1f, Motion.popSpec(Motion.Cat.BUBBLES)) }
        pop.snapTo(0f)
        pop.animateTo(1f, androidx.compose.animation.core.tween(650))
        pop.snapTo(0f)
    }
    val style = LocalChatStyle.current
    val ctx = LocalContext.current
    val bg = when {
        m.outgoing && colorOverride != 0 -> Color(colorOverride.toLong() and 0xFFFFFFFFL)
        m.outgoing -> style.sent
        memberColor != null -> memberColor.copy(alpha = 0.85f)
        else -> style.recv
    }
    val fg = if (m.outgoing && colorOverride == 0) style.sentText else if (!m.outgoing && memberColor == null) style.recvText else onColor(bg)
    // Memoized so they don't re-run on every frame while the chat scrolls
    val emojiOnly = remember(m.body, m.attachments.size) { m.attachments.isEmpty() && isOnlyEmoji(m.body) }
    val otp = remember(m.body, m.outgoing) { if (!m.outgoing) Otp.find(m.body) else null }

    Column(
        Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = if (first) 6.dp else 1.dp, bottom = if (reactions.isNotEmpty()) 12.dp else 1.dp),
        horizontalAlignment = if (m.outgoing) Alignment.End else Alignment.Start,
    ) {
        if (isGroup && !m.outgoing && first) {
            Text(Hub.contacts.cached(m.sender)?.name ?: m.sender.ifBlank { "Unknown" }.let { Phone.pretty(it) },
                style = MaterialTheme.typography.labelSmall, color = memberColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, bottom = 2.dp))
        }
        Box {
            if (card != null) Box(Modifier.onGloballyPositioned { onBounds(it.boundsInRoot()) }
                .graphicsLayer { alpha = if ((m.status == 1 || m.status == 4) && m.key.startsWith("q:")) 0.55f else 1f }) { card() }
            else Column(
                Modifier.widthIn(max = 300.dp)
                    .onGloballyPositioned { onBounds(it.boundsInRoot()) }
                    .graphicsLayer { alpha = if ((m.status == 1 || m.status == 4) && m.key.startsWith("q:")) 0.55f else 1f }
                    .clip(style.bubble(m.outgoing, first, last))
                    .then(when {
                        emojiOnly -> Modifier
                        // A touch of depth: your bubbles get a soft top-to-bottom gradient
                        m.outgoing && colorOverride == 0 -> Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(androidx.compose.ui.graphics.lerp(bg, Color.White, 0.14f), bg)))
                        else -> Modifier.background(bg)
                    })
                    .then(if (mention) Modifier.border(2.dp, MaterialTheme.colorScheme.tertiary, style.bubble(m.outgoing, first, last)) else Modifier)
                    .graphicsLayer { scaleX = bounce.value; scaleY = bounce.value }
                    .combinedClickable(onClick = onClick, onLongClick = onLong,
                        onDoubleClick = if (onDouble != null) ({ bursts++; onDouble() }) else null,
                        onClickLabel = "Show time", onLongClickLabel = "React, reply and more")
                    .padding(if (emojiOnly) 2.dp else 0.dp),
            ) {
                m.attachments.forEach { a ->
                    when {
                        a.mime.startsWith("audio") -> AudioAttachment(a.uri, fg)
                        a.mime.startsWith("video") -> Box(Modifier.mediaBounds(a.uri)) { VideoAttachment(a.uri, a.mime) { MediaViewer.show(a) } }
                        // Min height so the chat doesn't jump while the photo loads; tap = full screen in Orbit
                        a.mime.startsWith("image") -> AsyncImage(a.uri, "Photo", Modifier.widthIn(min = 120.dp, max = 300.dp).heightIn(min = 140.dp, max = 340.dp)
                            .mediaBounds(a.uri).clickable { MediaViewer.show(a) },
                            contentScale = ContentScale.Crop)
                        // Contact cards, PDFs and other files: a tappable row instead of a broken picture
                        else -> Row(Modifier.clickable {
                            if (!com.yatesv.contacthub.data.IncomingMedia.open(ctx, a)) Hub.banner.value = "No app on this phone opens ${a.mime} files"
                        }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (a.mime.contains("vcard")) Icons.Default.Person else Icons.Default.AttachFile, null, tint = fg)
                            Text(if (a.mime.contains("vcard")) "  Contact card" else "  ${a.mime.substringAfter('/').uppercase()} file", color = fg)
                        }
                    }
                }
                // An RCS file Orbit couldn't copy: say what it is and open it where it can be seen and downloaded
                val missingFile = !m.outgoing && m.key.startsWith("l:") && m.attachments.isEmpty() &&
                    remember(m.body) { com.yatesv.contacthub.data.IncomingMedia.isPlaceholder(m.body) }
                if (missingFile) {
                    Row(Modifier.clickable {
                        if (!com.yatesv.contacthub.data.IncomingMedia.openInMessages(ctx, Hub.openConv)) Hub.banner.value = "Couldn't open Google Messages"
                    }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AttachFile, null, tint = fg)
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(m.body.trim(), color = fg, fontSize = 16.sp)
                            Text("Tap to see it in Google Messages", color = fg.copy(alpha = 0.75f), fontSize = 12.sp)
                        }
                    }
                }
                val (quoted, shownBody) = remember(m.body) { com.yatesv.contacthub.data.Quote.split(m.body) }
                if (quoted != null && !emojiOnly) QuoteBlock(quoted, fg)
                if (m.body.isNotBlank() && !missingFile) {
                    LinkText(shownBody, color = if (emojiOnly) MaterialTheme.colorScheme.onSurface else fg,
                        fontSize = if (emojiOnly) (16 * style.emojiScale * 1.5f).sp else 16.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp), onPhone = onPhone)
                    if (translation != null) Text(translation, color = fg.copy(alpha = 0.85f), fontSize = 14.sp,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 9.dp))
                    if (allowPreview && !emojiOnly) {
                        val url = remember(m.body) { com.yatesv.contacthub.data.Links.firstUrl(m.body) }
                        if (url != null) LinkPreviewCard(url, fg)
                    }
                }
                val plan = remember(m.key, m.body) { if (m.key.startsWith("q:") || System.currentTimeMillis() - m.date > 14 * 86_400_000L) null else com.yatesv.contacthub.data.Plans.find(m.body, m.date) }
                if (plan != null) TextButton({ addToCalendar(ctx, plan, m.body, InboxData.nameFor(Hub.openConv, com.yatesv.contacthub.engine.Sender.addressesOf(Hub.openConv), null, null)) }, Modifier.padding(start = 6.dp)) { Text("📅 ${planLabel(plan)}", color = fg, fontWeight = FontWeight.SemiBold) }
                if (otp != null) TextButton({ copy(ctx, otp) }, Modifier.padding(start = 6.dp)) { Text("Copy code $otp", color = fg, fontWeight = FontWeight.SemiBold) }
            }
            // Double-tap burst
            if (pop.value > 0f) {
                val t = pop.value
                val heartScale = if (t < 0.35f) t / 0.35f * 1.4f else 1.4f - (t - 0.35f) / 0.65f * 0.4f
                androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                    val c = center
                    val r = size.minDimension * (0.3f + t * 0.9f)
                    for (i in 0 until 10) {
                        val a = Math.toRadians(i * 36.0 + 10)
                        drawCircle(androidx.compose.ui.graphics.Color(0xFFFF4D6D).copy(alpha = (1f - t).coerceIn(0f, 1f)),
                            radius = 6f * (1f - t * 0.6f),
                            center = androidx.compose.ui.geometry.Offset(c.x + (Math.cos(a) * r).toFloat(), c.y + (Math.sin(a) * r).toFloat()))
                    }
                }
                Text(doubleEmoji, fontSize = 44.sp, modifier = Modifier.align(Alignment.Center)
                    .graphicsLayer { scaleX = heartScale; scaleY = heartScale; alpha = (1f - ((t - 0.6f) / 0.4f).coerceAtLeast(0f)).coerceIn(0f, 1f) })
            }
            if (reactions.isNotEmpty()) {
                Row(
                    Modifier.align(if (m.outgoing) Alignment.BottomStart else Alignment.BottomEnd).offset(y = 14.dp)
                        .clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, MaterialTheme.colorScheme.background, RoundedCornerShape(12.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    reactions.groupBy { it.emoji }.forEach { (e, list) ->
                        PopIn(e + m.key) {
                            Text(e + (if (list.size > 1) "${list.size}" else "") + (if (list.any { it.pending }) "🕓" else ""), fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        if (showTime || m.status != 0 || starred) {
            Text(
                listOfNotNull(
                    if (starred) "★" else null,
                    shortTime(m.date),
                    when (m.status) { 1 -> "Sending…"; 2 -> "Not sent"; 3 -> "Not confirmed"; 4 -> "Waiting for RCS"; else -> null },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = if (m.status == 2) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun MessageActions(m: Msg, isStarred: Boolean, onDismiss: () -> Unit, onReact: (String) -> Unit, onStar: (Boolean) -> Unit, onCopy: (String) -> Unit,
                           onSelect: () -> Unit = {}, onLink: (com.yatesv.contacthub.data.Links.Link) -> Unit = {}, extra: List<Pair<String, () -> Unit>> = emptyList()) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Reactions.picker.forEach { e ->
                        Text(e, fontSize = 30.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { onReact(e) }.padding(6.dp))
                    }
                }
                Spacer(Modifier.size(8.dp))
                Text(m.body.take(200), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.size(8.dp))
                com.yatesv.contacthub.data.Links.find(m.body).distinctBy { it.target }.take(3).forEach { l -> TextButton({ onLink(l) }) { Text(linkLabel(l)) } }
                TextButton({ onCopy(m.body) }) { Text("Copy text") }
                if (m.body.isNotBlank()) TextButton(onSelect) { Text("Select text") }
                extra.forEach { (label, act) -> TextButton(act) { Text(label) } }
                Otp.find(m.body)?.let { code -> TextButton({ onCopy(code) }) { Text("Copy code $code") } }
                TextButton({ onStar(!isStarred) }) { Text(if (isStarred) "Unstar" else "Star") }
                Text(fullTime(m.date) + (if (m.rcs) " · RCS" else ""), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp))
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Close") } },
    )
}

fun copy(ctx: Context, s: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("text", s))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
/** [pickOnly] = straight to the date and time, for a reminder */
fun ScheduleDialog(onDismiss: () -> Unit, pickOnly: Boolean = false, onPickRepeat: (Long, String) -> Unit) {
    var repeat by remember { mutableStateOf("") }
    val onPick: (Long) -> Unit = { onPickRepeat(it, repeat) }
    var custom by remember { mutableStateOf(pickOnly) }
    var pickedDay by remember { mutableStateOf<Long?>(null) }
    fun at(daysAhead: Int, hour: Int, min: Int = 0) = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, daysAhead); set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, min); set(Calendar.SECOND, 0)
    }.timeInMillis
    if (!custom) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Schedule message") },
            text = {
                Column {
                    TextButton({ onPick(System.currentTimeMillis() + 3_600_000) }) { Text("In 1 hour") }
                    val tonight = at(0, 20)
                    if (tonight > System.currentTimeMillis()) TextButton({ onPick(tonight) }) { Text("Tonight, 8:00 PM") }
                    TextButton({ onPick(at(1, 9)) }) { Text("Tomorrow, 9:00 AM") }
                    TextButton({ onPick(at(1, 13)) }) { Text("Tomorrow, 1:00 PM") }
                    TextButton({ custom = true }) { Text("Pick date & time…") }
                    Text("Repeat", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 12.dp, top = 8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        com.yatesv.contacthub.data.Recurring.RULES.forEach { (k, l) -> androidx.compose.material3.FilterChip(repeat == k, { repeat = k }, { Text(l) }) }
                    }
                }
            },
            confirmButton = { TextButton(onDismiss) { Text("Cancel") } },
        )
    } else if (pickedDay == null) {
        // DatePicker works in UTC days: hand it today's *local* date (after 6 PM it used to preselect tomorrow)
        val todayUtc = remember {
            val l = Calendar.getInstance()
            Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { clear(); set(l.get(Calendar.YEAR), l.get(Calendar.MONTH), l.get(Calendar.DAY_OF_MONTH)) }.timeInMillis
        }
        val state = rememberDatePickerState(initialSelectedDateMillis = todayUtc)
        DatePickerDialog(onDismissRequest = onDismiss, confirmButton = {
            TextButton({ pickedDay = state.selectedDateMillis ?: todayUtc }) { Text("Next") }
        }) { DatePicker(state) }
    } else {
        val t = rememberTimePickerState(initialHour = 9, initialMinute = 0)
        var past by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = onDismiss,
            text = { Column {
                if (past) Text("That time has already passed. Pick a later time.", color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
                TimePicker(t)
            } },
            confirmButton = {
                TextButton({
                    // DatePicker gives UTC midnight; convert to the local day
                    val utc = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = pickedDay!! }
                    val local = Calendar.getInstance().apply {
                        set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH), t.hour, t.minute, 0)
                    }
                    if (local.timeInMillis <= System.currentTimeMillis() + 30_000) past = true else onPick(local.timeInMillis)
                }) { Text("Schedule") }
            },
            dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
        )
    }
}

@Composable
private fun GroupDialog(key: String, addresses: List<String>, group: GroupInfo?, extras: Map<String, ContactExtra>, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(group?.name.orEmpty()) }
    var photo by remember { mutableStateOf(group?.photoUri.orEmpty()) }
    var colorFor by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            photo = uri.toString()
        }
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Group") },
        text = {
            Column {
                Text("Name and photo are only saved on your phone. Nothing is sent to the group.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(name, { name = it }, label = { Text("Group name") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                    Avatar(name.ifBlank { "Group" }, photo.ifBlank { null }, 48.dp, group = photo.isBlank())
                    TextButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Choose photo") }
                    if (photo.isNotBlank()) TextButton({ photo = "" }) { Text("Remove") }
                }
                // Group texts can't change who's in them: this starts a new group with the people you pick
                if (addresses.size > 1) TextButton({ onDone(); Nav.newChatPrefill = addresses; Nav.go(Screen.NewChat) }) { Text("Add or remove people (starts a new group)") }
                Text("Member colors", style = MaterialTheme.typography.labelLarge)
                addresses.forEach { a ->
                    val k = Phone.norm(a)
                    Row(Modifier.fillMaxWidth().clickable { colorFor = k }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(18.dp).clip(RoundedCornerShape(9.dp)).background(memberColor(a, extras[k]?.groupColor ?: 0)))
                        Text(Hub.contacts.cached(a)?.name ?: Phone.pretty(a), Modifier.padding(start = 10.dp))
                    }
                }
                colorFor?.let { k ->
                    ColorRow("Color for ${Hub.contacts.cached(k)?.name ?: Phone.pretty(k)}", extras[k]?.groupColor ?: 0) { c ->
                        scope.launch {
                            val e = Hub.db.dao().extra(k) ?: ContactExtra(k)
                            Hub.db.dao().putExtra(e.copy(groupColor = c)); Hub.changed()
                        }
                        colorFor = null
                    }
                }
            }
        },
        confirmButton = {
            TextButton({
                // App-wide scope: closing the dialog would cancel its own scope before the save finished
                Hub.scope.launch { Hub.db.dao().putGroup(GroupInfo(key, name.trim(), photo)); Hub.changed() }
                onDone()
            }) { Text("Save") }
        },
    )
}

/** Who it's from/to, when it was sent, how (SMS/MMS/RCS), delivery and SIM. */
@Composable
private fun MessageDetails(m: Msg, key: String, addresses: List<String>, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val kind = when {
        m.key.startsWith("s:") -> "Text message (SMS)"
        m.key.startsWith("m:") -> "Picture/group message (MMS)"
        m.key.startsWith("q:") -> "Waiting to send"
        else -> "Chat message (RCS)"
    }
    fun who(n: String) = (Hub.contacts.cached(n)?.name?.let { "$it · " } ?: "") + Phone.pretty(n)
    val rows = buildList {
        add("Type" to kind)
        if (m.outgoing) add("To" to (addresses.joinToString("\n") { who(it) }.ifBlank { InboxData.nameFor(key, addresses, null, null) }))
        else add("From" to (m.sender.takeIf { it.isNotBlank() }?.let { s -> if (s.any { it.isDigit() }) who(s) else s } ?: InboxData.nameFor(key, addresses, null, null)))
        add((if (m.outgoing) "Sent" else "Received") to java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.LONG, java.text.DateFormat.MEDIUM).format(java.util.Date(m.date)))
        if (m.outgoing) add("Status" to when (m.status) {
            1 -> "Sending"; 2 -> "Not sent"; 3 -> "Not confirmed (check Google Messages)"; 4 -> "Waiting to send over RCS"
            else -> if (m.delivered) "Delivered" else if (m.key.startsWith("s:")) "Sent (no delivery report)" else "Sent"
        })
        com.yatesv.contacthub.engine.HubSms.simName(ctx, m.subId)?.let { add("SIM" to it) }
        if (m.attachments.isNotEmpty()) add("Attachments" to m.attachments.joinToString(", ") { it.mime })
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Message details") },
        text = {
            Column {
                rows.forEach { (k, v) ->
                    Text(k, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                    androidx.compose.foundation.text.selection.SelectionContainer { Text(v, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        },
        confirmButton = { TextButton(onDone) { Text("Close") } },
    )
}
