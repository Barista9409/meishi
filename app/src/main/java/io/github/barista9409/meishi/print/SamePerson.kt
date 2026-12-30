package io.github.barista9409.meishi.print

import io.github.barista9409.meishi.contacts.ContactsReader
import io.github.barista9409.meishi.data.Card

/**
 * 連絡先・名刺から人を選ぶとき、同じ人（アカウントごとの連絡先、連絡先と名刺）を1人にまとめる。
 * 見せ方だけで、連絡先・名刺は変えない。同じ名前でも、別の人かもしれないときはまとめない
 */
object SamePerson {
    /** ids は電話番号（数字だけ）とメール */
    data class One(val atena: Atena, val ids: Set<String> = emptySet(), val company: String = atena.company, val search: String = "")

    data class Group(val members: List<One>) {
        val keys: List<String> get() = members.map { it.atena.key }
        val search: String get() = members.joinToString(" ") { it.search }

        /** 帳面に写す中身。つながりと名前は先頭（連絡先が先）、住所と所属先は、先頭になければある人から */
        val atena: Atena get() {
            var a = members.first().atena
            if (a.address.all { it.isBlank() }) members.map { it.atena }.firstOrNull { m -> m.address.any { it.isNotBlank() } }
                ?.let { a = a.copy(postal = it.postal, address = it.address, showOrg = it.showOrg) }
            if (a.company.isBlank()) members.map { it.atena }.firstOrNull { it.company.isNotBlank() }
                ?.let { a = a.copy(company = it.company, department = it.department) }
            return a
        }
    }

    fun phone(s: String): String = Atena.digits(s).let { if (it.startsWith("81") && it.length >= 11) "0" + it.drop(2).removePrefix("0") else it }

    fun ids(phones: List<String>, emails: List<String>): Set<String> =
        (phones.map { phone(it) }.filter { it.length >= 9 } + emails.map { it.trim().lowercase() }.filter { '@' in it }).toSet()

    /** 名前が同じ2件が、同じ人とみてよいか。電話・メールが1つでも同じなら同じ人。住所か、電話・メールと会社が食い違えば別の人 */
    private fun fits(a: One, b: One): Boolean {
        if (a.ids.any { it in b.ids }) return true
        val x = a.atena.address.filter { it.isNotBlank() }; val y = b.atena.address.filter { it.isNotBlank() }
        if (x.isNotEmpty() && y.isNotEmpty()) return BookLink.sameAddress(x, y)
        if (a.ids.isNotEmpty() && b.ids.isNotEmpty()) return a.company.isNotBlank() && Nenga.key(a.company) == Nenga.key(b.company)
        return true
    }

    fun group(list: List<One>): List<Group> {
        val out = mutableListOf<MutableList<One>>()
        val byName = mutableMapOf<String, MutableList<MutableList<One>>>()
        for (o in list) {
            val name = Nenga.key(o.atena.label)
            if (name.isEmpty()) { out += mutableListOf(o); continue }
            val same = byName.getOrPut(name) { mutableListOf() }
            val g = same.firstOrNull { g -> g.any { m -> m.ids.any { it in o.ids } } } ?: same.firstOrNull { g -> g.all { fits(it, o) } }
            if (g != null) g += o else mutableListOf(o).let { same += it; out += it }
        }
        return out.map { Group(it) }
    }

    /** 連絡先（people と atenas は同じ並び） */
    fun ofContacts(people: List<ContactsReader.Person>, atenas: List<Atena>): List<One> =
        people.zip(atenas) { p, a -> One(a, p.ids, p.company, p.search + " " + p.labels.joinToString(" ")) }

    fun ofCards(cards: List<Card>): List<One> = cards.zip(Sources.fromCards(cards)) { c, a ->
        One(a, ids(listOf(c.phone, c.mobile), listOf(c.email)), c.company, "${c.name} ${c.nameKana} ${c.company} ${c.tags}")
    }
}
