package com.yatesv.contacthub.ui

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * How everything in Orbit moves. You pick one style and speed for the whole app, and any part of it
 * ([Cat]) can have its own. Animations ask for `Motion.spec(Cat.X)`.
 *
 * Styles are springs (they pick up the finger's speed and can be interrupted), or a curve you drew.
 */
object Motion {
    data class SpringParams(val damping: Float, val stiffness: Float)

    val presets = linkedMapOf(
        "ios" to SpringParams(0.86f, 380f),
        "bouncy" to SpringParams(0.55f, 320f),
        "smooth" to SpringParams(1.0f, 180f),
        "snappy" to SpringParams(0.92f, 1100f),
        "fluid" to SpringParams(0.78f, 170f),
        "playful" to SpringParams(0.4f, 430f),
    )
    val labels = linkedMapOf("ios" to "iOS", "bouncy" to "Bouncy", "smooth" to "Smooth", "snappy" to "Snappy", "fluid" to "Fluid", "playful" to "Playful",
        "custom" to "My own", "curve" to "My own", "off" to "None")
    val blurbs = mapOf(
        "ios" to "Quick, with a soft landing.", "bouncy" to "Goes a little past, then settles.", "smooth" to "Slow and calm. No bounce.",
        "snappy" to "Over almost before you see it.", "fluid" to "Floaty, like moving through water.", "playful" to "Jelly. Lots of bounce.",
        "custom" to "Your own bounce and speed.", "curve" to "A curve you drew yourself.", "off" to "Changes instantly.")

    /** Android's "Remove animations" accessibility setting turns motion off everywhere. */
    fun systemMotionOff() = runCatching {
        android.provider.Settings.Global.getFloat(Hub.app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)

    fun enabled(s: Settings = Hub.settings.value) = !systemMotionOff() && s.motion != "off"

    /** Parts of the app that can each have their own feel. [pop] = plays a bit bouncier than the style, for small things that jump in. */
    enum class Cat(val key: String, val label: String, val about: String, val pop: Boolean = false) {
        ALL("all", "Everything", "The whole app"),
        PAGES("pages", "Pages", "Opening a chat, a contact or a setting"),
        TABS("tabs", "Tabs", "Switching between Messages, Contacts, Phone and Settings"),
        BUBBLES("bubbles", "Message bubbles", "New messages arriving in a chat", pop = true),
        REACTIONS("reactions", "Reactions", "Emoji popping onto a message", pop = true),
        MENUS("menus", "Menus", "Press-and-hold menus and the + tray", pop = true),
        LISTS("lists", "Lists", "Chats and contacts moving into place"),
        BUTTONS("buttons", "Buttons", "How buttons give when you press them", pop = true),
        PHOTOS("photos", "Photos", "Photos opening, and contact pictures that fly between pages"),
        CALLS("calls", "Calls", "The answer button and the call screen"),
    }

    /** Starting points for your own curve. */
    val curvePresets = linkedMapOf(
        "Ease out" to "0.150,0.550;0.400,0.900;0.700,0.990",
        "Overshoot" to "0.250,0.600;0.450,1.120;0.700,0.990",
        "Bounce" to "0.300,0.950;0.420,0.780;0.560,1.000;0.680,0.920;0.820,1.000",
        "Elastic" to "0.220,1.180;0.380,0.880;0.540,1.070;0.700,0.970;0.850,1.010",
    )

    /** What one part uses. [damping] and [stiffness] count for "custom", [points] and [ms] for "curve". */
    data class Feel(val style: String, val speed: Float, val damping: Float, val stiffness: Float, val points: String, val ms: Int)

    // Asked for on every animation, so the saved text is only read again after it changes
    @Volatile private var parsed: Pair<String, Map<String, Feel>> = "{}" to emptyMap()

    private fun parts(s: Settings): Map<String, Feel> {
        parsed.let { (text, map) -> if (text == s.motionParts) return map }
        val d = Settings()
        val map = runCatching {
            val j = org.json.JSONObject(s.motionParts)
            j.keys().asSequence().mapNotNull { k ->
                val o = j.optJSONObject(k) ?: return@mapNotNull null
                k to Feel(o.optString("style", d.motion), o.optDouble("speed", 1.0).toFloat(), o.optDouble("b", d.springDamping.toDouble()).toFloat(),
                    o.optDouble("s", d.springStiffness.toDouble()).toFloat(), o.optString("p", d.curvePoints), o.optInt("d", d.curveDuration))
            }.toMap()
        }.getOrDefault(emptyMap())
        parsed = s.motionParts to map
        return map
    }

    /** This part has its own settings instead of using "Everything". */
    fun isOwn(cat: Cat, s: Settings = Hub.settings.value) = cat != Cat.ALL && parts(s).containsKey(cat.key)

    fun feel(cat: Cat, s: Settings = Hub.settings.value): Feel =
        parts(s)[cat.key] ?: Feel(s.motion, s.motionSpeed, s.springDamping, s.springStiffness, s.curvePoints, s.curveDuration)

    /** [s] with [cat] using [feel], or back to following "Everything" when null. */
    fun with(s: Settings, cat: Cat, feel: Feel?): Settings {
        if (cat == Cat.ALL) {
            val f = feel ?: Settings().let { Feel(it.motion, it.motionSpeed, it.springDamping, it.springStiffness, it.curvePoints, it.curveDuration) }
            return s.copy(motion = f.style, motionLast = if (f.style == "off") s.motionLast else f.style, motionSpeed = f.speed,
                springDamping = f.damping, springStiffness = f.stiffness, curvePoints = f.points, curveDuration = f.ms)
        }
        val j = runCatching { org.json.JSONObject(s.motionParts) }.getOrDefault(org.json.JSONObject())
        if (feel == null) j.remove(cat.key)
        else j.put(cat.key, org.json.JSONObject().put("style", feel.style).put("speed", feel.speed.toDouble()).put("b", feel.damping.toDouble())
            .put("s", feel.stiffness.toDouble()).put("p", feel.points).put("d", feel.ms))
        return s.copy(motionParts = j.toString())
    }

    /** Whether this part animates at all. */
    fun on(cat: Cat, s: Settings = Hub.settings.value) = enabled(s) && feel(cat, s).style != "off" && !(cat == Cat.PAGES && s.transition == "none")

    private val easingCache = java.util.concurrent.ConcurrentHashMap<String, CurveEasing>()
    fun easing(points: String): CurveEasing {
        if (easingCache.size > 60) easingCache.clear()   // dragging a dot makes a new curve every frame
        return easingCache.getOrPut(points) { CurveEasing.parse(points) }
    }

    /** The spring this part really plays with its speed counted in, or null when it's off or a curve. */
    fun spring(cat: Cat, s: Settings = Hub.settings.value, pop: Boolean = cat.pop): SpringParams? {
        if (!on(cat, s)) return null
        val f = feel(cat, s)
        val p = when (f.style) { "curve" -> return null; "custom" -> SpringParams(f.damping, f.stiffness); else -> presets[f.style] ?: presets.getValue("ios") }
        val damping = when {
            pop -> (p.damping * 0.7f).coerceAtLeast(0.35f)
            // Whole pages wobbling is too much, unless you picked that for pages yourself
            cat == Cat.PAGES && !isOwn(cat, s) -> p.damping.coerceAtLeast(0.9f)
            else -> p.damping
        }
        return SpringParams(damping, p.stiffness * f.speed * f.speed)
    }

    /** A fixed length (for things that can't be a spring), scaled by this part's speed. */
    fun ms(base: Int, cat: Cat, s: Settings = Hub.settings.value): Int =
        if (!on(cat, s)) 0 else feel(cat, s).let { f -> if (f.style == "curve") base else (base / f.speed).toInt() }

    inline fun <reified T> spec(cat: Cat = Cat.ALL, s: Settings = Hub.settings.value): FiniteAnimationSpec<T> = make(cat, s, false, rest<T>())

    /** Slightly bouncier version for small things that jump in (reactions, bubbles, menus). */
    inline fun <reified T> popSpec(cat: Cat = Cat.REACTIONS, s: Settings = Hub.settings.value): FiniteAnimationSpec<T> = make(cat, s, true, rest<T>())

    /**
     * How close to the end counts as finished. Compose's default for a plain number is 1%, which on something
     * that slides a whole screen is a visible 10-pixel jump at the very end. Distances stop within a pixel,
     * instead of crawling on for another second and keeping both screens alive.
     */
    @PublishedApi @Suppress("UNCHECKED_CAST")
    internal inline fun <reified T> rest(): T? = when (T::class) {
        Float::class -> 0.0008f
        IntOffset::class -> IntOffset.VisibilityThreshold
        IntSize::class -> IntSize.VisibilityThreshold
        Dp::class -> Dp.VisibilityThreshold
        androidx.compose.ui.geometry.Rect::class -> androidx.compose.ui.geometry.Rect.VisibilityThreshold
        else -> null
    } as T?

    @PublishedApi
    internal fun <T> make(cat: Cat, s: Settings, pop: Boolean, rest: T?): FiniteAnimationSpec<T> {
        if (!on(cat, s)) return snap()
        spring(cat, s, pop)?.let { return spring(it.damping, it.stiffness, rest) }
        val f = feel(cat, s)
        return androidx.compose.animation.core.tween(if (pop && cat == Cat.REACTIONS) (f.ms * 0.8f).toInt() else f.ms, easing = easing(f.points))
    }

    /** What this part plays, as heights over time (1 = arrived), for the settings graph. */
    fun graph(cat: Cat, s: Settings, seconds: Float, steps: Int = 120): List<Float> {
        if (!on(cat, s)) return List(steps + 1) { 1f }
        spring(cat, s)?.let { return curve(it, seconds, steps) }
        val f = feel(cat, s); val e = easing(f.points)
        return (0..steps).map { i -> e.transform((seconds * 1000f * i / steps / f.ms.coerceAtLeast(1)).coerceAtMost(1f)) }
    }

    /** Position over time (0..1 target) for the settings graph. Damped spring, starting at 0. */
    fun curve(p: SpringParams, seconds: Float = 1.2f, steps: Int = 120): List<Float> {
        val w0 = sqrt(p.stiffness)
        val z = p.damping
        return (0..steps).map { i ->
            val t = seconds * i / steps
            val y = when {
                z < 1f -> { val wd = w0 * sqrt(1 - z * z); 1 - exp(-z * w0 * t) * (cos(wd * t) + (z * w0 / wd) * sin(wd * t)) }
                z == 1f -> 1 - exp(-w0 * t) * (1 + w0 * t)
                else -> {
                    val r1 = -w0 * (z - sqrt(z * z - 1)); val r2 = -w0 * (z + sqrt(z * z - 1))
                    1 - (r2 * exp(r1 * t) - r1 * exp(r2 * t)) / (r2 - r1)
                }
            }
            y
        }
    }
}

/**
 * Easing made from dots you place (like One UI's animation editor). Time runs left to right,
 * height is how far along the animation is; dots above the top line make it overshoot.
 * Smooth curve through the dots (cardinal spline), always starting at (0,0) and ending at (1,1).
 */
class CurveEasing(points: List<Pair<Float, Float>>) : androidx.compose.animation.core.Easing {
    val pts: List<Pair<Float, Float>> = (listOf(0f to 0f) + points.filter { it.first > 0.01f && it.first < 0.99f } + listOf(1f to 1f))
        .sortedBy { it.first }.distinctBy { (it.first * 1000).toInt() }

    private fun tangent(i: Int): Float {
        val p0 = pts[maxOf(i - 1, 0)]; val p1 = pts[minOf(i + 1, pts.lastIndex)]
        val dx = p1.first - p0.first
        return if (dx <= 0f) 0f else (p1.second - p0.second) / dx
    }

    override fun transform(fraction: Float): Float {
        val x = fraction.coerceIn(0f, 1f)
        val i = (pts.indexOfLast { it.first <= x }).coerceIn(0, pts.lastIndex - 1)
        val (x0, y0) = pts[i]; val (x1, y1) = pts[i + 1]
        val h = (x1 - x0).coerceAtLeast(1e-4f)
        val t = ((x - x0) / h).coerceIn(0f, 1f)
        val m0 = tangent(i) * h; val m1 = tangent(i + 1) * h
        val t2 = t * t; val t3 = t2 * t
        return (2 * t3 - 3 * t2 + 1) * y0 + (t3 - 2 * t2 + t) * m0 + (-2 * t3 + 3 * t2) * y1 + (t3 - t2) * m1
    }

    fun serialize() = pts.drop(1).dropLast(1).joinToString(";") { "%.3f,%.3f".format(java.util.Locale.US, it.first, it.second) }

    companion object {
        fun parse(s: String) = CurveEasing(s.split(';').mapNotNull { p ->
            val (a, b) = p.split(',').takeIf { it.size == 2 } ?: return@mapNotNull null
            val x = a.toFloatOrNull() ?: return@mapNotNull null; val y = b.toFloatOrNull() ?: return@mapNotNull null
            x to y
        })
    }
}

/** Light vibration ticks, if haptics are on. */
object Haptics {
    fun tap(v: View) = fire(v, HapticFeedbackConstants.CLOCK_TICK)
    fun confirm(v: View) = fire(v, HapticFeedbackConstants.CONFIRM)
    fun long(v: View) = fire(v, HapticFeedbackConstants.LONG_PRESS)
    fun reject(v: View) = fire(v, HapticFeedbackConstants.REJECT)
    private fun fire(v: View, type: Int) { if (Hub.settings.value.haptics) v.performHapticFeedback(type) }
}

/** Little "whoosh" when a message sends (made in code, no sound files). */
object SendSound {
    private val pcm: ShortArray by lazy {
        val rate = 44100; val n = rate * 18 / 100
        ShortArray(n) { i ->
            val t = i.toFloat() / rate
            val f = 500f + 1400f * (i.toFloat() / n)            // rising pitch
            val env = sin(PI * i / n).toFloat().let { it * it }  // fade in/out
            (sin(2 * PI * f * t).toFloat() * env * 0.25f * Short.MAX_VALUE).toInt().toShort()
        }
    }

    fun play() {
        if (!Hub.settings.value.sendSound) return
        runCatching {
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(44100)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build()
            track.write(pcm, 0, pcm.size)
            track.setNotificationMarkerPosition(pcm.size)
            track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(t: AudioTrack) { t.release() }
                override fun onPeriodicNotification(t: AudioTrack) {}
            })
            track.play()
        }
    }
}

fun pressScaleModifier(source: MutableInteractionSource): Modifier = Modifier.pressScale(source, 0.92f)

/** Press-to-shrink feel for tappable things: goes in quickly, springs back out. */
fun Modifier.pressScale(source: MutableInteractionSource, scale: Float = 0.95f): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val to = 1f - (1f - scale) * Hub.settings.value.pressDepth
    val s = animateFloatAsState(if (pressed) to else 1f, if (pressed) Motion.spec(Motion.Cat.BUTTONS) else Motion.popSpec(Motion.Cat.BUTTONS), label = "press")
    graphicsLayer { scaleX = s.value; scaleY = s.value }
}

/** A whole animation setup you can save, bring back, or reset. */
object MotionSetup {
    val keys = listOf("motion", "motionLast", "motionSpeed", "motionParts", "springDamping", "springStiffness", "curvePoints", "curveDuration",
        "transition", "foldIntensity", "tabAnim", "bubbleAnim", "menuStyle", "menuBlur", "pressDepth", "animatedReactions")

    fun save(s: Settings, name: String): Settings {
        val now = s.toJson(); val one = org.json.JSONObject().put("name", name)
        keys.forEach { one.put(it, now.get(it)) }
        val all = org.json.JSONArray()
        list(s).filter { it.optString("name") != name }.forEach { all.put(it) }   // same name = replace it
        return s.copy(motionSetups = all.put(one).toString())
    }

    fun list(s: Settings): List<org.json.JSONObject> =
        runCatching { org.json.JSONArray(s.motionSetups).let { a -> (0 until a.length()).map { a.getJSONObject(it) } } }.getOrDefault(emptyList())

    fun apply(s: Settings, setup: org.json.JSONObject): Settings {
        val j = s.toJson()
        keys.forEach { if (setup.has(it)) j.put(it, setup.get(it)) }
        return Settings.fromJson(j)
    }

    fun delete(s: Settings, name: String): Settings =
        s.copy(motionSetups = org.json.JSONArray(list(s).filter { it.optString("name") != name }).toString())

    /** [setup] is what you're using right now. */
    fun matches(s: Settings, setup: org.json.JSONObject): Boolean {
        val now = s.toJson()
        return keys.all { k ->
            val a = setup.opt(k); val b = now.opt(k)
            // 1.0 is saved as 1, so numbers are compared as numbers
            a == null || (if (a is Number && b is Number) a.toFloat() == b.toFloat() else a == b)
        }
    }

    fun reset(s: Settings): Settings = apply(s, Settings().toJson())
}

// ---------------- Screen effects (only on your screen) ----------------

enum class Effect { CONFETTI, FIREWORKS, HEARTS }

object Effects {
    val current = MutableStateFlow<Effect?>(null)
    fun detect(text: String): Effect? {
        val t = text.lowercase()
        return when {
            "happy birthday" in t || "hbd" in t -> Effect.CONFETTI
            "congrats" in t || "congratulations" in t || "happy new year" in t -> Effect.FIREWORKS
            "love you" in t || "luv u" in t || "ily" == t.trim() -> Effect.HEARTS
            else -> null
        }
    }
    fun trigger(text: String) { if (Hub.settings.value.screenEffects) detect(text)?.let { current.value = it } }
}

private data class Particle(var x: Float, var y: Float, var vx: Float, var vy: Float, val color: Color, var rot: Float, val vr: Float, val size: Float, var life: Float)

@Composable
fun EffectOverlay(effect: Effect, onDone: () -> Unit) {
    val particles = remember(effect) { mutableListOf<Particle>() }
    var frame by remember { mutableLongStateOf(0L) }
    var size by remember { androidx.compose.runtime.mutableStateOf(Size.Zero) }
    LaunchedEffect(effect) {
        val start = withFrameMillis { it }
        var last = start
        val colors = listOf(Color(0xFFFF5252), Color(0xFFFFD740), Color(0xFF69F0AE), Color(0xFF40C4FF), Color(0xFFE040FB), Color(0xFFFF6E40))
        while (true) {
            val now = withFrameMillis { it }
            val dt = ((now - last) / 1000f).coerceAtMost(0.05f); last = now
            val w = size.width; val h = size.height
            if (w > 0 && now - start < 1800) {
                repeat(if (effect == Effect.FIREWORKS) 0 else 6) {
                    when (effect) {
                        Effect.CONFETTI -> particles += Particle(Random.nextFloat() * w, -20f, Random.nextFloat() * 200 - 100, Random.nextFloat() * 300 + 300,
                            colors.random(), Random.nextFloat() * 360, Random.nextFloat() * 600 - 300, Random.nextFloat() * 14 + 10, 3f)
                        Effect.HEARTS -> particles += Particle(Random.nextFloat() * w, h + 20, Random.nextFloat() * 60 - 30, -(Random.nextFloat() * 300 + 250),
                            Color(0xFFFF4D6D), 0f, 0f, Random.nextFloat() * 24 + 18, 3f)
                        else -> {}
                    }
                }
                if (effect == Effect.FIREWORKS && (now - start) % 450 < 20) {
                    val cx = Random.nextFloat() * w * 0.8f + w * 0.1f; val cy = Random.nextFloat() * h * 0.4f + h * 0.1f
                    val c = colors.random()
                    repeat(60) { i ->
                        val a = 2 * PI * i / 60; val sp = Random.nextFloat() * 250 + 150
                        particles += Particle(cx, cy, (cos(a) * sp).toFloat(), (sin(a) * sp).toFloat(), c, 0f, 0f, 6f, 1.4f)
                    }
                }
            }
            particles.forEach { p ->
                p.x += p.vx * dt; p.y += p.vy * dt; p.rot += p.vr * dt; p.life -= dt
                if (effect == Effect.FIREWORKS || effect == Effect.CONFETTI) p.vy += 400 * dt
            }
            particles.removeAll { it.life <= 0 || it.y > h + 60 || it.y < -80 }
            frame = now
            if (now - start > 1800 && particles.isEmpty()) break
            if (now - start > 6000) break
        }
        onDone()
    }
    Canvas(Modifier.fillMaxSize()) {
        size = this.size
        @Suppress("UNUSED_EXPRESSION") frame
        particles.forEach { p ->
            val alpha = p.life.coerceIn(0f, 1f)
            when (effect) {
                Effect.CONFETTI -> rotate(p.rot, Offset(p.x, p.y)) {
                    drawRect(p.color.copy(alpha = alpha), Offset(p.x - p.size / 2, p.y - p.size / 4), Size(p.size, p.size / 2))
                }
                Effect.FIREWORKS -> drawCircle(p.color.copy(alpha = alpha), p.size * alpha.coerceAtLeast(0.3f), Offset(p.x, p.y))
                Effect.HEARTS -> {
                    val s = p.size; val path = Path().apply {
                        moveTo(p.x, p.y + s * 0.3f)
                        cubicTo(p.x - s, p.y - s * 0.4f, p.x - s * 0.4f, p.y - s, p.x, p.y - s * 0.45f)
                        cubicTo(p.x + s * 0.4f, p.y - s, p.x + s, p.y - s * 0.4f, p.x, p.y + s * 0.3f)
                    }
                    drawPath(path, p.color.copy(alpha = alpha))
                }
            }
        }
    }
}
