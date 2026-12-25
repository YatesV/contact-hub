package com.yatesv.contacthub.ui

import android.media.MediaPlayer
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.Attachment
import kotlinx.coroutines.launch

/**
 * Full-screen photos and videos inside Orbit: swipe between every photo/video in the chat,
 * pinch or double-tap to zoom, play videos, save or share. (They used to open in another app.)
 */
object MediaViewer {
    /** Photos/videos of the chat on screen, oldest first (set by the chat). */
    @Volatile var gallery: List<Attachment> = emptyList()
    var open by mutableStateOf<Pair<List<Attachment>, Int>?>(null)

    fun viewable(a: Attachment) = a.mime.startsWith("image") || a.mime.startsWith("video")

    /** Where each photo/video sits on screen in the chat, so the viewer can grow out of it and shrink back into it. */
    val bounds = java.util.concurrent.ConcurrentHashMap<Uri, androidx.compose.ui.geometry.Rect>()
    /** The photo on screen is zoomed in: drags pan it instead of swiping the viewer closed. */
    var zoomed by mutableStateOf(false)

    /** Opens [a], with the rest of the chat's media to swipe through. */
    fun show(a: Attachment) {
        val list = gallery.takeIf { g -> g.any { it.uri == a.uri } } ?: listOf(a)
        open = list to list.indexOfFirst { it.uri == a.uri }.coerceAtLeast(0)
    }
}

/** Remembers where a photo/video thumbnail is on screen (see [MediaViewer.bounds]). */
fun Modifier.mediaBounds(uri: Uri): Modifier = onGloballyPositioned { MediaViewer.bounds[uri] = it.boundsInWindow() }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaViewerOverlay() {
    val (items, start) = MediaViewer.open ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = start) { items.size }
    var chrome by remember { mutableStateOf(true) }
    // 0 = shrunk into its chat bubble, 1 = full screen. Grows out of the bubble on open, back into it on close.
    val enter = remember { Animatable(if (Motion.on(Motion.Cat.PHOTOS)) 0f else 1f) }
    // Swipe-down-to-close distance (px)
    val drag = remember { Animatable(0f) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { MediaViewer.zoomed = false; enter.animateTo(1f, Motion.spec(Motion.Cat.PHOTOS)) }
    fun close() {
        if (closing) return
        closing = true; chrome = false
        scope.launch {
            if (Motion.on(Motion.Cat.PHOTOS)) {
                launch { drag.animateTo(0f, Motion.spec(Motion.Cat.PHOTOS)) }
                // No bounce on the way back in: it would shrink past its bubble
                val sp = Motion.spring(Motion.Cat.PHOTOS, pop = false)
                enter.animateTo(0f, if (sp != null) androidx.compose.animation.core.spring(1f, sp.stiffness, 0.0008f) else Motion.spec(Motion.Cat.PHOTOS))
            }
            MediaViewer.open = null
        }
    }
    BackHandler { close() }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
        val w = LocalWindowSize()
        fun dragFrac() = (drag.value / (w.height * 0.5f).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val settled by remember { androidx.compose.runtime.derivedStateOf { enter.value > 0.9f } }
        // Black fades in with the photo and lightens as you drag it down, so you see the chat behind
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = enter.value.coerceIn(0f, 1f) * (1f - dragFrac() * 0.85f) }.background(Color.Black))
        val pageUri = items.getOrNull(pager.currentPage)?.uri
        // The bubble it came from, if it's still on screen (otherwise it just shrinks and fades)
        val from = pageUri?.let { MediaViewer.bounds[it] }?.takeIf { r -> r.width > 1f && r.bottom > origin.y && r.top < origin.y + w.height }
        HorizontalPager(pager, Modifier.fillMaxSize()
            .graphicsLayer {
                val p = enter.value
                val pc = p.coerceAtLeast(0f)
                if (from != null) {
                    val s0 = from.width / size.width.coerceAtLeast(1f)
                    val s = androidx.compose.ui.util.lerp(s0, 1f, p) * (1f - 0.25f * dragFrac())
                    scaleX = s; scaleY = s
                    translationX = androidx.compose.ui.util.lerp(from.center.x - (origin.x + size.width / 2f), 0f, pc)
                    translationY = androidx.compose.ui.util.lerp(from.center.y - (origin.y + size.height / 2f), 0f, pc) + drag.value
                } else {
                    val s = androidx.compose.ui.util.lerp(0.86f, 1f, p) * (1f - 0.25f * dragFrac())
                    scaleX = s; scaleY = s; alpha = pc.coerceIn(0f, 1f); translationY = drag.value
                }
            }
            .pointerInput(Unit) {
                // Swipe down (at normal zoom) to close, like the iPhone's Photos app. Sideways still flips pages.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (MediaViewer.zoomed || closing) return@awaitEachGesture
                    val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var dx = 0f; var dy = 0f; var dragging = false
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        if (ev.changes.count { it.pressed } > 1) break   // pinch: leave it to zoom
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        tracker.addPosition(ch.uptimeMillis, ch.position)
                        val d = ch.position - ch.previousPosition
                        if (!dragging) {
                            dx += d.x; dy += d.y
                            if (kotlin.math.abs(dx) > viewConfiguration.touchSlop && kotlin.math.abs(dx) > kotlin.math.abs(dy)) break
                            if (dy > viewConfiguration.touchSlop && dy > kotlin.math.abs(dx) * 1.2f) { dragging = true; chrome = false }
                        }
                        if (dragging) { ch.consume(); val ny = (drag.value + d.y).coerceAtLeast(0f); scope.launch { drag.snapTo(ny) } }
                    }
                    if (dragging) {
                        val v = tracker.calculateVelocity().y
                        if (drag.value > 110.dp.toPx() || v > 1300f) close()
                        else { chrome = true; scope.launch { drag.animateTo(0f, Motion.spec(Motion.Cat.PHOTOS)) } }
                    }
                }
            }, beyondViewportPageCount = 1) { page ->
            val a = items[page]
            if (a.mime.startsWith("video")) VideoPage(a.uri, active = pager.currentPage == page)
            else ZoomImage(a.uri, active = pager.currentPage == page, onTap = { chrome = !chrome })
        }
        androidx.compose.animation.AnimatedVisibility(chrome && settled && !closing, enter = androidx.compose.animation.fadeIn(Motion.spec(Motion.Cat.PHOTOS)), exit = androidx.compose.animation.fadeOut(Motion.spec(Motion.Cat.PHOTOS))) {
        Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ close() }) { Icon(Icons.Default.Close, "Close", tint = Color.White) }
                Text(if (items.size > 1) "${pager.currentPage + 1} of ${items.size}" else "", color = Color.White,
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton({
                    val a = items[pager.currentPage]
                    scope.launch {
                        val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.yatesv.contacthub.data.IncomingMedia.saveToPhone(ctx, a) }
                        Hub.banner.value = if (saved == null) "Couldn't save it" else "Saved to ${saved.substringBeforeLast('/')}"
                    }
                }) { Icon(Icons.Default.Download, "Save to phone", tint = Color.White) }
                IconButton({ com.yatesv.contacthub.data.IncomingMedia.share(ctx, items[pager.currentPage]) }) { Icon(Icons.Default.Share, "Share", tint = Color.White) }
            }
        }
        }
    }
}

/** Size of the screen in px. */
@Composable
private fun LocalWindowSize(): androidx.compose.ui.geometry.Size {
    val c = androidx.compose.ui.platform.LocalConfiguration.current
    val d = androidx.compose.ui.platform.LocalDensity.current
    return with(d) { androidx.compose.ui.geometry.Size(c.screenWidthDp.dp.toPx(), c.screenHeightDp.dp.toPx()) }
}


@Composable
private fun ZoomImage(uri: Uri, active: Boolean, onTap: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    if (active) androidx.compose.runtime.SideEffect { MediaViewer.zoomed = scale > 1.01f }
    Box(Modifier.fillMaxSize()
        .pointerInput(uri) {
            detectTapGestures(onTap = { onTap() }, onDoubleTap = { p ->
                if (scale > 1.05f) { scale = 1f; offset = Offset.Zero } else { scale = 2.5f; offset = (Offset(size.width / 2f, size.height / 2f) - p) * 1.5f }
            })
        }
        .pointerInput(uri) {
            // Pinch to zoom, drag to pan while zoomed (at 1x the pager gets the swipe)
            detectTransformGestures(panZoomLock = false) { _, pan, zoom, _ ->
                val newScale = (scale * zoom).coerceIn(1f, 6f)
                if (newScale > 1.01f || scale > 1.01f) {
                    scale = newScale
                    val maxX = size.width * (scale - 1) / 2f; val maxY = size.height * (scale - 1) / 2f
                    offset = Offset((offset.x + pan.x).coerceIn(-maxX, maxX), (offset.y + pan.y).coerceIn(-maxY, maxY))
                    if (scale <= 1.01f) offset = Offset.Zero
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(uri, "Photo", Modifier.fillMaxSize().graphicsLayer {
            scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
        }, contentScale = ContentScale.Fit)
    }
}

@Composable
private fun VideoPage(uri: Uri, active: Boolean) {
    Box(Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.Center) {
        AndroidView(factory = { c ->
            VideoView(c).apply {
                setVideoURI(uri)
                val mc = MediaController(c); mc.setAnchorView(this); setMediaController(mc)
                setOnPreparedListener { mp: MediaPlayer -> mp.isLooping = false; if (tag == true) start() }
                setOnErrorListener { _, _, _ -> Hub.banner.value = "Can't play this video"; true }
            }
        }, update = { v -> v.tag = active; if (active) v.start() else if (v.isPlaying) v.pause() },
            onRelease = { it.stopPlayback() })
    }
}
