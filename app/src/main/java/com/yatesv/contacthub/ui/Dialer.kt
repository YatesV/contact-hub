package com.yatesv.contacthub.ui

import android.app.role.RoleManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Info
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.CallEntry
import com.yatesv.contacthub.data.ContactInfo
import com.yatesv.contacthub.data.Phone
import com.yatesv.contacthub.phone.CallManager

object DialerState {
    var number by mutableStateOf("")
}

fun isDefaultDialer(ctx: Context) = ctx.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_DIALER)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DialerScreen() {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var isDefault by remember { mutableStateOf(isDefaultDialer(ctx)) }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { isDefault = isDefaultDialer(ctx) }
    LaunchedEffect(DialerState.number) { if (DialerState.number.isNotEmpty()) tab = 0 }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Spacer(Modifier.height(36.dp))
        var defaultClosed by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        if (!isDefault && !defaultClosed) Banner("Orbit isn't your default phone app yet, so it can't show its call screen or block numbers.", "Set default", {
            roleLauncher.launch(ctx.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_DIALER))
        }) { defaultClosed = true }
        PrimaryTabRow(tab) {
            listOf("Keypad", "Recents", "Favorites").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
        }
        when (tab) {
            0 -> KeypadTab()
            1 -> RecentsTab()
            else -> FavoritesTab()
        }
    }
}

@Composable
private fun KeypadTab() {
    val ctx = LocalContext.current
    var contacts by remember { mutableStateOf(emptyList<ContactInfo>()) }
    LaunchedEffect(Unit) { contacts = Hub.contacts.all() }
    val digits = Phone.norm(DialerState.number)
    val t9 = mapOf('2' to "abc", '3' to "def", '4' to "ghi", '5' to "jkl", '6' to "mno", '7' to "pqrs", '8' to "tuv", '9' to "wxyz")
    fun nameMatches(name: String): Boolean {
        val d = DialerState.number.filter { it in '2'..'9' }
        if (d.length < 2) return false
        return name.lowercase().split(' ').any { w -> w.length >= d.length && d.indices.all { i -> t9[d[i]]?.contains(w[i]) == true } }
    }
    val matches = if (DialerState.number.length < 2) emptyList()
    else contacts.filter { Phone.norm(it.number).contains(digits) || nameMatches(it.name) }.distinctBy { Phone.norm(it.number) }.take(4)

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(matches, key = { Phone.norm(it.number) }) { c ->
                Row(listItemMotion().fillMaxWidth().clickable { DialerState.number = c.number }.padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c.name, c.photo, 36.dp); Spacer(Modifier.width(12.dp))
                    Column { Text(c.name); Text(Phone.pretty(c.number), style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 24.dp)) {
            Text(Phone.pretty(DialerState.number).ifEmpty { " " }, fontSize = 32.sp, modifier = Modifier.weight(1f), maxLines = 1)
            if (DialerState.number.isNotEmpty()) IconButton({ DialerState.number = DialerState.number.dropLast(1) }) {
                Icon(Icons.AutoMirrored.Filled.Backspace, "Delete")
            }
        }
        val name = Hub.contacts.cached(DialerState.number)?.name
        Text(name ?: " ", color = MaterialTheme.colorScheme.primary)
        com.yatesv.contacthub.phone.Keypad { DialerState.number += it }
        Spacer(Modifier.height(8.dp))
        val callSrc = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        FloatingActionButton({
            if (DialerState.number.isNotBlank()) { CallManager.place(ctx, DialerState.number); DialerState.number = "" }
        }, Modifier.size(72.dp).then(pressScaleModifier(callSrc)), shape = CircleShape, interactionSource = callSrc,
            containerColor = androidx.compose.ui.graphics.Color(0xFF43A047)) {
            Icon(Icons.Default.Call, "Call", tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun RecentsTab() {
    val ctx = LocalContext.current
    val version by Hub.version.collectAsState()
    var calls by remember { mutableStateOf<List<CallEntry>?>(null) }
    var options by remember { mutableStateOf<CallEntry?>(null) }
    var remindFor by remember { mutableStateOf<CallEntry?>(null) }
    var optionsGroup by remember { mutableStateOf<List<CallEntry>>(emptyList()) }
    var missedOnly by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(version) { calls = Hub.contacts.calls() }
    val missedTypes = setOf(android.provider.CallLog.Calls.MISSED_TYPE, android.provider.CallLog.Calls.REJECTED_TYPE)
    // Back-to-back calls with the same person on the same day show as one row "(3)"
    val groups = remember(calls, missedOnly) {
        val out = ArrayList<MutableList<CallEntry>>()
        calls.orEmpty().filter { !missedOnly || it.type in missedTypes }.forEach { c ->
            val last = out.lastOrNull()?.first()
            if (last != null && Phone.norm(last.number) == Phone.norm(c.number) && sameDay(last.date, c.date) && (last.type in missedTypes) == (c.type in missedTypes)) out.last() += c
            else out += mutableListOf(c)
        }
        out
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.FilterChip(!missedOnly, { missedOnly = false }, { Text("All") })
            androidx.compose.material3.FilterChip(missedOnly, { missedOnly = true }, { Text("Missed") })
        }
        if (calls?.isEmpty() == true || (calls != null && groups.isEmpty())) EmptyState(Icons.Default.Phone, if (missedOnly) "No missed calls" else "No recent calls", "Calls you make and get will show here.")
        val sp = rememberSpeedScroll(Hub.settings.flow.collectAsState().value.scrollSpeed)
        LazyColumn(Modifier.fillMaxSize().then(sp.modifier), state = sp.state, userScrollEnabled = sp.native) {
            items(groups, key = { it.first().id }) { g ->
                val c = g.first()
                Box(listItemMotion()) { CallRow(c, count = g.size, onClick = { CallManager.place(ctx, c.number) }, onLong = { options = c; optionsGroup = g }) }
            }
        }
    }
    remindFor?.let { c -> RemindDialog("Call back when?", { remindFor = null }) { at ->
        remindFor = null
        com.yatesv.contacthub.engine.Reminders.add(ctx, com.yatesv.contacthub.data.Reminder((at / 1000).toInt() xor c.number.hashCode(), at, Phone.convKey(listOf(c.number)), call = true))
        Hub.banner.value = "I'll remind you ${fullTime(at)}"
    } }
    options?.let { c ->
        AlertDialog(
            onDismissRequest = { options = null },
            title = { Text(Hub.contacts.cached(c.number)?.name ?: Phone.pretty(c.number)) },
            text = {
                Column {
                    TextButton({ options = null; Nav.go(Screen.Contact(c.number)) }) { Text("Contact page") }
                    TextButton({ options = null; Nav.go(Screen.Chat(Phone.convKey(listOf(c.number)))) }) { Text("Send a text") }
                    if (c.number.isNotBlank()) TextButton({ options = null; remindFor = c }) { Text("Remind me to call back") }
                    TextButton({ options = null; DialerState.number = c.number }) { Text("Edit number before calling") }
                    TextButton({
                        options = null
                        if (!Hub.contacts.setBlocked(c.number, true)) Hub.banner.value = "Make Orbit your default phone app to block numbers."
                    }) { Text("Block number") }
                    TextButton({
                        options = null
                        val ids = optionsGroup.map { it.id }.ifEmpty { listOf(c.id) }
                        val removed = runCatching {
                            ctx.contentResolver.delete(android.provider.CallLog.Calls.CONTENT_URI, "${android.provider.CallLog.Calls._ID} IN (${ids.joinToString(",")})", null)
                        }.getOrDefault(0)
                        if (removed > 0) Hub.changed() else Hub.banner.value = "Make Orbit your default phone app to delete call history."
                    }) { Text(if (optionsGroup.size > 1) "Delete these ${optionsGroup.size} calls from history" else "Delete from call history") }
                }
            },
            confirmButton = { TextButton({ options = null }) { Text("Close") } },
        )
    }
}

@Composable
private fun FavoritesTab() {
    val ctx = LocalContext.current
    var favs by remember { mutableStateOf(emptyList<ContactInfo>()) }
    LaunchedEffect(Unit) {
        val extras = Hub.db.dao().allExtras().filter { it.priority }.map { it.phoneKey }.toSet()
        favs = Hub.contacts.all().filter { it.starred || Phone.norm(it.number) in extras }.distinctBy { it.id }
    }
    if (favs.isEmpty()) EmptyState(Icons.Default.Call, "No favorites", "Star contacts or mark them as priority to see them here.")
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(favs, key = { it.id }) { c ->
            Row(listItemMotion().fillMaxWidth().clickable { CallManager.place(ctx, c.number) }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Avatar(c.name, c.photo, 48.dp, sharedKey = Phone.convKey(listOf(c.number)))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(Phone.pretty(c.number), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton({ Nav.go(Screen.Contact(c.number)) }) { Icon(Icons.Default.Info, "Contact info", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                IconButton({ CallManager.place(ctx, c.number) }) { Icon(Icons.Default.Call, "Call", tint = androidx.compose.ui.graphics.Color(0xFF43A047)) }
            }
        }
    }
}

private fun sameDay(a: Long, b: Long): Boolean {
    val ca = java.util.Calendar.getInstance().apply { timeInMillis = a }
    val cb = java.util.Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(java.util.Calendar.YEAR) == cb.get(java.util.Calendar.YEAR) && ca.get(java.util.Calendar.DAY_OF_YEAR) == cb.get(java.util.Calendar.DAY_OF_YEAR)
}
