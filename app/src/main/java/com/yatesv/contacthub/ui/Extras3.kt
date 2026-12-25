package com.yatesv.contacthub.ui

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.Plans
import com.yatesv.contacthub.data.Snooze
import com.yatesv.contacthub.engine.SendQueue

/** Pick when to be reminded. */
@Composable
fun RemindDialog(title: String, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    if (custom) ScheduleDialog(onDismiss, pickOnly = true) { at, _ -> onPick(at) }
    else AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Column {
            Snooze.presets().forEach { (label, at) -> TextButton({ onPick(at) }) { Text(label) } }
            TextButton({ custom = true }) { Text("Pick date & time…") }
        } },
        confirmButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

/** Opens the phone's calendar with the plan filled in. You check it and tap Save there. */
fun addToCalendar(ctx: Context, p: Plans.Plan, text: String, who: String) {
    val i = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, "With $who").putExtra(CalendarContract.Events.DESCRIPTION, text)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, p.at).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, p.at + 3_600_000L)
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, p.allDay).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(i) }.onFailure { Hub.banner.value = "No calendar app on this phone" }
}

fun planLabel(p: Plans.Plan): String = java.text.SimpleDateFormat(if (p.allDay) "EEE, MMM d" else "EEE h:mm a", java.util.Locale.getDefault()).format(java.util.Date(p.at))

/** "Sending in 3… Undo", above the text box. */
@Composable
fun UndoBar(items: List<SendQueue.Item>, onUndo: (SendQueue.Item) -> Unit) {
    val last = items.lastOrNull { it.state == "waiting" && it.notBefore > System.currentTimeMillis() } ?: return
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(last.id) { while (System.currentTimeMillis() < last.notBefore) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(200) }; now = System.currentTimeMillis() }
    if (now >= last.notBefore) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Sending in ${(last.notBefore - now + 999) / 1000}…", Modifier.weight(1f))
        TextButton({ onUndo(last) }) { Text("Undo") }
    }
}

/** At the top of a chat from someone you don't know when a text looks like a scam. */
@Composable
fun ScamWarning(reasons: List<String>, onBlock: () -> Unit, onFine: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
        val color = MaterialTheme.colorScheme.onErrorContainer
        Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Warning, null, Modifier.size(20.dp), tint = color); Text("This might be a scam", Modifier.padding(start = 10.dp), color = color, style = MaterialTheme.typography.titleMedium) }
        reasons.forEach { Text("• $it", Modifier.padding(top = 3.dp, end = 8.dp), color = color, style = MaterialTheme.typography.bodyMedium) }
        Text("Don't tap links or send codes, money or personal info.", Modifier.padding(top = 5.dp, end = 8.dp), color = color, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.align(Alignment.End)) { TextButton(onFine) { Text("It's fine", color = color) }; TextButton(onBlock) { Text("Block & report spam", color = color) } }
    }
}
