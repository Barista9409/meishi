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
    fun titles(): Map<Long, String> {
        val out = mutableMapOf<Long, String>()
        cr.query(Groups.CONTENT_URI, arrayOf(Groups._ID, Groups.TITLE), "${Groups.SYSTEM_ID} IS NULL AND ${Groups.DELETED} = 0", null, null)?.use { c ->
            while (c.moveToNext()) c.getString(1)?.takeIf { it.isNotBlank() }?.let { out[c.getLong(0)] = it }
        }
        return out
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
        for ((contact, raw, acc) in raws) runCatching {
            val has = cr.query(Data.CONTENT_URI, arrayOf(Data._ID),
                "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ? AND ${GroupMembership.GROUP_ROW_ID} IN (${ids.ifEmpty { listOf(-1L) }.joinToString(",")})",
                arrayOf(raw.toString(), GroupMembership.CONTENT_ITEM_TYPE), null)?.use { it.count > 0 } ?: false
            val ops = arrayListOf<ContentProviderOperation>()
            if (on && !has) {
                val g = device.group(acc, name)
                ops += ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.RAW_CONTACT_ID, raw)
                    .withValue(Data.MIMETYPE, GroupMembership.CONTENT_ITEM_TYPE).withValue(GroupMembership.GROUP_ROW_ID, g).build()
            } else if (!on && has) {
                ops += ContentProviderOperation.newDelete(Data.CONTENT_URI)
                    .withSelection("${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ? AND ${GroupMembership.GROUP_ROW_ID} IN (${ids.joinToString(",")})",
                        arrayOf(raw.toString(), GroupMembership.CONTENT_ITEM_TYPE)).build()
            }
            if (ops.isNotEmpty()) { cr.applyBatch(ContactsContract.AUTHORITY, ops); changed += contact }
        }
        return changed.size
    }
}
