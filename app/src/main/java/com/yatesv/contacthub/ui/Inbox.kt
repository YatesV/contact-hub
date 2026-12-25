package com.yatesv.contacthub.ui

import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.Categorize
import com.yatesv.contacthub.data.Category
import com.yatesv.contacthub.data.ConvMeta
import com.yatesv.contacthub.data.Folder
import com.yatesv.contacthub.data.Phone
import com.yatesv.contacthub.data.Reactions
import com.yatesv.contacthub.engine.ActionReceiver
import com.yatesv.contacthub.engine.MessagesListener
import com.yatesv.contacthub.engine.Notifier
import com.yatesv.contacthub.engine.OutsideReplies
import kotlinx.coroutines.launch

data class ConvRow(
    val key: String,
    val threadId: Long,
    val addresses: List<String>,
    val name: String,
    val photo: String?,
    val snippet: String,
    val date: Long,
    val unread: Boolean,
    val meta: ConvMeta,
    val category: Category,
    val isGroup: Boolean,
    val lastIncoming: Long = 0,
    /** The newest message is yours: the row says "You: …" */
    val outgoing: Boolean = false,
    /** How many messages are waiting (0 when read) */
    val unreadCount: Int = 0,
    /** Text you typed there but didn't send */
    val draft: String = "",
)

object InboxData {
    /** Last inbox, shown instantly while it refreshes. */
    @Volatile var cache: List<ConvRow>? = null

    private val installTime by lazy {
        runCatching { Hub.app.packageManager.getPackageInfo(Hub.app.packageName, 0).firstInstallTime }.getOrDefault(0L)
    }

    fun nameFor(key: String, addresses: List<String>, meta: ConvMeta?, groupName: String?): String {
        if (!groupName.isNullOrBlank()) return groupName
        if (!meta?.customName.isNullOrBlank()) return meta!!.customName
        if (Phone.isNameKey(key)) return Phone.nameOf(key)
        val list = addresses.ifEmpty { key.split(',') }
        return list.joinToString(", ") { a -> Hub.contacts.cached(a)?.name?.let { if (list.size > 1) it.substringBefore(' ') else it } ?: Phone.pretty(a) }
    }

    fun snippetText(raw: String): String {
        val r = if (Hub.settings.value.convertReactions) Reactions.parse(raw) else null
        return if (r != null) "Reacted ${r.emoji} to “${r.target.take(40)}”" else com.yatesv.contacthub.data.Looks.label(raw)
    }

    /** The line under the name, with "You:" in front of your own messages. */
    fun preview(r: ConvRow): String = when {
        r.draft.isNotBlank() -> "Draft: " + r.draft.trim()
        !r.outgoing || r.snippet.isBlank() -> r.snippet
        r.snippet.startsWith("Reacted ") -> "You r" + r.snippet.drop(1)
        else -> "You: " + r.snippet.removeSuffix(": your turn").replace("🎨 An Orbit", "🎨 My Orbit")
    }

    /** The same text can be in the phone's texts and in Orbit's own copy: that counts once. */
    fun countUnread(texts: List<Pair<String, Long>>, own: List<Pair<String, Long>>): Int =
        (texts.size + own.count { (b, d) -> texts.none { (tb, td) -> tb.trim() == b.trim() && kotlin.math.abs(td - d) < 180_000 } }).coerceAtLeast(1)

    suspend fun load(): List<ConvRow> {
        val s = Hub.settings.value
        val dao = Hub.db.dao()
        val convs = Hub.sms.conversations(s.olderThan6Months)
        val metas = dao.allMeta().associateBy { it.key }
        val groups = dao.allGroups().associateBy { it.convKey }
        val locals = dao.allLocal().groupBy { it.convKey }
        val blocked = Hub.contacts.blockedList().map { Phone.norm(it) }.toSet()
        val seen = HashSet<String>()
        val drafts = com.yatesv.contacthub.data.Drafts.all(Hub.app)

        fun row(key: String, thread: Long, addresses: List<String>, snippet: String, date: Long, lastIn: Long): ConvRow {
            val meta = metas[key] ?: ConvMeta(key)
            val localLast = locals[key]?.lastOrNull()
            val (snip, d) = if (localLast != null && localLast.date > date) localLast.body to localLast.date else snippet to date
            val localIn = locals[key]?.lastOrNull { !it.outgoing }?.date ?: 0
            val lastIncoming = maxOf(lastIn, localIn)
            val isContact = addresses.any { Hub.contacts.cached(it) != null }
            val isGroup = Phone.isGroupKey(key)
            return ConvRow(
                key, thread, addresses, nameFor(key, addresses, meta, groups[key]?.name),
                groups[key]?.photoUri?.ifBlank { null } ?: meta.photoUri.ifBlank { null }
                    ?: if (!isGroup) Hub.contacts.cached(addresses.firstOrNull().orEmpty())?.photo else null,
                snippetText(snip), d,
                unread = lastIncoming > maxOf(meta.lastRead, installTime),
                meta = meta,
                category = Categorize.of(key, snip, isContact, addresses.size == 1 && Phone.norm(addresses[0]) in blocked),
                isGroup = isGroup,
                draft = drafts[key].orEmpty(),
                lastIncoming = lastIncoming,
                // Newer than anything received = you sent it (the phone's list doesn't say which)
                outgoing = if (localLast != null && localLast.date > date) localLast.outgoing else date > lastIncoming + 2_000,
            )
        }

        val rows = ArrayList<ConvRow>()
        for (c in convs) {
            if (!seen.add(c.key)) continue
            rows += row(c.key, c.threadId, c.addresses, c.snippet, c.date, c.lastIncoming)
        }
        for ((key, list) in locals) {
            if (key in seen) continue
            val last = list.last()
            rows += row(key, 0, Phone.addresses(key), last.body, last.date, 0)
        }
        fun readUpTo(r: ConvRow) = maxOf(r.meta.lastRead, installTime)
        // Replied from another app since: that chat has been seen
        val elsewhere = Hub.sms.sentElsewhere(rows.filter { it.unread }.associate { it.threadId to readUpTo(it) }, Hub.app.packageName)
        rows.indices.forEach { i ->
            val r = rows[i]
            val sent = elsewhere[r.threadId].takeIf { r.unread } ?: return@forEach
            val at = OutsideReplies.newest(sent, OutsideReplies.orbitSends(Hub.app, r.key) + locals[r.key].orEmpty().filter { it.outgoing }.map { it.date })
            if (at <= readUpTo(r)) return@forEach
            OutsideReplies.markReadUpTo(r.key, at)
            rows[i] = r.copy(meta = r.meta.copy(lastRead = at), unread = r.lastIncoming > at)
            if (!rows[i].unread) Notifier.cancel(Hub.app, r.key)
        }
        val waiting = Hub.sms.unreadSince(rows.filter { it.unread }.associate { it.threadId to readUpTo(it) })
        return rows.map { r ->
            if (!r.unread) r
            else r.copy(unreadCount = countUnread(waiting[r.threadId].orEmpty(),
                locals[r.key].orEmpty().filter { !it.outgoing && it.date > readUpTo(r) }.map { it.body to it.date }))
        }.sortedWith(compareByDescending<ConvRow> { it.meta.pinned }.thenByDescending { it.date })
    }

    suspend fun updateMeta(key: String, block: (ConvMeta) -> ConvMeta) {
        val dao = Hub.db.dao()
        dao.putMeta(block(dao.meta(key) ?: ConvMeta(key)))
        Hub.changed()
    }
}

enum class InboxMode { NORMAL, HIDDEN, ARCHIVED }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(mode: InboxMode = InboxMode.NORMAL) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val version by Hub.version.collectAsState()
    val settings by Hub.settings.flow.collectAsState()
    val banner by Hub.banner.collectAsState()
    val l360Status by Hub.l360.status.collectAsState()
    val folders by Hub.db.dao().foldersFlow().collectAsState(emptyList())
    var rows by remember { mutableStateOf(InboxData.cache) }
    var filter by remember { mutableStateOf("all") }
    var menu by remember { mutableStateOf(false) }
    val rowBounds = remember { HashMap<String, androidx.compose.ui.geometry.Rect>() }
    var folderFor by remember { mutableStateOf<ConvRow?>(null) }
    var snoozeFor by remember { mutableStateOf<ConvRow?>(null) }
    var showSnoozed by remember { mutableStateOf(false) }
    val orbitV by Hub.orbit.version.collectAsState()
    val snoozes = remember(version, orbitV) { Hub.orbit.snoozes() }
    fun snoozed(r: ConvRow) = snoozes[r.key]?.let { (until, at) -> com.yatesv.contacthub.data.Snooze.hidden(until, at, r.lastIncoming) } == true
    val view = androidx.compose.ui.platform.LocalView.current
    fun openMenu(r: ConvRow) {
        Haptics.long(view)
        ConvMenu.open = ConvMenu.Request(r, rowBounds[r.key], snoozed = snoozes.containsKey(r.key),
            onOpen = { ChatCache.preload(r.key); Nav.go(Screen.Chat(r.key)) },
            onSnooze = { snoozeFor = r }, onFolder = { folderFor = r })
    }

    LaunchedEffect(version, settings.olderThan6Months) {
        if (rows != null) kotlinx.coroutines.delay(150)
        // Off the main thread: it reads contacts/blocked numbers and runs text checks for every chat
        rows = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { InboxData.load() }.getOrNull() } ?: rows ?: emptyList()
        InboxData.cache = rows
    }

    val visible = rows.orEmpty().filter { r ->
        when (mode) {
            InboxMode.HIDDEN -> r.meta.hidden
            InboxMode.ARCHIVED -> r.meta.archived && !r.meta.hidden
            InboxMode.NORMAL -> !r.meta.hidden && !r.meta.archived && (showSnoozed || !snoozed(r))
        }
    }.filter { r ->
        when {
            mode != InboxMode.NORMAL || filter == "all" -> true
            filter.startsWith("f:") -> r.meta.folderId == filter.removePrefix("f:").toLong()
            else -> r.category.name == filter
        }
    }

    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val pinned = if (mode == InboxMode.NORMAL && filter == "all") visible.filter { it.meta.pinned }.take(9) else emptyList() // any more stay in the list below
    val list = visible.filter { it !in pinned }
    // Warm the chats you're most likely to open so they come up instantly
    LaunchedEffect(mode) { (pinned + list).take(6).forEach { ChatCache.preload(it.key) } }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(when (mode) { InboxMode.HIDDEN -> "Hidden"; InboxMode.ARCHIVED -> "Archived"; else -> "Messages" }) },
                navigationIcon = { if (mode != InboxMode.NORMAL) IconButton({ Nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                scrollBehavior = scroll,
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f)),
                actions = {
                    if (mode == InboxMode.NORMAL) {
                        Box {
                            IconButton({ menu = true }) { Icon(Icons.Default.MoreHoriz, "More") }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text("Mark all as read") }, {
                                    menu = false
                                    val unread = rows.orEmpty().filter { it.unread }.map { it.key }
                                    scope.launch {
                                        unread.forEach { k -> runCatching { ActionReceiver.markRead(k); com.yatesv.contacthub.engine.Notifier.cancel(ctx, k) } }
                                        Hub.banner.value = if (unread.isEmpty()) "Nothing unread" else "Marked ${unread.size} chat${if (unread.size == 1) "" else "s"} as read"
                                    }
                                }, leadingIcon = { Icon(androidx.compose.material.icons.Icons.Default.DoneAll, null) })
                                DropdownMenuItem({ Text("Archived") }, { menu = false; Nav.go(Screen.Archived) }, leadingIcon = { Icon(Icons.Default.Archive, null) })
                                DropdownMenuItem({ Text("Starred messages") }, { menu = false; Nav.go(Screen.Starred) }, leadingIcon = { Icon(Icons.Default.Star, null) })
                                DropdownMenuItem({ Text("Scheduled") }, { menu = false; Nav.go(Screen.Scheduled) }, leadingIcon = { Icon(Icons.Default.Schedule, null) })
                                DropdownMenuItem({ Text("Hidden chats") }, {
                                    menu = false
                                    (ctx as? MainActivity)?.let { act -> unlockHidden(act) { Nav.go(Screen.Hidden) } }
                                })
                                DropdownMenuItem({ Text("New folder") }, { menu = false; folderFor = ConvRow("", 0, emptyList(), "", null, "", 0, false, ConvMeta(""), Category.ALL, false) })
                            }
                        }
                        IconButton({ Nav.go(Screen.NewChat) }) { Icon(Icons.Default.EditNote, "New message", tint = MaterialTheme.colorScheme.primary) }
                    }
                },
            )
        },
    ) { pad ->
        // Blur the list back when a long-press action dialog is up, so it reads as lifted in front
        Column(Modifier.padding(pad).fillMaxSize().recedeBehind(ConvMenu.open != null || snoozeFor != null || folderFor != null, settings.menuBlur)) {
            if (mode == InboxMode.NORMAL) UpdateBanner()
            androidx.compose.animation.AnimatedVisibility(banner.isNotBlank()) { Banner(banner) { Hub.banner.value = "" } }
            // ✕ hides these until the message changes / Orbit restarts
            var l360Closed by remember(l360Status) { mutableStateOf(false) }
            if (l360Status.isNotBlank() && mode == InboxMode.NORMAL && !l360Closed) Banner(l360Status, "Fix", { Nav.go(Screen.SettingsPage("life360")) }) { l360Closed = true }
            var listenerClosed by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            if (mode == InboxMode.NORMAL && settings.engine == "auto" && !MessagesListener.connected && !com.yatesv.contacthub.engine.HubSms.isDefault(ctx) && !listenerClosed) {
                Banner("Turn on notification access so RCS chats and replies work.", "Open", { openListener(ctx) }) { listenerClosed = true }
            }
            when {
                rows == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator() }
                else -> { val sp = rememberSpeedScroll(settings.scrollSpeed); LazyColumn(Modifier.fillMaxSize().then(sp.modifier), state = sp.state, userScrollEnabled = sp.native) {
                    if (mode == InboxMode.NORMAL) item(key = "search") { SearchPill { Nav.go(Screen.Search) } }
                    if (mode == InboxMode.NORMAL && settings.showCategories) item(key = "chips") {
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Category.entries.forEach { c ->
                                val id = if (c == Category.ALL) "all" else c.name
                                val count = if (c == Category.ALL) 0 else rows.orEmpty().count { it.category == c && it.unread && !it.meta.hidden && !it.meta.archived }
                                Pill(if (count > 0) "${c.label} $count" else c.label, filter == id) { filter = id }
                            }
                            folders.forEach { f -> Pill(f.name, filter == "f:${f.id}") { filter = "f:${f.id}" } }
                        }
                    }
                    val snoozedCount = if (mode == InboxMode.NORMAL) rows.orEmpty().count { !it.meta.hidden && !it.meta.archived && snoozed(it) } else 0
                    if (snoozedCount > 0 || showSnoozed) item(key = "snoozed") {
                        TextButton({ showSnoozed = !showSnoozed }, Modifier.padding(horizontal = 8.dp)) {
                            Text(if (showSnoozed) "Hide snoozed chats" else "💤 $snoozedCount snoozed · show")
                        }
                    }
                    if (pinned.isNotEmpty()) item(key = "pinned") {
                        PinnedGrid(pinned, onOpen = { ChatCache.preload(it.key); Nav.go(Screen.Chat(it.key)) }, onLong = { openMenu(it) }, onBounds = { k, b -> rowBounds[k] = b })
                    }
                    if (list.isEmpty() && pinned.isEmpty()) item(key = "empty") {
                        EmptyState(Icons.Default.ChatBubbleOutline, "Nothing here", when (mode) {
                            InboxMode.HIDDEN -> "Long-press a chat and pick Hide to move it here."
                            InboxMode.ARCHIVED -> "Archived chats show up here."
                            else -> "Tap the pencil to start a conversation."
                        })
                    }
                    items(list, key = { it.key }) { r ->
                        Box(listItemMotion()) {
                          SwipeRow(r, settings.swipeLeft, settings.swipeRight) {
                            ConvItem(r, onClick = { ChatCache.preload(r.key); Nav.go(Screen.Chat(r.key)) }, onLong = { openMenu(r) },
                                onBounds = { rowBounds[r.key] = it })
                        } }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                } }
            }
        }
    }

    snoozeFor?.let { r -> SnoozeDialog(r.key) { snoozeFor = null } }
    folderFor?.let { r -> FolderDialog(r.key.ifBlank { null }, folders) { folderFor = null } }
}

@Composable
private fun FolderDialog(key: String?, folders: List<Folder>, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (key == null) "Folders" else "Move to folder") },
        text = {
            Column {
                if (key != null) {
                    TextButton({ scope.launch { InboxData.updateMeta(key) { it.copy(folderId = 0) }; onDone() } }) { Text("No folder") }
                    folders.forEach { f ->
                        TextButton({ scope.launch { InboxData.updateMeta(key) { it.copy(folderId = f.id) }; onDone() } }) { Text("📁 ${f.name}") }
                    }
                } else folders.forEach { f ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("📁 ${f.name}", Modifier.weight(1f))
                        TextButton({ scope.launch { Hub.db.dao().deleteFolder(f.id) } }) { Text("Delete") }
                    }
                }
                OutlinedTextField(name, { name = it }, label = { Text("New folder name") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton({
                scope.launch {
                    if (name.isNotBlank()) {
                        val id = Hub.db.dao().addFolder(Folder(name = name.trim()))
                        if (key != null) InboxData.updateMeta(key) { it.copy(folderId = id) }
                    }
                    onDone()
                }
            }) { Text(if (name.isBlank()) "Done" else "Create") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
/** What a swipe does, and how it looks behind the row. */
private class SwipeLook(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val color: Color)

private fun swipeLook(action: String, r: ConvRow): SwipeLook = when (action) {
    "archive" -> SwipeLook(if (r.meta.archived) "Unarchive" else "Archive", if (r.meta.archived) Icons.Default.Unarchive else Icons.Default.Archive, Color(0xFF1E8E3E))
    "pin" -> SwipeLook(if (r.meta.pinned) "Unpin" else "Pin", Icons.Default.PushPin, Color(0xFF1A73E8))
    "mute" -> SwipeLook(if (r.meta.muted) "Unmute" else "Mute", if (r.meta.muted) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff, Color(0xFFB45309))
    else -> SwipeLook("Read", Icons.Default.DoneAll, Color(0xFF6D4AE0))
}

@Composable
private fun SwipeRow(r: ConvRow, left: String, right: String, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val view = androidx.compose.ui.platform.LocalView.current
    val row by androidx.compose.runtime.rememberUpdatedState(r)
    fun run(action: String) {
        Haptics.confirm(view)
        scope.launch {
            when (action) {
                "archive" -> InboxData.updateMeta(row.key) { it.copy(archived = !it.archived) }
                "pin" -> InboxData.updateMeta(row.key) { it.copy(pinned = !it.pinned) }
                "mute" -> InboxData.updateMeta(row.key) { it.copy(muted = !it.muted) }
                "read" -> ActionReceiver.markRead(row.key)
            }
        }
    }
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> run(right)
            SwipeToDismissBoxValue.EndToStart -> run(left)
            else -> {}
        }
        false
    })
    // Far enough that letting go does it: the icon pops and you feel a tick
    val armed = state.targetValue != SwipeToDismissBoxValue.Settled
    LaunchedEffect(armed) { if (armed) Haptics.tap(view) }
    SwipeToDismissBox(
        state,
        enableDismissFromStartToEnd = right != "none",
        enableDismissFromEndToStart = left != "none",
        backgroundContent = {
            val toRight = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            if (state.dismissDirection != SwipeToDismissBoxValue.Settled) {
                val look = swipeLook(if (toRight) right else left, r)
                val pop by androidx.compose.animation.core.animateFloatAsState(if (armed) 1.15f else 0.8f, Motion.popSpec(Motion.Cat.BUTTONS), label = "swipe icon")
                Box(Modifier.fillMaxSize().background(look.color).padding(horizontal = 22.dp),
                    contentAlignment = if (toRight) Alignment.CenterStart else Alignment.CenterEnd) {
                    Column(Modifier.graphicsLayer { scaleX = pop; scaleY = pop }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(look.icon, null, tint = Color.White)
                        Text(look.label, color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        },
    ) { Box(Modifier.background(MaterialTheme.colorScheme.background)) { content() } }
}

/** Accent pill with how many messages are waiting; pops in and out. */
@Composable
private fun UnreadBadge(r: ConvRow, modifier: Modifier = Modifier) {
    // Keeps the last number while it shrinks away, instead of flashing 0
    val shown = remember { androidx.compose.runtime.mutableIntStateOf(r.unreadCount) }
    if (r.unread) shown.intValue = r.unreadCount.coerceAtLeast(1)
    androidx.compose.animation.AnimatedVisibility(r.unread, modifier, enter = androidx.compose.animation.scaleIn(Motion.popSpec(Motion.Cat.LISTS)) + androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.scaleOut(Motion.spec(Motion.Cat.LISTS)) + androidx.compose.animation.fadeOut()) {
        Box(Modifier.heightIn(min = 20.dp).widthIn(min = 20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center) {
            Text(if (shown.intValue > 99) "99+" else "${shown.intValue}", color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
    }
}

/** Search field that opens full search (sits under the big title, like a phone's own apps). */
@Composable
fun SearchPill(onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).sharedBox("search").clip(RoundedCornerShape(12.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text("Search", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun Pill(label: String, selected: Boolean, onClick: () -> Unit) {
    val bg by androidx.compose.animation.animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh, Motion.spec(Motion.Cat.BUTTONS), label = "pill")
    Text(label, color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg)
            // Screen readers: a tab-like filter that says whether it's picked
            .androidx_selectable(selected, onClick).padding(horizontal = 14.dp, vertical = 7.dp))
}

/** Pinned chats as big circles at the top. */
@OptIn(ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PinnedGrid(rows: List<ConvRow>, onOpen: (ConvRow) -> Unit, onLong: (ConvRow) -> Unit, onBounds: (String, androidx.compose.ui.geometry.Rect) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly, maxItemsInEachRow = 3,
    ) {
        rows.forEach { r ->
            Column(Modifier.width(110.dp).onGloballyPositioned { onBounds(r.key, it.boundsInWindow()) }.padding(vertical = 8.dp).clip(RoundedCornerShape(16.dp))
                .combinedClickable(onClick = { onOpen(r) }, onLongClick = { onLong(r) }, onClickLabel = "Open chat", onLongClickLabel = "Chat options")
                .semanticsUnread(r).padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box {
                    Avatar(r.name, r.photo, 76.dp, group = r.isGroup && r.photo == null, sharedKey = r.key)
                    UnreadBadge(r, Modifier.align(Alignment.TopEnd).border(2.dp, MaterialTheme.colorScheme.background, CircleShape).padding(2.dp))
                }
                Text(r.name.substringBefore(' '), Modifier.padding(top = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium, fontWeight = if (r.unread) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConvItem(r: ConvRow, onClick: () -> Unit, onLong: () -> Unit, onBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {}) {
    val style = LocalChatStyle.current
    val vPad = if (style.compact) 9.dp else 12.dp
    val avatar = if (style.compact) 42.dp else 54.dp
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().onGloballyPositioned { onBounds(it.boundsInWindow()) }.pressScale(press, 0.985f)
            .combinedClickable(press, androidx.compose.material3.ripple(), onClick = onClick, onLongClick = onLong,
                onClickLabel = "Open chat", onLongClickLabel = "Chat options")
            // Screen readers hear "3 unread" and the latest message in one go
            .semanticsUnread(r)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (style.showAvatars) {
            Avatar(r.name, r.photo, avatar, group = r.isGroup && r.photo == null, sharedKey = r.key)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Column(Modifier.padding(vertical = vPad)) {
                // Unread stands out by weight and color; read chats stay calm
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(r.name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (r.unread) FontWeight.Bold else FontWeight.Medium)
                        if (r.meta.muted) Icon(Icons.Default.NotificationsOff, "Muted", Modifier.padding(start = 6.dp).size(14.dp), tint = quiet)
                        if (r.meta.pinned) Icon(Icons.Default.PushPin, "Pinned", Modifier.padding(start = 6.dp).size(14.dp), tint = quiet)
                    }
                    Text(shortTime(r.date), style = MaterialTheme.typography.bodySmall, maxLines = 1,
                        color = if (r.unread) MaterialTheme.colorScheme.primary else quiet, fontWeight = if (r.unread) FontWeight.SemiBold else FontWeight.Normal)
                }
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(InboxData.preview(r), Modifier.weight(1f), maxLines = if (style.compact) 1 else 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium, color = if (r.unread) MaterialTheme.colorScheme.onSurface else quiet)
                    UnreadBadge(r, Modifier.padding(start = 10.dp))
                }
            }
            androidx.compose.material3.HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

// ---------------- New chat ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewChatScreen() {
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(Nav.newChatPrefill.map { (Hub.contacts.cached(it)?.name ?: Phone.pretty(it)) to it }.also { Nav.newChatPrefill = emptyList() }) }
    var contacts by remember { mutableStateOf(emptyList<com.yatesv.contacthub.data.ContactInfo>()) }
    LaunchedEffect(Unit) { contacts = Hub.contacts.all() }
    val matches = contacts.filter { query.isBlank() || it.name.contains(query, true) || Phone.norm(it.number).contains(Phone.norm(query)) }
        .distinctBy { Phone.norm(it.number) }.take(200)

    fun start() {
        val numbers = picked.map { it.second }.ifEmpty { if (query.any { it.isDigit() }) listOf(query) else emptyList() }
        if (numbers.isEmpty()) return
        Nav.replace(Screen.Chat(Phone.convKey(numbers)))
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("New chat") }, navigationIcon = { IconButton({ Nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = { TextButton(::start) { Text(if (picked.size > 1) "Start group" else "Start") } })
    }) { pad ->
        Column(Modifier.padding(pad)) {
            if (picked.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                picked.forEach { p -> androidx.compose.material3.InputChip(true, { picked = picked - p }, { Text(p.first) }) }
            }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(12.dp), singleLine = true,
                label = { Text("Name or number") })
            if (query.count { it.isDigit() } >= 3) {
                SettingRow("Text ${Phone.pretty(query)}", onClick = { picked = picked + (Phone.pretty(query) to query); query = "" })
            }
            LazyColumn {
                items(matches, key = { it.id.toString() + it.number }) { c ->
                    Row(listItemMotion().fillMaxWidth().clickable {
                        picked = picked + (c.name to c.number); query = ""
                    }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(c.name, c.photo, 44.dp)
                        Spacer(Modifier.width(14.dp))
                        Column { Text(c.name); Text(Phone.pretty(c.number), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    }
}

// ---------------- Search / Starred / Scheduled ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen() {
    var q by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf(listOf<Triple<String, String, com.yatesv.contacthub.data.Msg>>()) }
    LaunchedEffect(q) {
        if (q.length < 2) { hits = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(250)
        // Texts, group/picture-message text, and RCS messages Orbit saw
        val sms = runCatching { Hub.sms.search(q) }.getOrDefault(emptyList()).map { Triple(it.key.ifBlank { Phone.convKey(listOf(it.address)) }, it.address, it.msg) }
        val local = Hub.db.dao().allLocal().filter { it.body.contains(q, true) }
            .map { Triple(it.convKey, "", com.yatesv.contacthub.data.Msg("l:${it.id}", it.body, it.date, it.outgoing)) }
        hits = (sms + local).sortedByDescending { it.third.date }
    }
    // People whose name or number matches: tap to jump straight into the chat
    var people by remember { mutableStateOf(listOf<com.yatesv.contacthub.data.ContactInfo>()) }
    LaunchedEffect(q) {
        val digits = q.filter { it.isDigit() }
        people = if (q.isBlank()) emptyList() else runCatching { Hub.contacts.all() }.getOrDefault(emptyList())
            .filter { it.name.contains(q, true) || (digits.length >= 3 && Phone.norm(it.number).contains(digits)) }
            .distinctBy { Phone.norm(it.number) }.take(8)
    }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    // Keyboard up as soon as the page opens (after the search bar has morphed into place)
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(if (Motion.enabled()) 250 else 0); runCatching { focus.requestFocus() } }
    Scaffold(topBar = {
        TopAppBar(title = {
            androidx.compose.material3.TextField(q, { q = it },
                Modifier.fillMaxWidth().padding(end = 12.dp).sharedBox("search").focusRequester(focus), singleLine = true,
                placeholder = { Text("Search messages and people", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = { if (q.isNotEmpty()) IconButton({ q = "" }) { Icon(Icons.Default.Close, "Clear") } },
                shape = RoundedCornerShape(12.dp),
                colors = androidx.compose.material3.TextFieldDefaults.colors(
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh))
        }, navigationIcon = { IconButton({ Nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
    }) { pad ->
        when {
            q.length < 2 && people.isEmpty() -> Box(Modifier.padding(pad)) { EmptyState(Icons.Default.Search, "Search Orbit", "Find any text, link or person.") }
            q.length >= 2 && hits.isEmpty() && people.isEmpty() -> Box(Modifier.padding(pad)) { EmptyState(Icons.Default.Search, "No results", "Nothing matches \u201c$q\u201d.") }
        }
        LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            if (people.isNotEmpty()) {
                item(key = "people-title") { SectionTitle("People", listItemMotion()) }
                items(people, key = { "p:" + Phone.norm(it.number) }) { c ->
                    Row(listItemMotion().fillMaxWidth().clickable { Nav.go(Screen.Chat(Phone.convKey(listOf(c.number)))) }
                        .padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(c.name, c.photo, 40.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(highlight(c.name, q), maxLines = 1)
                            Text(Phone.pretty(c.number), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (hits.isNotEmpty()) item(key = "msgs-title") { SectionTitle("Messages · ${hits.size}", listItemMotion()) }
            items(hits, key = { it.first + "|" + it.third.key }) { (key, _, m) ->
                val addrs = Phone.addresses(key)
                val who = InboxData.nameFor(key, addrs, null, null)
                Row(listItemMotion().fillMaxWidth().clickable { Nav.openAt(key, m.key, m.body, m.date) }
                    .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
                    Avatar(who, addrs.singleOrNull()?.let { Hub.contacts.cached(it)?.photo }, 40.dp, group = addrs.size > 1)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(who, style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.weight(1f))
                            Text(shortTime(m.date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(highlight((if (m.outgoing) "You: " else "") + snippet(m.body, q), q), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** The part of a long message around the first match, so the match is visible in two lines. */
fun snippet(body: String, q: String): String {
    val i = body.indexOf(q, ignoreCase = true)
    if (i < 40 || q.isBlank()) return body
    val start = body.lastIndexOf(' ', i - 30).let { if (it < 0) i - 30 else it + 1 }
    return "\u2026" + body.substring(start)
}

/** [text] with every match of [q] in bold and the accent color. */
@Composable
fun highlight(text: String, q: String): androidx.compose.ui.text.AnnotatedString {
    val color = MaterialTheme.colorScheme.primary
    return androidx.compose.ui.text.buildAnnotatedString {
        append(text)
        if (q.isBlank()) return@buildAnnotatedString
        var from = 0
        while (true) {
            val i = text.indexOf(q, from, ignoreCase = true).takeIf { it >= 0 } ?: break
            addStyle(androidx.compose.ui.text.SpanStyle(color = color, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), i, i + q.length)
            from = i + q.length
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StarredScreen() {
    val scope = rememberCoroutineScope()
    val starred by Hub.db.dao().starredFlow().collectAsState(emptyList())
    Scaffold(topBar = {
        TopAppBar(title = { Text("Starred") }, navigationIcon = { IconButton({ Nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
    }) { pad ->
        if (starred.isEmpty()) Box(Modifier.padding(pad)) { EmptyState(Icons.Default.Star, "No starred messages", "Long-press a message and tap Star.") }
        LazyColumn(Modifier.padding(pad)) {
            items(starred, key = { it.msgKey }) { s ->
                Box(listItemMotion()) { SettingRow(InboxData.nameFor(s.convKey, Phone.addresses(s.convKey), null, null), s.body, onClick = { Nav.openAt(s.convKey, s.msgKey, s.body, s.date) }) {
                    TextButton({ scope.launch { Hub.db.dao().unstar(s.msgKey) } }) { Text("Unstar") }
                } }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduledScreen() {
    val scope = rememberCoroutineScope()
    val list by Hub.db.dao().scheduledFlow().collectAsState(emptyList())
    Scaffold(topBar = {
        TopAppBar(title = { Text("Scheduled") }, navigationIcon = { IconButton({ Nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
    }) { pad ->
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var editing by remember { mutableStateOf<com.yatesv.contacthub.data.Scheduled?>(null) }
        val v by Hub.orbit.version.collectAsState()
        val reminders = remember(v) { Hub.orbit.reminders() }
        if (list.isEmpty() && reminders.isEmpty()) Box(Modifier.padding(pad)) { EmptyState(Icons.Default.Schedule, "Nothing scheduled", "In a chat, type a message, tap +, then Schedule message. Hold a text and tap Remind me to add a reminder.") }
        LazyColumn(Modifier.padding(pad)) {
            if (reminders.isNotEmpty()) item(key = "reminders") { SectionTitle("Reminders", listItemMotion()) }
            items(reminders, key = { "r:${it.id}" }) { r ->
                Box(listItemMotion()) { SettingRow((if (r.call) "📞 " else "⏰ ") + InboxData.nameFor(r.key, Phone.addresses(r.key), null, null), fullTime(r.at) + "\n" + if (r.call) "Call back" else r.body.ifBlank { "📷 Photo" },
                    onClick = { if (r.call) Nav.go(Screen.Chat(r.key)) else Nav.openAt(r.key, r.msgKey, r.body, r.date) }) {
                    TextButton({ com.yatesv.contacthub.engine.Reminders.cancel(ctx, r.id) }) { Text("Cancel") }
                } }
            }
            if (reminders.isNotEmpty() && list.isNotEmpty()) item(key = "texts") { SectionTitle("Texts", listItemMotion()) }
            items(list, key = { it.id }) { s ->
                Box(listItemMotion()) { SettingRow(InboxData.nameFor(s.convKey, Phone.addresses(s.convKey), null, null),
                    "${fullTime(s.sendAt)}" + Hub.orbit.repeatOf(s.id).let { r -> if (r.isBlank()) "" else " · ${com.yatesv.contacthub.data.Recurring.label(r).lowercase()}" } + "\n${s.body}",
                    onClick = { editing = s }) {
                    TextButton({ scope.launch { Hub.db.dao().deleteScheduled(s.id); Hub.orbit.setRepeat(s.id, "") } }) { Text("Cancel") }
                } }
            }
        }
        editing?.let { s ->
            var body by remember(s.id) { mutableStateOf(s.body) }
            AlertDialog(
                onDismissRequest = { editing = null },
                title = { Text("Scheduled for ${fullTime(s.sendAt)}") },
                text = { OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth(), label = { Text("Message") }) },
                confirmButton = { Row {
                    TextButton({
                        editing = null
                        scope.launch {
                            val dao = Hub.db.dao()
                            if (dao.claimScheduled(s.id) == 0) return@launch   // already going out
                            val files = Hub.orbit.scheduleFiles(s.id)
                            com.yatesv.contacthub.engine.SendQueue.add(ctx, s.convKey, if (files.isNotEmpty() && body.startsWith("📎 ")) "" else body,
                                addresses = s.addresses.split(',').filter { it.isNotBlank() }, uris = files)
                            dao.setScheduled(s.id, "sent")
                            runCatching { com.yatesv.contacthub.engine.RecurringTexts.afterSent(s.copy(body = body)) }
                        }
                    }, enabled = body.isNotBlank()) { Text("Send now") }
                    TextButton({
                        editing = null
                        scope.launch { Hub.db.dao().updateScheduledBody(s.id, body.trim()) }
                    }, enabled = body.isNotBlank() && body != s.body) { Text("Save") }
                } },
                dismissButton = { TextButton({ editing = null; Nav.go(Screen.Chat(s.convKey)) }) { Text("Open chat") } },
            )
        }
    }
}

private fun Modifier.androidx_selectable(selected: Boolean, onClick: () -> Unit): Modifier =
    this.then(Modifier.selectable(selected = selected, role = androidx.compose.ui.semantics.Role.Tab, onClick = onClick))

private fun Modifier.semanticsUnread(r: ConvRow): Modifier =
    if (!r.unread) this else this.then(Modifier.semantics { stateDescription = if (r.unreadCount > 1) "${r.unreadCount} unread" else "Unread" })
