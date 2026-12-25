package com.yatesv.contacthub

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.provider.CallLog
import com.yatesv.contacthub.data.CallEntry
import com.yatesv.contacthub.data.Plans
import com.yatesv.contacthub.data.Reminder
import com.yatesv.contacthub.data.ScamCheck
import com.yatesv.contacthub.engine.Reminders
import com.yatesv.contacthub.engine.SendQueue
import com.yatesv.contacthub.phone.FlipToSilence
import com.yatesv.contacthub.phone.UnknownCaller
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

/** Plans, scam signs, undo send, reminders and quiet calls. */
class ExtrasLogicTest {
    private val zone = ZoneId.of("America/Chicago"); private val tz = TimeZone.getTimeZone(zone)
    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    /** Friday, December 25, 2026, 11 AM */
    private val now = at("2026-12-25T11:00")
    private fun plan(t: String, sent: Long = now): String? = Plans.find(t, sent, now, tz)?.let { LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it.at), zone).toString() + if (it.allDay) " all day" else "" }

    @Test fun plansPeopleMake() {
        assertEquals("2027-01-01T19:00", plan("Friday at 7?"))
        assertEquals("2026-12-26T18:30", plan("tomorrow 6:30 at mine"))
        assertEquals("2026-12-25T20:00", plan("dinner tonight at 8"))
        assertEquals("2026-12-25T19:00", plan("you coming tonight"))
        assertEquals("2026-12-28T15:00", plan("Monday 3pm works"))
        assertEquals("2026-12-28T12:00 all day", plan("let's do monday"))
        assertEquals("2026-12-28T12:00", plan("12/28 at noon"))
        assertEquals("2027-01-05T09:00", plan("jan 5th at 9"))
        assertEquals("2027-01-03T12:00 all day", plan("the 1/3 game"))
        assertEquals("2026-12-25T17:00", plan("meet me at 5"))
        assertEquals("2026-12-26T09:00", plan("tomorrow morning"))
        assertEquals("2026-12-26T10:00", plan("breakfast tomorrow at 10"))
        assertEquals("2027-01-01T19:30", plan("7:30 on friday"))
        assertEquals("2026-12-30T18:00", plan("next wednesday 6pm"))
        assertEquals("said two days ago", "2026-12-26T19:00", plan("saturday at 7", at("2026-12-23T10:00")))
    }

    @Test fun notPlans() {
        listOf("lol ok", "I got 3 of them", "see you at 3 miles", "that was 7 years ago", "it cost $5", "score was 24/7", "call 337-555-0101", "Your code is 482913 at 5pm", "1/2 cup of sugar", "at 5 bucks each",
            "I'm at 50%", "it may be the lucky number", "3/4 of the way", "I sat down", "the sun is out", "look at 2 of these", "today was good", "be there in 20").forEach { assertNull(it, plan(it)) }
        assertNull("already happened", plan("tomorrow at 7", at("2026-12-20T10:00")))
        assertNull("time went by", plan("meet at 9am"))
    }

    @Test fun scamsAreCaught() {
        listOf("USPS: Your package is on hold due to an incomplete address. Update here: https://usps-redelivery.top/x" to "+13375550199",
            "Final notice: You have an unpaid toll balance of \$6.99. Pay now to avoid late fees https://ezpass.com-toll.xyz/pay" to "+639171234567",
            "Hi, I'm Emma from HR. We have a remote job for you, earn \$300 per day. Add me on WhatsApp" to "+13375550199",
            "Your Chase account has been locked. Verify your identity: http://bit.ly/3xyz" to "88811",
            "Hey, is this Linda? I got your number from my assistant" to "+447911123456",
            "Your Apple ID will be suspended within 24 hours. Confirm your account http://192.168.4.7/apple" to "x@icloud-mail.ru").forEach { (t, from) -> assertTrue(t, ScamCheck.reasons(t, from).isNotEmpty()) }
        assertTrue(ScamCheck.reasons("Your package https://usps-redelivery.top/x", "+1").first().contains("usps"))
    }

    @Test fun normalTextsFromNewPeopleAreFine() {
        listOf("hey it's jake new phone who dis", "Hi, this is Dr. Lee's office confirming your appointment Monday at 3pm. Reply C to confirm", "Your order has shipped! Track it: https://www.usps.com/track?x=1",
            "yo check this https://youtu.be/abc", "is the truck still for sale?", "Your verification code is 482913", "This is Beauregard Water District, your bill of \$42 is due Friday", "Amazon: Your package was delivered. https://www.amazon.com/progress",
            "are you still selling the 4 wheeler", "FedEx: arriving today by 8pm https://fedex.com/x", "https://bit.ly/3abc here's the menu", "ups me the address").forEach { assertEquals(it, emptyList<String>(), ScamCheck.reasons(it, "+13375550199")) }
    }

    private fun item(id: Long, key: String, state: String = "waiting", nb: Long = 0) = SendQueue.Item(id, key, "m$id", 0, state, notBefore = nb)
    @Test fun undoHoldsOnlyItsOwnChat() {
        assertEquals(2L, SendQueue.next(listOf(item(1, "a", nb = 5000), item(2, "b")), 1000).first!!.id)
        assertEquals("a later text in that chat waits its turn", null to 4000L, SendQueue.next(listOf(item(1, "a", nb = 5000), item(2, "a")), 1000))
        assertEquals(1L, SendQueue.next(listOf(item(1, "a", nb = 5000), item(2, "a")), 5000).first!!.id)
        assertEquals("a failed text still holds its chat", 3L, SendQueue.next(listOf(item(1, "a", "failed"), item(2, "a"), item(3, "b")), 0).first!!.id)
        assertNull(SendQueue.next(emptyList(), 0).first)
    }

    private fun call(n: String, type: Int, ago: Long, sec: Long = 0) = CallEntry(1, n, now - ago, sec, type, null)
    @Test fun whoGetsSilenced() {
        val m = 60_000L; val none = { _: String -> false }
        fun quiet(contact: Boolean = false, texted: Boolean = false, calls: List<CallEntry> = emptyList(), sos: (String) -> Boolean = none, n: String = "3375550199") = UnknownCaller.silence(n, contact, texted, calls, sos, now)
        assertTrue(quiet()); assertTrue("hidden number", quiet(n = ""))
        assertFalse(quiet(contact = true)); assertFalse(quiet(texted = true))
        assertFalse("you called them", quiet(calls = listOf(call("+1 337-555-0199", CallLog.Calls.OUTGOING_TYPE, 900 * m))))
        assertFalse("you talked", quiet(calls = listOf(call("3375550199", CallLog.Calls.INCOMING_TYPE, 9000 * m, 50))))
        assertFalse("second try in 15 minutes", quiet(calls = listOf(call("3375550199", CallLog.Calls.MISSED_TYPE, 5 * m))))
        assertTrue(quiet(calls = listOf(call("3375550199", CallLog.Calls.MISSED_TYPE, 50 * m))))
        val sos = listOf(call("911", CallLog.Calls.OUTGOING_TYPE, 60 * m))
        assertFalse("911 calling back", quiet(calls = sos, sos = { it == "911" })); assertFalse(quiet(calls = sos, sos = { it == "911" }, n = ""))
    }

    @Test fun flipping() {
        fun run(vararg z: Pair<Long, Float>) = FlipToSilence.Detector().let { d -> z.any { (t, v) -> d.feed(v, t) } }
        assertTrue(run(0L to 9.8f, 200L to 0f, 400L to -9.5f, 750L to -9.7f))
        assertFalse("already face down when it rang", run(0L to -9.8f, 500L to -9.8f, 2000L to -9.8f))
        assertFalse("only a bump", run(0L to 9.8f, 100L to -9f, 200L to -2f, 300L to 9f))
        assertFalse("tilted, not flat", run(0L to 9.8f, 200L to -6f, 900L to -6f))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = HubApp::class)
class RemindersTest {
    private val ctx: Context get() = Hub.app
    @Test fun setFireAndCancel() = runBlocking {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val at = System.currentTimeMillis() + 3_600_000
        Reminders.add(ctx, Reminder(7, at, "3375550101", false, "bring the cooler", "s:1", 5)); Reminders.add(ctx, Reminder(8, at + 1000, "3375550101", true))
        val am = shadowOf(ctx.getSystemService(AlarmManager::class.java)); val nm = shadowOf(ctx.getSystemService(NotificationManager::class.java))
        assertTrue(am.scheduledAlarms.any { it.triggerAtMs == at })
        Reminders.fire(ctx, 7); assertNull("too early: stays set", nm.getNotification(7)); assertEquals(2, Hub.orbit.reminders().size)
        Hub.orbit.saveReminder(Reminder(7, System.currentTimeMillis() - 5, "3375550101", false, "bring the cooler", "s:1", 5))
        Reminders.fire(ctx, 7)
        assertEquals("bring the cooler", nm.getNotification(7).extras.getString("android.text")); assertEquals(listOf(8), Hub.orbit.reminders().map { it.id })
        Reminders.fire(ctx, 7) // already gone: nothing happens
        Reminders.cancel(ctx, 8); assertTrue(Hub.orbit.reminders().isEmpty())
        // Hidden previews stay hidden
        Hub.settings.update { it.copy(hidePreviews = true) }
        Hub.orbit.saveReminder(Reminder(9, 1, "3375550101", false, "secret")); Reminders.fire(ctx, 9)
        assertFalse(nm.getNotification(9).extras.toString().contains("secret")); Hub.settings.update { it.copy(hidePreviews = false) }
    }

    @Test fun undoTakesItBack() {
        val i = SendQueue.add(ctx, "3375550166", "oops", undoMs = 60_000)
        assertTrue(SendQueue.undo(i.id)); assertFalse("only once", SendQueue.undo(i.id)); assertTrue(SendQueue.items.value.none { it.id == i.id })
    }
}
