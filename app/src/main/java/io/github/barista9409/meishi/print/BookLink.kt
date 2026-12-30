package io.github.barista9409.meishi.print

import android.content.Context
import android.provider.ContactsContract
import io.github.barista9409.meishi.contacts.ContactData
import io.github.barista9409.meishi.contacts.ContactsReader
import io.github.barista9409.meishi.contacts.DeviceContacts
import io.github.barista9409.meishi.contacts.Labels

/**
 * 帳面と連絡先を比べる。帳面の人を連絡先から探し（名前 → つながり → 郵便番号と住所）、
 * 「連絡先にない人」「名前・郵便番号・住所が違う人」「同じ人」に分ける。
 * 連絡先に足す・片方の内容にそろえる、は本人が選んだときだけ。
 *
 * 決まり：1件の連絡先は帳面の1人とだけ組にする（2人と組にすると、片方を直すたびにもう片方が「違う」に戻る）。
 * 「こちらを反映」を1回押したら、必ず同じになる（settle）
 */
class BookLink(private val context: Context) {
    /** 連絡先1人分。atena は比べて直す名前・住所、names は持っている全部の名前（アカウントごとに違うことがある） */
    data class Contact(val atena: Atena, val names: Set<String> = emptySet())

    data class Item(val entry: Book.Entry, val found: Contact?) {
        val contact: Atena? get() = found?.atena
        val diffs: List<String> get() = if (found == null) emptyList() else differences(entry, found)
    }

    /** twice：同じ人が帳面に2回いて、比べなかった人。unlink：ほかの人の連絡先につながっていて、つながりを外す人 */
    data class Groups(val missing: List<Item>, val differ: List<Item>, val same: List<Item>, val cards: Int, val twice: List<Book.Entry>, val unlink: Set<String>)

    fun compare(book: Book, people: List<ContactsReader.Person>): Groups {
        val posts = Sources.posts(context).groupBy { it.contact }
        val names = Sources.names(context)
        val writable = Labels(context).writableRaws(null).map { it.second }.toSet()
        val all = Sources.fromContacts(context, people).map { a ->
            Contact(shown(a, posts[a.contactId].orEmpty(), writable), names[a.contactId].orEmpty() + a.label)
        }
        return groups(book, all)
    }

    /** 片方の内容にもう片方をそろえる。連絡先に書けなければ null */
    fun apply(item: Item, fromBook: Boolean): Book.Entry? {
        val c = item.contact ?: return null
        val (e, a) = settle(item.entry, c, fromBook, item.diffs)
        // 連絡先は、変わる項目があるときだけ書く
        if (differences(e, Contact(c, item.found!!.names)).isNotEmpty() && !ContactWrite.apply(context, c, a)) return null
        return e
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

        /**
         * 比べる住所：書き換えられる行のうち、自宅（なければ最初）。同じ人がアカウントごとにいて住所が違うとき、
         * 比べる行と直す行が別だと、直しても「違う」のまま残る。ContactWrite はここで選んだ行を直す
         */
        fun shown(a: Atena, posts: List<Sources.Post>, writable: Set<Long>): Atena {
            val w = posts.filter { it.raw in writable }
            val p = w.firstOrNull { it.home } ?: w.firstOrNull() ?: return a
            return a.copy(postal = p.zip, address = Atena.splitAddress(p.address))
        }

        /** 帳面の人と連絡先を組にして分ける */
        fun groups(book: Book, all: List<Contact>): Groups {
            val entries = book.entries.filter { !it.link.startsWith("n:") }
            fun name(e: Book.Entry) = Nenga.key(e.family + e.given)
            val byLink = all.associateBy { it.atena.key }
            val byName = all.groupBy { Nenga.key(it.atena.family + it.atena.given) }
            val pair = mutableMapOf<String, Contact>()
            val used = mutableSetOf<String>()
            val twice = mutableListOf<Book.Entry>()
            fun take(e: Book.Entry, c: Contact) { pair[e.id] = c; used += c.atena.key }
            fun free(c: Contact) = c.atena.key !in used
            // 1 名前が同じ人（同じ名前が何人もいれば、つながっている人）
            for (e in entries) {
                val n = name(e); if (n.isEmpty()) continue
                val same = byName[n].orEmpty()
                val c = same.firstOrNull { it.atena.key == e.link } ?: same.singleOrNull() ?: continue
                if (free(c)) take(e, c) else twice += e
            }
            val rest = entries.filter { it.id !in pair && it !in twice }
            // 2 つながっている人（姓が変わった人など）。ほかの人と組になった連絡先は使わない。
            //   下の名前が違えば別の人とみる（前の版は住所だけで組にしたので、同じ家の別の人につながっていることがある）
            for (e in rest) byLink[e.link]?.takeIf { c -> free(c) && (e.given.isBlank() || c.atena.given.isBlank() || Nenga.key(e.given) == Nenga.key(c.atena.given)) }?.let { take(e, it) }
            // 3 郵便番号と住所が同じで、名前か名（下の名前）も同じ人。住所だけでは、同じ家の別の人と取り違える
            for (e in rest) if (e.id !in pair && e.postal.isNotBlank() && e.address.isNotEmpty()) all.firstOrNull { c ->
                free(c) && (Nenga.key(c.atena.family + c.atena.given) == name(e) && name(e).isNotEmpty() || e.given.isNotBlank() && Nenga.key(c.atena.given) == Nenga.key(e.given)) &&
                    hasAddress(e, c)
            }?.let { take(e, it) }
            val items = entries.filter { it !in twice }.map { Item(it, pair[it.id]) }
            val (missing, found) = items.partition { it.found == null }
            val (same, differ) = found.partition { it.diffs.isEmpty() }
            return Groups(missing, differ, same, book.entries.size - entries.size, twice, missing.filter { it.entry.link in byLink }.map { it.entry.id }.toSet())
        }

        private fun hasAddress(e: Book.Entry, c: Contact) = Atena.digits(c.atena.postal) == Atena.digits(e.postal) && sameAddress(c.atena.address, e.address)

        /** 帳面と連絡先で違う項目（名前・郵便番号・住所）。名前がアカウントごとに違うときは、どれかと同じなら同じ */
        fun differences(e: Book.Entry, c: Contact): List<String> = buildList {
            val n = Nenga.key(e.family + e.given)
            if (n != Nenga.key(c.atena.family + c.atena.given) && c.names.none { Nenga.key(it) == n }) add("名前")
            if (Atena.digits(e.postal) != Atena.digits(c.atena.postal)) add("郵便番号")
            if (!sameAddress(e.address, c.atena.address)) add("住所")
        }

        /**
         * 選んだほう（fromBook なら帳面）にそろえた、帳面の1人と連絡先。どちらも同じ名前・郵便番号・住所になる。
         * 直すのは違う項目（diffs）だけ。選んだほうが空の項目は、もう片方の内容で埋める（消さない）。郵便番号は住所と組なので、住所が違うときは混ぜない
         */
        fun settle(e: Book.Entry, c: Atena, fromBook: Boolean, diffs: List<String>): Pair<Book.Entry, Atena> {
            val b = e.atena()
            val s = if (fromBook) b else c; val o = if (fromBook) c else b
            val name = if (s.family.isBlank() && s.given.isBlank()) o else s
            val sa = s.address.filter { it.isNotBlank() }; val oa = o.address.filter { it.isNotBlank() }
            val address = sa.ifEmpty { oa }
            val postal = s.postal.ifBlank { if (sa.isEmpty() || sameAddress(sa, oa)) o.postal else "" }
            val fixName = "名前" in diffs; val fixAddress = "郵便番号" in diffs || "住所" in diffs
            val e1 = if (fixName) e.copy(family = name.family, given = name.given) else e
            val c1 = if (fixName) c.copy(family = name.family, given = name.given) else c
            val e2 = (if (fixAddress) e1.copy(postal = postal, address = address) else e1).copy(link = c.key, fill = false).let {
                if (fromBook) it else it.copy(company = c.company.ifBlank { e.company }, department = c.department.ifBlank { e.department })
            }
            return e2 to if (fixAddress) c1.copy(postal = postal, address = address) else c1
        }
    }
}
