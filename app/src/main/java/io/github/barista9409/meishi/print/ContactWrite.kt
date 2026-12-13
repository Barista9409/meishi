package io.github.barista9409.meishi.print

import android.content.ContentProviderOperation
import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import android.provider.ContactsContract
import io.github.barista9409.meishi.contacts.Labels

/**
 * 宛名印刷で「連絡先も直す」を選んだとき、端末の連絡先そのもの（名前・所属先・郵便番号・住所）を直す。
 * 書ける raw（読むだけのアカウントと SIM は除く）だけ。GitHub の同期を設定していれば、次の同期でそちらにも入る
 */
object ContactWrite {
    /** 直せたら true（書ける連絡先がなければ false） */
    fun apply(context: Context, before: Atena, after: Atena): Boolean {
        if (before.contactId == 0L) return false
        val raws = Labels(context).writableRaws("${RawContacts.CONTACT_ID} = ${before.contactId}").map { it.second }
        if (raws.isEmpty()) return false
        val cr = context.contentResolver
        val ops = ArrayList<ContentProviderOperation>()
        fun rows(mime: String): List<Pair<Long, Long>> = buildList {   // (raw, data ID)
            cr.query(Data.CONTENT_URI, arrayOf(Data.RAW_CONTACT_ID, Data._ID, Data.DATA2),
                "${Data.MIMETYPE} = ? AND ${Data.RAW_CONTACT_ID} IN (${raws.joinToString(",")})", arrayOf(mime), null)?.use { c ->
                while (c.moveToNext()) add(c.getLong(0) to c.getLong(1))
            }
        }
        fun put(mime: String, values: Map<String, String?>, only: List<Long>? = null) {
            val list = rows(mime).filter { only == null || it.second in only }
            if (list.isEmpty()) ops += ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValue(Data.RAW_CONTACT_ID, raws.first()).withValue(Data.MIMETYPE, mime).apply { values.forEach { (k, v) -> withValue(k, v) } }.build()
            else list.forEach { (_, id) ->
                ops += ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI).withSelection("${Data._ID} = ?", arrayOf(id.toString()))
                    .apply { values.forEach { (k, v) -> withValue(k, v) } }.build()
            }
        }
        if (after.family != before.family || after.given != before.given) put(StructuredName.CONTENT_ITEM_TYPE, mapOf(
            StructuredName.DISPLAY_NAME to listOf(after.family, after.given).filter { it.isNotBlank() }.joinToString(" "),
            StructuredName.FAMILY_NAME to after.family.ifBlank { null }, StructuredName.GIVEN_NAME to after.given.ifBlank { null }))
        if (after.company != before.company || after.department != before.department) put(Organization.CONTENT_ITEM_TYPE, mapOf(
            Organization.COMPANY to after.company.ifBlank { null }, Organization.DEPARTMENT to after.department.ifBlank { null }))
        if (after.postal != before.postal || after.address != before.address) {
            // 宛名に使っていた住所（自宅を先に）を直す。なければ自宅として足す
            // (raw, data ID, 種類, 住所の文)
            val all = buildList {
                cr.query(Data.CONTENT_URI, arrayOf(Data.RAW_CONTACT_ID, Data._ID, Data.DATA2, StructuredPostal.FORMATTED_ADDRESS),
                    "${Data.MIMETYPE} = ? AND ${Data.RAW_CONTACT_ID} IN (${raws.joinToString(",")})", arrayOf(StructuredPostal.CONTENT_ITEM_TYPE), null)?.use { c ->
                    while (c.moveToNext()) add(listOf(c.getLong(0), c.getLong(1), c.getInt(2), c.getString(3).orEmpty()))
                }
            }
            val first = all.firstOrNull { it[2] == StructuredPostal.TYPE_HOME } ?: all.firstOrNull()
            // 同じ人がアカウントごとにいる（中身をそろえるアカウントなど）ときは、同じ住所をどのアカウントでもまとめて直す
            val target = if (first == null) emptyList() else all.filter { it == first || io.github.barista9409.meishi.contacts.ContactsReader.sameText(it[3] as String, first[3] as String) }
                .distinctBy { it[0] }.map { it[1] as Long }
            val street = after.address.filter { it.isNotBlank() }.joinToString(" ")
            val values = mapOf(
                StructuredPostal.FORMATTED_ADDRESS to null, StructuredPostal.REGION to null, StructuredPostal.CITY to null, StructuredPostal.NEIGHBORHOOD to null,
                StructuredPostal.STREET to street, StructuredPostal.POSTCODE to Atena.digits(after.postal).ifEmpty { null },
            )
            if (target.isNotEmpty()) put(StructuredPostal.CONTENT_ITEM_TYPE, values, only = target)
            // 住所がなければ、どのアカウントにも自宅として足す
            else raws.forEach { raw ->
                ops += ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.RAW_CONTACT_ID, raw).withValue(Data.MIMETYPE, StructuredPostal.CONTENT_ITEM_TYPE)
                    .withValue(StructuredPostal.TYPE, StructuredPostal.TYPE_HOME).apply { values.forEach { (k, v) -> withValue(k, v) } }.build()
            }
        }
        if (ops.isEmpty()) return true
        cr.applyBatch(ContactsContract.AUTHORITY, ops)
        return true
    }
}
