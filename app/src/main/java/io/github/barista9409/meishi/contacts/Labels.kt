package io.github.barista9409.meishi.contacts

import android.content.ContentValues
import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.Groups
import android.provider.ContactsContract.RawContacts

/**
 * 連絡先のラベル。このアプリ独自のもので、連絡先のメモのいちばん下の行にハッシュタグで書く（例：`#店舗 #年賀状`）。
 *
 * 以前は Google の連絡先のラベル（Android のグループ）を使っていたが、新しいラベルを作って人を入れると、
 * Google の同期でその人たちが端末から消えることが何度も起きた（2026-12-12〜13）。そのため、このアプリは
 * Google のラベル（グループ）には書き込まない（作らない・人を入れない・外さない）。例外は、本人がチャットで確かめて
 * AI が contacts/approved-google-label-deletes.json に書いた古いラベルを、ラベルごと消すことだけ（deleteGoogleLabel。連絡先は残る）。
 * メモはふつうの項目なので、Google にもそのまま同期され、ほかの端末やアプリからも見える。
 * GitHub との同期では今までどおり `groups` に入り、AI からも直せる
 */
class Labels(private val context: Context) {
    private val cr = context.contentResolver

    /** 付いているラベルの名前（重なりなし・並べ替え済み） */
    fun names(): List<String> {
        val out = sortedSetOf<String>()
        cr.query(Data.CONTENT_URI, arrayOf(Note.NOTE), "${Data.MIMETYPE} = ?", arrayOf(Note.CONTENT_ITEM_TYPE), null)
            ?.use { c -> while (c.moveToNext()) out += Tags.of(c.getString(0)) }
        return out.toList()
    }

    /** 選んだ人たちに、ラベルを付ける（on）か外す。変えた人数を返す */
    fun set(contactIds: Collection<Long>, title: String, on: Boolean): Int {
        val name = Tags.clean(title)
        if (contactIds.isEmpty() || name.isEmpty()) return 0
        val changed = mutableSetOf<Long>()
        for ((contact, raw) in writableRaws("${RawContacts.CONTACT_ID} IN (${contactIds.joinToString(",")})")) runCatching {
            val (row, note) = noteOf(raw)
            val tags = Tags.of(note)
            val now = if (on) (tags + name).distinct() else tags - name
            if (now != tags) { writeNote(raw, row, Tags.join(Tags.body(note), now)); changed += contact }
        }
        return changed.size
    }

    /** ラベルの名前を変える（その名前が付いた全員）。新しい名前がもう付いている人は1つにまとめる */
    fun rename(old: String, new: String) {
        val name = Tags.clean(new)
        if (name.isEmpty() || name == old) return
        forEachWith(old) { raw, row, note ->
            val tags = Tags.of(note).map { if (it == old) name else it }.distinct()
            writeNote(raw, row, Tags.join(Tags.body(note), tags))
        }
    }

    /** ラベルを消す（全員から外すだけ。連絡先は消えない） */
    fun delete(title: String) {
        forEachWith(title) { raw, row, note -> writeNote(raw, row, Tags.join(Tags.body(note), Tags.of(note) - title)) }
    }

    /**
     * Google の連絡先のラベル（グループ）を、ラベルごと消す（連絡先は消えない。人の入り方の印だけが外れる）。
     * Google の連絡先アプリで「すべての連絡先を保持してラベルを削除」と同じ。本人が確かめたラベルだけに使う。
     * 返すのは消したラベルの数（アカウントごとに数える）
     */
    fun deleteGoogleLabel(title: String): Int {
        val ids = mutableListOf<Long>()
        cr.query(Groups.CONTENT_URI, arrayOf(Groups._ID), "$USER_GROUP AND ${Groups.TITLE} = ? AND ${Groups.GROUP_IS_READ_ONLY} = 0", arrayOf(title), null)
            ?.use { c -> while (c.moveToNext()) ids += c.getLong(0) }
        var n = 0
        for (id in ids) n += runCatching { cr.delete(Groups.CONTENT_URI, "${Groups._ID} = ?", arrayOf(id.toString())) }.getOrDefault(0).coerceAtMost(1)
        return n
    }

    /**
     * 一度だけ：今の Google のラベル（グループ）を、メモのハッシュタグに写す。Google のラベルそのものと
     * 人の入り方はそのまま残す（触らない）。v0.8.6 で付けるのを待っていたラベルも写す。
     * GitHub との同期や一覧より先に呼ぶ（写す前に読むと、ラベルが外れたように見えるため）
     */
    @Synchronized
    fun migrate() {
        val prefs = context.getSharedPreferences("labels", Context.MODE_PRIVATE)
        if (prefs.getBoolean(MIGRATED, false)) return
        val titles = mutableMapOf<Long, String>()
        cr.query(Groups.CONTENT_URI, arrayOf(Groups._ID, Groups.TITLE), USER_GROUP, null, null)?.use { c ->
            while (c.moveToNext()) c.getString(1)?.takeIf { it.isNotBlank() }?.let { titles[c.getLong(0)] = it }
        }
        val add = mutableMapOf<Long, MutableSet<String>>()
        if (titles.isNotEmpty()) cr.query(Data.CONTENT_URI, arrayOf(Data.RAW_CONTACT_ID, GroupMembership.GROUP_ROW_ID), "${Data.MIMETYPE} = ?",
            arrayOf(GroupMembership.CONTENT_ITEM_TYPE), null)?.use { c ->
            while (c.moveToNext()) titles[c.getLong(1)]?.let { add.getOrPut(c.getLong(0)) { linkedSetOf() } += Tags.clean(it) }
        }
        val queue = LabelQueue(context)
        queue.all().forEach { (raw, t) -> add.getOrPut(raw) { linkedSetOf() } += Tags.clean(t) }
        val writable = writableRaws(null).map { it.second }.toSet()
        for ((raw, list) in add) {
            if (raw !in writable) continue
            val (row, note) = noteOf(raw)
            val tags = Tags.of(note)
            val now = (tags + list).filter { it.isNotEmpty() }.distinct()
            if (now != tags) writeNote(raw, row, Tags.join(Tags.body(note), now))
        }
        queue.clear()
        prefs.edit().putBoolean(MIGRATED, true).commit()
    }

    /** 書き込める raw（連絡先 ID・raw ID）。読むだけのアカウントと SIM は除く */
    internal fun writableRaws(where: String?): List<Pair<Long, Long>> {
        val readOnly = DeviceContacts(context).readOnlyTypes()
        val out = mutableListOf<Pair<Long, Long>>()
        cr.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.CONTACT_ID, RawContacts._ID, RawContacts.ACCOUNT_TYPE),
            "${RawContacts.DELETED} = 0" + (where?.let { " AND $it" } ?: ""), null, null)?.use { c ->
            while (c.moveToNext()) {
                val type = c.getString(2)
                if (type != null && (type in readOnly || type.contains("sim", true) || ContactsReader.isExcluded(type))) continue
                out += c.getLong(0) to c.getLong(1)
            }
        }
        return out
    }

    /** その raw のメモの行（なければ null）と中身 */
    private fun noteOf(raw: Long): Pair<Long?, String> =
        cr.query(Data.CONTENT_URI, arrayOf(Data._ID, Note.NOTE), "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
            arrayOf(raw.toString(), Note.CONTENT_ITEM_TYPE), null)?.use { c -> if (c.moveToFirst()) c.getLong(0) to c.getString(1).orEmpty() else null }
            ?: (null to "")

    private fun writeNote(raw: Long, row: Long?, text: String) {
        when {
            row != null && text.isBlank() -> cr.delete(android.content.ContentUris.withAppendedId(Data.CONTENT_URI, row), null, null)
            row != null -> cr.update(android.content.ContentUris.withAppendedId(Data.CONTENT_URI, row), ContentValues().apply { put(Note.NOTE, text) }, null, null)
            text.isNotBlank() -> cr.insert(Data.CONTENT_URI, ContentValues().apply {
                put(Data.RAW_CONTACT_ID, raw); put(Data.MIMETYPE, Note.CONTENT_ITEM_TYPE); put(Note.NOTE, text)
            })
        }
    }

    /** そのラベルが付いた全員に */
    private fun forEachWith(title: String, f: (raw: Long, row: Long, note: String) -> Unit) {
        val writable = writableRaws(null).map { it.second }.toSet()
        val hits = mutableListOf<Triple<Long, Long, String>>()
        cr.query(Data.CONTENT_URI, arrayOf(Data.RAW_CONTACT_ID, Data._ID, Note.NOTE), "${Data.MIMETYPE} = ?", arrayOf(Note.CONTENT_ITEM_TYPE), null)?.use { c ->
            while (c.moveToNext()) { val n = c.getString(2).orEmpty(); if (title in Tags.of(n) && c.getLong(0) in writable) hits += Triple(c.getLong(0), c.getLong(1), n) }
        }
        hits.forEach { (raw, row, note) -> runCatching { f(raw, row, note) } }
    }

    companion object {
        private const val MIGRATED = "migrated_to_tags"
        /** 本人が作った Google のラベル（写すときだけ読む）。「マイコンタクト」などと「Starred in Android」は除く */
        val USER_GROUP = "${Groups.SYSTEM_ID} IS NULL AND ${Groups.DELETED} = 0 AND ${Groups.TITLE} NOT IN ('Starred in Android')"
    }
}

/**
 * メモのいちばん下のハッシュタグの行（`#店舗 #年賀状`）。ラベル名の空白は `_` にして書き、読むときに空白へ戻す
 */
object Tags {
    private val LINE = Regex("""^#[^\s#]+(?:[ 　]+#[^\s#]+)*$""")

    /** ラベル名として使える形（前後の空白と # を取る） */
    fun clean(s: String): String = s.trim().trim('#').trim()

    private fun lastLine(note: String?): String? = note.orEmpty().trimEnd().lines().lastOrNull()?.trim()?.takeIf { LINE.matches(it) }

    /** メモに書かれたラベル */
    fun of(note: String?): List<String> = lastLine(note)?.split(Regex("[ 　]+"))?.map { it.removePrefix("#").replace('_', ' ') }?.filter { it.isNotEmpty() }?.distinct().orEmpty()

    /** ハッシュタグの行を除いたメモ */
    fun body(note: String?): String {
        val t = note.orEmpty().trimEnd()
        return if (lastLine(t) == null) t else t.lines().dropLast(1).joinToString("\n").trimEnd()
    }

    /** メモにハッシュタグの行を付ける（ラベルがなければメモだけ） */
    fun join(body: String, tags: List<String>): String {
        val line = tags.map { clean(it) }.filter { it.isNotEmpty() }.distinct().joinToString(" ") { "#" + it.replace(Regex("[ 　]+"), "_") }
        val b = body.trimEnd()
        return when { line.isEmpty() -> b; b.isEmpty() -> line; else -> "$b\n$line" }
    }
}
