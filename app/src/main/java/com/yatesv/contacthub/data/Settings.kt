package com.yatesv.contacthub.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/** Every customizable option. Saved as JSON in SharedPreferences. */
data class Settings(
    // Look
    val preset: String = "hub",             // hub (default), google, samsung, imessage, custom
    val darkMode: String = "system",        // system, light, dark, amoled
    val dynamicColor: Boolean = true,
    val accent: Int = 0xFF3D7BFF.toInt(),
    /** Accent color you picked on top of a built-in style; 0 = the style's own. ([accent] is for the Custom style.) */
    val styleAccent: Int = 0,
    val sentColor: Int = 0,                 // 0 = from preset
    val recvColor: Int = 0,
    val sentText: Int = 0,
    val recvText: Int = 0,
    val bubbleShape: String = "",           // "" = from preset, round, square, tail
    val bubbleRadius: Int = 20,
    val font: String = "default",           // default, serif, mono, condensed
    val fontScale: Float = 1f,
    val listDensity: String = "comfy",      // comfy, compact
    val avatarShape: String = "circle",     // circle, squircle, square
    val showAvatars: Boolean = true,
    val showTimestamps: String = "tap",     // tap, always, groups
    val swipeLeft: String = "archive",      // archive, pin, read, mute, none
    val swipeRight: String = "pin",
    val wallpaper: String = "",
    val wallpaperDim: Float = 0.3f,
    val emojiSize: Float = 1.6f,
    val sendOnEnter: Boolean = false,
    val showCategories: Boolean = true,
    val navLabels: Boolean = true,
    val startTab: String = "messages",      // messages, contacts, phone

    // Messaging
    val engine: String = "auto",            // auto (Google/Samsung Messages first, SMS fallback), sms
    val handleNotifications: Boolean = true,
    /** Seconds a text waits so you can undo it; 0 = sends right away */
    val undoSeconds: Int = 0,
    /** Your last texts with them on the incoming call screen */
    val callTexts: Boolean = true,
    val silenceUnknown: Boolean = false,
    val flipToSilence: Boolean = true,
    val coverWhileSending: Boolean = true,     // hide Google Messages while it sends
    val hideMethod: String = "auto",           // auto, popup, mirror, snapshot
    val hideWinner: String = "",               // best method found by the self-test on this phone
    val doubleTapEmoji: String = "❤️",
    val convertReactions: Boolean = true,
    val linkPreviews: String = "contacts",  // all, contacts (saved contacts + you + groups), off
    val olderThan6Months: Boolean = false,
    val autoReplyOn: Boolean = false,
    val autoReplyText: String = "Can't text right now, I'll get back to you soon.",
    val myName: String = "",

    // Privacy
    val appLock: Boolean = false,
    val useBiometric: Boolean = true,
    val pinHash: String = "",
    val lockAfterSec: Int = 30,
    val hidePreviews: Boolean = false,
    /** Blank card instead of your chats in the recent apps screen */
    val hideInRecents: Boolean = true,

    // Life360
    val l360Token: String = "",
    val l360RefreshMin: Int = 0,            // 0 = only when you open a contact
    val l360Enabled: Boolean = true,

    // Orbit extras
    val smartReplies: Boolean = true,
    val aiProvider: String = "off",         // off, xai, openai
    val aiKey: String = "",
    val aiModel: String = "",               // picked automatically from the provider's model list
    val translateTo: String = "",           // "" = phone language
    val birthdayReminders: Boolean = true,
    val panicShake: Boolean = false,

    // Mock location
    val mapboxToken: String = "",           // free public token (pk.…); empty = OpenStreetMap
    val mockMapStyle: String = "streets",   // streets, satellite

    // Backup
    val backupDaily: Boolean = true,
    val lastBackup: Long = 0,

    // Motion & feel
    val motion: String = "ios",             // ios, bouncy, smooth, snappy, fluid, playful, custom (your own spring), curve (your own curve), off
    val motionLast: String = "ios",         // the style to go back to when animations are switched back on
    val motionSpeed: Float = 1f,            // 2 = twice as fast
    /** Parts of the app with their own feel: {"bubbles":{"style":"bouncy","speed":1.2,...}}. See Motion.Cat. */
    val motionParts: String = "{}",
    /** Whole animation setups you saved: [{"name":..., + every key in MotionSetup.keys}] */
    val motionSetups: String = "[]",
    val tabAnim: String = "glide",          // glide, push, fade
    val bubbleAnim: String = "rise",        // rise, pop, slide, fade
    val menuBlur: Float = 0.85f,            // how much the screen behind a menu blurs and shrinks
    val pressDepth: Float = 1f,             // how far buttons shrink when pressed (0 = not at all)
    val highRefresh: Boolean = true,        // ask the screen for its fastest refresh rate
    val curvePoints: String = "0.25,0.1;0.45,0.85;0.7,1.04",  // dots you placed on the curve editor (x,y;x,y)
    val curveDuration: Int = 420,
    /** Per-category curve overrides: {"pages":{"p":"x,y;...","d":420}, ...}. Missing = uses the "All" curve. */
    val curveOverrides: String = "{}",
    /** Your saved curves: [{"name":"Snappy","p":"...","d":300}, ...] */
    val savedCurves: String = "[]",
    val curveSnap: Boolean = false,
    val springDamping: Float = 0.86f,       // used when motion = custom
    val springStiffness: Float = 380f,
    val transition: String = "fold",         // fold, slide, cards, lift, up, zoom, fade
    /** Fold transition strength, 0 = subtle, 1 = dramatic. */
    val foldIntensity: Float = 0.85f,
    /** How far flings carry when scrolling: 1 = normal, higher = faster. */
    val scrollSpeed: Float = 1.6f,
    val menuStyle: String = "ios",          // ios, sheet
    val haptics: Boolean = true,
    val screenEffects: Boolean = false,
    val sendSound: Boolean = false,
    /** Drag a finger down through a chat to pull the keyboard closed (iMessage-style). */
    val keyboardDrag: Boolean = true,
    val animatedReactions: Boolean = false,

    // Accounts & updates
    val driveUri: String = "",
    val autoUpdate: Boolean = true,
    val lastUpdateCheck: Long = 0,

    // Setup
    val onboarded: Boolean = false,
    val setupVersion: Int = 0,
    val designVersion: Int = 0,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("preset", preset); put("darkMode", darkMode); put("dynamicColor", dynamicColor); put("accent", accent); put("styleAccent", styleAccent)
        put("sentColor", sentColor); put("recvColor", recvColor); put("sentText", sentText); put("recvText", recvText)
        put("bubbleShape", bubbleShape); put("bubbleRadius", bubbleRadius); put("font", font); put("fontScale", fontScale.toDouble())
        put("listDensity", listDensity); put("avatarShape", avatarShape); put("showAvatars", showAvatars)
        put("showTimestamps", showTimestamps); put("swipeLeft", swipeLeft); put("swipeRight", swipeRight)
        put("wallpaper", wallpaper); put("wallpaperDim", wallpaperDim.toDouble()); put("emojiSize", emojiSize.toDouble())
        put("sendOnEnter", sendOnEnter); put("showCategories", showCategories); put("navLabels", navLabels); put("startTab", startTab)
        put("engine", engine); put("handleNotifications", handleNotifications); put("coverWhileSending", coverWhileSending); put("undoSeconds", undoSeconds); put("silenceUnknown", silenceUnknown); put("callTexts", callTexts); put("flipToSilence", flipToSilence)
        put("hideMethod", hideMethod); put("hideWinner", hideWinner); put("doubleTapEmoji", doubleTapEmoji)
        put("curveOverrides", curveOverrides); put("savedCurves", savedCurves); put("curveSnap", curveSnap); put("convertReactions", convertReactions); put("linkPreviews", linkPreviews)
        put("olderThan6Months", olderThan6Months); put("autoReplyOn", autoReplyOn); put("autoReplyText", autoReplyText); put("myName", myName)
        put("appLock", appLock); put("useBiometric", useBiometric); put("pinHash", pinHash); put("lockAfterSec", lockAfterSec)
        put("hidePreviews", hidePreviews); put("hideInRecents", hideInRecents); put("l360Token", l360Token); put("l360RefreshMin", l360RefreshMin)
        put("l360Enabled", l360Enabled); put("mapboxToken", mapboxToken); put("smartReplies", smartReplies); put("aiProvider", aiProvider); put("aiKey", aiKey); put("aiModel", aiModel)
        put("translateTo", translateTo); put("birthdayReminders", birthdayReminders); put("panicShake", panicShake); put("mockMapStyle", mockMapStyle); put("backupDaily", backupDaily); put("lastBackup", lastBackup); put("onboarded", onboarded)
        put("motion", motion); put("motionLast", motionLast); put("motionSpeed", motionSpeed.toDouble()); put("motionParts", motionParts); put("motionSetups", motionSetups)
        put("tabAnim", tabAnim); put("bubbleAnim", bubbleAnim); put("menuBlur", menuBlur.toDouble()); put("pressDepth", pressDepth.toDouble()); put("highRefresh", highRefresh)
        put("springDamping", springDamping.toDouble()); put("springStiffness", springStiffness.toDouble())
        put("curvePoints", curvePoints); put("curveDuration", curveDuration); put("transition", transition); put("foldIntensity", foldIntensity.toDouble()); put("scrollSpeed", scrollSpeed.toDouble()); put("menuStyle", menuStyle); put("haptics", haptics); put("screenEffects", screenEffects)
        put("sendSound", sendSound); put("keyboardDrag", keyboardDrag); put("animatedReactions", animatedReactions); put("driveUri", driveUri)
        put("autoUpdate", autoUpdate); put("lastUpdateCheck", lastUpdateCheck); put("setupVersion", setupVersion); put("designVersion", designVersion)
    }

    companion object {
        fun fromJson(j: JSONObject): Settings {
            val d = Settings()
            return Settings(
                preset = j.optString("preset", d.preset), darkMode = j.optString("darkMode", d.darkMode),
                dynamicColor = j.optBoolean("dynamicColor", d.dynamicColor), accent = j.optInt("accent", d.accent), styleAccent = j.optInt("styleAccent", 0),
                sentColor = j.optInt("sentColor", 0), recvColor = j.optInt("recvColor", 0),
                sentText = j.optInt("sentText", 0), recvText = j.optInt("recvText", 0),
                bubbleShape = j.optString("bubbleShape", d.bubbleShape), bubbleRadius = j.optInt("bubbleRadius", d.bubbleRadius),
                font = j.optString("font", d.font), fontScale = j.optDouble("fontScale", 1.0).toFloat(),
                listDensity = j.optString("listDensity", d.listDensity), avatarShape = j.optString("avatarShape", d.avatarShape),
                showAvatars = j.optBoolean("showAvatars", true), showTimestamps = j.optString("showTimestamps", d.showTimestamps),
                swipeLeft = j.optString("swipeLeft", d.swipeLeft), swipeRight = j.optString("swipeRight", d.swipeRight),
                wallpaper = j.optString("wallpaper", ""), wallpaperDim = j.optDouble("wallpaperDim", 0.3).toFloat(),
                emojiSize = j.optDouble("emojiSize", 1.6).toFloat(), sendOnEnter = j.optBoolean("sendOnEnter", false),
                showCategories = j.optBoolean("showCategories", true), navLabels = j.optBoolean("navLabels", true),
                startTab = j.optString("startTab", d.startTab),
                engine = j.optString("engine", d.engine), handleNotifications = j.optBoolean("handleNotifications", true), coverWhileSending = j.optBoolean("coverWhileSending", true),
                undoSeconds = j.optInt("undoSeconds", 0), silenceUnknown = j.optBoolean("silenceUnknown", false), callTexts = j.optBoolean("callTexts", true), flipToSilence = j.optBoolean("flipToSilence", true),
                hideMethod = j.optString("hideMethod", "auto"), hideWinner = j.optString("hideWinner", ""),
                doubleTapEmoji = j.optString("doubleTapEmoji", "❤️"), curveOverrides = j.optString("curveOverrides", "{}"),
                savedCurves = j.optString("savedCurves", "[]"), curveSnap = j.optBoolean("curveSnap", false),
                convertReactions = j.optBoolean("convertReactions", true), linkPreviews = j.optString("linkPreviews", "contacts"), olderThan6Months = j.optBoolean("olderThan6Months", false),
                autoReplyOn = j.optBoolean("autoReplyOn", false), autoReplyText = j.optString("autoReplyText", d.autoReplyText), myName = j.optString("myName", ""),
                appLock = j.optBoolean("appLock", false), useBiometric = j.optBoolean("useBiometric", true),
                pinHash = j.optString("pinHash", ""), lockAfterSec = j.optInt("lockAfterSec", 30),
                hidePreviews = j.optBoolean("hidePreviews", false), hideInRecents = j.optBoolean("hideInRecents", true), l360Token = j.optString("l360Token", ""),
                l360RefreshMin = j.optInt("l360RefreshMin", 0), l360Enabled = j.optBoolean("l360Enabled", true),
                mapboxToken = j.optString("mapboxToken", ""), smartReplies = j.optBoolean("smartReplies", true),
                aiProvider = j.optString("aiProvider", "off"), aiKey = j.optString("aiKey", ""), aiModel = j.optString("aiModel", ""),
                translateTo = j.optString("translateTo", ""), birthdayReminders = j.optBoolean("birthdayReminders", true), panicShake = j.optBoolean("panicShake", false), mockMapStyle = j.optString("mockMapStyle", "streets"),
                backupDaily = j.optBoolean("backupDaily", true), lastBackup = j.optLong("lastBackup", 0),
                onboarded = j.optBoolean("onboarded", false),
                motion = j.optString("motion", d.motion), motionLast = j.optString("motionLast", d.motionLast),
                motionSpeed = j.optDouble("motionSpeed", 1.0).toFloat(), motionParts = j.optString("motionParts", d.motionParts), motionSetups = j.optString("motionSetups", d.motionSetups),
                tabAnim = j.optString("tabAnim", d.tabAnim), bubbleAnim = j.optString("bubbleAnim", d.bubbleAnim),
                menuBlur = j.optDouble("menuBlur", d.menuBlur.toDouble()).toFloat(), pressDepth = j.optDouble("pressDepth", 1.0).toFloat(), highRefresh = j.optBoolean("highRefresh", true),
                springDamping = j.optDouble("springDamping", 0.86).toFloat(),
                springStiffness = j.optDouble("springStiffness", 380.0).toFloat(), transition = j.optString("transition", d.transition),
                foldIntensity = j.optDouble("foldIntensity", d.foldIntensity.toDouble()).toFloat(),
                scrollSpeed = j.optDouble("scrollSpeed", d.scrollSpeed.toDouble()).toFloat(),
                curvePoints = j.optString("curvePoints", d.curvePoints), curveDuration = j.optInt("curveDuration", d.curveDuration),
                menuStyle = j.optString("menuStyle", d.menuStyle), haptics = j.optBoolean("haptics", true),
                screenEffects = j.optBoolean("screenEffects", false), sendSound = j.optBoolean("sendSound", false), keyboardDrag = j.optBoolean("keyboardDrag", true),
                animatedReactions = j.optBoolean("animatedReactions", false), driveUri = j.optString("driveUri", ""),
                autoUpdate = j.optBoolean("autoUpdate", true), lastUpdateCheck = j.optLong("lastUpdateCheck", 0),
                setupVersion = j.optInt("setupVersion", 0), designVersion = j.optInt("designVersion", 0),
            )
        }
    }
}

/** Brings settings saved by an older build (or restored from an old backup) up to date. */
fun Settings.migrated(): Settings {
    var s = this
    // One-time move to the new default look for people who never picked a style
    if (s.designVersion < 1) s = s.copy(designVersion = 1, preset = if (s.preset == "google" && s.sentColor == 0 && s.recvColor == 0) "hub" else s.preset)
    // One-time move to the new Fold transition for anyone still on the old default slide
    if (s.designVersion < 2) s = s.copy(designVersion = 2, transition = if (s.transition == "slide") "fold" else s.transition)
    // Fold is now dramatic by default; bump anyone still on the old subtle default
    if (s.designVersion < 3) s = s.copy(designVersion = 3, foldIntensity = if (s.foldIntensity == 0.35f) 0.85f else s.foldIntensity)
    // Curves you drew for one part of the app become that part's own style. (They only ever applied with "My curve" on.)
    // The blur behind menus used to follow the Fold slider; it starts from the same place.
    if (s.designVersion < 4) s = s.copy(designVersion = 4, menuBlur = s.foldIntensity,
        motionParts = if (s.motion == "curve" && s.motionParts == "{}") partsFromCurves(s.curveOverrides) else s.motionParts,
        motionLast = if (s.motion == "off") s.motionLast else s.motion)
    return s
}

private fun partsFromCurves(old: String): String = runCatching {
    val from = JSONObject(old); val to = JSONObject()
    from.keys().forEach { k -> from.optJSONObject(k)?.let { c -> to.put(k, JSONObject().put("style", "curve").put("p", c.optString("p")).put("d", c.optInt("d", 420))) } }
    to.toString()
}.getOrDefault("{}")

class SettingsStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _flow = MutableStateFlow(load().migrated())
    val flow: StateFlow<Settings> = _flow
    val value: Settings get() = _flow.value

    private fun load(): Settings =
        prefs.getString("json", null)?.let { runCatching { Settings.fromJson(JSONObject(it)) }.getOrNull() } ?: Settings()

    @Synchronized
    fun update(block: (Settings) -> Settings) {
        val next = block(_flow.value)
        _flow.value = next
        prefs.edit().putString("json", next.toJson().toString()).apply()
    }

    /** Settings for backups, without secrets. */
    fun exportJson(): JSONObject = value.copy(l360Token = "", pinHash = "", driveUri = "", mapboxToken = "", aiKey = "").toJson()
}
