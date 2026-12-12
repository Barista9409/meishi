package io.github.barista9409.meishi.contacts

import android.content.ContentProviderOperation
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.Groups
import android.provider.ContactsContract.RawContacts

/**
 * 連絡先のラベル（Google の連絡先の「ラベル」＝ Android のグループ）を付ける・外す。
 * ラベルはアカウントごとにあるので、その人の各アカウントの連絡先に同じ名前のラベルを付ける（なければ作る）。
 * GitHub との同期では `groups` に入り、AI からも直せる
 */
class Labels(private val context: Context) {
    private val cr = context.contentResolver

    /** 本人が作ったラベルの名前（ID → 名前） */
    fun titles(): Map<Long, String> = titles(cr)

    /** ラベルの名前を変える（全アカウントの同じ名前のラベル）。同じアカウントに新しい名前がもうあれば、そちらにまとめる */
    fun rename(old: String, new: String) {
        val name = new.trim()
        if (name.isEmpty() || name == old) return
        LabelQueue(context).renameTitle(old, name)
        groups(old).forEach { (id, acc) ->
            val same = groups(name).firstOrNull { it.second == acc }?.first
            if (same == null) {
                cr.update(android.content.ContentUris.withAppendedId(Groups.CONTENT_URI, id), android.content.ContentValues().apply { put(Groups.TITLE, name) }, null, null)
            } else {
                // 付いている人を新しいほうへ移し（もう付いている人はそのまま）、古いラベルからは外す
                val has = mutableSetOf<Long>()
                cr.query(Data.CONTENT_URI, arrayOf(Data.RAW_CONTACT_ID), "${Data.MIMETYPE} = ? AND ${GroupMembership.GROUP_ROW_ID} = ?",
                    arrayOf(GroupMembership.CONTENT_ITEM_TYPE, same.toString()), null)?.use { c -> while (c.moveToNext()) has += c.getLong(0) }
                val raws = mutableListOf<Long>()
                cr.query(Data.CONTENT_URI, arrayOf(Data.RAW_CONTACT_ID), "${Data.MIMETYPE} = ? AND ${GroupMembership.GROUP_ROW_ID} = ?",
                    arrayOf(GroupMembership.CONTENT_ITEM_TYPE, id.toString()), null)?.use { c -> while (c.moveToNext()) raws += c.getLong(0) }
                val ops = arrayListOf<ContentProviderOperation>()
                raws.filter { it !in has }.forEach { raw ->
                    ops += ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.RAW_CONTACT_ID, raw)
                        .withValue(Data.MIMETYPE, GroupMembership.CONTENT_ITEM_TYPE).withValue(GroupMembership.GROUP_ROW_ID, same).build()
                }
                if (ops.isNotEmpty()) cr.applyBatch(ContactsContract.AUTHORITY, ops)
                emptyThenDelete(id)   // 古いラベルは空になり、あとで sweep が消す
            }
        }
    }

    /** ラベルを消す（全アカウントの同じ名前のラベルから全員を外す）。連絡先は消えない。空になったラベルそのものは、外したことが Google に届いてから [sweep] で消す */
    fun delete(title: String) {
        LabelQueue(context).removeTitle(title)
        groups(title).forEach { (id, _) -> emptyThenDelete(id) }
    }

    /**
     * ラベルから全員を外す。ラベルそのもの（グループ）はここでは消さない。
     * Google の連絡先では、人が入ったままのラベルを消すと中の連絡先まで消えることがあり、実際に端末から人が消えたため。
     * 空になったラベルは [sweep] が安全になってから消す
     */
    private fun emptyThenDelete(id: Long) {
        cr.delete(Data.CONTENT_URI, "${Data.MIMETYPE} = ? AND ${GroupMembership.GROUP_ROW_ID} = ?", arrayOf(GroupMembership.CONTENT_ITEM_TYPE, id.toString()))
    }

    /**
     * だれもいないラベル（ゴミのラベル）を消す。人が消えないよう、次のときだけ消す。
     * - そのラベルにだれもいない（1人でもいれば消さない）
     * - 空だと分かってから [WAIT_MS] たっている（作ったばかりのラベルや、Google から人が届く途中のものは消さない）
     * - Google のアカウントでは、そのアカウントの連絡先に Google へ送っていない変更がない（外したことが先に届いている）
     * 消したラベルの数を返す
     */
    fun sweep(now: Long = System.currentTimeMillis()): Int {
        val prefs = context.getSharedPreferences("labels_empty", Context.MODE_PRIVATE)
        val used = mutableSetOf<Long>()
        cr.query(Data.CONTENT_URI, arrayOf(GroupMembership.GROUP_ROW_ID), "${Data.MIMETYPE} = ?", arrayOf(GroupMembership.CONTENT_ITEM_TYPE), null)
            ?.use { c -> while (c.moveToNext()) used += c.getLong(0) }
        val readOnly = DeviceContacts(context).readOnlyTypes()
        val waitingTitles = LabelQueue(context).all().map { it.second }.toSet()
        val seen = mutableSetOf<String>()
        val dirty = mutableMapOf<Pair<String?, String?>, Boolean>()
        var deleted = 0
        val edit = prefs.edit()
        cr.query(Groups.CONTENT_URI, arrayOf(Groups._ID, Groups.ACCOUNT_TYPE, Groups.ACCOUNT_NAME, Groups.GROUP_IS_READ_ONLY), USER_GROUP, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0); val type = c.getString(1); val name = c.getString(2)
                if (id in used || c.getInt(3) == 1) continue
                // 人を入れるのを待っているラベル（Google に届くのを待っている新しいラベル）は消さない
                if (waitingTitles.isNotEmpty() && titleOf(id) in waitingTitles) continue
                if (type != null && (type in readOnly || type.contains("sim", true) || ContactsReader.isExcluded(type))) continue
                val key = id.toString(); seen += key
                val since = prefs.getLong(key, 0L)
                if (since == 0L) { edit.putLong(key, now); continue }
                if (now - since < WAIT_MS) continue
                if (type == "com.google") {
                    val busy = dirty.getOrPut(type to name) {
                        cr.query(RawContacts.CONTENT_URI, arrayOf(RawContacts._ID), "${RawContacts.DIRTY} = 1 AND ${RawContacts.ACCOUNT_TYPE} = ? AND ${RawContacts.ACCOUNT_NAME} = ?",
                            arrayOf(type, name ?: ""), null)?.use { it.count > 0 } ?: true
                    }
                    if (busy) continue
                }
                // 消す直前にもう一度だれもいないことを確かめる
                val empty = cr.query(Data.CONTENT_URI, arrayOf(Data._ID), "${Data.MIMETYPE} = ? AND ${GroupMembership.GROUP_ROW_ID} = ?",
                    arrayOf(GroupMembership.CONTENT_ITEM_TYPE, key), null)?.use { it.count == 0 } ?: false
                if (!empty) continue
                if (runCatching { cr.delete(android.content.ContentUris.withAppendedId(Groups.CONTENT_URI, id), null, null) }.getOrDefault(0) > 0) {
                    deleted++; edit.remove(key)
                }
            }
        }
        // 人が戻ったラベル・もうないラベルは数え直す
        prefs.all.keys.filter { it !in seen }.forEach { edit.remove(it) }
        edit.apply()
        return deleted
    }

    private fun titleOf(id: Long): String? = cr.query(android.content.ContentUris.withAppendedId(Groups.CONTENT_URI, id), arrayOf(Groups.TITLE), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }

    /** その名前のラベル（ID・アカウント） */
    private fun groups(title: String): List<Pair<Long, Pair<String?, String?>>> {
        val out = mutableListOf<Pair<Long, Pair<String?, String?>>>()
        cr.query(Groups.CONTENT_URI, arrayOf(Groups._ID, Groups.ACCOUNT_TYPE, Groups.ACCOUNT_NAME),
            "${Groups.TITLE} = ? AND $USER_GROUP", arrayOf(title), null)?.use { c ->
            while (c.moveToNext()) out += c.getLong(0) to (c.getString(1) to c.getString(2))
        }
        return out
    }

    companion object {
        /** 本人が作ったラベルだけ（「マイコンタクト」などの決まったものや、Google が自動で作る「Starred in Android」は除く。後者はピン止めと同じ） */
        val USER_GROUP = "${Groups.SYSTEM_ID} IS NULL AND ${Groups.DELETED} = 0 AND ${Groups.TITLE} NOT IN ('Starred in Android')"

        /** 空のラベルを消すまで待つ時間（10分） */
        const val WAIT_MS = 10 * 60 * 1000L

        /** 人が1人でもいるラベル（空のラベルはゴミなので出さない） */
        fun titles(cr: android.content.ContentResolver): Map<Long, String> {
            val used = mutableSetOf<Long>()
            cr.query(Data.CONTENT_URI, arrayOf(GroupMembership.GROUP_ROW_ID), "${Data.MIMETYPE} = ?", arrayOf(GroupMembership.CONTENT_ITEM_TYPE), null)
                ?.use { c -> while (c.moveToNext()) used += c.getLong(0) }
            val out = mutableMapOf<Long, String>()
            cr.query(Groups.CONTENT_URI, arrayOf(Groups._ID, Groups.TITLE), USER_GROUP, null, null)?.use { c ->
                while (c.moveToNext()) if (c.getLong(0) in used) c.getString(1)?.takeIf { it.isNotBlank() }?.let { out[c.getLong(0)] = it }
            }
            return out
        }
    }

    /** 選んだ人たちに、ラベルを付ける（on）か外す。変えた人数を返す */
    fun set(contactIds: Collection<Long>, title: String, on: Boolean): Int {
        val name = title.trim()
        if (contactIds.isEmpty() || name.isEmpty()) return 0
        val readOnly = DeviceContacts(context).readOnlyTypes()
        val raws = mutableListOf<Triple<Long, Long, DeviceContacts.Acc>>()   // 連絡先・raw・アカウント
        cr.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.CONTACT_ID, RawContacts._ID, RawContacts.ACCOUNT_TYPE, RawContacts.ACCOUNT_NAME),
            "${RawContacts.CONTACT_ID} IN (${contactIds.joinToString(",")}) AND ${RawContacts.DELETED} = 0", null, null)?.use { c ->
            while (c.moveToNext()) {
                val acc = DeviceContacts.Acc(c.getString(2), c.getString(3))
                if (acc.type != null && (acc.type in readOnly || acc.type.contains("sim", true) || ContactsReader.isExcluded(acc.type))) continue
                raws += Triple(c.getLong(0), c.getLong(1), acc)
            }
        }
        val ids = titles().filterValues { it == name }.keys
        val changed = mutableSetOf<Long>()
        val device = DeviceContacts(context)
        val queue = LabelQueue(context)
        var waiting = false
        for ((contact, raw, acc) in raws) runCatching {
            val queued = name in queue.titlesOf(raw)
            val has = cr.query(Data.CONTENT_URI, arrayOf(Data._ID),
                "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ? AND ${GroupMembership.GROUP_ROW_ID} IN (${ids.ifEmpty { listOf(-1L) }.joinToString(",")})",
                arrayOf(raw.toString(), GroupMembership.CONTENT_ITEM_TYPE), null)?.use { it.count > 0 } ?: false
            val ops = arrayListOf<ContentProviderOperation>()
            if (!on && queued) { queue.remove(raw, name); changed += contact }
            if (on && !has && !queued) {
                val g = device.group(acc, name)
                // Google にまだ届いていない新しいラベルには、すぐには入れない（入れると Google の同期で人が消える）。届いてから入れる
                if (LabelQueue.ready(cr, g)) ops += ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.RAW_CONTACT_ID, raw)
                    .withValue(Data.MIMETYPE, GroupMembership.CONTENT_ITEM_TYPE).withValue(GroupMembership.GROUP_ROW_ID, g).build()
                else { queue.add(raw, name); waiting = true; changed += contact }
            } else if (!on && has) {
                ops += ContentProviderOperation.newDelete(Data.CONTENT_URI)
                    .withSelection("${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ? AND ${GroupMembership.GROUP_ROW_ID} IN (${ids.joinToString(",")})",
                        arrayOf(raw.toString(), GroupMembership.CONTENT_ITEM_TYPE)).build()
            }
            if (ops.isNotEmpty()) { cr.applyBatch(ContactsContract.AUTHORITY, ops); changed += contact }
        }
        if (waiting) { queue.flush(); LabelQueue.schedule(context) }
        return changed.size
    }
}
