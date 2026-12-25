package com.yatesv.contacthub

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone as P
import org.robolectric.Robolectric

/** Stands in for the phone's contacts and texts, so screens can be tested with something in them. */
object FakePhone {
    class Person(val name: String, val number: String, val starred: Boolean = false)
    /** [type] 1 = received, 2 = sent; [by] = the app that sent it */
    class Text(val thread: Long, val number: String, val body: String, val date: Long, val type: Int, val by: String = "com.samsung.android.messaging")

    @Volatile var people: List<Person> = emptyList()
    @Volatile var texts: List<Text> = emptyList()

    fun install(people: List<Person> = emptyList(), texts: List<Text> = emptyList()) {
        this.people = people; this.texts = texts
        listOf("com.android.contacts", "sms", "mms", "mms-sms").forEach { Robolectric.buildContentProvider(Fake::class.java).create(it) }
        kotlinx.coroutines.runBlocking { Hub.contacts.all() }
    }

    class Fake : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor {
            val rows: List<Map<String, Any?>> = when {
                uri.authority == "com.android.contacts" && uri.toString().startsWith(P.CONTENT_URI.toString()) ->
                    people.sortedBy { it.name.lowercase() }.mapIndexed { i, p ->
                        mapOf(P.CONTACT_ID to i + 1L, P.LOOKUP_KEY to "k$i", P.DISPLAY_NAME to p.name, P.NUMBER to p.number, P.STARRED to if (p.starred) 1 else 0, P.TYPE to P.TYPE_MOBILE)
                    }
                uri.authority == "sms" -> texts.sortedByDescending { it.date }
                    .filter { t -> selection?.contains("type = 1") != true || t.type == 1 }
                    .filter { t -> selection?.contains("type = 2") != true || t.type == 2 }
                    .filter { t -> selection?.contains("date > ?") != true || t.date > args!!.last().toLong() }
                    .filter { t -> selection?.contains("thread_id = ?") != true || t.thread == args!!.first().toLong() }
                    .map { mapOf("_id" to it.date, "thread_id" to it.thread, "address" to it.number, "body" to it.body, "date" to it.date, "type" to it.type, "creator" to it.by) }
                uri.toString().contains("canonical-addresses") -> texts.distinctBy { it.thread }.map { mapOf("_id" to it.thread, "address" to it.number) }
                uri.toString().contains("mms-sms/conversations") -> texts.groupBy { it.thread }.values.map { l ->
                    val last = l.maxBy { it.date }
                    mapOf("_id" to last.thread, "date" to last.date, "snippet" to last.body, "recipient_ids" to "${last.thread}", "message_count" to l.size)
                }.sortedByDescending { it["date"] as Long }
                else -> emptyList()
            }
            val cols = projection ?: rows.firstOrNull()?.keys?.toTypedArray() ?: arrayOf("_id")
            return MatrixCursor(cols).apply { rows.forEach { r -> addRow(cols.map { r[it] }) } }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
    }
}
