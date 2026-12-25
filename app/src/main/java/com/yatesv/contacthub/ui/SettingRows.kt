package com.yatesv.contacthub.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yatesv.contacthub.Hub
import kotlinx.coroutines.delay

/** The setting a search result is taking you to. The row with this title scrolls into view and glows, then clears it. */
object SettingFocus { var title by mutableStateOf<String?>(null) }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.settingAnchor(title: String): Modifier {
    // The tag lets a test read every row's title and check that search can find it
    if (SettingFocus.title != title) return testTag("setting:$title")
    val into = remember { BringIntoViewRequester() }
    val glow = remember { Animatable(0f) }
    val color = MaterialTheme.colorScheme.primary
    val room = with(LocalDensity.current) { 140.dp.toPx() }
    LaunchedEffect(title) {
        delay(if (Hub.settings.value.transition == "fold") FOLD_DURATION_MS.toLong() else 300)   // let the page land first
        runCatching { into.bringIntoView(Rect(0f, -room, 1f, room)) }
        glow.animateTo(1f, tween(220)); delay(500); glow.animateTo(0f, tween(700))
        if (SettingFocus.title == title) SettingFocus.title = null
    }
    return testTag("setting:$title").bringIntoViewRequester(into).drawBehind { drawRect(color, alpha = 0.24f * glow.value) }
}

/** Rounded group of settings rows with a small heading above it, and an optional explanation under it. */
@Composable
fun Section(title: String? = null, note: String? = null, content: @Composable () -> Unit) {
    if (title != null) Text(title, Modifier.padding(start = 28.dp, end = 28.dp, top = 16.dp, bottom = 2.dp),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    SettingsGroup(content)
    if (note != null) Note(note)
}

/** Small grey explanation under a group. */
@Composable
fun Note(text: String) = Text(text, Modifier.padding(start = 28.dp, end = 28.dp, top = 2.dp, bottom = 6.dp),
    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Rounded group of settings rows, iOS style. */
@Composable
fun SettingsGroup(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(vertical = 2.dp)) { content() }
    }
}

/** White symbol on a colored tile. */
@Composable
fun IconTile(icon: ImageVector, color: Color, modifier: Modifier = Modifier) =
    Box(modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(color), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(19.dp), tint = Color.White)
    }

/** A row that opens a page: colored icon, name, what it's set to right now. [own] = the value stands out. */
@Composable
fun PageRow(title: String, value: String? = null, icon: ImageVector? = null, color: Color = Color.Gray, own: Boolean = false, subtitle: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().settingAnchor(title).clickable(onClick = onClick).heightIn(min = 52.dp).padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { IconTile(icon, color); Spacer(Modifier.width(14.dp)) }
        // The name takes what it needs, the value gets the rest
        Column(if (value.isNullOrBlank()) Modifier.weight(1f) else Modifier) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!value.isNullOrBlank()) Text(value, Modifier.padding(start = 12.dp).weight(1f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End,
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (own) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(start = 2.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
    }
}

/**
 * A setting with a few options, as small as it can be: a switcher on the same line when it fits, a
 * switcher on its own line for up to four short options, and a drop-down for anything longer.
 */
@Composable
fun ChoiceRow(title: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    // Every option gets the width of the longest one
    val option = options.maxOf { textWidth(it.second, MaterialTheme.typography.labelLarge) } + 24f
    val room = rowRoom()
    when {
        options.size <= 3 && textWidth(title, MaterialTheme.typography.bodyLarge) + 10f + option * options.size <= room -> Row(
            Modifier.fillMaxWidth().settingAnchor(title).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).padding(end = 10.dp), style = MaterialTheme.typography.bodyLarge)
            Segments(options, selected, Modifier.width(IntrinsicSize.Max), onSelect)
        }
        options.size <= 4 && option * options.size <= room -> Column(Modifier.fillMaxWidth().settingAnchor(title).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Segments(options, selected, Modifier.fillMaxWidth().padding(top = 8.dp), onSelect)
        }
        else -> DropRow(title, options, selected, onSelect)
    }
}

/** How wide [text] really is on one line, in dp, with your font and text size. */
@Composable
private fun textWidth(text: String, style: TextStyle): Float {
    val measure = rememberTextMeasurer(); val density = LocalDensity.current
    return remember(text, style, density) { measure.measure(text, style, softWrap = false, maxLines = 1).size.width / density.density }
}

/** The width inside a settings group's row, in dp: the screen without the group's and the row's margins. */
@Composable
private fun rowRoom() = LocalConfiguration.current.screenWidthDp - 58f

/** Shows only what's picked; tap for the list. */
@Composable
private fun DropRow(title: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val now = options.firstOrNull { it.first == selected }?.second.orEmpty()
    Row(Modifier.fillMaxWidth().settingAnchor(title).clickable(onClickLabel = "Change", role = Role.DropdownList) { open = true }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        // A long value goes under the title instead of squeezing it
        val under = textWidth(title, MaterialTheme.typography.bodyLarge) + textWidth(now, MaterialTheme.typography.bodyMedium) + 32f > rowRoom()
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (under) Text(now, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!under) Text(now, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                Icon(Icons.Default.UnfoldMore, null, Modifier.padding(start = 2.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
            }
            DropdownMenu(open, { open = false }) {
                options.forEach { (v, label) ->
                    DropdownMenuItem({ Text(label) }, { open = false; onSelect(v) },
                        trailingIcon = { if (v == selected) Icon(Icons.Default.Check, "Picked", tint = MaterialTheme.colorScheme.primary) })
                }
            }
        }
    }
}

/** iOS-style switcher: the highlight slides to what you tap. */
@Composable
fun Segments(options: List<Pair<String, String>>, selected: String, modifier: Modifier = Modifier, onSelect: (String) -> Unit) {
    val view = LocalView.current
    val at = options.indexOfFirst { it.first == selected }
    val pos = animateFloatAsState(at.coerceAtLeast(0).toFloat(), Motion.spec(Motion.Cat.BUTTONS), label = "segment")
    val thumb = MaterialTheme.colorScheme.primary
    Row(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).drawBehind {
        if (at < 0) return@drawBehind
        val w = size.width / options.size; val inset = 3.dp.toPx()
        drawRoundRect(thumb, Offset(pos.value * w + inset, inset), Size(w - 2 * inset, size.height - 2 * inset), CornerRadius(9.dp.toPx()))
    }.selectableGroup()) {
        options.forEach { (v, label) ->
            val on = v == selected
            val color by animateColorAsState(if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, tween(140), label = "segment text")
            Box(Modifier.weight(1f).selectable(on, remember { MutableInteractionSource() }, null, role = Role.RadioButton) { if (!on) { Haptics.tap(view); onSelect(v) } }
                .heightIn(min = 38.dp).padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                Text(label, color = color, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Options to try out with one tap each, for things where you want to see them all. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PillRow(title: String?, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    val view = LocalView.current
    Column(Modifier.fillMaxWidth().then(if (title != null) Modifier.settingAnchor(title) else Modifier).padding(horizontal = 14.dp, vertical = 8.dp)) {
        if (title != null) Text(title, Modifier.padding(start = 2.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (v, label) -> Pill(label, v == selected) { Haptics.tap(view); onSelect(v) } }
        }
    }
}

/** A color setting: one line showing the color, tap to open the palette under it. */
@Composable
fun ColorPickRow(title: String, selected: Int, allowAuto: Boolean = true, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().settingAnchor(title).animateContentSize(Motion.spec(Motion.Cat.LISTS))) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Close colors" else "Pick a color") { open = !open }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            if (selected == 0 && allowAuto) Text("Auto", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Box(Modifier.size(26.dp).clip(CircleShape).background(Color(selected.toLong() and 0xFFFFFFFFL)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
        }
        if (open) Swatches(selected, allowAuto, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), onSelect)
    }
}

/** clickable() for places where the shape is already clipped. */
fun Modifier.clickableRow(onClick: () -> Unit): Modifier = clickable(onClick = onClick)

/** A question with its answer folded under it. */
@Composable
fun HelpRow(title: String, body: String) {
    var open by remember { mutableStateOf(false) }
    val turn = animateFloatAsState(if (open) 90f else 0f, Motion.spec(Motion.Cat.BUTTONS), label = "arrow")
    Column(Modifier.fillMaxWidth().settingAnchor(title).clickable(onClickLabel = if (open) "Close" else "Read") { open = !open }
        .animateContentSize(Motion.spec(Motion.Cat.LISTS)).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp).graphicsLayer { rotationZ = turn.value }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (open) Text(body, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
