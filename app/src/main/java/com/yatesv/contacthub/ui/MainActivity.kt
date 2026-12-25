package com.yatesv.contacthub.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import com.yatesv.contacthub.R
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.fragment.app.FragmentActivity
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.Phone
import com.yatesv.contacthub.data.Social
import com.yatesv.contacthub.data.Socials
import kotlinx.coroutines.launch

sealed class Screen {
    data object Tabs : Screen()
    data class Chat(val key: String) : Screen()
    data class Contact(val number: String) : Screen()
    /** One part of a contact page, opened from its row: calls, photos, stats, memories, ideas, location */
    data class ContactPart(val number: String, val part: String) : Screen()
    data class Wrapped(val number: String, val year: Int) : Screen()
    data object NewChat : Screen()
    data object Search : Screen()
    data object Starred : Screen()
    data object Scheduled : Screen()
    data object Hidden : Screen()
    data object Archived : Screen()
    data class SettingsPage(val page: String) : Screen()
    /** A shared Instagram/Snapchat/TikTok link waiting to be attached to a contact. */
    data class ShareSocial(val social: Social, val value: String) : Screen()
    data class SocialSearch(val number: String, val social: Social) : Screen()
    data object Life360SignIn : Screen()
    data class FriendSync(val social: Social) : Screen()
    data object Setup : Screen()
    data object MockLocation : Screen()
}

/** Simple back stack. */
object Nav {
    val stack = mutableStateListOf<Screen>(Screen.Tabs)
    var tab by mutableStateOf("messages")
    var hiddenUnlocked by mutableStateOf(false)
    /** App lock. Kept here (not on the Activity) so rotating the phone can't skip the lock screen. */
    var locked by mutableStateOf(Hub.settings.value.appLock)
    /** Waiting to open hidden chats after the PIN is entered. */
    var openHiddenAfterUnlock = false
    /** true = last move went deeper (slide in from the right), false = went back. */
    var forward by mutableStateOf(true)
    /** A back swipe is scrubbing the screen transition: slides track the finger 1:1 (linear) instead of springing. */
    var backSwipe by mutableStateOf(false)
    /** Which back swipe is current; an older one finishing late must not clear a newer one's flag. */
    var backGen = 0
    fun go(s: Screen) { if (s is Screen.SettingsPage) SettingsPlace.forget(s.page); forward = true; stack.add(s) }
    /** Open a chat scrolled to one message (from Search / Starred): msg key, text and time to find it by. */
    data class Jump(val msgKey: String, val body: String, val date: Long)
    val jumps = java.util.concurrent.ConcurrentHashMap<String, Jump>()
    /** People already picked when New chat opens (changing a group's members starts a new group). */
    var newChatPrefill: List<String> = emptyList()
    fun openAt(convKey: String, msgKey: String, body: String, date: Long) { jumps[convKey] = Jump(msgKey, body, date); go(Screen.Chat(convKey)) }
    fun back(): Boolean = if (stack.size > 1) { forward = false; stack.removeAt(stack.lastIndex); true } else false
    fun replace(s: Screen) { forward = true; if (stack.size > 1) stack[stack.lastIndex] = s else stack.add(s) }
    /** Text to put in the box when a chat opens (from another app's "send SMS" link). */
    val drafts = mutableMapOf<String, String>()
    val top get() = stack.last()
    /** When Orbit last went to the background. Kept here so a dark-mode/rotation restart can't skip the lock. */
    var pausedAt = 0L
}

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideInRecents(Hub.settings.value.hideInRecents)
        // Fold the app away when it closes (back/swipe), matching the in-app Fold transition. API 34+ only.
        if (Build.VERSION.SDK_INT >= 34 && Hub.settings.value.transition == "fold" && Motion.enabled())
            runCatching { overrideActivityTransition(android.app.Activity.OVERRIDE_TRANSITION_CLOSE, 0, R.anim.fold_close_exit) }
        if (savedInstanceState == null) Nav.tab = Hub.settings.value.startTab
        // Only the first time: after a rotation/dark-mode restart Android hands the same intent back,
        // which used to throw you into that chat again
        if (savedInstanceState == null) handle(intent)
        setContent {
            HubTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val s by Hub.settings.flow.collectAsState()
                    androidx.compose.runtime.LaunchedEffect(s.highRefresh) { useFastestScreen(s.highRefresh) }
                    androidx.compose.runtime.LaunchedEffect(s.hideInRecents) { hideInRecents(s.hideInRecents) }
                    when {
                        !s.onboarded || s.setupVersion < SETUP_VERSION -> SetupWizard(first = !s.onboarded)
                        Nav.locked -> LockScreen(this) {
                            Nav.locked = false
                            if (Nav.openHiddenAfterUnlock) { Nav.openHiddenAfterUnlock = false; Nav.hiddenUnlocked = true; Nav.go(Screen.Hidden) }
                        }
                        else -> { AppRoot(); PanicShake(this@MainActivity); CrashReportDialog() }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onPause() {
        super.onPause()
        Nav.pausedAt = System.currentTimeMillis()
        com.yatesv.contacthub.engine.AppState.foreground = false
        com.yatesv.contacthub.engine.LiveGames.sleep(this)
        // You left: new messages in the chat that was open should notify again
        Hub.openConv = ""
    }

    override fun onResume() {
        super.onResume()
        val s = Hub.settings.value
        com.yatesv.contacthub.engine.AppState.foreground = true
        com.yatesv.contacthub.engine.LiveGames.wake(this)
        com.yatesv.contacthub.engine.MockStore.resumeIfNeeded(this)
        // Messages waiting to go over RCS can go now that Orbit is open
        com.yatesv.contacthub.engine.SendQueue.wakeHeld(this, drive = true)
        if (s.appLock && Nav.pausedAt > 0 && System.currentTimeMillis() - Nav.pausedAt > s.lockAfterSec * 1000L) {
            Nav.locked = true
            Nav.hiddenUnlocked = false
            if (Nav.top == Screen.Hidden) Nav.back()
        }
        Hub.changed()
        Hub.scope.launch {
            runCatching { Hub.contacts.all() }
            if (Hub.settings.value.autoUpdate) com.yatesv.contacthub.engine.Updater.check()
        }
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        // A friend's look, from the web page or a QR code
        if (intent.data?.scheme == "orbit") {
            val look = intent.data?.getQueryParameter("c")?.let { com.yatesv.contacthub.data.Looks.decode(it) }
            intent.data = null
            if (look != null) LookHost.open = look else Hub.banner.value = "That look didn't come through whole. Ask them to send it again."
            return
        }
        if (intent.getStringExtra("open") == "laptop") {
            intent.removeExtra("open")
            Nav.stack.retainAll { it == Screen.Tabs }
            Nav.go(Screen.SettingsPage("laptop"))
            return
        }
        if (intent.getStringExtra("open") == "backup") {
            intent.removeExtra("open")
            Nav.stack.retainAll { it == Screen.Tabs }
            Nav.go(Screen.SettingsPage("backup"))
            return
        }
        if (intent.getStringExtra("open") == "mock") {
            intent.removeExtra("open")
            Nav.stack.retainAll { it == Screen.Tabs }
            Nav.go(Screen.MockLocation)
            return
        }
        intent.getStringExtra("callnote")?.let { number ->
            intent.removeExtra("callnote")
            com.yatesv.contacthub.engine.CallNotes.pendingFor = number
            Nav.stack.retainAll { it == Screen.Tabs }
            Nav.go(Screen.Contact(number))
            return
        }
        intent.getStringExtra("draft")?.let { d -> intent.getStringExtra("conv")?.let { Nav.drafts[it] = d }; intent.removeExtra("draft") }
        intent.getStringExtra("conv")?.let { key ->
            // From a reminder: scroll to the text it's about
            intent.getStringExtra("jumpKey")?.takeIf { it.isNotBlank() }?.let { Nav.jumps[key] = Nav.Jump(it, intent.getStringExtra("jumpBody").orEmpty(), intent.getLongExtra("jumpDate", 0)) }
            // Hidden chats still need your fingerprint/PIN, even when opened from a notification or another app
            Hub.scope.launch {
                val hidden = Hub.db.dao().meta(key)?.hidden == true
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    Nav.stack.retainAll { it == Screen.Tabs }
                    if (hidden && !Nav.hiddenUnlocked) unlockHidden(this@MainActivity) { Nav.go(Screen.Chat(key)) }
                    else Nav.go(Screen.Chat(key))
                }
            }
            return
        }
        when (intent.action) {
            Intent.ACTION_DIAL, Intent.ACTION_VIEW -> {
                Nav.tab = "phone"
                Nav.stack.retainAll { it == Screen.Tabs }
                DialerState.number = intent.data?.schemeSpecificPart?.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }.orEmpty()
            }
            Intent.ACTION_SENDTO -> openSmsLink(intent)
            Intent.ACTION_SEND -> {
                if (intent.data?.scheme?.startsWith("sms") == true || intent.data?.scheme?.startsWith("mms") == true) { openSmsLink(intent); return }
                val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                val social = Socials.detect(text)
                if (social != null) Nav.go(Screen.ShareSocial(social, Socials.clean(social, text)))
            }
        }
    }

    /** "smsto:3375550101?body=hi" from another app. */
    private fun openSmsLink(intent: Intent) {
        val data = intent.data ?: return
        val numbers = data.schemeSpecificPart.substringBefore('?').split(',', ';').map { Uri.decode(it).trim() }.filter { it.isNotBlank() }
        if (numbers.isEmpty()) return
        val key = Phone.convKey(numbers)
        val body = intent.getStringExtra("sms_body") ?: intent.getStringExtra(Intent.EXTRA_TEXT) ?: data.getQueryParameterSafe("body")
        if (!body.isNullOrBlank()) Nav.drafts[key] = body
        Nav.stack.retainAll { it == Screen.Tabs }
        Nav.go(Screen.Chat(key))
    }
}

/** Shows a blank card in the recent apps screen instead of your chats. Screenshots you take yourself still work. */
fun android.app.Activity.hideInRecents(on: Boolean) = com.yatesv.contacthub.data.safely("Recents") {
    if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!on)
}

/** Asks for the screen's fastest refresh rate at the resolution it's using (120 Hz on an S24), or leaves it to the phone. */
fun android.app.Activity.useFastestScreen(on: Boolean) = com.yatesv.contacthub.data.safely("Refresh rate") {
    @Suppress("DEPRECATION") val d = windowManager.defaultDisplay
    val saving = getSystemService(android.os.PowerManager::class.java).isPowerSaveMode
    val want = if (!on || saving) 0 else d.supportedModes.filter { it.physicalWidth == d.mode.physicalWidth && it.physicalHeight == d.mode.physicalHeight }
        .maxByOrNull { it.refreshRate }?.modeId ?: 0
    val a = window.attributes
    if (a.preferredDisplayModeId != want) { a.preferredDisplayModeId = want; window.attributes = a }
}

private fun Uri.getQueryParameterSafe(k: String): String? =
    runCatching { Uri.parse("x://y?" + schemeSpecificPart.substringAfter('?', "")).getQueryParameter(k) }.getOrNull()

const val SETUP_VERSION = 3

/** Length of the screen slide while a back swipe scrubs it (the finger sets the position, this sets the finish). */
const val BACK_SWIPE_MS = 320

/** Lets photos fly between screens (shared element transitions). */
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
val LocalSharedScope = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.animation.SharedTransitionScope?> { null }
val LocalScreenScope = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.animation.AnimatedVisibilityScope?> { null }

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun AppRoot() {
    val s by Hub.settings.flow.collectAsState()
    val effect by Effects.current.collectAsState()
    // Screen changes run on a seekable transition so the back gesture can scrub it: while your finger
    // moves, the current screen slides away and the one underneath follows; let go early to cancel.
    val screens = androidx.compose.runtime.remember { androidx.compose.animation.core.SeekableTransitionState(Nav.top) }
    androidx.activity.compose.PredictiveBackHandler(Nav.stack.size > 1) { progress ->
        val from = Nav.top
        val to = Nav.stack.getOrNull(Nav.stack.lastIndex - 1)
        if (to == null || !Motion.enabled(s)) { progress.collect {}; Nav.back(); return@PredictiveBackHandler }
        val gen = ++Nav.backGen
        val wasForward = Nav.forward
        Nav.backSwipe = true
        try {
            Nav.forward = false
            progress.collect { e -> screens.seekTo(e.progress, targetState = to) }
            // Let go: go back. The effect below slides the rest of the way from wherever the finger left it.
            if (Nav.top == from) Nav.back()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            // Gesture cancelled (let go early, or a new swipe started): stay put. The effect below
            // slides back to whatever Nav.top really is, so the screen can never disagree with the stack.
            if (Nav.top == from) Nav.forward = wasForward
            throw e
        } finally {
            if (gen == Nav.backGen) Nav.backSwipe = false
        }
    }
    // The shown screen always settles on Nav.top: after a swipe ends (either way), after a tap on
    // back, and if an animation was interrupted halfway. Runs here, not in the gesture, so cancelling
    // a gesture can't strand the transition on the wrong screen.
    androidx.compose.runtime.LaunchedEffect(Nav.top, Nav.backSwipe) {
        // Finishing a swipe: keep the speed it was going and ease into place, instead of gliding on evenly and stopping dead
        val ease = if (screens.targetState == Nav.top && s.transition != "fold")
            androidx.compose.animation.core.tween<Float>(Motion.ms(260, Motion.Cat.PAGES, s), easing = androidx.compose.animation.core.LinearOutSlowInEasing) else null
        if (!Nav.backSwipe && (screens.targetState != Nav.top || screens.currentState != Nav.top))
            runCatching { screens.animateTo(Nav.top, ease) }.onFailure { if (it is kotlin.coroutines.cancellation.CancellationException) throw it; screens.snapTo(Nav.top) }
    }
    val screensTransition = androidx.compose.animation.core.rememberTransition(screens, label = "screens")
    AppOpenFold(enabled = s.transition == "fold" && Motion.enabled(s), intensity = s.foldIntensity) {
    // Shared elements (flying avatars) need the root placed once first. A chat opened as the very
    // first screen (notification tap on cold start, app unlock, widget, smsto: link) would otherwise
    // measure its avatar before the root has coordinates -> "Uninitialized LayoutCoordinates" crash.
    var sharedReady by androidx.compose.runtime.remember { mutableStateOf(false) }
    androidx.compose.animation.SharedTransitionLayout(Modifier.fillMaxSize().onPlaced { if (!sharedReady) sharedReady = true }) {
    val shared = this
    screensTransition.AnimatedContent(
        transitionSpec = { pageTransition(s, Nav.forward, Nav.backSwipe) },
        modifier = Modifier.fillMaxSize(),
    ) { top ->
        androidx.compose.runtime.CompositionLocalProvider(LocalSharedScope provides (if (sharedReady) shared else null), LocalScreenScope provides this) {
        Box(Modifier.fillMaxSize().pageLayer(this, s, Nav.forward, Nav.backSwipe).background(MaterialTheme.colorScheme.background)) {
        when (top) {
            Screen.Tabs -> Tabs()
            is Screen.Chat -> ChatScreen(top.key)
            is Screen.Contact -> ContactScreen(top.number)
            is Screen.ContactPart -> ContactPartScreen(top.number, top.part)
            is Screen.Wrapped -> WrappedScreen(top.number, top.year)
            Screen.NewChat -> NewChatScreen()
            Screen.Search -> SearchScreen()
            Screen.Starred -> StarredScreen()
            Screen.Scheduled -> ScheduledScreen()
            Screen.Hidden -> InboxScreen(mode = InboxMode.HIDDEN)
            Screen.Archived -> InboxScreen(mode = InboxMode.ARCHIVED)
            is Screen.SettingsPage -> SettingsPage(top.page)
            is Screen.ShareSocial -> ShareSocialScreen(top.social, top.value)
            is Screen.SocialSearch -> SocialSearchScreen(top.number, top.social)
            Screen.Life360SignIn -> Life360SignInScreen()
            is Screen.FriendSync -> FriendSyncScreen(top.social)
            Screen.Setup -> SetupWizard(first = false)
            Screen.MockLocation -> MockScreen()
        }
        }
        }
    }
    }
    }
    effect?.let { e -> EffectOverlay(e) { Effects.current.value = null } }
    ConvMenuOverlay()
    MediaViewerOverlay()
    GameOverlay()
    LookOverlay()
}

@Composable
private fun Tabs() {
    val s by Hub.settings.flow.collectAsState()
    val view = androidx.compose.ui.platform.LocalView.current
    Scaffold(
        bottomBar = {
            Column {
            androidx.compose.material3.HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.97f), tonalElevation = 0.dp) {
                listOf(
                    Triple("messages", "Messages", Icons.Default.Chat),
                    Triple("contacts", "Contacts", Icons.Default.Contacts),
                    Triple("phone", "Phone", Icons.Default.Phone),
                    Triple("settings", "Settings", Icons.Default.Settings),
                ).forEach { (id, label, icon) ->
                    NavigationBarItem(
                        selected = Nav.tab == id, onClick = { if (Nav.tab != id) Haptics.tap(view); if (id == "settings" && Nav.tab != id) SettingsPlace.startOver(); Nav.tab = id },
                        icon = {
                            // The tab you're on sits a touch bigger, and pops into it
                            val size = androidx.compose.animation.core.animateFloatAsState(if (Nav.tab == id) 1.14f else 1f, Motion.popSpec(Motion.Cat.TABS), label = "tab icon")
                            Box(Modifier.graphicsLayer { scaleX = size.value; scaleY = size.value }) {
                            if (id == "settings") Box { Icon(icon, label); MockIndicatorDot(Modifier.align(androidx.compose.ui.Alignment.TopEnd).offset(x = 6.dp, y = (-4).dp)) }
                            else Icon(icon, label)
                            }
                        },
                        label = if (s.navLabels) ({ Text(label, style = MaterialTheme.typography.labelSmall) }) else null,
                        colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                            indicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                            selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    )
                }
            }
            }
        },
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
    ) { pad ->
        val order = listOf("messages", "contacts", "phone", "settings")
        AnimatedContent(Nav.tab, Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad), label = "tabs", transitionSpec = {
            tabTransition(s, if (order.indexOf(targetState) > order.indexOf(initialState)) 1 else -1)
        }) { tab ->
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                when (tab) {
                    "contacts" -> ContactsScreen()
                    "phone" -> DialerScreen()
                    "settings" -> SettingsHome()
                    else -> InboxScreen()
                }
            }
        }
    }
}

fun numberKey(number: String) = Phone.convKey(listOf(number))
