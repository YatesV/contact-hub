package com.yatesv.contacthub.ui

import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Web
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.Settings
import org.json.JSONArray
import org.json.JSONObject

private fun upd(block: (Settings) -> Settings) = Hub.settings.update(block)

/** The part a settings page is about: "motion" is everything, "motion:bubbles" is one part. Null for other pages. */
fun motionPart(page: String): Motion.Cat? = when {
    page == "motion" -> Motion.Cat.ALL
    page.startsWith("motion:") -> Motion.Cat.entries.firstOrNull { it.key == page.substringAfter(':') } ?: Motion.Cat.ALL
    else -> null
}

private fun look(c: Motion.Cat): Pair<ImageVector, Color> = when (c) {
    Motion.Cat.PAGES -> Icons.Default.Web to Color(0xFF3D7BFF)
    Motion.Cat.TABS -> Icons.Default.Tab to Color(0xFF00ACC1)
    Motion.Cat.BUBBLES -> Icons.AutoMirrored.Filled.Chat to Color(0xFF30A46C)
    Motion.Cat.REACTIONS -> Icons.Default.EmojiEmotions to Color(0xFFEC407A)
    Motion.Cat.MENUS -> Icons.Default.Menu to Color(0xFF8E24AA)
    Motion.Cat.LISTS -> Icons.AutoMirrored.Filled.List to Color(0xFFFF9800)
    Motion.Cat.BUTTONS -> Icons.Default.TouchApp to Color(0xFF5E35B1)
    Motion.Cat.PHOTOS -> Icons.Default.Photo to Color(0xFFE5484D)
    else -> Icons.Default.Call to Color(0xFF2E9E5B)
}

/** What a part is set to, and whether that's its own setting rather than the one for everything. */
fun partValue(c: Motion.Cat, s: Settings): Pair<String, Boolean> {
    val own = Motion.isOwn(c, s)
    val name = Motion.labels[Motion.feel(c, s).style].orEmpty()
    val kind = when (c) {
        Motion.Cat.PAGES -> pageStyles.firstOrNull { it.first == s.transition }?.second
        Motion.Cat.TABS -> tabStyles.firstOrNull { it.first == s.tabAnim }?.second
        Motion.Cat.BUBBLES -> bubbleStyles.firstOrNull { it.first == s.bubbleAnim }?.second
        else -> null
    }
    val feel = if (own) name else if (kind == null) "Same" else null
    // Fold keeps its own timing, so its feel would be a lie
    if (c == Motion.Cat.PAGES && (s.transition == "fold" || s.transition == "none")) return kind.orEmpty() to false
    return listOfNotNull(kind, feel).joinToString(" · ") to own
}

@Composable
fun MotionPage() {
    val s by Hub.settings.flow.collectAsState()
    val ctx = LocalContext.current; val view = LocalView.current
    if (Motion.systemMotionOff()) Banner("Your phone's \"Remove animations\" setting is on, so nothing in Orbit moves.", "Open", {
        runCatching { ctx.startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    })
    val on = s.motion != "off"
    Section {
        SwitchRow("Animations", if (on) null else "Everything changes instantly", on) { v -> upd { it.copy(motion = if (v) it.motionLast else "off", motionLast = if (v) it.motionLast else it.motion) } }
        if (on) FeelEditor(Motion.Cat.ALL, s)
    }
    if (on) Section("Parts", "Each part follows the style above until you open it and give it its own.") {
        Motion.Cat.entries.drop(1).forEach { c ->
            val (icon, color) = look(c); val (value, own) = partValue(c, s)
            PageRow(c.label, value, icon, color, own) { Nav.go(Screen.SettingsPage("motion:${c.key}")) }
        }
    }
    Section("Touch") {
        SliderRow("Scroll speed", s.scrollSpeed, 1f..3f, when { s.scrollSpeed <= 1.05f -> "Normal"; s.scrollSpeed >= 2.85f -> "Fastest"; else -> speedText((s.scrollSpeed * 10).toInt() / 10f) }) { v ->
            upd { it.copy(scrollSpeed = v) } }
        SwitchRow("Drag keyboard closed", "Drag down through a chat and it follows your finger", s.keyboardDrag) { v -> upd { it.copy(keyboardDrag = v) } }
        SwitchRow("Vibration", "Light ticks when you send, react, swipe or hold", s.haptics) { v -> upd { it.copy(haptics = v) }; if (v) Haptics.confirm(view) }
        SwitchRow("Fastest screen refresh", "Asks for 120 Hz while Orbit is open. Smoother, uses a little more battery", s.highRefresh) { v -> upd { it.copy(highRefresh = v) } }
    }
    Section("Sounds & effects") {
        SwitchRow("Send sound", "A little whoosh when a message sends", s.sendSound) { v -> upd { it.copy(sendSound = v) }; if (v) SendSound.play() }
        SwitchRow("Screen effects", "Confetti for \"happy birthday\", fireworks for \"congrats\", hearts for \"love you\". Only you see them", s.screenEffects) { v ->
            upd { it.copy(screenEffects = v) }; if (v) Effects.current.value = Effect.CONFETTI }
    }
    Setups(s)
}

/** Everything about one part: how it moves, and whether it has its own feel. */
@Composable
fun MotionPartPage(cat: Motion.Cat) {
    val s by Hub.settings.flow.collectAsState()
    when (cat) {
        Motion.Cat.PAGES -> Section {
            PillRow("Page style", pageStyles, s.transition) { v -> upd { it.copy(transition = v) } }
            if (s.transition == "fold") SliderRow("Fold intensity", s.foldIntensity, 0f..1f,
                when { s.foldIntensity < 0.2f -> "Subtle"; s.foldIntensity > 0.8f -> "Dramatic"; else -> "%.0f%%".format(s.foldIntensity * 100) }) { v -> upd { it.copy(foldIntensity = v) } }
        }
        Motion.Cat.TABS -> Section { PillRow("Tab style", tabStyles, s.tabAnim) { v -> upd { it.copy(tabAnim = v) } } }
        Motion.Cat.BUBBLES -> Section { PillRow("How messages arrive", bubbleStyles, s.bubbleAnim) { v -> upd { it.copy(bubbleAnim = v) } } }
        Motion.Cat.REACTIONS -> Section { SwitchRow("Wiggle", "Reactions rock side to side as they land", s.animatedReactions) { v -> upd { it.copy(animatedReactions = v) } } }
        Motion.Cat.MENUS -> Section {
            ChoiceRow("Press-and-hold menu", listOf("ios" to "Lift", "sheet" to "Sheet"), s.menuStyle) { v -> upd { it.copy(menuStyle = v) } }
            if (s.menuStyle == "ios") SliderRow("Blur behind menus", s.menuBlur, 0f..1f, if (s.menuBlur < 0.02f) "Off" else "%.0f%%".format(s.menuBlur * 100)) { v -> upd { it.copy(menuBlur = v) } }
        }
        Motion.Cat.BUTTONS -> Section {
            SliderRow("Press depth", s.pressDepth, 0f..3f, if (s.pressDepth < 0.05f) "Off" else "%.0f%%".format(s.pressDepth * 100)) { v -> upd { it.copy(pressDepth = v) } }
        }
        else -> {}
    }
    if (cat == Motion.Cat.PAGES && (s.transition == "fold" || s.transition == "none")) {
        if (s.transition == "fold") Note("Fold has its own timing. Pick any other page style to give pages their own feel and speed.")
        return
    }
    val own = Motion.isOwn(cat, s)
    Section("Feel", if (own) null else "Turn this off to give ${cat.label.lowercase()} their own style and speed.") {
        SwitchRow("Same as everything", feelText(Motion.Cat.ALL, s), !own) { same -> upd { Motion.with(it, cat, if (same) null else Motion.feel(Motion.Cat.ALL, it)) } }
        if (own) FeelEditor(cat, s)
    }
}

/** Style, speed and "My own", for everything or for one part. */
@Composable
private fun FeelEditor(cat: Motion.Cat, s: Settings) {
    val f = Motion.feel(cat, s)
    fun put(n: Motion.Feel) = upd { Motion.with(it, cat, n) }
    val mine = f.style == "custom" || f.style == "curve"
    val styles = Motion.presets.keys.map { it to Motion.labels.getValue(it) } + ("mine" to "My own") + if (cat == Motion.Cat.ALL) emptyList() else listOf("off" to "None")
    PillRow(if (cat == Motion.Cat.ALL) "Style" else null, styles, if (mine) "mine" else f.style) { v ->
        put(if (v != "mine") f.copy(style = v) else Motion.presets[f.style]?.let { p ->
            // Your own starts out as the style you had, written as one bounce and one speed
            val base = Settings().springStiffness
            f.copy(style = "custom", damping = p.damping, stiffness = base, speed = (f.speed * kotlin.math.sqrt(p.stiffness / base)).coerceIn(0.5f, 2f))
        } ?: f.copy(style = "custom"))
    }
    Text(Motion.blurbs[f.style].orEmpty(), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (mine) ChoiceRow("Make it with", listOf("custom" to "Sliders", "curve" to "Drawing"), f.style) { v -> put(f.copy(style = v)) }
    if (f.style == "custom") SliderRow("Bounce", 1.2f - f.damping, 0.2f..0.85f, "%.0f%%".format((1.2f - f.damping - 0.2f) / 0.65f * 100)) { v -> put(f.copy(damping = 1.2f - v)) }
    if (f.style != "curve" && f.style != "off") SliderRow("Speed", f.speed, 0.5f..2f, speedText(f.speed)) { v -> put(f.copy(speed = Math.round(v * 20) / 20f)) }
    if (f.style == "curve") Drawing(f, s, ::put)
}

/** Draw your own curve, or start from a ready-made or saved one. */
@Composable
private fun Drawing(f: Motion.Feel, s: Settings, put: (Motion.Feel) -> Unit) {
    val saved = remember(s.savedCurves) { runCatching { JSONArray(s.savedCurves).let { a -> (0 until a.length()).map { a.getJSONObject(it) } } }.getOrDefault(emptyList()) }
    var naming by remember { mutableStateOf(false) }
    CurveEditor(f.points, s.curveSnap, Modifier.fillMaxWidth().height(220.dp).padding(horizontal = 14.dp, vertical = 8.dp), onLive = {}, onChange = { put(f.copy(points = it)) })
    Text("Tap to add a dot, drag to bend, double-tap a dot to remove it. Above the dashed line goes past the end.",
        Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    SliderRow("Length", f.ms.toFloat(), 150f..1200f, "${f.ms} ms") { v -> put(f.copy(ms = (v / 10).toInt() * 10)) }
    SwitchRow("Snap dots to grid", null, s.curveSnap) { v -> upd { it.copy(curveSnap = v) } }
    val ready = Motion.curvePresets.map { (n, p) -> p to n }
    val mine = saved.map { it.optString("p") to "★ " + it.optString("name") }
    PillRow("Start from", (ready + mine).distinctBy { it.first }, f.points) { p -> put(f.copy(points = p, ms = saved.firstOrNull { it.optString("p") == p }?.optInt("d", f.ms) ?: f.ms)) }
    val current = saved.firstOrNull { it.optString("p") == f.points }
    Row(Modifier.padding(horizontal = 6.dp)) {
        if (current == null) TextButton({ naming = true }) { Text("Save this curve") }
        else TextButton({ upd { st -> st.copy(savedCurves = JSONArray(saved.filter { it !== current }).toString()) } }) { Text("Delete \"${current.optString("name")}\"") }
    }
    if (naming) NameDialog("Save curve", "Curve ${saved.size + 1}", { naming = false }) { name ->
        upd { st -> st.copy(savedCurves = JSONArray(saved + JSONObject().put("name", name).put("p", f.points).put("d", f.ms)).toString()) }
    }
}

/** Save every animation setting under a name, switch between setups, or go back to how Orbit came. */
@Composable
private fun Setups(s: Settings) {
    var naming by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }
    val all = remember(s.motionSetups) { MotionSetup.list(s) }
    Section("My setups", if (all.isEmpty()) "Save the way everything moves now, so you can try things and get back to it." else null) {
        all.forEach { one ->
            val name = one.optString("name"); val using = MotionSetup.matches(s, one)
            SettingRow(name, if (using) "Using this now" else "Tap to use", onClick = { upd { MotionSetup.apply(it, one) } }) {
                IconButton({ upd { MotionSetup.delete(it, name) } }) { Icon(Icons.Default.Close, "Delete $name", Modifier.size(18.dp)) }
            }
        }
        SettingRow("Save this setup", onClick = { naming = true })
        SettingRow("Reset animations", "Back to how Orbit came. Saved setups and curves stay", onClick = { resetting = true })
    }
    if (naming) NameDialog("Save this setup", "Setup ${all.size + 1}", { naming = false }) { name -> upd { MotionSetup.save(it, name) } }
    if (resetting) AlertDialog({ resetting = false }, title = { Text("Reset animations?") }, text = { Text("Style, speed, every part and the page style go back to how Orbit came.") },
        confirmButton = { TextButton({ upd { MotionSetup.reset(it) }; resetting = false }) { Text("Reset") } }, dismissButton = { TextButton({ resetting = false }) { Text("Cancel") } })
}

@Composable
private fun NameDialog(title: String, suggestion: String, onDone: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(onDone, title = { Text(title) }, text = { Column { OutlinedTextField(name, { name = it.take(30) }, label = { Text("Name") }, placeholder = { Text(suggestion) }, singleLine = true) } },
        confirmButton = { TextButton({ onSave(name.trim().ifBlank { suggestion }); onDone() }) { Text("Save") } }, dismissButton = { TextButton(onDone) { Text("Cancel") } })
}
