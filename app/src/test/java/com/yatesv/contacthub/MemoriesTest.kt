package com.yatesv.contacthub

import com.yatesv.contacthub.data.Birthdays
import com.yatesv.contacthub.data.CallEntry
import com.yatesv.contacthub.data.Emoji
import com.yatesv.contacthub.data.Line
import com.yatesv.contacthub.data.Memories
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

/** Wrapped, On this day and birthday countdowns (no phone needed). */
class MemoriesTest {
    private val tz = TimeZone.getTimeZone("America/Chicago")
    private fun at(s: String) = LocalDateTime.parse(s).atZone(ZoneId.of("America/Chicago")).toInstant().toEpochMilli()
    private var n = 0
    private fun line(t: String, mine: Boolean, body: String, photos: Int = 0) = Line("s:${n++}", at(t), mine, body, photos)

    @Test fun emoji() {
        assertEquals(listOf("😂", "😂", "❤️"), Emoji.find("lol 😂😂 ❤️ ok"))
        assertEquals(listOf("❤️"), Emoji.find("❤"))
        assertEquals(listOf("👍🏽", "👨‍👩‍👧", "🇺🇸"), Emoji.find("👍🏽 👨‍👩‍👧 🇺🇸"))
        assertEquals(emptyList<String>(), Emoji.find("call me at 5:30 #1 *now*"))
        assertEquals("cut off mid-emoji doesn't crash", 1, Emoji.find("👨\u200D").size)
    }

    @Test fun sameTextCountsOnce() {
        val phone = listOf(line("2026-03-01T10:00", true, "hey"))
        val own = listOf(line("2026-03-01T10:01", true, "hey "), line("2026-03-01T12:00", true, "hey"), line("2026-03-01T09:00", false, "rcs only"))
        assertEquals(listOf("rcs only", "hey", "hey"), Memories.merge(phone, own).map { it.body })
    }

    @Test fun aYearWrapped() {
        val lines = ArrayList<Line>()
        lines += line("2026-01-02T08:00", false, "happy new year 🎉")
        // Three days in a row in June; they always answer after 2 minutes, you after 10
        for (d in 10..12) for (h in 12..16) {
            lines += line("2026-06-${d}T$h:00", false, "crawfish tonight? 😂")
            lines += line("2026-06-${d}T$h:10", true, "bet 🔥")
            lines += line("2026-06-${d}T$h:12", false, "Liked “bet 🔥”")
            lines += line("2026-06-${d}T$h:12", false, "ok 😂", photos = if (h == 12) 1 else 0)
        }
        lines += line("2026-07-04T03:41", true, "still up")
        lines += line("2026-07-05T00:20", false, "night")
        lines += line("2025-12-31T23:59", true, "last year")
        val calls = listOf(CallEntry(1, "x", at("2026-05-01T10:00"), 600, 1, null), CallEntry(2, "x", at("2026-05-02T10:00"), 0, 3, null), CallEntry(3, "x", at("2025-05-02T10:00"), 900, 1, null))
        val w = Memories.wrapped(lines.shuffled(java.util.Random(1)), calls, 2026, tz)!!
        assertEquals("reaction texts and other years don't count", 48, w.total); assertEquals(16, w.mine); assertEquals(32, w.theirs); assertEquals(3, w.photos)
        assertEquals("😂" to 30, w.emojis.first()); assertEquals("🔥", w.myEmoji); assertEquals("😂", w.theirEmoji)
        assertEquals("crawfish", w.theirWord); assertNull(w.myWord)
        assertEquals(45, w.months[5]); assertEquals(3, w.streak); assertEquals(15, w.busiestDayCount)
        assertEquals(java.time.LocalDate.of(2026, 6, 10).toEpochDay() * 86_400_000L, w.busiestDay)
        assertEquals(2, w.lateNight); assertEquals("still up", w.latest!!.body)
        assertEquals(10, w.myReply); assertEquals(2, w.theirReply)
        assertEquals("happy new year 🎉", w.first.body)
        assertEquals("only answered calls", 1, w.calls); assertEquals(600, w.talkSeconds)
        assertNull("too few texts", Memories.wrapped(lines, calls, 2025, tz)); assertEquals(listOf(2026), Memories.years(lines, tz))
    }

    @Test fun onThisDay() {
        val now = at("2026-12-25T11:00")
        val exact = listOf(line("2024-12-25T09:00", true, "merry christmas"), line("2024-12-25T08:00", false, "hey"), line("2025-12-23T09:00", true, "two days off"), line("2026-12-25T08:00", true, "today"))
        val a = Memories.onThisDay(exact, now, tz)
        assertEquals("when a year has the real day, near misses are left out", listOf(2), a.map { it.yearsAgo })
        assertEquals(listOf("hey", "merry christmas"), a[0].lines.map { it.body })
        val b = Memories.onThisDay(listOf(line("2025-12-23T09:00", true, "close"), line("2024-12-20T09:00", true, "too far")), now, tz)
        assertEquals(listOf("close"), b.flatMap { it.lines }.map { it.body }); assertTrue(!b[0].exact)
        // Jan 1: "close" can be at the end of the year before
        assertEquals(1, Memories.onThisDay(listOf(line("2024-12-31T22:00", true, "nye")), at("2026-01-01T10:00"), tz).size)
        assertTrue(Memories.onThisDay(emptyList(), now, tz).isEmpty())
    }

    @Test fun birthdayCountdown() {
        val now = at("2026-12-25T23:30")
        assertEquals(0, Birthdays.daysUntil("1999-12-25", now, tz)); assertEquals(1, Birthdays.daysUntil("--12-26", now, tz)); assertEquals(8, Birthdays.daysUntil("01-02", now, tz))
        assertEquals("Feb 29 shows on Feb 28", 65, Birthdays.daysUntil("2004-02-29", now, tz)); assertNull(Birthdays.daysUntil("soon", now, tz))
    }
}
