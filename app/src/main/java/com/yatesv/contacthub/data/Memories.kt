package com.yatesv.contacthub.data

import java.util.Calendar
import java.util.TimeZone

/** One message in a chat's history, just what Wrapped and On this day need. [key] is the message's key, so tapping it can open the chat there. */
data class Line(val key: String, val date: Long, val mine: Boolean, val body: String, val photos: Int = 0)

/** Your year with one person. */
data class Wrapped(
    val year: Int, val total: Int, val mine: Int, val theirs: Int, val photos: Int,
    val emojis: List<Pair<String, Int>>, val myEmoji: String?, val theirEmoji: String?,
    val myWord: String?, val theirWord: String?,
    /** Messages per month, January first */
    val months: List<Int>,
    val busiestDay: Long, val busiestDayCount: Int,
    val streak: Int,
    /** Messages between midnight and 5 AM, and the one closest to morning */
    val lateNight: Int, val latest: Line?,
    /** Usual minutes to answer, or null with too few back-and-forths to say */
    val myReply: Int?, val theirReply: Int?,
    val first: Line,
    val calls: Int, val talkSeconds: Long, val longestCall: Long,
)

/** A past day worth another look. [exact] = really this date; otherwise the closest day within three. */
data class PastDay(val yearsAgo: Int, val exact: Boolean, val date: Long, val lines: List<Line>)

object Memories {
    const val ENOUGH = 20

    /** The same text can be in the phone's texts and in Orbit's own copy: keep one. Oldest first. */
    fun merge(phone: List<Line>, own: List<Line>): List<Line> {
        val dates = HashMap<String, MutableList<Long>>()
        phone.forEach { dates.getOrPut(it.body.trim()) { ArrayList(1) } += it.date }
        return (phone + own.filter { o -> dates[o.body.trim()]?.any { kotlin.math.abs(it - o.date) < 180_000 } != true }).sortedBy { it.date }
    }

    fun years(lines: List<Line>, tz: TimeZone = TimeZone.getDefault()): List<Int> {
        val c = Calendar.getInstance(tz)
        return lines.groupingBy { c.timeInMillis = it.date; c.get(Calendar.YEAR) }.eachCount().filter { it.value >= ENOUGH }.keys.sortedDescending()
    }

    fun wrapped(all: List<Line>, calls: List<CallEntry>, year: Int, tz: TimeZone = TimeZone.getDefault()): Wrapped? {
        val c = Calendar.getInstance(tz)
        fun yearOf(t: Long): Int { c.timeInMillis = t; return c.get(Calendar.YEAR) }
        // "Liked …" texts from iPhones aren't something anyone typed
        val lines = all.filter { yearOf(it.date) == year && Reactions.parse(it.body) == null }.sortedBy { it.date }
        if (lines.size < ENOUGH) return null
        fun day(t: Long) = Math.floorDiv(t + tz.getOffset(t), 86_400_000L)
        val months = IntArray(12); val days = HashMap<Long, Int>()
        var late = 0; var latest: Line? = null; var latestMin = -1
        for (l in lines) {
            c.timeInMillis = l.date
            months[c.get(Calendar.MONTH)]++
            days.merge(day(l.date), 1, Int::plus)
            val min = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
            if (min < 5 * 60) { late++; if (min > latestMin) { latestMin = min; latest = l } }
        }
        var best = 0; var run = 0; var prev = Long.MIN_VALUE
        days.keys.sorted().forEach { d -> run = if (d == prev + 1) run + 1 else 1; best = maxOf(best, run); prev = d }
        val top = days.entries.sortedWith(compareByDescending<Map.Entry<Long, Int>> { it.value }.thenBy { it.key }).first()
        val (mine, theirs) = lines.partition { it.mine }
        val myEmoji = count(mine.flatMap { Emoji.find(it.body) }); val theirEmoji = count(theirs.flatMap { Emoji.find(it.body) })
        val both = (myEmoji + theirEmoji).groupBy({ it.first }, { it.second }).map { it.key to it.value.sum() }.sortedByDescending { it.second }
        val year0 = calls.filter { yearOf(it.date) == year && it.duration > 0 }
        return Wrapped(year, lines.size, mine.size, theirs.size, lines.sumOf { it.photos }, both.take(5), myEmoji.firstOrNull()?.first, theirEmoji.firstOrNull()?.first,
            word(mine), word(theirs), months.toList(), top.key * 86_400_000L, top.value, best, late, latest, reply(lines, true), reply(lines, false), lines.first(),
            year0.size, year0.sumOf { it.duration }, year0.maxOfOrNull { it.duration } ?: 0)
    }

    private fun <T> count(items: List<T>) = items.groupingBy { it }.eachCount().toList().sortedByDescending { it.second }

    /** Middle answer time in minutes when [mine] answers. Gaps over 12 hours are a new conversation, not a slow answer. */
    private fun reply(lines: List<Line>, mine: Boolean): Int? {
        val waits = lines.zipWithNext().filter { (a, b) -> a.mine != b.mine && b.mine == mine && b.date - a.date < 12 * 3_600_000L }.map { (a, b) -> b.date - a.date }.sorted()
        return if (waits.size < 5) null else (waits[waits.size / 2] / 60_000L).toInt()
    }

    private val dull = ("that this with have what your just like from they them then than when were will would could should about there their here been being because really going gonna wanna want know think yeah okay good some much more also only even still back time tell said make made need dont don't cant can't didnt didn't doesn't doesnt im i'm its it's that's thats youre you're well sure over into very come came right where which while does doing done them these those after before again never always something anything nothing though maybe https http")
        .split(' ').toHashSet()

    /** The word they use most that isn't an everyday one. Needs a few uses to count. */
    private fun word(lines: List<Line>): String? = lines.asSequence().filter { "http" !in it.body }
        .flatMap { Regex("[\\p{L}'’]{4,}").findAll(it.body.lowercase()).map { m -> m.value.replace('’', '\'').trim('\'') } }
        .filter { it.length >= 4 && it !in dull }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.takeIf { it.value >= 5 }?.key

    /** This date in past years, or the closest day within three when nothing happened on the day itself. Newest year first. */
    fun onThisDay(lines: List<Line>, now: Long = System.currentTimeMillis(), tz: TimeZone = TimeZone.getDefault()): List<PastDay> {
        if (lines.isEmpty()) return emptyList()
        fun day(t: Long) = Math.floorDiv(t + tz.getOffset(t), 86_400_000L)
        val byDay = lines.filter { Reactions.parse(it.body) == null }.groupBy { day(it.date) }
        val firstYear = Calendar.getInstance(tz).apply { timeInMillis = lines.minOf { it.date } }.get(Calendar.YEAR)
        val today = Calendar.getInstance(tz).apply { timeInMillis = now }
        val out = ArrayList<PastDay>()
        var ago = 1
        while (today.get(Calendar.YEAR) - ago >= firstYear - 1) {
            val then = (today.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 12); add(Calendar.YEAR, -ago) }
            val d = day(then.timeInMillis)
            val hit = listOf(0L, -1L, 1L, -2L, 2L, -3L, 3L).firstOrNull { byDay[d + it] != null }
            if (hit != null) byDay[d + hit]!!.let { l -> out += PastDay(ago, hit == 0L, l.first().date, l.sortedBy { it.date }) }
            ago++
        }
        return if (out.any { it.exact }) out.filter { it.exact } else out
    }
}

/** Finds whole emoji (skin tones, flags and joined ones like 👨‍👩‍👧 stay in one piece). */
object Emoji {
    private fun base(cp: Int) = cp in 0x1F300..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x1F1E6..0x1F1FF || cp in 0x2B50..0x2B55 || cp == 0x203C || cp == 0x2049 || cp == 0x1F004
    private fun tone(cp: Int) = cp in 0x1F3FB..0x1F3FF

    fun find(text: String): List<String> {
        val cps = text.codePoints().toArray(); val out = ArrayList<String>()
        var i = 0
        while (i < cps.size) {
            if (!base(cps[i]) || tone(cps[i])) { i++; continue }
            val start = i
            val flag = cps[i] in 0x1F1E6..0x1F1FF
            i++
            if (flag) { if (i < cps.size && cps[i] in 0x1F1E6..0x1F1FF) i++ else continue }
            else while (i < cps.size && (cps[i] == 0xFE0F || tone(cps[i]) || (cps[i] == 0x200D && i + 1 < cps.size))) i += if (cps[i] == 0x200D) 2 else 1
            out += String(cps, start, i - start).let { if (it == "❤") "❤️" else it }
        }
        return out
    }
}
