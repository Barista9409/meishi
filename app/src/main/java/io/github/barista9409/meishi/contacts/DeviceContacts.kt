package io.github.barista9409.meishi.contacts

import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Relation
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.CommonDataKinds.Website
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.Groups
import android.provider.ContactsContract.RawContacts
import io.github.barista9409.meishi.contacts.ContactData.Companion.ADDRESS_TYPES
import io.github.barista9409.meishi.contacts.ContactData.Companion.EMAIL_TYPES
import io.github.barista9409.meishi.contacts.ContactData.Companion.EVENT_TYPES
import io.github.barista9409.meishi.contacts.ContactData.Companion.PHONE_TYPES
import io.github.barista9409.meishi.contacts.ContactData.Companion.RELATION_TYPES
import io.github.barista9409.meishi.contacts.ContactData.Companion.WEBSITE_TYPES
import io.github.barista9409.meishi.contacts.ContactData.Companion.typeName
import io.github.barista9409.meishi.contacts.ContactData.Companion.typeNumber

/**
 * 端末の連絡先を、アカウントごとの1件（RawContact）の単位で読み書きする（GitHub との同期用）。
 * 書き換えるのは ContactData にある項目だけで、写真・着信音などはそのまま残す
 */
class DeviceContacts(private val context: Context) {
    private val cr: ContentResolver get() = context.contentResolver

    /** 連絡先のアカウント。type が null なら端末だけの連絡先 */
    data class Acc(val type: String?, val name: String?) {
        /** 通話・メッセージのアプリ（Google Meet・WhatsApp・LINE など）が自動で作る連絡先のアカウント */
        val isApp: Boolean get() = type != null && ContactsReader.appName(type)?.let { it != "Exchange" } == true
        /** 画面に出す名前 */
        val label: String get() = when {
            folder == DEVICE -> DEVICE
            type == ContactsSync.GOOGLE -> name.orEmpty()
            else -> ContactsReader.appName(type!!) ?: folder
        }
        /** GitHub のフォルダ名 */
        val folder: String get() = when {
            isLocal(type, name) -> DEVICE
            type == ContactsSync.GOOGLE -> ContactData.safeName(name.orEmpty())
            else -> ContactData.safeName("${name.orEmpty()}（$type）")
        }
    }

    /** 端末の1件。sourceId は Google などが付ける ID（同期が済むまで null） */
    data class Raw(val rawId: Long, val acc: Acc, val sourceId: String?, val data: ContactData)

    /**
     * 書き込める連絡先を全部読む。他のアプリが読むだけで作る連絡先（メッセージアプリなど）と SIM は除く
     */
    fun readAll(only: Collection<Long>? = null): List<Raw> {
        if (only != null && only.isEmpty()) return emptyList()
        val inRaw = only?.let { " AND ${RawContacts._ID} IN (${it.joinToString(",")})" }.orEmpty()
        val inData = only?.let { " AND ${Data.RAW_CONTACT_ID} IN (${it.joinToString(",")})" }.orEmpty()
        val readOnly = readOnlyTypes()
        val raws = mutableMapOf<Long, Triple<Acc, String?, Pair<Boolean, Long>>>()
        cr.query(
            RawContacts.CONTENT_URI,
            arrayOf(RawContacts._ID, RawContacts.ACCOUNT_TYPE, RawContacts.ACCOUNT_NAME, RawContacts.SOURCE_ID, RawContacts.STARRED, RawContacts.CONTACT_ID),
            "${RawContacts.DELETED} = 0$inRaw", null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val type = c.getString(1)
                if (type != null && (type in readOnly || type.contains("sim", ignoreCase = true) || ContactsReader.isExcluded(type))) continue
                raws[c.getLong(0)] = Triple(Acc(type, c.getString(2)), c.getString(3), (c.getInt(4) == 1) to c.getLong(5))
            }
        }
        if (raws.isEmpty()) return emptyList()
        val updated = mutableMapOf<Long, Long>()
        cr.query(Contacts.CONTENT_URI, arrayOf(Contacts._ID, Contacts.CONTACT_LAST_UPDATED_TIMESTAMP), null, null, null)?.use { c ->
            while (c.moveToNext()) updated[c.getLong(0)] = c.getLong(1)
        }
        val groupTitles = userGroups()
        val b = mutableMapOf<Long, Builder>()
        cr.query(
            Data.CONTENT_URI,
            arrayOf(Data.RAW_CONTACT_ID, Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3, Data.DATA4, Data.DATA5, Data.DATA6,
                Data.DATA7, Data.DATA8, Data.DATA9, Data.DATA10),
            "${Data.MIMETYPE} IN (${MANAGED.joinToString(",") { "?" }})$inData", MANAGED, null,
        )?.use { c ->
            fun s(i: Int) = c.getString(i)?.trim().orEmpty()
            fun n(i: Int) = if (c.isNull(i)) 0 else c.getInt(i)
            while (c.moveToNext()) {
                val raw = c.getLong(0)
                if (raw !in raws) continue
                val x = b.getOrPut(raw) { Builder() }
                when (c.getString(1)) {
                    // DATA1 表示名・2 名・3 姓・4 敬称・5 ミドル・6 接尾・7 よみ（名）・9 よみ（姓）（列の番号は DATA の番号 + 1）
                    StructuredName.CONTENT_ITEM_TYPE -> if (x.name == null) x.name = listOf(s(2), s(3), s(4), s(5), s(6), s(7), s(8), s(10))
                    Organization.CONTENT_ITEM_TYPE -> ContactData.Org(s(2), s(9), s(6), s(5)).let { if (it.company.isNotEmpty() || it.department.isNotEmpty() || it.title.isNotEmpty()) x.orgs += it }
                    Phone.CONTENT_ITEM_TYPE -> s(2).takeIf { it.isNotEmpty() }?.let { x.phones += ContactData.Typed(it, typeName(PHONE_TYPES, n(3)), s(4)) }
                    Email.CONTENT_ITEM_TYPE -> s(2).takeIf { it.isNotEmpty() }?.let { x.emails += ContactData.Typed(it, typeName(EMAIL_TYPES, n(3)), s(4)) }
                    // DATA1 まとめた住所・4 番地・7 市区町村・8 都道府県・9 郵便番号・10 国
                    StructuredPostal.CONTENT_ITEM_TYPE -> ContactData.Address(s(2), s(10), s(9), s(8), s(5), s(11), typeName(ADDRESS_TYPES, n(3)), s(4))
                        .let { if (it.formatted.isNotEmpty() || it.street.isNotEmpty() || it.city.isNotEmpty()) x.addresses += it }
                    Website.CONTENT_ITEM_TYPE -> s(2).takeIf { it.isNotEmpty() }?.let { x.websites += ContactData.Typed(it, typeName(WEBSITE_TYPES, n(3)), s(4)) }
                    Event.CONTENT_ITEM_TYPE -> s(2).takeIf { it.isNotEmpty() }?.let { x.events += ContactData.Typed(it, typeName(EVENT_TYPES, n(3)), s(4)) }
                    Relation.CONTENT_ITEM_TYPE -> s(2).takeIf { it.isNotEmpty() }?.let { x.relations += ContactData.Typed(it, typeName(RELATION_TYPES, n(3)), s(4)) }
                    Nickname.CONTENT_ITEM_TYPE -> if (x.nickname.isEmpty()) x.nickname = s(2)
                    Note.CONTENT_ITEM_TYPE -> if (x.note.isEmpty()) x.note = s(2)
                    GroupMembership.CONTENT_ITEM_TYPE -> groupTitles[c.getLong(2)]?.let { x.groups += it }
                }
            }
        }
        // まだ付けていない（Google に届くのを待っている）ラベルも付いているものとして扱う
        LabelQueue(context).all().forEach { (raw, t) -> if (raw in raws) b.getOrPut(raw) { Builder() }.groups += t }
        return raws.map { (raw, info) ->
            val x = b[raw] ?: Builder()
            val nm = x.name ?: List(8) { "" }
            val mark = ContactsSync.MARK.find(x.note)?.groupValues?.get(1)
            Raw(raw, info.first, info.second, ContactData(
                id = "", name = nm[0], givenName = nm[1], familyName = nm[2], prefix = nm[3], middleName = nm[4], suffix = nm[5],
                givenNameKana = nm[6], familyNameKana = nm[7], nickname = x.nickname,
                organizations = x.orgs, phones = x.phones, emails = x.emails, addresses = x.addresses, websites = x.websites,
                events = x.events, relations = x.relations,
                // 名刺から入れた連絡先のメモは、アプリの説明だけなので入れない
                note = if (mark != null) "" else x.note,
                groups = x.groups.distinct().sorted(), starred = info.third.first, cardUid = mark,
                updatedAt = updated[info.third.second] ?: 0,
            ))
        }
    }

    private class Builder {
        var name: List<String>? = null
        var nickname = ""; var note = ""
        val orgs = mutableListOf<ContactData.Org>(); val phones = mutableListOf<ContactData.Typed>(); val emails = mutableListOf<ContactData.Typed>()
        val addresses = mutableListOf<ContactData.Address>(); val websites = mutableListOf<ContactData.Typed>()
        val events = mutableListOf<ContactData.Typed>(); val relations = mutableListOf<ContactData.Typed>(); val groups = mutableListOf<String>()
    }

    /** 読むだけのアカウントの種類（連絡先を GitHub に出さず、書き込みもしない） */
    fun readOnlyTypes(): Set<String> = ContentResolver.getSyncAdapterTypes()
        .filter { it.authority == ContactsContract.AUTHORITY && !it.supportsUploading() }.map { it.accountType }
        .filter { !isLocal(it, null) }.toSet()


    /** 本人が作ったグループ（ID → 名前）。「マイコンタクト」などの決まったグループは除く */
    private fun userGroups(): Map<Long, String> = Labels.titles(cr)

    /** 今ある連絡先のアカウント（フォルダ名 → アカウント）。連絡先がまだないアカウントも、グループがあれば入る */
    fun accounts(): Map<String, Acc> {
        val readOnly = readOnlyTypes()
        val out = linkedMapOf(DEVICE to Acc(null, null))
        var local = false
        fun add(type: String?, name: String?) {
            if (type == null || type in readOnly || type.contains("sim", true) || ContactsReader.isExcluded(type)) return
            // 機種の「端末」のアカウント（Samsung など）があれば、端末にはそちらへ入れる
            if (isLocal(type, name)) { if (!local) { out[DEVICE] = Acc(type, name); local = true }; return }
            if (name == null) return
            Acc(type, name).let { out[it.folder] = it }
        }
        cr.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.ACCOUNT_TYPE, RawContacts.ACCOUNT_NAME), "${RawContacts.DELETED} = 0", null, null)
            ?.use { c -> while (c.moveToNext()) add(c.getString(0), c.getString(1)) }
        cr.query(Groups.CONTENT_URI, arrayOf(Groups.ACCOUNT_TYPE, Groups.ACCOUNT_NAME), null, null, null)
            ?.use { c -> while (c.moveToNext()) add(c.getString(0), c.getString(1)) }
        runCatching { android.accounts.AccountManager.get(context).getAccountsByType(ContactsSync.GOOGLE).forEach { add(it.type, it.name) } }
        return out
    }

    fun exists(raw: Long): Boolean = cr.query(RawContacts.CONTENT_URI, arrayOf(RawContacts._ID),
        "${RawContacts._ID} = ? AND ${RawContacts.DELETED} = 0", arrayOf(raw.toString()), null)?.use { it.count > 0 } ?: false

    /** 新しく作る。作った RawContact の ID を返す */
    fun insert(acc: Acc, d: ContactData): Long {
        val ops = arrayListOf(
            ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_TYPE, acc.type).withValue(RawContacts.ACCOUNT_NAME, acc.name)
                .withValue(RawContacts.STARRED, if (d.starred) 1 else 0).build(),
        )
        val later = mutableListOf<String>()
        ops += rows(acc, d, later) { it.withValueBackReference(Data.RAW_CONTACT_ID, 0) }
        if (acc.type == ContactsSync.GOOGLE) myContacts(acc)?.let { g ->
            ops += ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0)
                .withValue(Data.MIMETYPE, GroupMembership.CONTENT_ITEM_TYPE).withValue(GroupMembership.GROUP_ROW_ID, g).build()
        }
        val res = cr.applyBatch(ContactsContract.AUTHORITY, ops)
        val raw = ContentUris.parseId(res[0].uri!!)
        LabelQueue(context).replace(raw, later)
        if (later.isNotEmpty()) LabelQueue.schedule(context)
        return raw
    }

    /** 中身を書き直す（このアプリが扱う項目の行だけ消して入れ直す） */
    fun update(raw: Long, acc: Acc, d: ContactData) {
        val user = userGroups().keys
        val ops = arrayListOf(
            ContentProviderOperation.newDelete(Data.CONTENT_URI)
                .withSelection("${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} IN (${WRITTEN.joinToString(",") { "?" }})", arrayOf(raw.toString()) + WRITTEN)
                .build(),
        )
        // ラベルは本人が作ったものだけ入れ直す（「マイコンタクト」などはそのまま）
        if (user.isNotEmpty()) ops += ContentProviderOperation.newDelete(Data.CONTENT_URI)
            .withSelection("${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ? AND ${GroupMembership.GROUP_ROW_ID} IN (${user.joinToString(",")})",
                arrayOf(raw.toString(), GroupMembership.CONTENT_ITEM_TYPE)).build()
        val later = mutableListOf<String>()
        ops += rows(acc, d, later) { it.withValue(Data.RAW_CONTACT_ID, raw) }
        ops += ContentProviderOperation.newUpdate(ContentUris.withAppendedId(RawContacts.CONTENT_URI, raw))
            .withValue(RawContacts.STARRED, if (d.starred) 1 else 0).build()
        cr.applyBatch(ContactsContract.AUTHORITY, ops)
        LabelQueue(context).replace(raw, later)
        if (later.isNotEmpty()) LabelQueue.schedule(context)
    }

    fun delete(raw: Long) {
        cr.delete(ContentUris.withAppendedId(RawContacts.CONTENT_URI, raw), null, null)
    }

    private fun myContacts(acc: Acc): Long? = cr.query(
        Groups.CONTENT_URI, arrayOf(Groups._ID),
        "${Groups.ACCOUNT_TYPE} = ? AND ${Groups.ACCOUNT_NAME} = ? AND ${Groups.SYSTEM_ID} = ? AND ${Groups.DELETED} = 0",
        arrayOf(acc.type, acc.name, "Contacts"), null,
    )?.use { if (it.moveToFirst()) it.getLong(0) else null }

    /** ラベルの ID。なければ作る */
    fun group(acc: Acc, title: String): Long {
        val sel = StringBuilder("${Groups.TITLE} = ? AND ${Labels.USER_GROUP} AND ")
        val args = mutableListOf(title)
        if (acc.type == null) sel.append("${Groups.ACCOUNT_TYPE} IS NULL") else { sel.append("${Groups.ACCOUNT_TYPE} = ? AND ${Groups.ACCOUNT_NAME} = ?"); args += acc.type; args += acc.name.orEmpty() }
        cr.query(Groups.CONTENT_URI, arrayOf(Groups._ID), sel.toString(), args.toTypedArray(), null)?.use { if (it.moveToFirst()) return it.getLong(0) }
        val v = ContentValues().apply {
            put(Groups.TITLE, title); put(Groups.GROUP_VISIBLE, 1)
            put(Groups.ACCOUNT_TYPE, acc.type); put(Groups.ACCOUNT_NAME, acc.name)
        }
        return ContentUris.parseId(cr.insert(Groups.CONTENT_URI, v)!!)
    }

    private fun rows(acc: Acc, d: ContactData, later: MutableList<String>, link: (ContentProviderOperation.Builder) -> ContentProviderOperation.Builder): List<ContentProviderOperation> {
        val out = mutableListOf<ContentProviderOperation>()
        fun row(mime: String, vararg values: Pair<String, Any?>) {
            val b = link(ContentProviderOperation.newInsert(Data.CONTENT_URI)).withValue(Data.MIMETYPE, mime)
            values.forEach { (k, v) -> if (v != null && v != "") b.withValue(k, v) }
            out += b.build()
        }
        fun typed(mime: String, valueKey: String, map: Map<Int, String>, list: List<ContactData.Typed>, typeKey: String, labelKey: String) = list.forEach { t ->
            val (n, label) = typeNumber(map, t.type, t.label)
            row(mime, valueKey to t.value, typeKey to n, labelKey to label)
        }
        if (listOf(d.name, d.familyName, d.givenName, d.middleName, d.prefix, d.suffix, d.familyNameKana, d.givenNameKana).any { it.isNotBlank() }) {
            row(StructuredName.CONTENT_ITEM_TYPE,
                StructuredName.DISPLAY_NAME to d.name.ifBlank { null }, StructuredName.FAMILY_NAME to d.familyName, StructuredName.GIVEN_NAME to d.givenName,
                StructuredName.MIDDLE_NAME to d.middleName, StructuredName.PREFIX to d.prefix, StructuredName.SUFFIX to d.suffix,
                StructuredName.PHONETIC_FAMILY_NAME to d.familyNameKana, StructuredName.PHONETIC_GIVEN_NAME to d.givenNameKana)
        }
        if (d.nickname.isNotBlank()) row(Nickname.CONTENT_ITEM_TYPE, Nickname.NAME to d.nickname)
        d.organizations.forEach { o ->
            row(Organization.CONTENT_ITEM_TYPE, Organization.TYPE to Organization.TYPE_WORK, Organization.COMPANY to o.company,
                Organization.PHONETIC_NAME to o.companyKana, Organization.DEPARTMENT to o.department, Organization.TITLE to o.title)
        }
        typed(Phone.CONTENT_ITEM_TYPE, Phone.NUMBER, PHONE_TYPES, d.phones, Phone.TYPE, Phone.LABEL)
        typed(Email.CONTENT_ITEM_TYPE, Email.ADDRESS, EMAIL_TYPES, d.emails, Email.TYPE, Email.LABEL)
        d.addresses.forEach { a ->
            val (n, label) = typeNumber(ADDRESS_TYPES, a.type, a.label)
            row(StructuredPostal.CONTENT_ITEM_TYPE, StructuredPostal.TYPE to n, StructuredPostal.LABEL to label,
                StructuredPostal.FORMATTED_ADDRESS to a.formatted.ifBlank { listOf(a.postalCode, a.region, a.city, a.street).filter { it.isNotBlank() }.joinToString(" ") },
                StructuredPostal.POSTCODE to a.postalCode, StructuredPostal.REGION to a.region, StructuredPostal.CITY to a.city,
                StructuredPostal.STREET to a.street, StructuredPostal.COUNTRY to a.country)
        }
        typed(Website.CONTENT_ITEM_TYPE, Website.URL, WEBSITE_TYPES, d.websites, Website.TYPE, Website.LABEL)
        typed(Event.CONTENT_ITEM_TYPE, Event.START_DATE, EVENT_TYPES, d.events, Event.TYPE, Event.LABEL)
        typed(Relation.CONTENT_ITEM_TYPE, Relation.NAME, RELATION_TYPES, d.relations, Relation.TYPE, Relation.LABEL)
        if (d.note.isNotBlank()) row(Note.CONTENT_ITEM_TYPE, Note.NOTE to d.note)
        d.groups.distinct().forEach { title ->
            // Google にまだ届いていない新しいラベルには、すぐには入れない（入れると Google の同期で人が消える）。LabelQueue で届いてから入れる
            runCatching { group(acc, title) }.getOrNull()?.let {
                if (LabelQueue.ready(cr, it)) row(GroupMembership.CONTENT_ITEM_TYPE, GroupMembership.GROUP_ROW_ID to it) else later += title
            }
        }
        return out
    }

    companion object {
        const val DEVICE = "端末"

        /** 機種ごとの「端末に保存」のアカウント（Google などに同期しない連絡先） */
        private val LOCAL_TYPES = setOf(
            "vnd.sec.contact.phone", "com.android.huawei.phone", "com.android.localphone", "com.sonyericsson.localcontacts",
            "com.htc.android.pcsc", "Local Phone Account", "com.oppo.contacts.device", "com.local.contacts",
        )

        fun isLocal(type: String?, name: String?): Boolean =
            type == null || type in LOCAL_TYPES || (name != null && name == type) || type.contains("localcontact", true) || type.contains("localphone", true)
        private val WRITTEN = arrayOf(
            StructuredName.CONTENT_ITEM_TYPE, Nickname.CONTENT_ITEM_TYPE, Organization.CONTENT_ITEM_TYPE, Phone.CONTENT_ITEM_TYPE,
            Email.CONTENT_ITEM_TYPE, StructuredPostal.CONTENT_ITEM_TYPE, Website.CONTENT_ITEM_TYPE, Event.CONTENT_ITEM_TYPE,
            Relation.CONTENT_ITEM_TYPE, Note.CONTENT_ITEM_TYPE,
        )
        private val MANAGED = WRITTEN + GroupMembership.CONTENT_ITEM_TYPE
    }
}
