package com.yatesv.contacthub.data

import java.util.Calendar
import java.util.TimeZone

/** Finds a plan in a text ("Friday at 7", "tomorrow 6:30", "12/28 at noon") so it can go in the calendar. */
object Plans {
    /** [allDay] = a day was named but no time. [start], [end] = where it is in the text. */
    data class Plan(val at: Long, val allDay: Boolean, val start: Int, val end: Int)

    private val dayNames = listOf("sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday")
    private val monthNames = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")
    // "sat", "sun", "mar" and "may" are also everyday words, so those only count written out (or followed by a number for months)
    private val day = Regex("(?i)\\b(?:(next|this) )?(sunday|monday|mon|tuesday|tues|tue|wednesday|wed|thursday|thurs|thur|friday|fri|saturday)\\b")
    private val soon = Regex("(?i)\\b(today|tonight|tonite|tomorrow|tmrw|tmr|tomorow)\\b(?: (morning|afternoon|evening|night))?")
    private val numeric = Regex("(?<![\\d/.$-])(1[0-2]|0?[1-9])/(3[01]|[12]\\d|0?[1-9])(?:/(\\d{4}|\\d{2}))?(?![\\d/])")
    private val named = Regex("(?i)\\b(jan|feb|mar|apr|may|jun|jul|aug|sept?|oct|nov|dec)(?:uary|ruary|ch|il|e|y|ust|tember|ober|ember)?\\.? (3[01]|[12]\\d|[1-9])(?:st|nd|rd|th)?\\b(?! ?(?:am|pm|:|%))")
    private val clock = Regex("(?i)(?<![\\d:/$.-])(?:(?:at|around|by|@) ?)?(1[0-2]|0?[1-9])(?::([0-5]\\d))? ?(a\\.?m\\b|p\\.?m\\b)|(?i)(?<![\\d:/$.-])(?:(?:at|around|by) |@ ?)?(1[0-2]|[1-9]):([0-5]\\d)(?![\\d:])|(?i)\\b(?:(?:at|around|by) |@ ?)(1[0-2]|[1-9])(?! ?(?:\\d|:|/|%|\\.\\d|min|hour|hr|day|week|month|year|people|of|bucks|dollars|miles))\\b|(?i)\\b(?:at )?(noon|midnight)\\b")
    private val evening = Regex("(?i)\\b(tonight|tonite|dinner|supper|night|evening|party|movie|drinks|club|concert)\\b")
    private val morning = Regex("(?i)\\b(morning|breakfast|sunrise|am)\\b")

    /** The first plan in [text] that's still ahead. [sent] = when it was written ("tomorrow" counts from there). */
    fun find(text: String, sent: Long, now: Long = System.currentTimeMillis(), tz: TimeZone = TimeZone.getDefault()): Plan? {
        if (text.length > 1000 || Otp.find(text) != null) return null
        val c = Calendar.getInstance(tz).apply { timeInMillis = sent }
        val d = soon.find(text) ?: day.find(text) ?: numeric.find(text) ?: named.find(text)
        val t = clock.findAll(text).firstOrNull { d == null || it.range.first > d.range.last || it.range.last < d.range.first }
        if (d == null && t == null) return null
        // "1/2 cup" isn't January 2nd: without a time, a number like that needs "on", "the"… in front of it, or a year
        if (d != null && t == null && numeric.matches(d.value) && d.groupValues[3].isEmpty() && !Regex("(?i)\\b(on|the|by|til|till|until|for|this|before|after)\\s$").containsMatchIn(text.substring(0, d.range.first))) return null
        if (d != null) when {
            soon.matches(d.value) -> if (d.groupValues[1].lowercase().startsWith("tm") || d.groupValues[1].lowercase().startsWith("tom")) c.add(Calendar.DAY_OF_YEAR, 1)
            day.matches(d.value) -> {
                val want = dayNames.indexOfFirst { it.startsWith(d.groupValues[2].lowercase().take(3)) } + 1
                var ahead = (want - c.get(Calendar.DAY_OF_WEEK) + 7) % 7
                // "Friday" said on a Friday, or "next Friday" within this week, means the one after
                if (ahead == 0 && !d.groupValues[1].equals("this", true)) ahead = 7
                if (d.groupValues[1].equals("next", true) && ahead < 7 && c.get(Calendar.DAY_OF_WEEK) + ahead <= 7) ahead += 7
                c.add(Calendar.DAY_OF_YEAR, ahead)
            }
            else -> {
                val month = d.groupValues[1].toIntOrNull()?.minus(1) ?: monthNames.indexOfFirst { it.startsWith(d.groupValues[1].lowercase().take(3)) }
                val dom = d.groupValues[2].toInt()
                val y = d.groupValues.getOrNull(3)?.toIntOrNull()?.let { if (it < 100) 2000 + it else it }
                val today = c.clone() as Calendar
                c.set(Calendar.DAY_OF_MONTH, 1); c.set(Calendar.MONTH, month); if (y != null) c.set(Calendar.YEAR, y)
                if (dom > c.getActualMaximum(Calendar.DAY_OF_MONTH)) return null
                c.set(Calendar.DAY_OF_MONTH, dom)
                // "1/3" written in December is next year's, but only when that's soon: "2/1" in November might just be a score
                if (y == null && c.before(today) && c.get(Calendar.DAY_OF_YEAR) != today.get(Calendar.DAY_OF_YEAR)) c.add(Calendar.YEAR, 1)
                if (c.timeInMillis - sent > 200L * 86_400_000) return null
            }
        }
        val part = d?.takeIf { soon.matches(it.value) }?.groupValues?.get(2)?.lowercase().orEmpty()
        val from = minOf(d?.range?.first ?: Int.MAX_VALUE, t?.range?.first ?: Int.MAX_VALUE); val to = maxOf(d?.range?.last ?: 0, t?.range?.last ?: 0) + 1
        if (t == null) {
            if (d!!.value.lowercase().startsWith("today")) return null   // "today" alone isn't a plan
            val hour = when { d.value.lowercase().startsWith("tonight") || part == "night" || part == "evening" -> 19; part == "morning" -> 9; part == "afternoon" -> 14; else -> -1 }
            c.set(Calendar.HOUR_OF_DAY, if (hour < 0) 12 else hour); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
            return Plan(c.timeInMillis, hour < 0, from, to).takeIf { it.at > now || (hour < 0 && it.at > now - 12 * 3_600_000L) }
        }
        val g = t.groupValues
        val word = g[7].lowercase()
        val h = (g[1] + g[4] + g[6]).toIntOrNull() ?: 12; val m = (g[2] + g[5]).toIntOrNull() ?: 0
        val half = g[3].lowercase().firstOrNull()
        c.set(Calendar.HOUR_OF_DAY, when {
            word == "noon" -> 12
            word == "midnight" -> 24
            half == 'a' -> h % 12
            half == 'p' -> h % 12 + 12
            h == 12 -> 12
            // No am/pm: 1-7 is afternoon or evening; 8-11 is morning unless it's about the evening
            morning.containsMatchIn(text) -> h
            h <= 7 || evening.containsMatchIn(text) -> h + 12
            else -> h
        })
        c.set(Calendar.MINUTE, m); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        // "at 7" with no day, and 7 has gone by: nothing to add
        return Plan(c.timeInMillis, false, from, to).takeIf { it.at > now }
    }
}

/** Reasons a text from someone you don't know looks like a scam. Shown as a warning; nothing is moved or deleted. */
object ScamCheck {
    private val shorteners = setOf("bit.ly", "tinyurl.com", "t.co", "goo.gl", "is.gd", "cutt.ly", "rb.gy", "shorturl.at", "ow.ly", "tiny.cc", "t.ly", "qrco.de")
    private val oddEndings = setOf("top", "xyz", "icu", "vip", "cfd", "sbs", "click", "cyou", "buzz", "shop", "live", "win", "bond", "lol", "monster", "cc", "ru", "cn")
    private val brands = mapOf("usps" to "usps.com", "fedex" to "fedex.com", "ups" to "ups.com", "amazon" to "amazon.com", "paypal" to "paypal.com", "netflix" to "netflix.com", "apple" to "apple.com",
        "chase" to "chase.com", "wellsfargo" to "wellsfargo.com", "venmo" to "venmo.com", "cashapp" to "cash.app", "irs" to "irs.gov", "ezpass" to "e-zpassny.com", "dmv" to "")
    private val pressure = Regex("(?i)(urgent|immediately|final notice|act now|within (12|24|48) hours|(account|card|package|service).{0,25}(suspend|lock|limit|on hold|restrict|deactivat)|avoid (late fees?|penalt|suspension|legal)|last (warning|chance))")
    private val money = Regex("(?i)(unpaid|outstanding|overdue) (toll|balance|invoice|fee)|toll (violation|balance|fee|charge)|gift ?cards?|you('ve| have)? (won|been selected)|claim your|refund (is|of|has)|wire transfer|crypto|bitcoin|usdt|investment opportunit|guaranteed (return|profit)|(remote|part.?time|online) (job|position|work).{0,60}(\\$|per day|daily|a day|usd)|earn \\$?\\d{2,}")
    private val stranger = Regex("(?i)^(hi|hello|hey)[,!.]? (is this|are you) [A-Z][a-z]+\\??|got your number from|sorry,? wrong number.{0,60}(friend|nice|fate|chat)|(whats ?app|telegram).{0,30}(me|contact|add|number)")
    private val asks = Regex("(?i)(verify|confirm|update|provide) (your )?(identity|account|info|information|payment|billing|address|details|password|ssn|social security)|(send|give|tell|read) (me|us) (the|your|that) (code|pin|password)")

    /** Plain-English reasons, or an empty list when nothing stands out. One weak sign isn't enough. */
    fun reasons(text: String, from: String): List<String> {
        val out = ArrayList<Pair<String, Int>>()
        Links.find(text).filter { it.kind == Links.Kind.URL }.take(5).forEach { l ->
            val host = l.target.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':').lowercase().removePrefix("www.")
            val site = host.split('.').takeLast(2).joinToString(".")
            val brand = brands.entries.firstOrNull { (b, real) -> host.split('.', '-').any { it == b || (b.length > 4 && b in it) } && site != real && !(real.isNotEmpty() && host.endsWith(".$real")) && !host.endsWith(".gov") }
            when {
                brand != null -> out += "The link says \"${brand.key}\" but goes to $host" to 3
                Regex("\\d+\\.\\d+\\.\\d+\\.\\d+").matches(host) || "xn--" in host -> out += "The link hides which site it goes to" to 3
                host in shorteners -> out += "The link is shortened, so you can't see where it goes" to 1
                host.substringAfterLast('.') in oddEndings -> out += "The link goes to an unusual site ($host)" to 1
                else -> out += "" to 0
            }
        }
        val link = out.isNotEmpty()
        if (asks.containsMatchIn(text)) out += "It asks for personal or account details" to 2
        if (money.containsMatchIn(text)) out += "It's about money, prizes or a job you didn't ask for" to 2
        if (pressure.containsMatchIn(text)) out += "It's rushing you" to if (link) 2 else 1
        if (stranger.containsMatchIn(text)) out += "It reads like a stranger starting a \"wrong number\" chat" to 2
        if ('@' in from) out += "It came from an email address, not a phone" to 1
        else if (from.startsWith("+") && !from.startsWith("+1")) out += "The number is from another country" to 1
        return if (out.sumOf { it.second } >= 2) out.sortedByDescending { it.second }.map { it.first }.filter { it.isNotEmpty() }.distinct().take(3) else emptyList()
    }
}
