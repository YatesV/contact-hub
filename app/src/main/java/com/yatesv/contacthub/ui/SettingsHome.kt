package com.yatesv.contacthub.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yatesv.contacthub.BuildConfig
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.Settings
import com.yatesv.contacthub.engine.HubSms
import com.yatesv.contacthub.engine.Updater
import com.yatesv.contacthub.engine.WebLink

/** One settings page. [parent] is the page it's opened from (null = Settings itself). */
class PageInfo(val id: String, val title: String, val icon: ImageVector, val color: Color, val parent: String? = null)

/** The settings pages, in the groups you see on the main screen. */
val settingsGroups: List<Pair<String, List<PageInfo>>> = listOf(
    "Style" to listOf(
        PageInfo("look", "Look", Icons.Default.Palette, Color(0xFFEC407A)),
        PageInfo("motion", "Animations", Icons.Default.Animation, Color(0xFF8E24AA)),
        PageInfo("chats", "Chats", Icons.AutoMirrored.Filled.Chat, Color(0xFF3D7BFF)),
        PageInfo("inbox", "Inbox & tabs", Icons.Default.Inbox, Color(0xFF5E35B1)),
        PageInfo("share", "Share your look", Icons.Default.QrCode2, Color(0xFF6D4AFF))),
    "Texting & calls" to listOf(
        PageInfo("messaging", "Sending", Icons.AutoMirrored.Filled.Send, Color(0xFF30A46C)),
        PageInfo("notifications", "Notifications", Icons.Default.Notifications, Color(0xFFE5484D)),
        PageInfo("ai", "Auto-reply & AI", Icons.Default.AutoAwesome, Color(0xFFF08C00)),
        PageInfo("recordings", "Call recordings", Icons.Default.Mic, Color(0xFF00897B))),
    "Privacy" to listOf(
        PageInfo("privacy", "Lock & hidden", Icons.Default.Lock, Color(0xFF546E7A)),
        PageInfo("privacydata", "Privacy & data", Icons.Default.Shield, Color(0xFF546E7A))),
    "Connected" to listOf(
        PageInfo("life360", "Life360", Icons.Default.LocationOn, Color(0xFF7B5BFF)),
        PageInfo("laptop", "Text from your laptop", Icons.Default.Laptop, Color(0xFF0288D1)),
        PageInfo("backup", "Backup", Icons.Default.Backup, Color(0xFF00897B))),
    "Orbit" to listOf(
        PageInfo("about", "Updates", Icons.Default.SystemUpdate, Color(0xFF30A46C)),
        PageInfo("help", "Help & developer", Icons.AutoMirrored.Filled.HelpOutline, Color(0xFF546E7A))),
)

/** Pages opened from inside another one: id, title, the page it's on. */
private val innerPages = listOf(
    Triple("arrivals", "Arrival texts", "ai"), Triple("updatehistory", "Update history", "about"), Triple("setup", "Permissions checklist", "help"),
    Triple("reports", "Crash & bug reports", "help"), Triple("developer", "Developer", "help"), Triple("licenses", "Open-source licenses", "help"),
) + Motion.Cat.entries.drop(1).map { Triple("motion:${it.key}", it.label, "motion") }

val settingsPages: Map<String, PageInfo> = settingsGroups.flatMap { it.second }.associateBy { it.id }.let { top ->
    top + innerPages.associate { (id, title, parent) -> top.getValue(parent).let { p -> id to PageInfo(id, title, p.icon, p.color, parent) } }
}

/** "Chats", or "Animations → Menus" for a page inside another. */
fun pagePath(id: String): String = settingsPages[id]?.let { p -> listOfNotNull(p.parent?.let { settingsPages[it]?.title }, p.title).joinToString(" → ") } ?: "Settings"

/** What each page is set to right now, shown at the end of its row. */
@Composable
private fun pageValue(id: String, s: Settings): String? {
    val ctx = LocalContext.current
    return when (id) {
        "look" -> listOf("hub" to "Orbit", "google" to "Google", "samsung" to "Samsung", "imessage" to "iMessage", "custom" to "Custom").firstOrNull { it.first == s.preset }?.second.orEmpty() +
            ", " + when (s.darkMode) { "light" -> "light"; "dark" -> "dark"; "amoled" -> "black"; else -> "auto" }
        "motion" -> if (!Motion.enabled(s)) "Off" else feelText(Motion.Cat.ALL, s)
        "chats" -> "Bubbles, wallpaper"
        "inbox" -> "Swipes, categories"
        "share" -> "Link or QR"
        "messaging" -> if (HubSms.isDefault(ctx)) "Orbit mode" else if (s.engine == "sms") "SMS only" else "RCS"
        "notifications" -> if (s.handleNotifications) "On" else "Off"
        "ai" -> if (s.autoReplyOn) "Replying for you" else "Auto-reply off"
        "privacy" -> if (s.appLock) "Lock on" else "Lock off"
        "life360" -> if (s.l360Token.isNotBlank()) "Signed in" else "Not connected"
        "laptop" -> if (WebLink.state.collectAsState().value.on) "On" else "Off"
        "backup" -> if (s.lastBackup > 0) shortTime(s.lastBackup) else if (s.backupDaily) "Daily" else "Off"
        "about" -> Updater.state.collectAsState().value.let { if (it.available) "Build ${it.latest} is ready" else "Build ${BuildConfig.VERSION_CODE}" }
        else -> null
    }
}

/** What's typed in the search box. Kept here so it's still there when you come back from a result. */
object SettingsSearch { var query by mutableStateOf("") }

/** Where you'd scrolled to on each settings page, so going back puts you where you left off. */
@OptIn(ExperimentalMaterial3Api::class)
object SettingsPlace {
    private val at = HashMap<String, ScrollState>()
    var bar = TopAppBarState(-Float.MAX_VALUE, 0f, 0f); private set
    fun of(page: String) = at.getOrPut(page) { ScrollState(0) }
    /** Opening a page starts at the top. */
    fun forget(page: String) { at.remove(page) }
    fun startOver() { at.clear(); bar = TopAppBarState(-Float.MAX_VALUE, 0f, 0f); SettingsSearch.query = "" }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsHome() {
    val s by Hub.settings.flow.collectAsState()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(SettingsPlace.bar)
    val searching = SettingsSearch.query.isNotBlank()
    BackHandler(SettingsSearch.query.isNotEmpty()) { SettingsSearch.query = "" }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { LargeTopAppBar(title = { Text("Settings") }, scrollBehavior = scroll,
            colors = TopAppBarDefaults.largeTopAppBarColors(containerColor = MaterialTheme.colorScheme.background,
                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f))) },
    ) { pad ->
        Column(Modifier.padding(pad).imePadding().verticalScroll(SettingsPlace.of("home"))) {
            SearchBox()
            if (searching) SearchResults(s)
            else {
                UpdateBanner()
                SetupBanner()
                settingsGroups.forEach { (name, pages) ->
                    Section(name) { pages.forEach { p -> PageRow(p.title, pageValue(p.id, s), p.icon, p.color) { Nav.go(Screen.SettingsPage(p.id)) } } }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SearchBox() {
    val focus = LocalFocusManager.current
    val q = SettingsSearch.query
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .heightIn(min = 48.dp).padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
            if (q.isEmpty()) Text("Search settings", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BasicTextField(q, { SettingsSearch.query = it }, Modifier.fillMaxWidth().semantics { contentDescription = "Search settings" }, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }))
        }
        if (q.isNotEmpty()) IconButton({ SettingsSearch.query = "" }) { Icon(Icons.Default.Close, "Clear search", Modifier.size(20.dp)) }
    }
}

/** Matching settings with where they are. Simple switches can be flipped right here. */
@Composable
private fun SearchResults(s: Settings) {
    val focus = LocalFocusManager.current
    val hits = remember(SettingsSearch.query) { SettingsIndex.find(SettingsSearch.query) }
    if (hits.isEmpty()) { EmptyState(Icons.Default.Search, "No settings found", "Try another word, like \"blur\", \"lock\" or \"font\"."); return }
    SettingsGroup {
        hits.forEach { e ->
            val page = settingsPages.getValue(e.page)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    SettingResult(e, page) { focus.clearFocus(); e.open() }
                }
                e.toggle?.let { t -> Switch(t.get(s), { v -> Hub.settings.update { t.set(it, v) } }, Modifier.padding(end = 14.dp).semantics { contentDescription = e.title }) }
            }
        }
    }
}

@Composable
private fun SettingResult(e: SettingEntry, page: PageInfo, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).then(Modifier.clickableRow(onClick)).heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconTile(page.icon, page.color); Spacer(Modifier.width(14.dp))
        Column {
            Text(e.title, style = MaterialTheme.typography.bodyLarge)
            Text(if (e.isPage) page.parent?.let { settingsPages[it]?.title } ?: "Settings" else pagePath(e.page), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

/** Shows only while something needed is still off. */
@Composable
private fun SetupBanner() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val left = remember(tick) { SetupCheck.items(ctx, HubSms.isDefault(ctx)).count { !it.done && !it.optional } }
    if (left > 0) Banner("Orbit needs $left more ${if (left == 1) "thing" else "things"} turned on to work fully.", "Finish setup", { Nav.go(Screen.Setup) })
}
