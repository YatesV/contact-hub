package com.yatesv.contacthub.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yatesv.contacthub.BuildConfig
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.HubApp
import com.yatesv.contacthub.data.Settings
import com.yatesv.contacthub.engine.Backup
import com.yatesv.contacthub.engine.HubSms
import com.yatesv.contacthub.engine.GOOGLE_MESSAGES
import com.yatesv.contacthub.engine.MessagesAccessibility
import com.yatesv.contacthub.engine.SAMSUNG_MESSAGES
import com.yatesv.contacthub.engine.Sender
import kotlinx.coroutines.launch

private fun set(block: (Settings) -> Settings) = Hub.settings.update(block)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPage(page: String) {
    val part = motionPart(page)
    // The preview stays put while the settings scroll under it, unless the screen is too short for both (phone on its side)
    val pin = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp >= 560
    val preview: (@Composable () -> Unit)? = when {
        part != null -> ({ val s by Hub.settings.flow.collectAsState(); MotionStage(part, s) })
        page == "chats" -> ({ SettingsGroup { PreviewBubbles() } })
        else -> null
    }
    // Left before a search result finished pointing itself out: don't let it glow on some other page
    androidx.compose.runtime.DisposableEffect(page) { onDispose { SettingFocus.title = null } }
    Scaffold(topBar = {
        TopAppBar(title = { Text(settingsPages[page]?.title ?: "Settings") }, navigationIcon = { IconButton({ Nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
        if (pin) preview?.invoke()
        Column(Modifier.weight(1f).imePadding().verticalScroll(SettingsPlace.of(page))) {
            if (!pin) preview?.invoke()
            when (page) {
                "setup" -> SetupContent()
                "look" -> LookPage()
                "motion" -> MotionPage()
                "chats" -> ChatsPage()
                "inbox" -> InboxPage()
                "messaging" -> MessagingPage()
                "notifications" -> NotificationsPage()
                "ai" -> AiPage()
                "arrivals" -> ArrivalsPage()
                "recordings" -> com.yatesv.contacthub.phone.CallRecordingsPage()
                "privacy" -> PrivacyPage()
                "privacydata" -> PrivacyDataPage()
                "life360" -> Life360Page()
                "laptop" -> LaptopPage()
                "backup" -> BackupPage()
                "help" -> HelpPage()
                "developer" -> DeveloperPage()
                "reports" -> ReportsPage()
                "updatehistory" -> UpdateHistoryPage()
                "licenses" -> LicensesPage()
                else -> if (part != null) MotionPartPage(part) else UpdatesPage()
            }
            Spacer(Modifier.height(40.dp))
        }
        }
    }
}

// ---------------- Permissions checklist ----------------

@Composable
fun SetupContent() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    @Suppress("UNUSED_EXPRESSION") tick
    val items = SetupCheck.items(ctx, HubSms.isDefault(ctx))
    Button({ Nav.go(Screen.Setup) }, Modifier.fillMaxWidth().padding(16.dp)) {
        Text(if (items.all { it.done || it.optional }) "Everything's set ✓ · open setup" else "Finish setup (${items.count { !it.done && !it.optional }} left)")
    }
    SettingsGroup { items.forEach { i -> Check(i.title + if (i.optional) " (optional)" else "", i.why, i.done) { Nav.go(Screen.Setup) } } }
}

@Composable
private fun Check(title: String, body: String, done: Boolean, onClick: () -> Unit) {
    SettingRow(title, body, if (done) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, onClick = onClick) {
        if (!done) TextButton(onClick) { Text("Fix") }
    }
}

// ---------------- Look ----------------

@Composable
private fun LookPage() {
    val s by Hub.settings.flow.collectAsState()
    Section("App icon") { Column(Modifier.settingAnchor("App icon").padding(vertical = 6.dp)) { AppIconPicker(); Spacer(Modifier.height(8.dp)) } }
    Section("Theme") {
        ChoiceRow("Style", listOf("hub" to "Orbit", "google" to "Google Messages", "samsung" to "Samsung", "imessage" to "iMessage", "custom" to "Custom"), s.preset) { v ->
            set { it.copy(preset = v, styleAccent = 0, bubbleShape = "", sentColor = 0, recvColor = 0, sentText = 0, recvText = 0) }
        }
        ChoiceRow("Dark mode", listOf("system" to "Auto", "light" to "Light", "dark" to "Dark", "amoled" to "Black"), s.darkMode) { v -> set { it.copy(darkMode = v) } }
        if (s.preset == "google") SwitchRow("Wallpaper colors", "Material You: match your phone's wallpaper", s.dynamicColor) { v -> set { it.copy(dynamicColor = v) } }
        // Google's colors come from your wallpaper, so picking one there makes it your own style
        if (s.preset == "custom" || s.preset == "google") ColorPickRow("Accent color", if (s.preset == "custom") s.accent else 0, allowAuto = s.preset == "google") { v ->
            if (v != 0) set { it.copy(accent = v, preset = "custom") } }
        else ColorPickRow("Accent color", s.styleAccent) { v -> set { it.copy(styleAccent = v) } }
    }
    Section("Text") {
        ChoiceRow("Font", listOf("default" to "Default", "serif" to "Serif", "mono" to "Mono", "condensed" to "Sans", "cursive" to "Handwritten"), s.font) { v -> set { it.copy(font = v) } }
        SliderRow("Text size", s.fontScale, 0.8f..1.4f, "${Math.round(s.fontScale * 100)}%") { v -> set { it.copy(fontScale = v) } }
    }
    Section("Profile pictures") {
        SwitchRow("Profile pictures", null, s.showAvatars) { v -> set { it.copy(showAvatars = v) } }
        ChoiceRow("Picture shape", listOf("circle" to "Circle", "squircle" to "Squircle", "square" to "Square"), s.avatarShape) { v -> set { it.copy(avatarShape = v) } }
    }
}

@Composable
private fun ChatsPage() {
    val ctx = LocalContext.current
    val s by Hub.settings.flow.collectAsState()
    val pickWallpaper = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            set { it.copy(wallpaper = uri.toString()) }
        }
    }
    Section("Bubbles") {
        ColorPickRow("Your bubbles", s.sentColor) { v -> set { it.copy(sentColor = v) } }
        ColorPickRow("Their bubbles", s.recvColor) { v -> set { it.copy(recvColor = v) } }
        ColorPickRow("Your text color", s.sentText) { v -> set { it.copy(sentText = v) } }
        ColorPickRow("Their text color", s.recvText) { v -> set { it.copy(recvText = v) } }
        ChoiceRow("Bubble shape", listOf("" to "Auto", "round" to "Round", "tail" to "Tail", "square" to "Square"), s.bubbleShape) { v -> set { it.copy(bubbleShape = v) } }
        if (s.bubbleShape.isNotBlank() && s.bubbleShape != "square")
            SliderRow("Corner roundness", s.bubbleRadius.toFloat(), 4f..28f, "${s.bubbleRadius}") { v -> set { it.copy(bubbleRadius = v.toInt()) } }
    }
    Section("Wallpaper", "Used in every chat that doesn't have its own, and on the call screen.") {
        SettingRow("Chat wallpaper", if (s.wallpaper.isBlank()) "None. Tap to pick a photo" else "Tap to change", onClick = {
            pickWallpaper.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
            if (s.wallpaper.isNotBlank()) TextButton({ set { it.copy(wallpaper = "") } }) { Text("Remove") }
        }
        if (s.wallpaper.isNotBlank()) SliderRow("Darken wallpaper", s.wallpaperDim, 0f..0.8f, "${(s.wallpaperDim * 100).toInt()}%") { v -> set { it.copy(wallpaperDim = v) } }
    }
    Section("Messages") {
        ChoiceRow("Timestamps", listOf("tap" to "On tap", "always" to "Always", "groups" to "Per group"), s.showTimestamps) { v -> set { it.copy(showTimestamps = v) } }
        SliderRow("Emoji-only size", s.emojiSize, 1f..3f, "%.1f×".format(s.emojiSize)) { v -> set { it.copy(emojiSize = v) } }
        SwitchRow("Enter key sends", "Off: Enter starts a new line", s.sendOnEnter) { v -> set { it.copy(sendOnEnter = v) } }
    }
    Section("Reactions", "Reactions go over RCS in the background, never as a text.") {
        ChoiceRow("Double-tap reaction", com.yatesv.contacthub.data.Reactions.picker.map { it to it }, s.doubleTapEmoji) { v -> set { it.copy(doubleTapEmoji = v) } }
        SwitchRow("Show \"Liked\" texts as reactions", "When someone on iPhone or SMS reacts", s.convertReactions) { v -> set { it.copy(convertReactions = v) } }
    }
    Section("Links", "A title and picture under links. Loading one opens the website from your phone, so \"Contacts\" skips links from numbers you don't know.") {
        ChoiceRow("Link previews", listOf("all" to "All", "contacts" to "Contacts", "off" to "Off"), s.linkPreviews) { v -> set { it.copy(linkPreviews = v) } }
    }
}

@Composable
private fun InboxPage() {
    val s by Hub.settings.flow.collectAsState()
    Section("Chat list") {
        ChoiceRow("Spacing", listOf("comfy" to "Comfy", "compact" to "Compact"), s.listDensity) { v -> set { it.copy(listDensity = v) } }
        SwitchRow("Categories", "Personal, Groups, Codes, Deliveries, Spam and your folders", s.showCategories) { v -> set { it.copy(showCategories = v) } }
        SwitchRow("Chats older than 6 months", "Off loads faster", s.olderThan6Months) { v -> set { it.copy(olderThan6Months = v) } }
    }
    Section("Swiping a chat") {
        val swipe = listOf("archive" to "Archive", "pin" to "Pin", "read" to "Mark read", "mute" to "Mute", "none" to "Nothing")
        ChoiceRow("Swipe right", swipe, s.swipeRight) { v -> set { it.copy(swipeRight = v) } }
        ChoiceRow("Swipe left", swipe, s.swipeLeft) { v -> set { it.copy(swipeLeft = v) } }
    }
    Section("Bottom tabs") {
        SwitchRow("Tab names", null, s.navLabels) { v -> set { it.copy(navLabels = v) } }
        ChoiceRow("Open to", listOf("messages" to "Messages", "contacts" to "Contacts", "phone" to "Phone"), s.startTab) { v -> set { it.copy(startTab = v) } }
    }
}

@Composable
private fun PreviewBubbles() {
    val st = LocalChatStyle.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth()) {
            Text("Hey, you coming tonight?", color = st.recvText, modifier = Modifier
                .clip(st.bubble(false, true, true)).background(st.recv).padding(horizontal = 14.dp, vertical = 9.dp))
        }
        Spacer(Modifier.height(4.dp))
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.CenterEnd) {
            Text("Yeah, on my way 🚗", color = st.sentText, modifier = Modifier
                .clip(st.bubble(true, true, true)).background(st.sent).padding(horizontal = 14.dp, vertical = 9.dp))
        }
    }
}


// ---------------- Messaging ----------------

@Composable
private fun MessagingPage() {
    val s by Hub.settings.flow.collectAsState()
    ModeSwitch()
    Section("Sending") {
        ChoiceRow("Send texts through", listOf("auto" to "RCS, then SMS", "sms" to "SMS only"), s.engine) { v -> set { it.copy(engine = v) } }
        SwitchRow("Hide Google Messages while sending", "You never see it switch apps", s.coverWhileSending) { v -> set { it.copy(coverWhileSending = v) } }
        if (s.coverWhileSending) ChoiceRow("How to hide it", listOf("auto" to "Auto (best for this phone)", "popup" to "Tiny pop-up window", "mirror" to "Live mirror", "snapshot" to "Snapshot"), s.hideMethod) { v ->
            set { it.copy(hideMethod = v) } }
    }
    SettingsGroup {
        if (s.coverWhileSending) HelpRow("What the hiding choices do", "Tiny pop-up: Google Messages opens as a small Samsung window and Orbit stays fully usable.\n\nLive mirror: an animated copy of the chat covers it for a second.\n\n" +
            "Snapshot: a frozen picture of the screen covers it for a second (looks exactly the same).\n\n" +
            (if (s.hideWinner.isNotBlank()) "Auto is using: ${s.hideWinner}. " else "Auto uses Snapshot until the self-test finds something better. ") + "Test them in Settings → Help & developer → Developer.")
        HelpRow("What other people see", "Nothing Orbit sends looks different from your normal Messages app: no branding, no duplicate texts, reactions and replies only over RCS (never \"Liked…\" or \"> quote\" texts), and group names and photos stay on your phone.")
    }
}

@Composable
private fun NotificationsPage() {
    val ctx = LocalContext.current
    val s by Hub.settings.flow.collectAsState()
    var myName by remember { mutableStateOf(s.myName) }
    Section {
        SwitchRow("Message notifications", "Orbit's replace the Google Messages ones (needs notification access)", s.handleNotifications) { v -> set { it.copy(handleNotifications = v) } }
        SwitchRow("Hide message previews", "Notifications just say \"New message\"", s.hidePreviews) { v -> set { it.copy(hidePreviews = v) } }
        SettingRow("Sounds and vibration", "Opens Android's settings for Orbit", onClick = {
            ctx.startActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
    }
    Section("Group mentions", "When someone writes @ and your name in a group, it's highlighted and comes in as a priority notification.") {
        OutlinedTextField(myName, { myName = it; set { st -> st.copy(myName = it.trim()) } }, Modifier.fillMaxWidth().settingAnchor("Your name").padding(horizontal = 16.dp, vertical = 8.dp),
            label = { Text("Your name") }, singleLine = true)
    }
    Section("For one person") {
        HelpRow("Priority contacts", "Turn it on from someone's contact page. Their messages come through Do Not Disturb. In Android's settings, allow the \"Priority contacts\" channel to override Do Not Disturb.")
        HelpRow("A sound for one person", "Open their chat → ⋮ → Notification sound.")
    }
}

@Composable
private fun PrivacyPage() {
    val ctx = LocalContext.current
    val s by Hub.settings.flow.collectAsState()
    var pinDialog by remember { mutableStateOf(false) }
    var blocked by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(Unit) { blocked = Hub.contacts.blockedList() }
    Section("App lock") {
        SwitchRow("App lock", "Ask for your fingerprint or PIN to open Orbit", s.appLock) { v ->
            if (v && s.pinHash.isBlank() && !(ctx is MainActivity && canUseBiometric(ctx))) pinDialog = true
            set { it.copy(appLock = v) }
        }
        SwitchRow("Fingerprint or face", null, s.useBiometric) { v -> set { it.copy(useBiometric = v) } }
        SettingRow("PIN", if (s.pinHash.isBlank()) "Not set. Used when your fingerprint isn't available" else "Set. Tap to change", onClick = { pinDialog = true })
        ChoiceRow("Lock after leaving", listOf("0" to "Now", "30" to "30 sec", "60" to "1 min", "300" to "5 min"), s.lockAfterSec.toString()) { v -> set { it.copy(lockAfterSec = v.toInt()) } }
        SwitchRow("Shake to hide", "Shake twice while Orbit is open: it goes to your home screen, and locks if App lock is on", s.panicShake) { v -> set { it.copy(panicShake = v) } }
    }
    Section("Hidden and blocked", "Hold a chat → More → Hide to move it to hidden chats.") {
        SettingRow("Hidden chats", "Always needs your fingerprint or PIN", onClick = { (ctx as? MainActivity)?.let { unlockHidden(it) { Nav.go(Screen.Hidden) } } })
        SettingRow("Blocked numbers", if (blocked.isEmpty()) "None" else "${blocked.size} blocked")
        blocked.forEach { n ->
            SettingRow(Hub.contacts.cached(n)?.name ?: com.yatesv.contacthub.data.Phone.pretty(n)) {
                TextButton({ Hub.contacts.setBlocked(n, false); blocked = Hub.contacts.blockedList() }) { Text("Unblock") }
            }
        }
    }
    if (pinDialog) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pinDialog = false },
            title = { Text("Set PIN") },
            text = {
                OutlinedTextField(pin, { if (it.all(Char::isDigit) && it.length <= 12) pin = it }, label = { Text("4–12 digits") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword))
            },
            confirmButton = { TextButton({ if (pin.length >= 4) { set { it.copy(pinHash = hashPin(pin)) }; pinDialog = false } }) { Text("Save") } },
            dismissButton = { TextButton({ pinDialog = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Life360Page() {
    val scope = rememberCoroutineScope()
    val s by Hub.settings.flow.collectAsState()
    val members by Hub.l360.members.collectAsState()
    val status by Hub.l360.status.collectAsState()
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }

    Text("Life360 has no official way for other apps to connect. Orbit uses the same unofficial connection Home Assistant uses, so it can break if Life360 changes things. The Open Life360 button always works. Your login stays on this phone.",
        Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (status.isNotBlank()) Banner(status)
    if (s.l360Token.isNotBlank()) {
        Section(note = "Android doesn't allow background refresh more often than every 15 minutes.") {
            SettingRow("Life360 account", "Signed in · ${members.size} people · updated ${if (Hub.l360.lastSync == 0L) "never" else com.yatesv.contacthub.data.Geo.ago(Hub.l360.lastSync)}") {
                TextButton({ scope.launch { busy = true; Hub.l360.refresh(s.l360Token); busy = false } }, enabled = !busy) { Text("Refresh") }
            }
            ChoiceRow("Refresh location", listOf("0" to "When I open a contact", "15" to "Every 15 min", "30" to "Every 30 min", "60" to "Every hour"), s.l360RefreshMin.toString()) { v ->
                set { it.copy(l360RefreshMin = v.toInt()) }; HubApp.scheduleWork(Hub.app)
            }
            SettingRow("Sign out of Life360", onClick = { Hub.l360.signOut(); set { it.copy(l360Token = "") }; HubApp.scheduleWork(Hub.app) })
        }
        if (members.isNotEmpty()) Section("People") {
            members.forEach { m -> SettingRow(m.name + if (m.id == Hub.l360.meId) " (you)" else "", listOf(m.place, m.phone).filter { it.isNotBlank() }.joinToString(" · ")) }
        }
    } else {
        Button({ Nav.go(Screen.Life360SignIn) }, Modifier.fillMaxWidth().settingAnchor("Life360 account").padding(16.dp)) { Text("Sign in with Life360") }
        Text("Opens Life360's real sign-in page inside Orbit. If that page doesn't work, use one of these instead:",
            Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SectionTitle("Option 2: Email/phone + password")
        OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text("Life360 email or phone") }, singleLine = true)
        OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text("Password") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation())
        Button({
            scope.launch {
                busy = true; msg = ""
                runCatching { Hub.l360.login(user.trim(), pass) }
                    .onSuccess { t -> set { it.copy(l360Token = t) }; Hub.l360.refresh(t); HubApp.scheduleWork(Hub.app); pass = "" }
                    .onFailure { msg = it.message ?: "Login failed" }
                busy = false
            }
        }, Modifier.padding(16.dp), enabled = !busy && user.isNotBlank() && pass.isNotBlank()) { Text("Sign in") }
        SectionTitle("Option 3: Paste an access token")
        Text("If Life360 blocks password login (it often does now): on your PC, sign in at life360.com, press F12 → Network, refresh, click any request to api-cloudfront.life360.com and copy the value after \"Authorization: Bearer\".",
            Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(token, { token = it }, Modifier.fillMaxWidth().padding(16.dp), label = { Text("Access token") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation())
        Button({
            scope.launch {
                busy = true; msg = ""
                val t = token.trim()
                Hub.l360.refresh(t).onSuccess { set { st -> st.copy(l360Token = t) }; HubApp.scheduleWork(Hub.app); token = "" }
                    .onFailure { msg = it.message ?: "That token didn't work" }
                busy = false
            }
        }, Modifier.padding(horizontal = 16.dp), enabled = !busy && token.isNotBlank()) { Text("Connect") }
        if (msg.isNotBlank()) Text(msg, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun BackupPage() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by Hub.settings.flow.collectAsState()
    var msg by remember { mutableStateOf("") }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { runCatching { Backup.exportTo(ctx, uri) }.onSuccess { msg = "Exported" }.onFailure { msg = "Export failed: ${it.message}" } }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { msg = runCatching { Backup.restore(ctx, uri) }.getOrElse { "Restore failed: ${it.message}" } }
    }
    val drive = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) { connectDrive(ctx, uri); msg = "Google Drive connected" }
    }
    Section("Automatic") {
        SwitchRow("Daily backup", "Overnight while charging. Keeps the last 7 days on this phone", s.backupDaily) { v -> set { it.copy(backupDaily = v) }; HubApp.scheduleWork(Hub.app) }
        SettingRow("Google Drive", if (s.driveUri.isBlank()) "Not connected. Pick Drive in the file picker once and each daily backup is copied there" else "Connected. Tap to pick a different spot",
            onClick = { drive.launch("contacthub-backup.json") }) {
            if (s.driveUri.isNotBlank()) TextButton({ Hub.settings.update { it.copy(driveUri = "") } }) { Text("Disconnect") }
        }
    }
    Section("By hand", "Backups include Orbit's settings, chats' RCS text, reactions, stars, scheduled texts and a copy of your SMS texts (put back when Orbit is your default texting app). Photos and videos aren't included. " +
        "A daily copy is also saved in Downloads/Orbit, which stays even if Orbit is uninstalled.") {
        SettingRow("Back up now", if (s.lastBackup == 0L) "Never backed up" else "Last one: ${fullTime(s.lastBackup)}", onClick = {
            scope.launch { msg = runCatching { "Saved ${Backup.writeDaily(ctx).name}" }.getOrElse { "Backup failed: ${it.message}" } }
        })
        SettingRow("Export backup file", "Save it anywhere you like", onClick = { export.launch("contacthub-backup.json") })
        SettingRow("Restore from file", "Brings back your socials, notes, settings, folders, reactions and RCS history", onClick = { restore.launch(arrayOf("application/json", "*/*")) })
    }
    if (msg.isNotBlank()) Text(msg, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun UpdatesPage() {
    UpdateCard()
    SettingsGroup { PageRow("Update history", subtitle = "Every update so far, with what changed") { Nav.go(Screen.SettingsPage("updatehistory")) } }
}

@Composable
private fun HelpPage() {
    Section("Setup") {
        PageRow("Setup wizard", subtitle = "Step by step, with pictures") { Nav.go(Screen.Setup) }
        PageRow("Permissions checklist", subtitle = "See what's on and off") { Nav.go(Screen.SettingsPage("setup")) }
    }
    Section("How things work") {
        HelpRow("How RCS works here", "Google Messages stays your default texting app. Orbit sends through its reply button or taps Send in it for you, so everything really comes from Google Messages. If that fails while you're using Orbit, a 1-on-1 chat gets a normal SMS (you're told). From the background (schedules, notification replies, locked phone) it never falls back: the message waits and goes over RCS when you unlock or open Orbit. Group texts are never split into separate texts.")
        HelpRow("Reactions", "Only sent over RCS. If a chat is on SMS, your reaction waits on your phone (🕓) and sends once RCS is back. Never sent as a \"Liked…\" text.")
        HelpRow("Two modes", "Google Messages mode keeps RCS. Orbit mode makes Orbit your texting app (SMS/MMS only). Switch in Settings → Sending.")
        HelpRow("Call recording", "Records the call through the microphone, so the other person is only clear on speaker (Android blocks apps from recording the call line). Find them in Settings → Call recordings.")
        HelpRow("What can break", "Google/Samsung Messages updates can break the RCS sender, and Life360 changes can break live location. The rest of the app keeps working, and a banner tells you.")
        HelpRow("Not in this version", "Visual voicemail, and the unified Instagram/Snapchat inbox (planned).")
    }
    Section("Fixing problems") {
        PageRow("Crash & bug reports", subtitle = "Why Orbit crashed, with reports to share") { Nav.go(Screen.SettingsPage("reports")) }
        PageRow("Developer", subtitle = "Mock location, self-test, activity log") { Nav.go(Screen.SettingsPage("developer")) }
        PageRow("Open-source licenses") { Nav.go(Screen.SettingsPage("licenses")) }
    }
}
