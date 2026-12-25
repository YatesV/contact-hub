package com.yatesv.contacthub

import android.app.AlarmManager
import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.fragment.app.FragmentActivity
import com.yatesv.contacthub.data.Drafts
import com.yatesv.contacthub.data.PinHash
import com.yatesv.contacthub.data.PinTries
import com.yatesv.contacthub.data.Scheduled
import com.yatesv.contacthub.data.Settings
import com.yatesv.contacthub.engine.Backup
import com.yatesv.contacthub.engine.BackupLock
import com.yatesv.contacthub.engine.ScheduleAlarm
import com.yatesv.contacthub.engine.ScheduleWorker
import com.yatesv.contacthub.engine.SendQueue
import com.yatesv.contacthub.ui.HubTheme
import com.yatesv.contacthub.ui.LockScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.time.Duration

/** Drafts, the PIN lock, locked backups and on-time scheduled texts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = HubApp::class, qualifiers = "w360dp-h780dp-xxhdpi")
class SafetyTest {
    private val ctx: Context get() = Hub.app
    private fun oldHash(pin: String) = MessageDigest.getInstance("SHA-256").digest(("contacthub:$pin").toByteArray()).joinToString("") { "%02x".format(it) }

    @Before fun clean() {
        runCatching { androidx.work.WorkManager.initialize(ctx, androidx.work.Configuration.Builder().build()) }
        Drafts.all(ctx).keys.toList().forEach { Drafts.set(ctx, it, "") }
        PinTries.reset(ctx)
        ctx.getSharedPreferences("backuplock", 0).edit().clear().commit()
        Hub.settings.update { Settings(onboarded = true) }
        Backup.dir(ctx).listFiles()?.forEach { it.delete() }
    }

    @Test fun draftsAreKept() {
        assertTrue(Drafts.set(ctx, "a", "half a tho"))
        assertFalse("same text again changes nothing", Drafts.set(ctx, "a", "half a tho"))
        assertEquals("half a tho", Drafts.get(ctx, "a"))
        assertTrue("written to the phone, not just memory", ctx.getSharedPreferences("drafts", 0).getString("all", "")!!.contains("half a tho"))
        assertTrue(Drafts.set(ctx, "a", "  "))
        assertEquals("", Drafts.get(ctx, "a"))
        repeat(230) { Drafts.set(ctx, "k$it", "x") }
        assertEquals(200, Drafts.all(ctx).size); assertEquals("newest stay", "x", Drafts.get(ctx, "k229"))
    }

    @Test fun pinHashes() {
        val a = PinHash.make("4821", 1000)
        assertNotEquals("salted", a, PinHash.make("4821", 1000))
        assertTrue(PinHash.matches("4821", a)); assertFalse(PinHash.matches("4822", a)); assertFalse(PinHash.matches("", a))
        assertEquals(4, PinHash.digits(a)); assertFalse(PinHash.isOld(a))
        assertTrue("PINs from older builds still work", PinHash.matches("1234", oldHash("1234")))
        assertTrue(PinHash.isOld(oldHash("1234"))); assertEquals(0, PinHash.digits(oldHash("1234")))
        assertFalse(PinHash.matches("1234", "")); assertFalse(PinHash.matches("1234", "v2:garbage"))
    }

    @Test fun wrongPinsHaveToWait() {
        val pin = PinHash.make("4821", 1000)
        repeat(5) { assertEquals(PinTries.Result.WRONG, PinTries.check(ctx, "0000", pin)) }
        assertEquals("even the right one waits", PinTries.Result.WAIT, PinTries.check(ctx, "4821", pin))
        assertTrue(PinTries.remaining(ctx) in 1..30_000)
        assertEquals("a try during the wait isn't counted", 5, PinTries.wrong(ctx))
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(31))
        assertEquals(0, PinTries.remaining(ctx))
        assertEquals(PinTries.Result.WRONG, PinTries.check(ctx, "1111", pin))
        assertTrue("longer each time", PinTries.remaining(ctx) > 30_000)
        // Restarting the phone: uptime starts over, the whole wait does too
        android.provider.Settings.Global.putInt(ctx.contentResolver, android.provider.Settings.Global.BOOT_COUNT, 99)
        assertEquals(60_000 - 5_000L, PinTries.remaining(ctx, now = 5_000))
        assertEquals(0, PinTries.remaining(ctx, now = 60_000))
        PinTries.reset(ctx); assertEquals(PinTries.Result.OK, PinTries.check(ctx, "4821", pin))
        assertEquals("waits only grow", (0..12).map { PinTries.waitAfter(it) }, (0..12).map { PinTries.waitAfter(it) }.sorted())
    }

    @Test fun backupsLockAndOpen() {
        val key = BackupLock.makeKey("correct horse", rounds = 1000)
        val text = """{"app":"contact-hub","x":"secret words ❤️"}""".repeat(50)
        val f = BackupLock.lock(text, key)
        assertTrue(BackupLock.isLocked(f)); assertFalse(BackupLock.isLocked(text.toByteArray())); assertFalse(BackupLock.isLocked(ByteArray(3)))
        assertFalse("nothing readable in the file", String(f, Charsets.ISO_8859_1).contains("contact-hub"))
        assertEquals(text, BackupLock.open(f, "correct horse", null))
        assertEquals("this phone's saved key opens it", text, BackupLock.open(f, null, key))
        fun <T : Throwable> throws(type: Class<T>, block: () -> Unit) = try { block(); fail("expected ${type.simpleName}") } catch (e: Throwable) { assertEquals(type, e.javaClass) }
        throws(BackupLock.WrongPassword::class.java) { BackupLock.open(f, "wrong horse", null) }
        throws(BackupLock.NeedsPassword::class.java) { BackupLock.open(f, null, null) }
        throws(BackupLock.NeedsPassword::class.java) { BackupLock.open(f, null, BackupLock.makeKey("correct horse", rounds = 1000)) }
        throws(BackupLock.Damaged::class.java) { BackupLock.open(f.copyOf(30), null, key) }
        throws(BackupLock.Damaged::class.java) { BackupLock.open(f.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }, null, key) }
        throws(BackupLock.Damaged::class.java) { BackupLock.open(f.copyOf().also { it[8] = 0x7f }, "correct horse", null) }
    }

    @Test fun dailyBackupLocksThenDeletesOldOnes() = runBlocking {
        val dir = Backup.dir(ctx)
        File(dir, "contacthub-2026-12-20.json").writeText("{}"); File(dir, "contacthub-2026-12-21.json").writeText("{}")
        val mine = File(dir, "my own notes.json").apply { writeText("keep") }
        val plain = Backup.writeDaily(ctx)
        assertFalse(plain.locked); assertEquals("nothing deleted without a locked backup", 3, dir.listFiles()!!.count { it.name.startsWith("contacthub-") })
        BackupLock.setPassword(ctx, "correct horse")
        assertFalse("the password isn't stored", ctx.getSharedPreferences("backuplock", 0).all.values.any { it.toString().contains("correct horse") })
        val b = Backup.writeDaily(ctx)
        assertTrue(b.locked); assertEquals(3, b.removed)
        assertEquals(setOf(b.file.name, mine.name), dir.listFiles()!!.map { it.name }.toSet())
        assertTrue(BackupLock.open(b.file.readBytes(), "correct horse", null).contains("\"app\":\"contact-hub\""))
    }

    @Test fun restoreAsksForThePassword() = runBlocking {
        Hub.db.dao().addFolder(com.yatesv.contacthub.data.Folder(name = "Family"))
        BackupLock.setPassword(ctx, "correct horse")
        val f = Backup.writeDaily(ctx).file
        Hub.db.dao().allFolders().forEach { Hub.db.dao().deleteFolder(it.id) }
        ctx.getSharedPreferences("backuplock", 0).edit().clear().commit()      // a new phone
        val uri = Uri.fromFile(f)
        try { Backup.restore(ctx, uri); fail("should ask") } catch (_: BackupLock.NeedsPassword) {}
        try { Backup.restore(ctx, uri, "nope nope"); fail("should refuse") } catch (_: BackupLock.WrongPassword) {}
        assertTrue(Backup.restore(ctx, uri, "correct horse").startsWith("Restored"))
        assertEquals(listOf("Family"), Hub.db.dao().allFolders().map { it.name })
        // Files from older builds aren't locked and still work
        val old = File(ctx.cacheDir, "old.json").apply { writeText("""{"app":"contact-hub","folders":[{"id":77,"name":"Old"}]}""") }
        assertTrue(Backup.restore(ctx, Uri.fromFile(old)).startsWith("Restored"))
        assertTrue(Hub.db.dao().allFolders().any { it.name == "Old" })
    }

    @Test fun scheduledTextsSetAnExactAlarm() = runBlocking {
        val dao = Hub.db.dao()
        dao.allScheduled().forEach { dao.deleteScheduled(it.id) }
        val am = shadowOf(ctx.getSystemService(AlarmManager::class.java))
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        ScheduleAlarm.arm(ctx); assertNull(am.peekNextScheduledAlarm())
        val soon = System.currentTimeMillis() + 3_600_000
        dao.schedule(Scheduled(convKey = "3375550101", addresses = "3375550101", body = "later", sendAt = soon + 5_000))
        val id = dao.schedule(Scheduled(convKey = "3375550101", addresses = "3375550101", body = "first", sendAt = soon))
        ScheduleAlarm.arm(ctx)
        val a = am.peekNextScheduledAlarm()!!
        assertEquals(soon, a.triggerAtMs); assertTrue("works while the phone sleeps", a.isAllowWhileIdle)
        dao.deleteScheduled(id); ScheduleAlarm.arm(ctx)
        assertEquals(soon + 5_000, am.peekNextScheduledAlarm()!!.triggerAtMs)
    }

    @Test fun aDueTextIsOnlyHandedOverOnce() = runBlocking {
        val dao = Hub.db.dao()
        dao.allScheduled().forEach { dao.deleteScheduled(it.id) }
        dao.schedule(Scheduled(convKey = "3375550188", addresses = "3375550188", body = "only once please", sendAt = System.currentTimeMillis() - 1000))
        // The alarm and the background job at the same moment
        (1..3).map { Thread { runBlocking { ScheduleWorker.sendDue(ctx) } }.apply { start() } }.forEach { it.join() }
        assertEquals(1, SendQueue.items.value.count { it.body == "only once please" })
    }
}

/** The lock screen, tapped the way a finger would. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = HubApp::class, qualifiers = "w360dp-h780dp-xxhdpi")
class LockScreenTest {
    @get:Rule val rule = createComposeRule()
    private fun settle() = repeat(20) { rule.mainClock.advanceTimeBy(50); Thread.sleep(15) }
    private fun type(s: String) { s.forEach { rule.onNodeWithText(it.toString()).performClick() }; settle() }
    private fun show(stored: String): () -> Boolean {
        PinTries.reset(Hub.app); Hub.settings.update { Settings(onboarded = true, pinHash = stored, useBiometric = false) }
        var open = false
        rule.mainClock.autoAdvance = false
        val act = org.robolectric.Robolectric.buildActivity(FragmentActivity::class.java).get()
        rule.setContent { HubTheme { LockScreen(act) { open = true } } }; settle()
        return { open }
    }

    @Test fun lastDigitUnlocks() {
        val open = show(PinHash.make("48215", 1000))
        type("4821"); assertFalse(open()); assertEquals("a half-typed PIN isn't a wrong try", 0, PinTries.wrong(Hub.app))
        type("5"); assertTrue(open())
    }

    @Test fun fiveWrongThenACountdown() {
        val open = show(PinHash.make("4821", 1000))
        repeat(5) { type("1111") }
        rule.onNodeWithText("Too many tries", substring = true).assertExists()
        type("4821"); assertFalse(open())
    }

    @Test fun oldPinIsUpgraded() {
        val old = MessageDigest.getInstance("SHA-256").digest("contacthub:4821".toByteArray()).joinToString("") { "%02x".format(it) }
        val open = show(old)
        type("4821"); assertFalse(open())
        rule.onNodeWithContentDescription("Unlock").performClick(); repeat(4) { settle() }
        assertTrue(open()); assertFalse(PinHash.isOld(Hub.settings.value.pinHash)); assertEquals(4, PinHash.digits(Hub.settings.value.pinHash))
    }
}
