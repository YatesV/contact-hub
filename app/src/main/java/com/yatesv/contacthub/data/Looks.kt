package com.yatesv.contacthub.data

import android.content.Context
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.ui.AppIcons
import com.yatesv.contacthub.ui.MotionSetup
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Your whole look (colors, bubbles, fonts, animations, app icon) as one link or QR code. Only the settings
 * named here can ever be in one, going out or coming in: never your name, keys, PIN, photos or anything
 * about your chats. A look comes from someone else, so every value is checked before it's used.
 */
object Looks {
    const val PAGE = "https://yatesv.github.io/contact-hub/look/"
    private const val TITLE = "🎨 My Orbit look"
    private const val MAX = 3000

    private val switches = setOf("dynamicColor", "showAvatars", "navLabels", "animatedReactions")
    private val colors = setOf("accent", "styleAccent", "sentColor", "recvColor", "sentText", "recvText")
    private val styles = setOf("ios", "bouncy", "smooth", "snappy", "fluid", "playful", "custom", "curve", "off")
    private val choices = mapOf(
        "preset" to setOf("hub", "google", "samsung", "imessage", "custom"),
        "darkMode" to setOf("system", "light", "dark", "amoled"),
        "bubbleShape" to setOf("", "round", "square", "tail"),
        "font" to setOf("default", "serif", "mono", "condensed", "cursive"),
        "listDensity" to setOf("comfy", "compact"),
        "avatarShape" to setOf("circle", "squircle", "square"),
        "showTimestamps" to setOf("tap", "always", "groups"),
        "motion" to styles, "motionLast" to styles - "off",
        "transition" to setOf("fold", "slide", "cards", "lift", "up", "zoom", "fade", "none"),
        "tabAnim" to setOf("glide", "push", "fade"),
        "bubbleAnim" to setOf("rise", "pop", "slide", "fade"),
        "menuStyle" to setOf("ios", "sheet"),
    )
    private val ranges = mapOf(
        "bubbleRadius" to 4.0..28.0, "emojiSize" to 1.0..3.0, "motionSpeed" to 0.5..2.0, "springDamping" to 0.35..1.0, "springStiffness" to 40.0..1500.0,
        "curveDuration" to 150.0..1200.0, "foldIntensity" to 0.0..1.0, "menuBlur" to 0.0..1.0, "pressDepth" to 0.0..3.0,
    )
    private val whole = setOf("bubbleRadius", "curveDuration")
    private val dots = Regex("(-?[0-9](\\.[0-9]{1,4})?,-?[0-9](\\.[0-9]{1,4})?;?){0,12}")

    /** Everything a look can change. */
    val keys: Set<String> = switches + colors + choices.keys + ranges.keys + setOf("motionParts", "curvePoints")

    /** [icon] is one of [AppIcons]. [values] only holds what's different from a fresh install. */
    data class Look(val values: JSONObject, val icon: String) {
        /** [s] wearing this look. Everything that isn't part of a look stays as it is in [s]. */
        fun on(s: Settings): Settings {
            val j = s.toJson(); val fresh = Settings().toJson()
            keys.forEach { k -> j.put(k, values.opt(k) ?: fresh.get(k)) }
            return Settings.fromJson(j)
        }
    }

    fun of(s: Settings, icon: String): Look {
        val now = s.toJson(); val fresh = Settings().toJson(); val out = JSONObject()
        keys.forEach { k -> val v = now.get(k); if (v.toString() != fresh.get(k).toString()) clean(k, v)?.let { out.put(k, it) } }
        return Look(out, icon)
    }

    fun encode(l: Look): String {
        val text = JSONObject(l.values.toString()).put("icon", l.icon).toString().toByteArray()
        val d = Deflater(9, true).apply { setInput(text); finish() }
        val out = ByteArrayOutputStream(); val buf = ByteArray(1024)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end()
        return Games.sign("1" + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray()))
    }

    fun decode(code: String): Look? = runCatching {
        val body = code.substringBeforeLast('.')
        if (code.length > MAX || !body.startsWith("1") || Games.sign(body) != code) return null
        val inf = Inflater(true).apply { setInput(Base64.getUrlDecoder().decode(body.drop(1))) }
        val out = ByteArrayOutputStream(); val buf = ByteArray(1024)
        while (!inf.finished()) {
            val n = inf.inflate(buf)
            if (n == 0 || out.size() + n > 16_000) { inf.end(); return null }   // cut off, or a tiny link that unpacks into something huge
            out.write(buf, 0, n)
        }
        inf.end()
        val j = JSONObject(out.toString("UTF-8")); val ok = JSONObject()
        keys.forEach { k -> j.opt(k)?.let { v -> clean(k, v)?.let { ok.put(k, it) } } }
        Look(ok, j.optString("icon").takeIf { i -> AppIcons.all.any { it.id == i } } ?: "Orbit")
    }.getOrNull()

    /** [v] if it's something this setting can really be, moved into range when it's a number. Null = leave it out. */
    private fun clean(k: String, v: Any): Any? = when (k) {
        in switches -> v as? Boolean
        // See-through colors would leave text on nothing
        in colors -> (v as? Number)?.toInt()?.let { if (it == 0) 0 else it or 0xFF000000.toInt() }
        in choices -> (v as? String)?.takeIf { it in choices.getValue(k) }
        in ranges -> (v as? Number)?.toDouble()?.takeIf { it.isFinite() }?.coerceIn(ranges.getValue(k))?.let { if (k in whole) it.toInt() else Math.round(it * 1000) / 1000.0 }
        "curvePoints" -> (v as? String)?.takeIf { dots.matches(it) }
        "motionParts" -> (v as? String)?.let(::cleanParts)
        else -> null
    }

    private fun cleanParts(text: String): String? = runCatching {
        val j = JSONObject(text); val out = JSONObject()
        com.yatesv.contacthub.ui.Motion.Cat.entries.forEach { cat ->
            val o = j.optJSONObject(cat.key) ?: return@forEach; val p = JSONObject()
            o.optString("style").takeIf { it in styles }?.let { p.put("style", it) } ?: return@forEach
            fun num(name: String, key: String) { o.opt(name)?.let { clean(key, it) }?.let { p.put(name, it) } }
            num("speed", "motionSpeed"); num("b", "springDamping"); num("s", "springStiffness"); num("d", "curveDuration")
            o.opt("p")?.let { clean("curvePoints", it) }?.let { p.put("p", it) }
            out.put(cat.key, p)
        }
        out.toString()
    }.getOrNull()

    // ---------------- Links ----------------

    fun link(code: String) = "$PAGE#$code"
    fun text(code: String) = "$TITLE\n${link(code)}"
    private val inText = Regex(Regex.escape(PAGE) + "#([A-Za-z0-9._-]{4,$MAX})")
    /** The look in a message, a scanned link, or just the code. */
    fun find(text: String): Look? = (inText.find(text)?.groupValues?.get(1) ?: text.trim().takeIf { PAGE !in it && it.startsWith("1") && it.length <= MAX })?.let(::decode)
    fun inMessage(body: String): Look? = if (PAGE in body && Quote.split(body).first == null) inText.find(body)?.let { decode(it.groupValues[1]) } else null
    /** Anything they typed along with it. */
    fun extra(body: String): String = body.replace(inText, "").replace(TITLE, "").trim()

    /** A message as one line for the chat list and notifications, without the long link of a game or a look. */
    fun label(body: String, mine: Boolean = false): String =
        if (PAGE in body && body.startsWith(TITLE)) if (mine) TITLE else TITLE.replace("My", "An") else Games.label(body, mine)

    // ---------------- Trying one on ----------------

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("looks", Context.MODE_PRIVATE)

    /** Puts [l] on, keeping yours so you can go back. The app icon waits until you decide to keep it: changing it can close the app. */
    fun use(ctx: Context, l: Look) {
        if (previous(ctx) == null || !prefs(ctx).getBoolean("trying", false)) prefs(ctx).edit().putString("before", encode(of(Hub.settings.value, AppIcons.current(ctx)))).putBoolean("trying", true).apply()
        Hub.settings.update { l.on(it) }
    }
    fun keep(ctx: Context, l: Look) {
        prefs(ctx).edit().putBoolean("trying", false).apply()
        if (l.icon != AppIcons.current(ctx)) AppIcons.set(ctx, l.icon)
    }
    fun previous(ctx: Context): Look? = prefs(ctx).getString("before", null)?.let(::decode)
    fun goBack(ctx: Context) {
        val l = previous(ctx) ?: return
        Hub.settings.update { l.on(it) }
        prefs(ctx).edit().remove("before").putBoolean("trying", false).apply()
        if (l.icon != AppIcons.current(ctx)) AppIcons.set(ctx, l.icon)
    }
}
