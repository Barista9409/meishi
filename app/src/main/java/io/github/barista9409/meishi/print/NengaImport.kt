package io.github.barista9409.meishi.print

import android.content.Context
import android.provider.ContactsContract
import io.github.barista9409.meishi.contacts.ContactData
import io.github.barista9409.meishi.contacts.ContactsReader
import io.github.barista9409.meishi.contacts.DeviceContacts

/**
 * 年賀状リスト（Excel・CSV）の取り込み。連絡先の人は名前（なければ郵便番号と住所）で見つける。
 * 見つかった人：空の郵便番号・住所を埋め、連名を宛名印刷に覚える（住所が違うときは書きかえず知らせる）。
 * 見つからない人：本人が選んだ人だけ、選んだアカウントに新しく作る。
 * 年ごとの記録（出した・届いた・喪中）は、その年の帳面に入れる（Book.merge）
 */
class NengaImport(private val context: Context) {
    data class Item(val row: NengaRow, val person: ContactsReader.Person?, val atena: Atena?, val byAddress: Boolean) {
        /** 連絡先の住所と違う（書きかえない） */
        val addressDiffers: Boolean get() = atena != null && atena.address.isNotEmpty() && row.address.isNotEmpty() && !sameAddress(atena, row)
    }

    /** linked：行ごとの帳面の1行分（連絡先にない・作らなかった人は null） */
    data class Result(val updated: Int, val filled: Int, val created: Int, val linked: List<Pair<NengaRow, Book.Entry?>>)

    fun plan(rows: List<NengaRow>, people: List<ContactsReader.Person>): List<Item> {
        val atenas = Sources.fromContacts(context, people).associateBy { it.contactId }
        val byName = people.groupBy { Nenga.key(it.name) }
        return rows.map { r ->
            val p = byName[Nenga.key(r.family + r.given)]?.firstOrNull()
            if (p != null) Item(r, p, atenas[p.id], false)
            else {
                val hit = atenas.values.firstOrNull { a -> r.postal.isNotEmpty() && Atena.digits(a.postal) == r.postal && r.address.isNotEmpty() && sameAddress(a, r) }
                Item(r, hit?.let { h -> people.first { it.id == h.contactId } }, hit, hit != null)
            }
        }
    }

    fun apply(items: List<Item>, create: Set<Int>, acc: DeviceContacts.Acc?): Result {
        val store = PrintStore(context)
        var updated = 0; var filled = 0; var created = 0
        val linked = mutableListOf<Pair<NengaRow, Book.Entry?>>()
        val surnames = items.mapNotNull { it.person?.name?.split(' ', '　')?.takeIf { p -> p.size == 2 }?.get(0) }.toSet()
        items.forEachIndexed { i, it ->
            val r = it.row
            var entry: Book.Entry? = null
            if (it.person != null) runCatching {
                val p = it.person
                entry = Book.Entry("c:${p.lookupKey}", p.name)
                val a = it.atena
                if (a != null) {
                    val noAddr = a.address.isEmpty()
                    val noZip = Atena.digits(a.postal).isEmpty() && (noAddr || sameAddress(a, r))
                    if ((noAddr && r.address.isNotEmpty()) || (noZip && r.postal.isNotEmpty())) {
                        val addr = if (noAddr) listOf(r.address, r.building).filter { s -> s.isNotEmpty() } else a.address
                        if (ContactWrite.apply(context, a, a.copy(postal = r.postal.ifEmpty { a.postal }, address = addr))) filled++
                    }
                    if (r.joint.isNotEmpty()) {
                        val f = store.fix(a.key)
                        if (f?.joint == null) store.setFix(a.key, (f ?: Atena.Fix()).copy(joint = r.joint))
                    }
                }
                updated++
            } else if (i in create && acc != null) runCatching {
                val (fam, giv) = if (r.given.isNotEmpty()) r.family to r.given else Atena.splitKnown(r.family, surnames) ?: (r.family to "")
                val d = ContactData(
                    id = "", name = listOf(fam, giv).filter { s -> s.isNotEmpty() }.joinToString(" "), familyName = if (giv.isNotEmpty()) fam else "", givenName = giv,
                    organizations = if (r.company.isNotEmpty()) listOf(ContactData.Org(company = r.company, department = r.department, title = r.title)) else emptyList(),
                    addresses = if (r.address.isNotEmpty()) listOf(ContactData.Address(postalCode = r.postal, street = listOf(r.address, r.building).filter { s -> s.isNotEmpty() }.joinToString(" "), type = "home")) else emptyList(),
                )
                val raw = DeviceContacts(context).insert(acc, d)
                created++
                lookupOfRaw(raw)?.let { key ->
                    entry = Book.Entry("c:$key", d.name)
                    if (r.joint.isNotEmpty()) store.setFix("c:$key", Atena.Fix(joint = r.joint))
                }
            }
            linked += r to entry
        }
        return Result(updated, filled, created, linked)
    }

    private fun lookupOfRaw(raw: Long): String? {
        val cid = context.contentResolver.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts.CONTACT_ID),
            "${ContactsContract.RawContacts._ID} = ?", arrayOf(raw.toString()), null)?.use { if (it.moveToFirst()) it.getLong(0) else null } ?: return null
        return context.contentResolver.query(ContactsContract.Contacts.CONTENT_URI, arrayOf(ContactsContract.Contacts.LOOKUP_KEY),
            "${ContactsContract.Contacts._ID} = ?", arrayOf(cid.toString()), null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }

    companion object {
        /** 住所の比べ方：丁目・番地・番・号とハイフンの違い、都道府県・市のあるなしを気にせず、終わりの方が同じなら同じ */
        fun norm(s: String) = Nenga.key(s).replace(Regex("丁目|番地|番|の"), "-").replace("号", "").replace(Regex("[－―ー‐−–—]"), "-").trimEnd('-')
        fun sameAddress(a: Atena, r: NengaRow): Boolean {
            val x = norm(a.address.firstOrNull().orEmpty()); val y = norm(r.address)
            if (x.isEmpty() || y.isEmpty()) return false
            val n = minOf(8, x.length, y.length)
            return x.takeLast(n) == y.takeLast(n)
        }
    }
}
