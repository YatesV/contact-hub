package com.yatesv.contacthub.ui

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.yatesv.contacthub.BuildConfig
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.HubLog
import com.yatesv.contacthub.data.Settings
import com.yatesv.contacthub.engine.Backup
import com.yatesv.contacthub.engine.Diagnostics
import com.yatesv.contacthub.engine.HubSms
import com.yatesv.contacthub.engine.Notifier
import com.yatesv.contacthub.engine.Sender
import com.yatesv.contacthub.engine.Updater
import kotlinx.coroutines.launch

private fun upd(block: (Settings) -> Settings) = Hub.settings.update(block)

// ---------------- Curve editor ----------------

/**
 * Curve editor: time goes left to right, progress bottom to top. Start and end dots are fixed;
 * the dots in between are yours. [onLive] fires on every move so previews follow your finger;
 * [onChange] fires when you let go (that's when it's saved).
 */
@Composable
fun CurveEditor(points: String, snap: Boolean, modifier: Modifier, onLive: (String) -> Unit, onChange: (String) -> Unit) {
    val view = LocalView.current
    val accent = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val dotFill = MaterialTheme.colorScheme.background
    val label = MaterialTheme.colorScheme.onSurface
    // One state object for the editor's whole life, so the gesture code always edits the current dots
    val pts = remember { mutableStateOf(CurveEasing.parse(points).pts.drop(1).dropLast(1)) }
    val dragging = remember { mutableIntStateOf(-1) }
    val snapNow = androidx.compose.runtime.rememberUpdatedState(snap)
    LaunchedEffect(points) { if (dragging.intValue < 0) pts.value = CurveEasing.parse(points).pts.drop(1).dropLast(1) }
    val yMin = -0.3f; val yMax = 1.35f
    fun ser() = CurveEasing(pts.value).serialize()
    fun snapped(v: Float) = if (snapNow.value) (Math.round(v / 0.05f) * 0.05f) else v

    Box(modifier) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()
            .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f))
            .semantics { contentDescription = "Animation curve editor" }
            .pointerInput(Unit) {
                val pad = 24.dp.toPx()
                fun toVal(o: androidx.compose.ui.geometry.Offset) =
                    snapped(((o.x - pad) / (size.width - 2 * pad))).coerceIn(0.02f, 0.98f) to
                        snapped(yMax - (o.y - pad) / (size.height - 2 * pad) * (yMax - yMin)).coerceIn(yMin, yMax)
                fun toPx(p: Pair<Float, Float>) = androidx.compose.ui.geometry.Offset(pad + p.first * (size.width - 2 * pad), pad + (yMax - p.second) / (yMax - yMin) * (size.height - 2 * pad))
                fun near(o: androidx.compose.ui.geometry.Offset, r: Float) = pts.value.indices.minByOrNull { (toPx(pts.value[it]) - o).getDistance() }
                    ?.takeIf { (toPx(pts.value[it]) - o).getDistance() < r } ?: -1
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val hit = near(down.position, 32.dp.toPx())
                    if (hit >= 0) {
                        // Drag a dot
                        dragging.intValue = hit; Haptics.tap(view)
                        var moved = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull() ?: break
                            if (!ch.pressed) break
                            if ((ch.position - down.position).getDistance() > 4f) moved = true
                            ch.consume()
                            val v = toVal(ch.position)
                            val i = dragging.intValue
                            val lo = pts.value.getOrNull(i - 1)?.first?.plus(0.02f) ?: 0.02f
                            val hi = pts.value.getOrNull(i + 1)?.first?.minus(0.02f) ?: 0.98f
                            pts.value = pts.value.toMutableList().also { it[i] = v.first.coerceIn(lo, hi) to v.second }
                            onLive(ser())
                        }
                        dragging.intValue = -1
                        if (moved) onChange(ser())
                        else {
                            // A quick second tap on the same dot removes it
                            val second = withTimeoutOrNull(300) { awaitFirstDown() }
                            if (second != null && near(second.position, 32.dp.toPx()) == hit) {
                                pts.value = pts.value.filterIndexed { k, _ -> k != hit }; Haptics.reject(view); onLive(ser()); onChange(ser())
                            }
                        }
                    } else {
                        // Tap empty space: add a dot there
                        val up = waitForUpOrCancellation()
                        if (up != null && pts.value.size < 8) {
                            pts.value = (pts.value + toVal(up.position)).sortedBy { it.first }
                            Haptics.tap(view); onLive(ser()); onChange(ser())
                        }
                    }
                }
            }) {
            val pad = 24.dp.toPx()
            val w = size.width - 2 * pad; val h = size.height - 2 * pad
            fun px(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(pad + x * w, pad + (yMax - y) / (yMax - yMin) * h)
            val steps = if (snapNow.value) 20 else 4
            for (i in 0..steps) { val x = pad + w * i / steps; drawLine(grid.copy(alpha = if (snapNow.value) 0.5f else 1f), androidx.compose.ui.geometry.Offset(x, pad), androidx.compose.ui.geometry.Offset(x, pad + h), 1f) }
            drawLine(grid, px(0f, 0f), px(1f, 0f), 2f)
            drawLine(grid, px(0f, 1f), px(1f, 1f), 2f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 10f)))
            val easing = CurveEasing(pts.value)
            val path = androidx.compose.ui.graphics.Path()
            for (i in 0..160) { val x = i / 160f; val p = px(x, easing.transform(x)); if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
            drawPath(path, accent, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 6f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
            listOf(0f to 0f, 1f to 1f).forEach { (x, y) -> drawCircle(grid, 9f, px(x, y)) }
            pts.value.forEachIndexed { i, (x, y) ->
                val c = px(x, y)
                drawCircle(accent.copy(alpha = 0.18f), if (i == dragging.intValue) 38f else 26f, c)
                drawCircle(dotFill, 14f, c)
                drawCircle(accent, 14f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(5f))
            }
        }
        // Numbers for the dot you're dragging
        val d = dragging.intValue
        if (d >= 0) pts.value.getOrNull(d)?.let { (x, y) ->
            Text("time ${"%.2f".format(x)}  ·  position ${"%.2f".format(y)}", style = MaterialTheme.typography.labelMedium, color = label,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp).clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 8.dp, vertical = 3.dp))
        }
    }
}

// ---------------- Messaging mode ----------------

@Composable
fun ModeSwitch() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val role = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { tick++ }
    @Suppress("UNUSED_EXPRESSION") tick
    val hub = HubSms.isDefault(ctx)
    Section(note = if (hub) "Orbit sends and receives everything itself. No RCS (typing dots, read receipts, RCS reactions). To go back, pick Google Messages as your SMS app on the next screen."
        else "Google Messages stays your texting app and handles RCS in the background. Orbit sends through it so nothing looks different to anyone.") {
    ChoiceRow("Texting app", listOf("google" to "Google Messages (RCS)", "hub" to "Orbit (SMS/MMS)"), if (hub) "hub" else "google") { v ->
        if (v == "hub" && !hub) {
            val rm = ctx.getSystemService(RoleManager::class.java)
            if (rm.isRoleAvailable(RoleManager.ROLE_SMS)) role.launch(rm.createRequestRoleIntent(RoleManager.ROLE_SMS))
        } else if (v == "google" && hub) {
            // Android doesn't let apps give the role away; open the screen where you pick Google Messages
            runCatching { ctx.startActivity(Intent(AndroidSettings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
    }
}

// ---------------- Updates ----------------

@Composable
fun UpdateCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by Updater.state.collectAsState()
    val s by Hub.settings.flow.collectAsState()
    Section {
        SettingRow("Version", "Build ${BuildConfig.VERSION_CODE}" + when {
            st.checking -> " · checking…"
            st.available -> " · build ${st.latest} is ready"
            st.latest > 0 -> " · newest build"
            else -> ""
        })
        if (st.progress in 0f..0.999f) LinearProgressIndicator({ st.progress }, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        if (st.error.isNotBlank()) Text(st.error, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
        if (st.note.isNotBlank()) Text(st.note, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.primary)
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ scope.launch {
                val r = Updater.check(force = true)
                if (r.error.isBlank() && !r.available && r.latest > 0) Hub.banner.value = "You're on the newest build"
            } }, enabled = !st.checking) { Text(if (st.checking) "Checking…" else "Check now") }
            if (st.available) Button({
                if (!Updater.canInstall(ctx)) ctx.startActivity(Updater.allowInstallsIntent(ctx))
                else Hub.scope.launch { Updater.install(ctx) }
            }) { Text("Update to build ${st.latest}") }
        }
        SwitchRow("Check automatically", "Each time you open Orbit", s.autoUpdate) { v -> upd { it.copy(autoUpdate = v) } }
    }
}

/** Banner at the top of the inbox when a new build is out. */
@Composable
fun UpdateBanner() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by Updater.state.collectAsState()
    var hidden by remember { mutableStateOf(false) }
    if (!st.available || hidden) return
    Banner(if (st.progress in 0f..0.999f) "Downloading update… ${(st.progress * 100).toInt()}%" else "Update ready: build ${st.latest}", "Update", {
        if (!Updater.canInstall(ctx)) ctx.startActivity(Updater.allowInstallsIntent(ctx)) else Hub.scope.launch { Updater.install(ctx) }
    }) { hidden = true }
}

// ---------------- Developer ----------------

@Composable
fun DeveloperPage() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var checks by remember { mutableStateOf<List<Diagnostics.Check>>(emptyList()) }
    val extra = remember { mutableListOf<String>() }
    var report by remember { mutableStateOf("") }
    var selfTest by remember { mutableStateOf(false) }
    var hideTest by remember { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write(report.toByteArray()) } }
    }
    fun rebuild() { report = Diagnostics.report(checks, extra) }

    val mock by com.yatesv.contacthub.engine.MockStore.state.collectAsState()
    SectionTitle("Location")
    SettingRow("Mock location", if (mock.active) "On: ${mock.item?.name.orEmpty()}" else "Fake GPS: single points, routes on real roads, favorites, schedules",
        androidx.compose.material.icons.Icons.Default.LocationOn, onClick = { Nav.go(Screen.MockLocation) })

    SectionTitle("Self-test")
    Text("Checks every feature it safely can. Nothing is sent to anyone. The report never includes what your messages say.",
        Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button({
        running = true; checks = emptyList()
        scope.launch {
            checks = Diagnostics.run(ctx) { progress = it }
            rebuild(); running = false; Haptics.confirm(view)
        }
    }, Modifier.fillMaxWidth().settingAnchor("Run full self-test").padding(16.dp), enabled = !running) { Text(if (running) "Testing…" else "Run full self-test") }
    if (running) Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.size(8.dp))
        Text(progress, style = MaterialTheme.typography.bodySmall)
    }
    if (checks.isNotEmpty()) {
        val p = checks.count { it.status == Diagnostics.Status.PASS }
        val w = checks.count { it.status == Diagnostics.Status.WARN }
        val f = checks.count { it.status == Diagnostics.Status.FAIL }
        HubCard {
            Text("✅ $p passed   ⚠️ $w warnings   ❌ $f failed", style = MaterialTheme.typography.titleMedium)
            checks.filter { it.status == Diagnostics.Status.FAIL || it.status == Diagnostics.Status.WARN }.forEach { c ->
                Text("${if (c.status == Diagnostics.Status.FAIL) "❌" else "⚠️"} ${c.group} · ${c.name}: ${c.detail}",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
    if (report.isNotBlank()) Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ save.launch("contacthub-selftest.txt") }) { Text("Download .txt") }
        OutlinedButton({ shareText(ctx, report) }) { Text("Share") }
    }

    SectionTitle("Try things by hand")
    SettingRow("Test RCS sender", "Sends \"Orbit test\" to YOUR OWN number through Google Messages") { TextButton({ selfTest = true }) { Text("Run") } }
    SettingRow("Test hiding methods", "Sends 3 texts to YOUR OWN number, one per method (pop-up, live mirror, snapshot), and picks the best for Auto") {
        TextButton({ hideTest = true }) { Text("Run") }
    }
    SettingRow("Test notification", "Shows a sample message notification") {
        TextButton({ scope.launch {
            Notifier.showMessage(ctx, "selftest", "Orbit", false, listOf("Orbit" to "This is a test notification"))
            extra += "Notification: shown"; rebuild()
        } }) { Text("Run") }
    }
    SettingRow("Test vibration") { TextButton({ val old = Hub.settings.value.haptics; upd { it.copy(haptics = true) }; Haptics.confirm(view); upd { it.copy(haptics = old) }; extra += "Vibration: fired"; rebuild() }) { Text("Run") } }
    SettingRow("Test send sound") { TextButton({ val old = Hub.settings.value.sendSound; upd { it.copy(sendSound = true) }; SendSound.play(); upd { it.copy(sendSound = old) }; extra += "Send sound: played"; rebuild() }) { Text("Run") } }
    SettingRow("Test screen effects") { TextButton({ Effects.current.value = Effect.FIREWORKS; extra += "Effects: fireworks shown"; rebuild() }) { Text("Run") } }
    
    SectionTitle("Activity log")
    SettingRow("Download activity log", "${HubLog.snapshot().size} lines: what the RCS sender saw and did, errors") {
        TextButton({ report = Diagnostics.report(checks, extra); save.launch("contacthub-log.txt") }) { Text("Save") }
    }
    SettingRow("Clear activity log") { TextButton({ HubLog.clear() }) { Text("Clear") } }

    if (selfTest) SelfSendDialog(onDone = { line -> selfTest = false; if (line != null) { extra += line; rebuild() } })
    if (hideTest) SelfSendDialog(title = "Test hiding methods", note = "Sends 3 real texts to the number below, one per hiding method. Watch the screen during each.",
        run = { ctx2, number ->
            val key = com.yatesv.contacthub.data.Phone.convKey(listOf(number))
            val results = mutableListOf<String>()
            var popupOk = false
            for (m in listOf("popup", "mirror", "snapshot")) {
                val r = Sender.send(ctx2, key, "Orbit hide test ($m)", listOf(number), forcedHide = m, skipReplyButton = true)
                val how = com.yatesv.contacthub.engine.MessagesAccessibility.lastHideResult()
                if (m == "popup" && r.ok && how.contains("small window OK")) popupOk = true
                results += "Hide test [$m]: sent=${r.ok} ${r.route} · $how ${r.error}"
                kotlinx.coroutines.delay(1500)
            }
            val winner = if (popupOk) "popup" else "snapshot"
            Hub.settings.update { it.copy(hideWinner = winner) }
            results += "Auto will use: $winner"
            results.joinToString("\n")
        },
        onDone = { line -> hideTest = false; if (line != null) { extra += line; rebuild() } })
}

@Composable
private fun SelfSendDialog(
    title: String = "Test the RCS sender",
    note: String = "This sends one real text, \"Orbit test\", to the number below. Use your own number.",
    run: (suspend (Context, String) -> String)? = null,
    onDone: (String?) -> Unit,
) {
    val ctx = LocalContext.current
    val mine = remember { HubSms.myNumbers(ctx).firstOrNull().orEmpty() }
    var number by remember { mutableStateOf(mine) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDone(null) },
        title = { Text(title) },
        text = {
            Column {
                Text(note)
                androidx.compose.material3.OutlinedTextField(number, { number = it }, label = { Text("Your number") }, singleLine = true)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton({
                busy = true
                Hub.scope.launch {
                    val line = if (run != null) run(ctx, number) else {
                        val key = com.yatesv.contacthub.data.Phone.convKey(listOf(number))
                        val r = Sender.send(ctx, key, "Orbit test", listOf(number), skipReplyButton = true)
                        "RCS sender test: ok=${r.ok} route=${r.route} hide=${com.yatesv.contacthub.engine.MessagesAccessibility.lastHideResult()} ${r.error}"
                    }
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onDone(line) }
                }
            }, enabled = !busy && number.count { it.isDigit() } >= 7) { Text(if (run != null) "Run test" else "Send test") }
        },
        dismissButton = { TextButton({ onDone(null) }, enabled = !busy) { Text("Cancel") } },
    )
}

fun shareText(ctx: Context, text: String) {
    val f = Diagnostics.writeFile(ctx, text)
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

// ---------------- Privacy & data, licenses ----------------

@Composable
fun PrivacyDataPage() {
    val ctx = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    HubCard {
        Text("What Orbit reads", style = MaterialTheme.typography.titleMedium)
        Text("Your texts, contacts, call log and Google/Samsung Messages notifications, so it can show and send your messages. It only reads; in Google Messages mode it never changes your texts.",
            style = MaterialTheme.typography.bodyMedium)
    }
    HubCard {
        Text("What stays on your phone", style = MaterialTheme.typography.titleMedium)
        Text("Everything Orbit saves: socials, notes, birthdays, settings, folders, reactions, the activity log and backups. There are no Orbit servers, accounts, ads, analytics or trackers.",
            style = MaterialTheme.typography.bodyMedium)
    }
    HubCard {
        Text("What leaves your phone", style = MaterialTheme.typography.titleMedium)
        Text("• Life360 (only if you sign in): your Life360 login token, to fetch your circle's locations.\n" +
            "• OpenStreetMap: map tiles for the location card (it sees which area is being shown).\n" +
            "• GitHub: checking for and downloading updates.\n" +
            "• Google Drive: your backup file, only if you connect it.\n" +
            "• Public relays (nos.lol, relay.primal.net, offchain.pub): game turns when Play live is on (+ → Games in a chat). The moves are locked, so the relays can't read them.\n" +
            "• Social search: what you search goes to Google or the social site.",
            style = MaterialTheme.typography.bodyMedium)
    }
    HubCard {
        Text("Good to know", style = MaterialTheme.typography.titleMedium)
        Text("Life360 doesn't offer an official way for other apps to connect. Orbit uses an unofficial one, which may go against Life360's terms. Life360 could block it. You can sign out anytime in Settings → Life360.",
            style = MaterialTheme.typography.bodyMedium)
    }
    SectionTitle("Delete")
    SettingRow("Delete all Orbit data", "Removes everything Orbit saved: socials, notes, groups, trails, arrival texts, mock places, sign-ins, settings, logs and backups. Your texts, contacts and calls stay.",
        onClick = { confirm = true })
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Delete all Orbit data?") },
        text = { Text("This can't be undone. Orbit will close and start fresh. Your texts, contacts and call history are not touched.") },
        confirmButton = { TextButton({ wipeAll(ctx) }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
    )
}

private fun wipeAll(ctx: Context) {
    // Stop things that keep data or run in the background
    runCatching { com.yatesv.contacthub.engine.MockStore.stop(ctx) }
    runCatching { com.yatesv.contacthub.engine.WebLink.stop(ctx) }
    runCatching { Hub.orbit.arrivals().forEach { com.yatesv.contacthub.engine.Arrivals.unregister(ctx, it.id) } }
    runCatching { androidx.work.WorkManager.getInstance(ctx).cancelAllWork() }
    // Sign-ins kept by the in-app web pages (Life360, Instagram, TikTok)
    runCatching { android.webkit.CookieManager.getInstance().removeAllCookies(null); android.webkit.CookieManager.getInstance().flush() }
    runCatching { android.webkit.WebStorage.getInstance().deleteAllData() }
    runCatching { Hub.db.close() }
    ctx.deleteDatabase("hub.db")
    // Every saved-settings file (groups, notes, trail, arrival texts, mock places, friend lists…), not just a few
    java.io.File(ctx.applicationInfo.dataDir, "shared_prefs").listFiles()?.forEach { f ->
        val name = f.name.removeSuffix(".xml")
        runCatching { ctx.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit() }
    }
    runCatching { java.io.File(ctx.cacheDir, "previews").deleteRecursively() }
    runCatching { java.io.File(ctx.filesDir, "last_crash.txt").delete() }
    runCatching { Backup.dir(ctx).deleteRecursively() }
    runCatching { Backup.deleteDownloads(ctx) }
    HubLog.clear()
    ctx.contentResolver.persistedUriPermissions.forEach { runCatching { ctx.contentResolver.releasePersistableUriPermission(it.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } }
    android.os.Process.killProcess(android.os.Process.myPid())
}

@Composable
fun LicensesPage() {
    val libs = listOf(
        "AndroidX (Compose, Room, WorkManager, Biometric, WebKit, Core)" to "Apache License 2.0 · Google",
        "Kotlin & kotlinx.coroutines" to "Apache License 2.0 · JetBrains",
        "Coil (image loading)" to "Apache License 2.0 · Coil contributors",
        "osmdroid (maps)" to "Apache License 2.0 · osmdroid contributors",
        "Map data" to "© OpenStreetMap contributors, available under the Open Database License (ODbL)",
        "word-list (words for Word hunt)" to "MIT License · Sindre Sorhus",
        "Material Icons" to "Apache License 2.0 · Google",
        "Social app icons" to "Shown from the apps installed on your phone; they belong to their owners. Not copied into Orbit.",
    )
    libs.forEach { (n, l) -> SettingRow(n, l) }
    Text("Full license texts: apache.org/licenses/LICENSE-2.0 and opendatacommons.org/licenses/odbl",
        Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
}

@Suppress("unused") private val keepShapes = listOf(CircleShape, RoundedCornerShape(1.dp))
@Suppress("unused") private val keepColor = Color.Unspecified
@Suppress("unused") private fun Modifier.keepClick() = clickable { }
@Suppress("unused") private val keepBox: @Composable () -> Unit = { Box(Modifier) }


// ---------------- Update history ----------------

/** Settings → Updates → Update history: every build, newest first, with patch notes. */
@Composable
fun UpdateHistoryPage() {
    val ctx = LocalContext.current
    val st by Updater.state.collectAsState()
    val mine = com.yatesv.contacthub.BuildConfig.VERSION_CODE
    var list by remember { mutableStateOf(com.yatesv.contacthub.engine.Changelog.merged(ctx)) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        com.yatesv.contacthub.engine.Changelog.refresh(ctx)?.let { list = com.yatesv.contacthub.engine.Changelog.merged(ctx, it) }
        loading = false
    }
    val newer = list.count { it.build > mine }
    Column(Modifier.fillMaxWidth()) {
        Text(
            when {
                newer > 0 -> "You're on build $mine. $newer newer update${if (newer == 1) " is" else "s are"} out."
                loading -> "You're on build $mine. Checking for newer updates…"
                else -> "You're on build $mine, the newest one."
            },
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (newer > 0) Button({
            if (!Updater.canInstall(ctx)) ctx.startActivity(Updater.allowInstallsIntent(ctx)) else Hub.scope.launch { Updater.install(ctx) }
        }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), enabled = st.progress !in 0f..0.999f) {
            Text(if (st.progress in 0f..0.999f) "Downloading… ${(st.progress * 100).toInt()}%" else "Update to build ${list.first().build}")
        }
        if (list.isEmpty()) Text("No update history found.", Modifier.padding(16.dp))
        list.forEach { u ->
            val badge = when { u.build > mine -> "New"; u.build == mine -> "Installed"; else -> null }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Build ${u.build}", style = MaterialTheme.typography.titleMedium)
                    if (badge != null) Text(badge, Modifier.padding(start = 8.dp).clip(RoundedCornerShape(50))
                        .background(if (badge == "New") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (badge == "New") MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer)
                    Spacer(Modifier.weight(1f))
                    Text(com.yatesv.contacthub.engine.Changelog.prettyDate(u.date), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (u.title.isNotBlank()) Text(u.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
                u.notes.forEach { n ->
                    Row(Modifier.padding(start = 4.dp, top = 2.dp)) {
                        Text("•", Modifier.width(14.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(n, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
        Spacer(Modifier.height(24.dp))
    }
}
