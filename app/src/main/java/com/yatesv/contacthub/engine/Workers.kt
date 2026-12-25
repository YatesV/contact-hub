package com.yatesv.contacthub.engine

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.ContactExtra
import com.yatesv.contacthub.data.ConvMeta
import com.yatesv.contacthub.data.Folder
import com.yatesv.contacthub.data.GroupInfo
import com.yatesv.contacthub.data.LocalMessage
import com.yatesv.contacthub.data.Reaction
import com.yatesv.contacthub.data.Scheduled
import com.yatesv.contacthub.data.Settings
import com.yatesv.contacthub.data.migrated
import com.yatesv.contacthub.data.Starred
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/** Sends scheduled messages when they're due. */
class ScheduleWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result { sendDue(applicationContext); return Result.success() }

    companion object {
        /** Scheduled texts being sent right now in this process. */
        val inFlight: MutableSet<Long> = java.util.concurrent.ConcurrentHashMap.newKeySet()

        /** Hands every text that's due to the send queue. Safe to run twice at once: each text is claimed by one of them. */
        suspend fun sendDue(ctx: Context) {
        val dao = Hub.db.dao()
        // "Stuck" = marked sending, but no worker is sending it (the app was killed mid-send)
        val stuck = dao.sendingScheduled().filter { it.id !in inFlight && it.sendAt < System.currentTimeMillis() - 10 * 60_000 }
        stuck.forEach { dao.setScheduled(it.id, "failed") }
        if (stuck.isNotEmpty()) Notifier.status(ctx, 7300, "A scheduled message may not have sent", "Check the Scheduled list and the chat.")
        for (s in dao.dueScheduled(System.currentTimeMillis())) {
            if (dao.claimScheduled(s.id) == 0) continue
            inFlight += s.id
            try {
            // Background: never open Google Messages over whatever you're doing. It goes through the
            // send queue, which holds it for RCS (unlock / open Orbit) instead of falling back to SMS.
            val files = Hub.orbit.scheduleFiles(s.id)
            SendQueue.add(ctx, s.convKey, if (files.isNotEmpty() && s.body.startsWith("📎 ")) "" else s.body, drive = false, background = true,
                addresses = s.addresses.split(',').filter { it.isNotBlank() }, uris = files)
            dao.setScheduled(s.id, "sent")
            // Repeating texts: schedule the next one
            runCatching { RecurringTexts.afterSent(s) }
            } finally { inFlight -= s.id }
        }
        // Always arm the next one, so nothing waits for a reboot (e.g. after a restore)
        dao.allScheduled().filter { it.status == "waiting" && it.sendAt > System.currentTimeMillis() }.minByOrNull { it.sendAt }
            ?.let { enqueue(ctx, it.sendAt - System.currentTimeMillis()) }
        ScheduleAlarm.arm(ctx)
        Hub.changed()
        }

        fun enqueue(ctx: Context, delayMs: Long) {
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                "scheduled-${System.currentTimeMillis() + delayMs}", ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<ScheduleWorker>().setInitialDelay(delayMs.coerceAtLeast(0), TimeUnit.MILLISECONDS).build(),
            )
            Hub.scope.launch { ScheduleAlarm.arm(ctx) }
        }
    }
}

/** Sends a reply typed into a notification. Runs as a job so it isn't cut off. */
class ReplyWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val key = inputData.getString("conv") ?: return Result.failure()
        val text = inputData.getString("text") ?: return Result.failure()
        // From a notification you're not looking at the app, so don't pop Google Messages open.
        // The queue sends it right away through the reply button, or holds it for RCS.
        SendQueue.add(applicationContext, key, text, drive = false, background = true)
        com.yatesv.contacthub.engine.ActionReceiver.markRead(key)
        return Result.success()
    }

    override suspend fun getForegroundInfo(): androidx.work.ForegroundInfo {
        val n = androidx.core.app.NotificationCompat.Builder(applicationContext, Notifier.CH_STATUS)
            .setSmallIcon(com.yatesv.contacthub.R.drawable.ic_tile).setContentTitle("Sending…").build()
        return androidx.work.ForegroundInfo(7200, n)
    }

    companion object {
        fun enqueue(ctx: Context, key: String, text: String) {
            WorkManager.getInstance(ctx).enqueue(
                OneTimeWorkRequestBuilder<ReplyWorker>()
                    .setInputData(androidx.work.workDataOf("conv" to key, "text" to text))
                    .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build(),
            )
        }
    }
}

class Life360Worker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val token = Hub.settings.value.l360Token
        if (token.isBlank()) return Result.success()
        Hub.l360.refresh(token)
        return Result.success()
    }
}

/** Daily backup of Orbit's data plus a copy of your SMS texts (not photos), locked with your backup password. Keeps the last 7, also in Downloads/Orbit. */
class BackupWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result = runCatching {
        Backup.writeDaily(applicationContext); Result.success()
    }.getOrElse { Result.retry() }
}

object Backup {
    fun dir(ctx: Context) = File(ctx.getExternalFilesDir(null), "backups").apply { mkdirs() }

    suspend fun build(ctx: Context): JSONObject {
        val dao = Hub.db.dao()
        fun arr(list: List<JSONObject>) = JSONArray().apply { list.forEach { put(it) } }
        return JSONObject().apply {
            put("app", "contact-hub"); put("version", 1); put("created", System.currentTimeMillis())
            put("settings", Hub.settings.exportJson())
            put("meta", arr(dao.allMeta().map { m -> JSONObject().apply {
                put("key", m.key); put("pinned", m.pinned); put("archived", m.archived); put("muted", m.muted); put("hidden", m.hidden)
                put("folderId", m.folderId); put("customName", m.customName); put("photoUri", m.photoUri); put("wallpaperUri", m.wallpaperUri)
                put("bubbleColor", m.bubbleColor); put("soundUri", m.soundUri); put("lastRead", m.lastRead); put("engine", m.engine)
            } }))
            put("local", arr(dao.allLocal().map { m -> JSONObject().apply {
                put("id", m.id); put("convKey", m.convKey); put("body", m.body); put("date", m.date); put("outgoing", m.outgoing)
                put("sender", m.sender); put("source", m.source)
            } }))
            put("reactions", arr(dao.allReactions().map { r -> JSONObject().apply {
                put("convKey", r.convKey); put("msgKey", r.msgKey); put("msgBody", r.msgBody); put("emoji", r.emoji)
                put("fromMe", r.fromMe); put("pending", r.pending); put("date", r.date)
            } }))
            put("starred", arr(dao.allStarred().map { s -> JSONObject().apply {
                put("msgKey", s.msgKey); put("convKey", s.convKey); put("body", s.body); put("date", s.date)
            } }))
            put("scheduled", arr(dao.allScheduled().filter { it.status == "waiting" }.map { s -> JSONObject().apply {
                put("convKey", s.convKey); put("addresses", s.addresses); put("body", s.body); put("sendAt", s.sendAt)
                put("repeat", Hub.orbit.repeatOf(s.id))
            } }))
            put("folders", arr(dao.allFolders().map { f -> JSONObject().apply { put("id", f.id); put("name", f.name); put("sort", f.sort) } }))
            put("extras", arr(dao.allExtras().map { e -> JSONObject().apply {
                put("phoneKey", e.phoneKey); put("instagram", e.instagram); put("snapchat", e.snapchat); put("tiktok", e.tiktok)
                put("notes", e.notes); put("birthday", e.birthday); put("life360Id", e.life360Id); put("priority", e.priority)
                put("groupColor", e.groupColor)
            } }))
            put("groups", arr(dao.allGroups().map { g -> JSONObject().apply { put("convKey", g.convKey); put("name", g.name); put("photoUri", g.photoUri) } }))
            put("sms", arr(runCatching { Hub.sms.allSmsForBackup() }.getOrDefault(emptyList()).map { JSONObject(it) }))
            MockStore.load()
            put("mockFavorites", org.json.JSONArray(com.yatesv.contacthub.data.MockItem.listToJson(MockStore.favorites.value)))
            put("orbit", Hub.orbit.exportJson())
            put("mockRecent", org.json.JSONArray(com.yatesv.contacthub.data.MockItem.listToJson(MockStore.history.value)))
        }
    }

    /** [locked] = encrypted with your password; [removed] = old unlocked copies that were deleted. */
    data class Saved(val file: File, val locked: Boolean, val removed: Int = 0)

    private const val NOTE_PASSWORD = 7301
    private val oldName = Regex("contacthub-\\d{4}-\\d{2}-\\d{2}( \\(\\d+\\))?\\.json")
    private val newName = Regex("orbit-\\d{4}-\\d{2}-\\d{2}\\.orbitbackup")
    private val oneAtATime = kotlinx.coroutines.sync.Mutex()

    suspend fun writeDaily(ctx: Context): Saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { oneAtATime.withLock { writeDaily0(ctx) } }

    /** Asks for a backup password. Until there is one, nothing readable is put where other apps or computers can open it. */
    fun askForPassword(ctx: Context) = Notifier.status(ctx, NOTE_PASSWORD, "Set a backup password",
        "Backups stay inside Orbit until you do, so they'd be lost if Orbit is uninstalled. Tap to set one.", open = "backup")

    private suspend fun writeDaily0(ctx: Context): Saved {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val json = build(ctx).toString()
        val key = BackupLock.current(ctx)
        if (key == null) {
            val f = File(dir(ctx), "contacthub-$day.json")
            f.writeText(json)
            keepNewest(dir(ctx).listFiles()?.filter { oldName.matches(it.name) }.orEmpty())
            Hub.settings.update { it.copy(lastBackup = System.currentTimeMillis()) }
            askForPassword(ctx)
            return Saved(f, locked = false)
        }
        val f = File(dir(ctx), "orbit-$day.orbitbackup")
        val part = File(dir(ctx), "${f.name}.part")
        val data = BackupLock.lock(json, key)
        part.writeBytes(data)
        // Read it back before trusting it (and before deleting anything older)
        if (runCatching { BackupLock.open(part.readBytes(), null, key) == json }.getOrDefault(false).not()) { part.delete(); error("the saved file didn't check out") }
        if (!part.renameTo(f)) { part.delete(); error("couldn't save the file") }
        // Also overwrite the Google Drive copy, if Drive is connected
        Hub.settings.value.driveUri.takeIf { it.isNotBlank() }?.let { u ->
            runCatching { ctx.contentResolver.openOutputStream(Uri.parse(u), "wt")?.use { it.write(data) } }
                .onFailure { com.yatesv.contacthub.data.HubLog.w("Backup", "Drive write failed", it) }
        }
        keepNewest(dir(ctx).listFiles()?.filter { newName.matches(it.name) }.orEmpty())
        var removed = dir(ctx).listFiles()?.filter { oldName.matches(it.name) }?.count { it.delete() } ?: 0
        // A copy in Downloads/Orbit too: Orbit's own folder is wiped if Orbit is uninstalled, this one isn't
        runCatching { removed += copyToDownloads(ctx, f.name, data) }.onFailure { com.yatesv.contacthub.data.HubLog.w("Backup", "Downloads copy failed", it) }
        Hub.settings.update { it.copy(lastBackup = System.currentTimeMillis()) }
        Notifier.cancelStatus(ctx, NOTE_PASSWORD)
        return Saved(f, locked = true, removed = removed)
    }

    private fun keepNewest(files: List<File>) = files.sortedByDescending { it.name }.drop(7).forEach { it.delete() }

    private const val DOWNLOADS_DIR = "Download/Orbit/"

    /** Orbit's own files in Downloads/Orbit. (Files from before Orbit was reinstalled belong to the old install; Android hides those from it.) */
    private fun inDownloads(ctx: Context): List<Pair<Uri, String>> {
        val col = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val mine = ArrayList<Pair<Uri, String>>()
        ctx.contentResolver.query(col, arrayOf(android.provider.MediaStore.MediaColumns._ID, android.provider.MediaStore.MediaColumns.DISPLAY_NAME),
            "${android.provider.MediaStore.MediaColumns.RELATIVE_PATH} = ?", arrayOf(DOWNLOADS_DIR), null)?.use { c ->
            while (c.moveToNext()) mine += android.content.ContentUris.withAppendedId(col, c.getLong(0)) to c.getString(1).orEmpty()
        }
        return mine
    }

    /**
     * Today's backup in Downloads/Orbit (replaced if it already exists), keeping the newest 7. Once the new copy is
     * confirmed there, the old unlocked ones are deleted. Returns how many.
     */
    private fun copyToDownloads(ctx: Context, name: String, data: ByteArray): Int {
        val cr = ctx.contentResolver
        val mine = inDownloads(ctx)
        val uri = mine.firstOrNull { it.second == name }?.first ?: cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, DOWNLOADS_DIR)
        }) ?: return 0
        (cr.openOutputStream(uri, "wt") ?: return 0).use { it.write(data) }
        if (cr.openInputStream(uri)?.use { it.readBytes() }?.contentEquals(data) != true) error("the Downloads copy didn't check out")
        mine.filter { newName.matches(it.second) && it.second != name }.sortedByDescending { it.second }.drop(6)
            .forEach { (u, _) -> runCatching { cr.delete(u, null, null) } }
        return mine.filter { oldName.matches(it.second) }.count { (u, _) -> runCatching { cr.delete(u, null, null) > 0 }.getOrDefault(false) }
    }

    /** For "Delete all Orbit data": the copies in Downloads/Orbit too. */
    fun deleteDownloads(ctx: Context) = inDownloads(ctx).filter { oldName.matches(it.second) || newName.matches(it.second) }
        .forEach { (u, _) -> runCatching { ctx.contentResolver.delete(u, null, null) } }

    suspend fun exportTo(ctx: Context, uri: Uri) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val key = BackupLock.current(ctx) ?: error("set a backup password first")
        (ctx.contentResolver.openOutputStream(uri, "wt") ?: error("couldn't open the file")).use { it.write(BackupLock.lock(build(ctx).toString(), key)) }
        Hub.settings.update { it.copy(lastBackup = System.currentTimeMillis()) }
    }

    /** Restores Orbit's own data. Texts themselves stay in the phone's SMS database. */
    suspend fun restore(ctx: Context, uri: Uri, password: String? = null): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { restore0(ctx, uri, password) }

    /** Throws [BackupLock.NeedsPassword] when the file was locked with a password this phone doesn't have. */
    private suspend fun restore0(ctx: Context, uri: Uri, password: String?): String {
        val data = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return "Couldn't open file"
        val text = if (BackupLock.isLocked(data)) BackupLock.open(data, password, BackupLock.current(ctx)) else data.toString(Charsets.UTF_8)
        val j = JSONObject(text)
        if (j.optString("app") != "contact-hub") return "That isn't a Orbit backup"
        val dao = Hub.db.dao()
        fun JSONObject.objs(k: String) = optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
        j.optJSONObject("settings")?.let { sj ->
            val keep = Hub.settings.value
            Hub.settings.update { Settings.fromJson(sj).copy(l360Token = keep.l360Token, pinHash = keep.pinHash, mapboxToken = keep.mapboxToken, aiKey = keep.aiKey, driveUri = keep.driveUri, onboarded = true).migrated() }
        }
        j.objs("meta").forEach { o -> dao.putMeta(ConvMeta(o.getString("key"), o.optBoolean("pinned"), o.optBoolean("archived"),
            o.optBoolean("muted"), o.optBoolean("hidden"), o.optLong("folderId"), o.optString("customName"), o.optString("photoUri"),
            o.optString("wallpaperUri"), o.optInt("bubbleColor"), o.optString("soundUri"), o.optLong("lastRead"), o.optString("engine", "auto"))) }
        // Message ids change on a restore: remember old "l:<id>" -> new so hidden messages still point at the right ones
        val idMap = HashMap<String, String>()
        val existing = dao.allLocal().associateBy { it.convKey + it.date + it.body }
        j.objs("local").forEach { o ->
            val m = LocalMessage(convKey = o.getString("convKey"), body = o.optString("body"), date = o.optLong("date"),
                outgoing = o.optBoolean("outgoing"), sender = o.optString("sender"), source = o.optString("source", "rcs"))
            val newId = existing[m.convKey + m.date + m.body]?.id ?: dao.addLocal(m)
            if (o.has("id")) idMap["l:${o.getLong("id")}"] = "l:$newId"
        }
        // Reactions are matched to messages by text, not by ids (phone message ids differ on a new phone).
        // Skipped if already there, so restoring twice doesn't double them.
        val haveReactions = dao.allReactions().map { "${it.convKey}|${it.msgBody}|${it.emoji}|${it.fromMe}" }.toHashSet()
        j.objs("reactions").forEach { o ->
            val body = o.optString("msgBody")
            val old = o.getString("msgKey")
            val r = Reaction(convKey = o.getString("convKey"), msgKey = if (old.startsWith("q:") || body.isBlank()) old else "q:$body",
                msgBody = body, emoji = o.getString("emoji"), fromMe = o.optBoolean("fromMe"), pending = o.optBoolean("pending"), date = o.optLong("date"))
            if (haveReactions.add("${r.convKey}|${r.msgBody}|${r.emoji}|${r.fromMe}")) dao.addReaction(r)
        }
        j.objs("starred").forEach { o -> dao.star(Starred(o.getString("msgKey"), o.optString("convKey"), o.optString("body"), o.optLong("date"))) }
        val haveScheduled = dao.allScheduled().filter { it.status == "waiting" }.map { "${it.convKey}|${it.sendAt}|${it.body}" }.toHashSet()
        j.objs("scheduled").forEach { o -> if (o.optLong("sendAt") > System.currentTimeMillis() &&
                haveScheduled.add("${o.getString("convKey")}|${o.optLong("sendAt")}|${o.optString("body")}")) {
            val id = dao.schedule(Scheduled(convKey = o.getString("convKey"), addresses = o.optString("addresses"), body = o.optString("body"), sendAt = o.optLong("sendAt")))
            // Repeat rules travel with the message (the old IDs mean nothing after a restore)
            o.optString("repeat").takeIf { it.isNotBlank() }?.let { Hub.orbit.setRepeat(id, it) }
            // Each one armed for its own time (one "run now" used to leave future ones waiting for a reboot)
            ScheduleWorker.enqueue(ctx, o.optLong("sendAt") - System.currentTimeMillis())
        } }
        j.objs("folders").forEach { o -> dao.addFolder(Folder(o.optLong("id"), o.optString("name"), o.optInt("sort"))) }
        j.objs("extras").forEach { o -> dao.putExtra(ContactExtra(o.getString("phoneKey"), o.optString("instagram"), o.optString("snapchat"),
            o.optString("tiktok"), o.optString("notes"), o.optString("birthday"), o.optString("life360Id"), o.optBoolean("priority"), o.optInt("groupColor"))) }
        j.objs("groups").forEach { o -> dao.putGroup(GroupInfo(o.getString("convKey"), o.optString("name"), o.optString("photoUri"))) }
        j.optJSONObject("orbit")?.let { o ->
            o.remove("repeat")
            // Hidden messages: swap old local ids for the new ones; drop ones that no longer exist
            o.optJSONObject("hidden")?.let { h ->
                val fixed = JSONObject()
                h.keys().forEach { conv ->
                    val a = h.optJSONArray(conv) ?: return@forEach
                    fixed.put(conv, JSONArray((0 until a.length()).map { a.getString(it) }.mapNotNull { k -> if (k.startsWith("l:")) idMap[k] else k }))
                }
                o.put("hidden", fixed)
            }
            Hub.orbit.importJson(o)
        }
        // Texts: only the default texting app can write them back
        val sms = j.objs("sms")
        var smsRestored = 0
        if (sms.isNotEmpty() && HubSms.isDefault(ctx)) smsRestored = runCatching { Hub.sms.restoreSms(sms) }.getOrElse { com.yatesv.contacthub.data.HubLog.w("Backup", "sms restore failed", it); 0 }
        Arrivals.syncAll(ctx)
        Reminders.armAll(ctx)
        MockStore.load()
        j.optJSONArray("mockFavorites")?.let { a ->
            val have = MockStore.favorites.value.map { it.id }.toSet()
            com.yatesv.contacthub.data.MockItem.listFromJson(a.toString()).asReversed().filter { it.id !in have }.forEach { MockStore.saveFavorite(it) }
        }
        j.optJSONArray("mockRecent")?.let { a ->
            if (MockStore.history.value.isEmpty()) com.yatesv.contacthub.data.MockItem.listFromJson(a.toString()).asReversed().forEach { MockStore.addHistory(it) }
        }
        ScheduleWorker.enqueue(ctx, 0)
        Hub.changed()
        return when {
            sms.isEmpty() -> "Restored"
            HubSms.isDefault(ctx) -> "Restored (and $smsRestored texts that were missing)"
            else -> "Restored. To bring back texts too, make Orbit your default texting app and restore again."
        }
    }
}
