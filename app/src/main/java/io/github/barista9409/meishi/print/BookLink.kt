package io.github.barista9409.meishi.print

import android.content.Context
import android.provider.ContactsContract
import io.github.barista9409.meishi.contacts.ContactData
import io.github.barista9409.meishi.contacts.ContactsReader
import io.github.barista9409.meishi.contacts.DeviceContacts

/**
 * 帳面と連絡先を比べる。帳面の人を連絡先から探し（つながり → 名前 → 郵便番号と住所）、
 * 「連絡先にない人」「名前・郵便番号・住所が違う人」「同じ人」に分ける。
 * 連絡先に足す・帳面の内容を連絡先へ・連絡先の内容を帳面へ、は本人が選んだときだけ
 */
class BookLink(private val context: Context) {
    data class Item(val entry: Book.Entry, val person: ContactsReader.Person?, val contact: Atena?) {
        val diffs: List<String> get() = if (contact == null) emptyList() else differences(entry, contact)
    }

    data class Groups(val missing: List<Item>, val differ: List<Item>, val same: List<Item>, val cards: Int)

    fun compare(book: Book, people: List<ContactsReader.Person>): Groups {
        val byLookup = people.associateBy { "c:${it.lookupKey}" }
        val byName = people.groupBy { Nenga.key(it.name) }
        val contactsOnly = book.entries.filter { !it.link.startsWith("n:") }
        // まず名前とつながりで探し、残りは郵便番号と住所で
        val first = contactsOnly.associate { e -> e.id to (byLookup[e.link] ?: byName[Nenga.key(e.family + e.given)]?.singleOrNull()) }
        val need = people.filter { p -> first.values.any { it?.id == p.id } }
        var atenas = Sources.fromContacts(context, need).associateBy { it.contactId }
        val left = contactsOnly.filter { first[it.id] == null && it.postal.isNotBlank() && it.address.isNotEmpty() }
        val byAddr = mutableMapOf<String, ContactsReader.Person>()
        if (left.isNotEmpty()) {
            val all = Sources.fromContacts(context, people)
            for (e in left) all.firstOrNull { a -> Atena.digits(a.postal) == Atena.digits(e.postal) && sameAddress(a.address, e.address) }
                ?.let { a -> people.firstOrNull { it.id == a.contactId }?.let { byAddr[e.id] = it } }
            atenas = atenas + all.filter { a -> byAddr.values.any { it.id == a.contactId } }.associateBy { it.contactId }
        }
        val items = contactsOnly.map { e -> val p = first[e.id] ?: byAddr[e.id]; Item(e, p, p?.let { atenas[it.id] }) }
        return Groups(items.filter { it.person == null }, items.filter { it.person != null && it.diffs.isNotEmpty() },
            items.filter { it.person != null && it.diffs.isEmpty() }, book.entries.size - contactsOnly.size)
    }

    /** 連絡先に新しく作る。作った人の link（"c:lookupKey"） */
    fun addToContacts(e: Book.Entry, acc: DeviceContacts.Acc): String? {
        val d = ContactData(
            id = "", name = e.name, familyName = if (e.given.isNotEmpty()) e.family else "", givenName = e.given,
            organizations = if (e.company.isNotEmpty()) listOf(ContactData.Org(company = e.company, department = e.department)) else emptyList(),
            addresses = if (e.address.isNotEmpty()) listOf(ContactData.Address(postalCode = e.postal, street = e.address.joinToString(" "), type = if (e.showOrg) "work" else "home")) else emptyList(),
        )
        return lookupOfRaw(DeviceContacts(context).insert(acc, d))?.let { "c:$it" }
    }

    /** 帳面の名前・郵便番号・住所を連絡先に書く（空の項目は書かない） */
    fun toContact(e: Book.Entry, contact: Atena): Boolean = ContactWrite.apply(context, contact, contact.copy(
        family = e.family.ifBlank { contact.family }, given = if (e.family.isBlank()) contact.given else e.given,
        postal = e.postal.ifBlank { contact.postal }, address = e.address.ifEmpty { contact.address }))

    private fun lookupOfRaw(raw: Long): String? {
        val cid = context.contentResolver.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts.CONTACT_ID),
            "${ContactsContract.RawContacts._ID} = ?", arrayOf(raw.toString()), null)?.use { if (it.moveToFirst()) it.getLong(0) else null } ?: return null
        return context.contentResolver.query(ContactsContract.Contacts.CONTENT_URI, arrayOf(ContactsContract.Contacts.LOOKUP_KEY),
            "${ContactsContract.Contacts._ID} = ?", arrayOf(cid.toString()), null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }

    companion object {
        /** 住所の比べ方：丁目・番地・番・号とハイフンの違い、空白を気にしない。都道府県や市のあるなしも気にしない（片方がもう片方の終わりなら同じ） */
        fun norm(s: String) = Nenga.key(s).replace(Regex("丁目|番地|番|の"), "-").replace("号", "").replace(Regex("[－―ー‐−–—]"), "-").replace(Regex("-+"), "-").trimEnd('-')
        fun sameAddress(a: List<String>, b: List<String>): Boolean {
            val x = norm(a.joinToString("")); val y = norm(b.joinToString(""))
            if (x.isEmpty() || y.isEmpty()) return x == y
            return x == y || x.endsWith(y) || y.endsWith(x)
        }

        /** 帳面と連絡先で違う項目（名前・郵便番号・住所） */
        fun differences(e: Book.Entry, c: Atena): List<String> = buildList {
            if (Nenga.key(e.family + e.given) != Nenga.key(c.family + c.given)) add("名前")
            if (Atena.digits(e.postal) != Atena.digits(c.postal)) add("郵便番号")
            if (!sameAddress(e.address, c.address)) add("住所")
        }

        /** 連絡先の名前・郵便番号・住所を帳面に写す（空の項目は写さない。敬称・連名・ラベルはそのまま） */
        fun fromContact(e: Book.Entry, c: Atena): Book.Entry = e.copy(
            family = c.family.ifBlank { e.family }, given = if (c.family.isBlank()) e.given else c.given,
            postal = c.postal.ifBlank { e.postal }, address = c.address.ifEmpty { e.address },
            company = c.company.ifBlank { e.company }, department = c.department.ifBlank { e.department }, link = c.key, fill = false)
    }
}
