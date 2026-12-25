package com.yatesv.contacthub.ui

import com.yatesv.contacthub.data.Settings

class SettingToggle(val get: (Settings) -> Boolean, val set: (Settings, Boolean) -> Settings)

/**
 * One thing the settings search can find. [title] is the exact title of its row, which is how the page knows
 * what to scroll to. [words] are other things people might type for it.
 */
class SettingEntry(val title: String, val page: String, val words: String = "", val isPage: Boolean = false, val toggle: SettingToggle? = null) {
    fun open() { SettingFocus.title = if (isPage) null else title; Nav.go(Screen.SettingsPage(page)) }
}

/** Everything in Settings. A test opens every page and fails if a setting is missing here, or is listed but gone. */
object SettingsIndex {
    private fun e(page: String, title: String, words: String = "", get: ((Settings) -> Boolean)? = null, set: ((Settings, Boolean) -> Settings)? = null) =
        SettingEntry(title, page, words, toggle = if (get != null && set != null) SettingToggle(get, set) else null)

    val rows: List<SettingEntry> = listOf(
        // Look
        e("look", "App icon", "launcher home screen logo neon sunset mono"),
        e("look", "Style", "theme preset orbit google samsung imessage custom"),
        e("look", "Dark mode", "night light theme black amoled"),
        e("look", "Accent color", "theme colour highlight blue"),
        e("look", "Font", "typeface handwriting serif letters"),
        e("look", "Text size", "bigger smaller font scale zoom"),
        e("look", "Picture shape", "avatar profile circle squircle square"),
        e("look", "Profile pictures", "avatar photo show hide", { it.showAvatars }, { s, v -> s.copy(showAvatars = v) }),
        // Animations
        e("motion", "Animations", "motion turn off on reduce", { it.motion != "off" }, { s, v -> s.copy(motion = if (v) s.motionLast else "off", motionLast = if (v) s.motionLast else s.motion) }),
        e("motion", "Style", "animation feel ios bouncy smooth snappy fluid playful curve spring bounce my own draw"),
        e("motion", "Speed", "animation faster slower duration"),
        e("motion", "Scroll speed", "scrolling fast flick"),
        e("motion", "Drag keyboard closed", "swipe dismiss keyboard", { it.keyboardDrag }, { s, v -> s.copy(keyboardDrag = v) }),
        e("motion", "Vibration", "haptic buzz feedback", { it.haptics }, { s, v -> s.copy(haptics = v) }),
        e("motion", "Fastest screen refresh", "120hz smooth hz fps battery", { it.highRefresh }, { s, v -> s.copy(highRefresh = v) }),
        e("motion", "Send sound", "whoosh audio noise", { it.sendSound }, { s, v -> s.copy(sendSound = v) }),
        e("motion", "Screen effects", "confetti fireworks hearts", { it.screenEffects }, { s, v -> s.copy(screenEffects = v) }),
        e("motion", "Save this setup", "preset profile animation"),
        e("motion", "Reset animations", "default restore"),
        e("motion:pages", "Page style", "transition fold cards lift slide zoom fade screen change open"),
        e("motion:tabs", "Tab style", "transition glide push fade switch"),
        e("motion:bubbles", "How messages arrive", "bubble animation rise pop slide new message"),
        e("motion:reactions", "Wiggle", "reaction emoji shake", { it.animatedReactions }, { s, v -> s.copy(animatedReactions = v) }),
        e("motion:menus", "Press-and-hold menu", "long press lift sheet context"),
        e("motion:menus", "Blur behind menus", "background blurry depth"),
        e("motion:buttons", "Press depth", "tap shrink squish"),
        // Chats
        e("chats", "Your bubbles", "color sent message colour"),
        e("chats", "Their bubbles", "color received message colour"),
        e("chats", "Your text color", "sent font colour"),
        e("chats", "Their text color", "received font colour"),
        e("chats", "Bubble shape", "rounded tail square corners"),
        e("chats", "Chat wallpaper", "background photo picture call screen"),
        e("chats", "Timestamps", "time sent date"),
        e("chats", "Emoji-only size", "big emoji larger"),
        e("chats", "Link previews", "url website title picture"),
        e("chats", "Double-tap reaction", "heart emoji react like"),
        e("chats", "Show \"Liked\" texts as reactions", "tapback iphone convert loved", { it.convertReactions }, { s, v -> s.copy(convertReactions = v) }),
        e("chats", "Enter key sends", "return keyboard new line", { it.sendOnEnter }, { s, v -> s.copy(sendOnEnter = v) }),
        // Share your look
        e("share", "Send to a friend", "share theme setup look text"),
        e("share", "Show a QR code", "share theme setup scan"),
        e("share", "Copy link", "share theme setup look code"),
        e("share", "Use a friend's look", "import theme setup paste code"),
        // Inbox & tabs
        e("inbox", "Spacing", "density compact comfy list rows"),
        e("inbox", "Categories", "personal groups codes deliveries spam folders tabs", { it.showCategories }, { s, v -> s.copy(showCategories = v) }),
        e("inbox", "Chats older than 6 months", "history old archive", { it.olderThan6Months }, { s, v -> s.copy(olderThan6Months = v) }),
        e("inbox", "Swipe right", "gesture action pin archive read mute"),
        e("inbox", "Swipe left", "gesture action pin archive read mute"),
        e("inbox", "Tab names", "bottom bar labels navigation", { it.navLabels }, { s, v -> s.copy(navLabels = v) }),
        e("inbox", "Open to", "start tab first screen launch"),
        // Sending
        e("messaging", "Texting app", "default sms google messages orbit mode rcs"),
        e("messaging", "Send texts through", "rcs sms engine samsung"),
        e("messaging", "Undo send", "unsend cancel delay take back seconds"),
        e("messaging", "Hide Google Messages while sending", "cover flash switch", { it.coverWhileSending }, { s, v -> s.copy(coverWhileSending = v) }),
        // Notifications
        e("notifications", "Message notifications", "alerts pop up", { it.handleNotifications }, { s, v -> s.copy(handleNotifications = v) }),
        e("notifications", "Hide message previews", "private lock screen content", { it.hidePreviews }, { s, v -> s.copy(hidePreviews = v) }),
        e("notifications", "Sounds and vibration", "ringtone tone android channels"),
        e("notifications", "Show your last texts when they call", "incoming call screen ringing caller before answer", { it.callTexts }, { s, v -> s.copy(callTexts = v) }),
        e("notifications", "Silence unknown callers", "spam robocall quiet mute strangers", { it.silenceUnknown }, { s, v -> s.copy(silenceUnknown = v) }),
        e("notifications", "Flip to silence", "face down mute ringing", { it.flipToSilence }, { s, v -> s.copy(flipToSilence = v) }),
        e("notifications", "Your name", "mention @ group highlight"),
        e("notifications", "Priority contacts", "do not disturb dnd important"),
        e("notifications", "A sound for one person", "ringtone contact custom tone"),
        // Auto-reply & AI
        e("ai", "Auto-reply", "away busy driving automatic answer vacation"),
        e("ai", "Auto-reply message", "away busy text"),
        e("ai", "Smart replies", "suggestions quick ai", { it.smartReplies }, { s, v -> s.copy(smartReplies = v) }),
        e("ai", "Birthday reminders", "bday", { it.birthdayReminders }, { s, v -> s.copy(birthdayReminders = v) }),
        e("ai", "Translate messages into", "language spanish translation"),
        e("ai", "AI key", "grok openai chatgpt api summary catch me up"),
        // Lock & hidden
        e("privacy", "App lock", "fingerprint pin password security"),
        e("privacy", "Fingerprint or face", "biometric unlock", { it.useBiometric }, { s, v -> s.copy(useBiometric = v) }),
        e("privacy", "PIN", "password code change set"),
        e("privacy", "Lock after leaving", "timeout seconds minutes"),
        e("privacy", "Shake to hide", "panic quick exit", { it.panicShake }, { s, v -> s.copy(panicShake = v) }),
        e("privacy", "Hide in recent apps", "app switcher preview screenshot overview private", { it.hideInRecents }, { s, v -> s.copy(hideInRecents = v) }),
        e("privacy", "Hidden chats", "secret private vault"),
        e("privacy", "Blocked numbers", "block unblock spam"),
        e("privacydata", "Delete all Orbit data", "erase wipe reset clear"),
        // Connected
        e("life360", "Life360 account", "sign in out login location family friends"),
        e("laptop", "Laptop access", "computer pc web browser wifi"),
        e("backup", "Backup password", "encrypt lock secure"),
        e("backup", "Google Drive", "cloud connect"),
        e("backup", "Daily backup", "automatic nightly"),
        e("backup", "Back up now", "save"),
        e("backup", "Export backup file", "save share"),
        e("backup", "Restore from file", "import bring back"),
        // Orbit
        e("about", "Version", "build number new update check"),
        e("about", "Check automatically", "auto update", { it.autoUpdate }, { s, v -> s.copy(autoUpdate = v) }),
        e("help", "Setup wizard", "start over guide onboarding"),
        e("developer", "Mock location", "fake gps spoof route"),
        e("developer", "Run full self-test", "diagnose check problem"),
        e("developer", "Test RCS sender"), e("developer", "Test hiding methods"), e("developer", "Test notification"),
        e("developer", "Download activity log", "debug txt"), e("developer", "Clear activity log", "debug"),
    )

    val pages: List<SettingEntry> = settingsPages.values.map { p -> SettingEntry(p.title, p.id, pageWords[p.id].orEmpty(), isPage = true) }
    val all: List<SettingEntry> = pages + rows

    private val pageWords get() = mapOf("look" to "theme feel appearance design", "motion" to "animation transition effects", "chats" to "bubbles messages conversation", "messaging" to "messaging text sms rcs",
        "about" to "update version build new about", "help" to "about how support problem", "setup" to "permissions access allow", "arrivals" to "location automatic text home when i get there",
        "recordings" to "call record audio", "privacydata" to "tracking security stored", "motion:photos" to "picture image viewer", "motion:calls" to "answer phone", "motion:lists" to "rows reorder")

    /** Every word typed has to match. Best first: titles that start with it, then titles, then other words. */
    fun find(query: String): List<SettingEntry> {
        val words = query.lowercase().split(' ', ',', '-').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        fun rank(e: SettingEntry): Int? {
            val title = e.title.lowercase(); val inTitle = title.split(' ', '-'); val other = (e.words + " " + pagePath(e.page)).lowercase()
            val scores = words.map { w ->
                when {
                    title.startsWith(w) -> 0
                    inTitle.any { it.startsWith(w) } -> 1
                    other.split(' ', '-').any { it.startsWith(w) } -> 2
                    w.length > 2 && (w in title || w in other) -> 3
                    else -> return null
                }
            }
            return scores.sum() * 2 + if (e.isPage) 1 else 0
        }
        return all.mapNotNull { e -> rank(e)?.let { e to it } }.sortedBy { it.second }.map { it.first }.take(30)
    }
}
