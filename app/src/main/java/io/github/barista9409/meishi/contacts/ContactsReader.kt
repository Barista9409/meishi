package io.github.barista9409.meishi.contacts

import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.CommonDataKinds.Website
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import io.github.barista9409.meishi.data.Normalizer
import io.github.barista9409.meishi.print.SamePerson

/**
 * 端末の連絡先（全アカウント）を読む。読むだけで、書き換えない。
 * Android は同じ人を、アカウントをまたいで1件（Contact）にまとめて見せるので、それに合わせる
 */
class ContactsReader(private val context: Context) {

    /** 連絡先のアカウント。type が null なら端末だけの連絡先 */
    data class Account(val type: String?, val name: String?) {
        val key: String get() = "${type.orEmpty()}/${name.orEmpty()}"
        val isDevice: Boolean get() = name.isNullOrEmpty() || DeviceContacts.isLocal(type, name)
        /** 画面に出す名前 */
        val label: String get() = when {
            isDevice -> "端末"
            type == ContactsSync.GOOGLE -> name!!
            else -> appName(type!!) ?: "$name（${type.substringAfterLast('.')}）"
        }
        /** 種類（一覧の下に小さく出す） */
        val kind: String get() = when {
            isDevice -> "この端末だけ"
            type == ContactsSync.GOOGLE -> "Google アカウント"
            else -> appName(type!!)?.let { "アプリ" } ?: type
        }
    }

    data class Person(
        val id: Long,
        val lookupKey: String,
        val name: String,
        val sortKey: String,
        val photo: String?,
        val starred: Boolean,
        val accounts: List<Account>,
        /** ラベル（Google の連絡先のラベル） */
        val labels: List<String>,
        val company: String,
        val phone: String,
        val email: String,
        /** 名刺から入れた連絡先なら、その名刺の uid */
        val cardUid: String?,
        val search: String,
        /** 全部の電話番号（数字だけ）とメール（同じ人かを見るため） */
        val ids: Set<String> = emptySet(),
    )

    data class Item(val kind: String, val value: String, val label: String)

    data class Detail(
        val person: Person,
        val nameKana: String,
        val department: String,
        val title: String,
        val phones: List<Item>,
        val emails: List<Item>,
        val addresses: List<Item>,
        val websites: List<String>,
        val events: List<Item>,
        val note: String,
    )

    /** 全部の連絡先（名前の順） */
    fun all(): List<Person> {
        val cr = context.contentResolver
        // 連絡先ごとのアカウント
        val accounts = mutableMapOf<Long, MutableSet<Account>>()
        val contactOfRaw = mutableMapOf<Long, Long>()
        cr.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.CONTACT_ID, RawContacts.ACCOUNT_TYPE, RawContacts.ACCOUNT_NAME, RawContacts._ID),
            "${RawContacts.DELETED} = 0 AND $NOT_EXCLUDED", null, null)?.use { c ->
            while (c.moveToNext()) { accounts.getOrPut(c.getLong(0)) { linkedSetOf() } += Account(c.getString(1), c.getString(2)); contactOfRaw[c.getLong(3)] = c.getLong(0) }
        }
        // 所属先・最初の電話・最初のメール・名刺の印・よみ
        val company = mutableMapOf<Long, String>(); val phone = mutableMapOf<Long, String>(); val email = mutableMapOf<Long, String>()
        val card = mutableMapOf<Long, String>(); val extra = mutableMapOf<Long, StringBuilder>()
        val labels = mutableMapOf<Long, MutableSet<String>>(); val ids = mutableMapOf<Long, MutableSet<String>>()
        cr.query(Data.CONTENT_URI, arrayOf(Data.CONTACT_ID, Data.MIMETYPE, Data.DATA1, Data.DATA9),
            "${Data.MIMETYPE} IN (?,?,?,?,?) AND $NOT_EXCLUDED",
            arrayOf(Organization.CONTENT_ITEM_TYPE, Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE, Note.CONTENT_ITEM_TYPE, StructuredName.CONTENT_ITEM_TYPE), null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0); val v = c.getString(2).orEmpty()
                val sb = extra.getOrPut(id) { StringBuilder() }
                when (c.getString(1)) {
                    Organization.CONTENT_ITEM_TYPE -> { if (v.isNotBlank()) company.putIfAbsent(id, v); sb.append(' ').append(v) }
                    Phone.CONTENT_ITEM_TYPE -> { phone.putIfAbsent(id, v); ids.getOrPut(id) { mutableSetOf() } += SamePerson.ids(listOf(v), emptyList()); sb.append(' ').append(v).append(' ').append(v.filter { it.isDigit() }) }
                    Email.CONTENT_ITEM_TYPE -> { email.putIfAbsent(id, v); ids.getOrPut(id) { mutableSetOf() } += SamePerson.ids(emptyList(), listOf(v)); sb.append(' ').append(v) }
                    Note.CONTENT_ITEM_TYPE -> {
                        MARK.find(v)?.let { card[id] = it.groupValues[1] }
                        // ラベルはメモのいちばん下のハッシュタグ
                        Tags.of(v).forEach { t -> labels.getOrPut(id) { sortedSetOf() } += t; sb.append(' ').append(t) }
                    }
                    // DATA9 = よみ（姓）。よみでも探せるように
                    StructuredName.CONTENT_ITEM_TYPE -> sb.append(' ').append(c.getString(3).orEmpty())
                }
            }
        }
        val out = mutableListOf<Person>()
        cr.query(Contacts.CONTENT_URI, arrayOf(Contacts._ID, Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY, Contacts.SORT_KEY_PRIMARY,
            Contacts.PHOTO_THUMBNAIL_URI, Contacts.STARRED), null, null, "${Contacts.SORT_KEY_PRIMARY} COLLATE LOCALIZED")?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                // Google Meet の連絡先しかない人は出さない
                if (id !in accounts) continue
                val name = c.getString(2).orEmpty()
                out += Person(
                    id = id, lookupKey = c.getString(1).orEmpty(), name = name, sortKey = c.getString(3).orEmpty().ifEmpty { name },
                    photo = c.getString(4), starred = c.getInt(5) == 1,
                    accounts = accounts[id]?.toList().orEmpty(), labels = labels[id]?.toList().orEmpty(),
                    company = company[id].orEmpty(), phone = phone[id].orEmpty(), email = email[id].orEmpty(), cardUid = card[id],
                    search = Normalizer.forSearch("$name ${c.getString(3).orEmpty()} ${extra[id] ?: ""}"),
                    ids = ids[id].orEmpty(),
                )
            }
        }
        return out
    }

    fun detail(id: Long): Detail? {
        val person = all().firstOrNull { it.id == id } ?: return null
        val phones = mutableListOf<Item>(); val emails = mutableListOf<Item>(); val addresses = mutableListOf<Item>()
        val websites = mutableListOf<String>(); val events = mutableListOf<Item>()
        var kana = ""; var department = ""; var title = ""; var note = ""
        val res = context.resources
        context.contentResolver.query(Data.CONTENT_URI, null, "${Data.CONTACT_ID} = ? AND $NOT_EXCLUDED", arrayOf(id.toString()), null)?.use { c ->
            val mime = c.getColumnIndexOrThrow(Data.MIMETYPE)
            fun s(col: String) = c.getColumnIndex(col).takeIf { it >= 0 }?.let { c.getString(it) }.orEmpty()
            fun i(col: String) = c.getColumnIndex(col).takeIf { it >= 0 }?.let { c.getInt(it) } ?: 0
            while (c.moveToNext()) when (c.getString(mime)) {
                Phone.CONTENT_ITEM_TYPE -> s(Phone.NUMBER).takeIf { it.isNotBlank() }?.let { n ->
                    if (phones.none { it.value.filter(Char::isDigit) == n.filter(Char::isDigit) })
                        phones += Item("phone", n, Phone.getTypeLabel(res, i(Phone.TYPE), s(Phone.LABEL)).toString())
                }
                Email.CONTENT_ITEM_TYPE -> s(Email.ADDRESS).takeIf { it.isNotBlank() }?.let { e ->
                    if (emails.none { it.value.equals(e, true) }) emails += Item("email", e, Email.getTypeLabel(res, i(Email.TYPE), s(Email.LABEL)).toString())
                }
                // 同じ人がアカウントごとにいると（中身をそろえるアカウントなど）、同じ住所が2回来るので1つにする
                StructuredPostal.CONTENT_ITEM_TYPE -> s(StructuredPostal.FORMATTED_ADDRESS).takeIf { it.isNotBlank() && addresses.none { a -> sameText(a.value, it) } }?.let {
                    addresses += Item("address", it, StructuredPostal.getTypeLabel(res, i(StructuredPostal.TYPE), s(StructuredPostal.LABEL)).toString())
                }
                Website.CONTENT_ITEM_TYPE -> s(Website.URL).takeIf { it.isNotBlank() }?.let { if (it !in websites) websites += it }
                Event.CONTENT_ITEM_TYPE -> s(Event.START_DATE).takeIf { it.isNotBlank() && events.none { e -> e.value == it } }?.let {
                    events += Item("event", it, if (i(Event.TYPE) == Event.TYPE_BIRTHDAY) "誕生日" else Event.getTypeLabel(res, i(Event.TYPE), s(Event.LABEL)).toString())
                }
                StructuredName.CONTENT_ITEM_TYPE -> if (kana.isEmpty()) kana = listOf(s(StructuredName.PHONETIC_FAMILY_NAME), s(StructuredName.PHONETIC_GIVEN_NAME)).filter { it.isNotBlank() }.joinToString(" ")
                Organization.CONTENT_ITEM_TYPE -> { if (department.isEmpty()) department = s(Organization.DEPARTMENT); if (title.isEmpty()) title = s(Organization.TITLE) }
                Note.CONTENT_ITEM_TYPE -> Tags.body(s(Note.NOTE)).replace(MARK, "").trim().takeIf { it.isNotBlank() && !it.startsWith("「名刺と連絡先」アプリから") && !it.startsWith("「Contacts」アプリの名刺から") && !it.startsWith("名刺管理アプリから") }?.let { note = it }
            }
        }
        return Detail(person, kana, department, title, phones, emails, addresses, websites, events, note)
    }

    /** 名刺の uid から、その名刺を入れた連絡先を探す */
    fun findByCard(uid: String): Long? = context.contentResolver.query(
        Data.CONTENT_URI, arrayOf(Data.CONTACT_ID), "${Data.MIMETYPE} = ? AND ${Note.NOTE} LIKE ?",
        arrayOf(Note.CONTENT_ITEM_TYPE, "%[meishi:$uid]%"), null,
    )?.use { if (it.moveToFirst()) it.getLong(0) else null }

    companion object {
        /**
         * まったく扱わない連絡先の種類：Google Meet（tachyon）が自動で作るもの。
         * 本人が使っていないので、画面・同期・バックアップのどこにも出さない
         */
        fun isExcluded(type: String?) = type != null && "tachyon" in type
        private val NOT_EXCLUDED = "(${RawContacts.ACCOUNT_TYPE} IS NULL OR ${RawContacts.ACCOUNT_TYPE} NOT LIKE '%tachyon%')"

        /** よく見るアプリのアカウントの名前 */
        fun appName(type: String): String? = when {
            "tachyon" in type -> "Google Meet"
            "whatsapp" in type -> "WhatsApp"
            "naver.line" in type -> "LINE"
            "telegram" in type -> "Telegram"
            "signal" in type -> "Signal"
            "skype" in type -> "Skype"
            "facebook" in type -> "Facebook"
            "viber" in type -> "Viber"
            "exchange" in type || "eas" == type.substringAfterLast('.') -> "Exchange"
            else -> null
        }

        /** 空白・改行・句読点と全角半角の違いを除いて同じ文か（同じ住所を2回出さないため） */
        internal fun sameText(a: String, b: String): Boolean {
            fun k(v: String) = java.text.Normalizer.normalize(v, java.text.Normalizer.Form.NFKC).lowercase().filter { it.isLetterOrDigit() }
            return k(a) == k(b)
        }

        private val MARK = Regex("""\[meishi:([^\]\s]+)]""")

        fun canRead(context: Context) = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

        /** 端末の連絡先アプリでこの人を開く（細かい編集はそちらで） */
        fun viewUri(p: Person) = Contacts.getLookupUri(p.id, p.lookupKey)
    }
}
