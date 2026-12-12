package io.github.barista9409.meishi.contacts

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.CommonDataKinds.Website
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.Groups
import android.provider.ContactsContract.RawContacts
import androidx.core.content.ContextCompat
import io.github.barista9409.meishi.Settings
import io.github.barista9409.meishi.data.Card
import io.github.barista9409.meishi.data.CardRepository
import org.json.JSONObject

/**
 * 「連絡先に入れる」をオンにした名刺を、本人が選んだ Google アカウントの連絡先に入れる。
 * 名刺 → 連絡先の一方通行：名刺を直すと連絡先も直し、オフにしたり名刺を消したりすると連絡先から消す。
 * 入れるのは名前・所属先・部署・役職・電話・メール・住所・URL だけ（メモ・タグ・画像は入れない）。
 *
 * どの連絡先がどの名刺かは、連絡先のメモの最後の行「[meishi:名刺の uid]」で見分ける
 * （Google に同期されるので、機種変更しても同じ人が2件にならない）
 */
class ContactsSync(private val context: Context) {
    private val settings = Settings(context)
    private val repo = CardRepository(context)
    /** 前に書いた中身（uid → 中身の要約）。同じなら書き直さない。端末の中だけ */
    private val written = context.getSharedPreferences("contacts_written", Context.MODE_PRIVATE)

    data class Result(val added: Int, val updated: Int, val removed: Int, val turnedOff: Int)

    fun allowed(): Boolean = hasPermission(context)

    suspend fun run(): Result? {
        val default = settings.contactsAccount
        if (!allowed()) return null
        val cards = repo.getAll()
        // 名刺ごとに入れる先（選んでいなければ設定のアカウント）
        fun target(c: Card) = c.contactsAccount.ifEmpty { default }
        val linked = linked(null)
        if (default.isEmpty() && cards.none { it.inContacts && it.contactsAccount.isNotEmpty() } && linked.isEmpty()) return null
        var added = 0; var updated = 0; var removed = 0; var turnedOff = 0
        val on = mutableSetOf<String>()
        for (c in cards.filter { it.inContacts }) {
            val account = target(c)
            if (account.isEmpty()) continue
            on += c.uid
            val key = "$account|${summary(c)}"
            val now = linked[c.uid]
            when {
                now == null && written.contains(c.uid) -> {
                    // この端末で入れたのに、連絡先アプリで消された：本人の操作に合わせてオフにする
                    written.edit().remove(c.uid).apply()
                    repo.save(c.copy(inContacts = false)); turnedOff++; on -= c.uid
                }
                now == null -> { insert(account, c); written.edit().putString(c.uid, key).apply(); added++ }
                // 入れる先を変えた：前のアカウントから消して、新しいほうへ入れる
                now.second != account -> { delete(now.first); insert(account, c); written.edit().putString(c.uid, key).apply(); updated++ }
                written.getString(c.uid, null) != key -> { update(now.first, c); written.edit().putString(c.uid, key).apply(); updated++ }
            }
        }
        for ((uid, raw) in linked) if (uid !in on) { delete(raw.first); removed++ }
        written.all.keys.filter { it !in on }.forEach { written.edit().remove(it).apply() }
        return Result(added, updated, removed, turnedOff)
    }

    /** アカウントを変えるとき：前のアカウントから、このアプリが入れた連絡先（入れる先を選んでいない名刺の分）を全部消す */
    suspend fun removeAll(account: String): Int {
        if (account.isEmpty() || !allowed()) return 0
        val chosen = repo.getAll().filter { it.contactsAccount == account }.map { it.uid }.toSet()
        val linked = linked(account).filterKeys { it !in chosen }
        linked.values.forEach { delete(it.first) }
        linked.keys.forEach { written.edit().remove(it).apply() }
        return linked.size
    }

    /** 入れられる先（端末にある Google アカウント） */
    fun accounts(): List<String> {
        val out = sortedSetOf<String>()
        runCatching {
            android.accounts.AccountManager.get(context).getAccountsByType(GOOGLE).forEach { out += it.name }
        }
        if (allowed()) {
            context.contentResolver.query(Groups.CONTENT_URI, arrayOf(Groups.ACCOUNT_NAME), "${Groups.ACCOUNT_TYPE} = ?", arrayOf(GOOGLE), null)
                ?.use { c -> while (c.moveToNext()) c.getString(0)?.takeIf { it.isNotEmpty() }?.let { out += it } }
        }
        return out.toList()
    }

    /** このアプリが入れた連絡先（uid → RawContact の ID とアカウント）。account が null なら全部の Google アカウント。消された印のものは除く */
    private fun linked(account: String?): Map<String, Pair<Long, String>> {
        val out = mutableMapOf<String, Pair<Long, String>>()
        val sel = StringBuilder("${Data.MIMETYPE} = ? AND ${RawContacts.ACCOUNT_TYPE} = ? AND ${Note.NOTE} LIKE ?")
        val args = mutableListOf(Note.CONTENT_ITEM_TYPE, GOOGLE, "%[meishi:%")
        if (account != null) { sel.append(" AND ${RawContacts.ACCOUNT_NAME} = ?"); args += account }
        context.contentResolver.query(
            Data.CONTENT_URI, arrayOf(Data.RAW_CONTACT_ID, Note.NOTE, RawContacts.ACCOUNT_NAME), sel.toString(), args.toTypedArray(), null,
        )?.use { c ->
            while (c.moveToNext()) {
                val uid = MARK.find(c.getString(1).orEmpty())?.groupValues?.get(1) ?: continue
                out[uid] = c.getLong(0) to c.getString(2).orEmpty()
            }
        }
        if (out.isEmpty()) return out
        // 消したばかりの連絡先（Google への同期待ち）は数えない
        val alive = mutableSetOf<Long>()
        context.contentResolver.query(
            RawContacts.CONTENT_URI, arrayOf(RawContacts._ID),
            "${RawContacts._ID} IN (${out.values.joinToString(",") { it.first.toString() }}) AND ${RawContacts.DELETED} = 0", null, null,
        )?.use { c -> while (c.moveToNext()) alive += c.getLong(0) }
        return out.filterValues { it.first in alive }
    }

    private fun insert(account: String, c: Card) {
        val ops = arrayListOf(
            ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_TYPE, GOOGLE).withValue(RawContacts.ACCOUNT_NAME, account).build(),
        )
        ops += rows(c) { it.withValueBackReference(Data.RAW_CONTACT_ID, 0) }
        // Google の「連絡先」グループに入れる（入れないと「その他の連絡先」扱いで一覧に出ないことがある）
        myContactsGroup(account)?.let { g ->
            ops += ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0)
                .withValue(Data.MIMETYPE, GroupMembership.CONTENT_ITEM_TYPE).withValue(GroupMembership.GROUP_ROW_ID, g).build()
        }
        context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
    }

    /** このアプリが書く種類の行だけ消して書き直す（本人が連絡先アプリで足した写真・誕生日などは残す） */
    private fun update(raw: Long, c: Card) {
        // 本人が付けたラベル（メモのいちばん下のハッシュタグ）は残す
        val tags = context.contentResolver.query(Data.CONTENT_URI, arrayOf(Note.NOTE), "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
            arrayOf(raw.toString(), Note.CONTENT_ITEM_TYPE), null)?.use { if (it.moveToFirst()) Tags.of(it.getString(0)) else emptyList() }.orEmpty()
        val ops = arrayListOf(
            ContentProviderOperation.newDelete(Data.CONTENT_URI)
                .withSelection("${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} IN (${MANAGED.joinToString(",") { "?" }})", arrayOf(raw.toString()) + MANAGED)
                .build(),
        )
        ops += rows(c, tags) { it.withValue(Data.RAW_CONTACT_ID, raw) }
        context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
    }

    /** 連絡先から消す（Google にも消したことが同期される） */
    private fun delete(raw: Long) {
        context.contentResolver.delete(ContentUris.withAppendedId(RawContacts.CONTENT_URI, raw), null, null)
    }

    private fun myContactsGroup(account: String): Long? = context.contentResolver.query(
        Groups.CONTENT_URI, arrayOf(Groups._ID),
        "${Groups.ACCOUNT_TYPE} = ? AND ${Groups.ACCOUNT_NAME} = ? AND ${Groups.SYSTEM_ID} = ? AND ${Groups.DELETED} = 0",
        arrayOf(GOOGLE, account, "Contacts"), null,
    )?.use { if (it.moveToFirst()) it.getLong(0) else null }

    private fun rows(c: Card, tags: List<String> = emptyList(), link: (ContentProviderOperation.Builder) -> ContentProviderOperation.Builder): List<ContentProviderOperation> {
        val out = mutableListOf<ContentProviderOperation>()
        fun row(mime: String, vararg values: Pair<String, Any?>) {
            val b = link(ContentProviderOperation.newInsert(Data.CONTENT_URI)).withValue(Data.MIMETYPE, mime)
            values.forEach { (k, v) -> if (v != null) b.withValue(k, v) }
            out += b.build()
        }
        val n = nameParts(c.name); val k = nameParts(c.nameKana)
        if (c.name.isNotBlank() || c.nameKana.isNotBlank()) {
            row(
                StructuredName.CONTENT_ITEM_TYPE,
                StructuredName.DISPLAY_NAME to c.name.trim().ifEmpty { null },
                StructuredName.FAMILY_NAME to n?.first, StructuredName.GIVEN_NAME to n?.second,
                StructuredName.PHONETIC_FAMILY_NAME to (k?.first ?: c.nameKana.trim().ifEmpty { null }),
                StructuredName.PHONETIC_GIVEN_NAME to k?.second,
            )
        }
        if (c.company.isNotBlank() || c.department.isNotBlank() || c.title.isNotBlank()) {
            row(
                Organization.CONTENT_ITEM_TYPE, Organization.TYPE to Organization.TYPE_WORK,
                Organization.COMPANY to c.company.trim().ifEmpty { null }, Organization.PHONETIC_NAME to c.companyKana.trim().ifEmpty { null },
                Organization.DEPARTMENT to c.department.trim().ifEmpty { null }, Organization.TITLE to c.title.trim().ifEmpty { null },
            )
        }
        split(c.phone).forEach { row(Phone.CONTENT_ITEM_TYPE, Phone.NUMBER to it, Phone.TYPE to Phone.TYPE_WORK) }
        split(c.mobile).forEach { row(Phone.CONTENT_ITEM_TYPE, Phone.NUMBER to it, Phone.TYPE to Phone.TYPE_WORK_MOBILE) }
        split(c.fax).forEach { row(Phone.CONTENT_ITEM_TYPE, Phone.NUMBER to it, Phone.TYPE to Phone.TYPE_FAX_WORK) }
        split(c.email).forEach { row(Email.CONTENT_ITEM_TYPE, Email.ADDRESS to it, Email.TYPE to Email.TYPE_WORK) }
        if (c.address.isNotBlank() || c.postalCode.isNotBlank()) {
            row(
                StructuredPostal.CONTENT_ITEM_TYPE, StructuredPostal.TYPE to StructuredPostal.TYPE_WORK,
                StructuredPostal.FORMATTED_ADDRESS to listOf(c.postalCode.trim().takeIf { it.isNotEmpty() }?.let { "〒$it" }, c.address.trim()).filter { !it.isNullOrEmpty() }.joinToString(" "),
                StructuredPostal.POSTCODE to c.postalCode.trim().ifEmpty { null }, StructuredPostal.STREET to c.address.trim().ifEmpty { null },
            )
        }
        splitUrls(c.url).forEach { row(Website.CONTENT_ITEM_TYPE, Website.URL to it, Website.TYPE to Website.TYPE_WORK) }
        row(Note.CONTENT_ITEM_TYPE, Note.NOTE to Tags.join("「Contacts」アプリの名刺から入れた連絡先です。直すときはアプリの名刺を直してください（ここで直しても、名刺を直すと上書きされます）\n[meishi:${c.uid}]", tags))
        return out
    }

    companion object {
        const val GOOGLE = "com.google"
        val MARK = Regex("""\[meishi:([^\]\s]+)]""")
        private val MANAGED = arrayOf(
            StructuredName.CONTENT_ITEM_TYPE, Organization.CONTENT_ITEM_TYPE, Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE,
            StructuredPostal.CONTENT_ITEM_TYPE, Website.CONTENT_ITEM_TYPE, Note.CONTENT_ITEM_TYPE,
        )
        val PERMISSIONS = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)

        fun hasPermission(context: Context) = PERMISSIONS.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

        /** 1つの欄に複数入っているとき（改行・読点・「/」区切り）は分ける */
        fun split(s: String): List<String> = s.split(Regex("""[\n,、/／;；]+""")).map { it.trim() }.filter { it.isNotEmpty() }

        /** URL は「/」を含むので、改行・空白・読点だけで分ける */
        fun splitUrls(s: String): List<String> = s.split(Regex("""[\s、,]+""")).map { it.trim() }.filter { it.isNotEmpty() }

        /** 「見本 太郎」→ 姓「見本」・名「太郎」。空白がなければ null（分けずに入れる） */
        fun nameParts(s: String): Pair<String, String>? {
            val p = s.trim().split(Regex("""[\s　]+""")).filter { it.isNotEmpty() }
            return if (p.size >= 2) p.first() to p.drop(1).joinToString(" ") else null
        }

        /** 連絡先に入れる中身の要約（変わったかどうかを見るだけ） */
        fun summary(c: Card): String = JSONObject().apply {
            listOf(c.name, c.nameKana, c.company, c.companyKana, c.department, c.title, c.postalCode, c.address, c.phone, c.mobile, c.fax, c.email, c.url)
                .forEachIndexed { i, v -> put(i.toString(), v) }
        }.toString().hashCode().toString()
    }
}
