package io.github.barista9409.meishi.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookLinkTest {
    private val a1 = "1000001" to listOf("東京都見本区1-2-3", "見本ビル5")
    private val a2 = "5300001" to listOf("大阪府見本市4-5-6")
    private val none = "" to emptyList<String>()

    private fun e(id: String, family: String, given: String, a: Pair<String, List<String>>, link: String = "") =
        Book.Entry(id, link, family, given, postal = a.first, address = a.second)

    private fun c(key: String, family: String, given: String, a: Pair<String, List<String>>) = BookLink.Contact(
        Atena(key, "$family $given", a.first, a.second, "", "", family, given, emptyList(), "様", contactId = 1), setOf("$family $given"))

    private fun groups(es: List<Book.Entry>, cs: List<BookLink.Contact>) = BookLink.groups(Book(year = 2027, entries = es), cs)

    /** どちらを押しても、1回で同じになる */
    @Test fun oneTapSettles() {
        val posts = listOf(none, a1, a2, "1000001" to emptyList(), "" to a1.second, "" to a2.second)
        for (x in posts) for (y in posts) for (family in listOf("見本", "旧姓")) for (fromBook in listOf(true, false)) {
            val entry = e("1", "見本", "太郎", x, "c:1"); val contact = c("c:1", family, "太郎", y)
            val item = groups(listOf(entry), listOf(contact)).let { it.differ + it.same }.single()
            val (e2, c2) = BookLink.settle(entry, contact.atena, fromBook, item.diffs)
            val after = BookLink.Contact(c2, setOf(c2.family + c2.given))
            assertEquals("$x / $y / $family / $fromBook", emptyList<String>(), BookLink.differences(e2, after))
        }
    }

    @Test fun emptySideIsFilledNotErased() {
        val (e2, c2) = BookLink.settle(e("1", "見本", "太郎", a1), c("c:1", "見本", "太郎", none).atena, false, listOf("郵便番号", "住所"))
        assertEquals(a1.second, e2.address); assertEquals(a1.second, c2.address); assertEquals(a1.first, c2.postal)
    }

    /** 同じ人がアカウントごとにいて住所が違うとき、画面に出した行を直せば同じになる（読むだけの行は選ばない） */
    @Test fun twoAccountsWithDifferentAddresses() {
        fun post(raw: Long, a: Pair<String, List<String>>, home: Boolean = true) = Sources.Post(1, raw, raw * 10, home, a.first, a.second.joinToString(" "))
        val entry = e("1", "見本", "太郎", a1, "c:1"); val base = c("c:1", "見本", "太郎", a2)
        val rows = listOf(post(1, a2), post(2, a2), post(3, a1), post(4, a1, home = false))
        val shown = BookLink.shown(base.atena, rows, setOf(2, 3, 4))
        assertEquals(a2.first, shown.postal)
        val item = groups(listOf(entry), listOf(BookLink.Contact(shown))).differ.single()
        val (e2, c2) = BookLink.settle(entry, item.contact!!, true, item.diffs)
        val fixed = rows.map { if (it.raw == 2L) it.copy(zip = c2.postal, address = c2.address.joinToString(" ")) else it }
        assertEquals(emptyList<String>(), BookLink.differences(e2, BookLink.Contact(BookLink.shown(base.atena, fixed, setOf(2, 3, 4)))))
    }

    /** 名前だけ違うときに住所は書き換えない */
    @Test fun onlyNameDiffers() {
        val entry = e("1", "見本", "太郎", a1, "c:1"); val written = "1000001" to listOf("見本区1丁目2番3号見本ビル5")
        val item = groups(listOf(entry), listOf(c("c:1", "旧姓", "太郎", written))).differ.single()
        assertEquals(listOf("名前"), item.diffs)
        val c2 = BookLink.settle(entry, item.contact!!, true, item.diffs).second
        assertEquals("見本", c2.family); assertEquals(written.second, c2.address)
    }

    /** 住所が同じだけの家族の連絡先とは組にしない（前の版でつながっていたら外す） */
    @Test fun familyAtSameAddress() {
        val husband = c("c:1", "見本", "太郎", a1)
        val g = groups(listOf(e("1", "見本", "太郎", a1), e("2", "見本", "花子", a1, "c:1")), listOf(husband))
        assertEquals(listOf("1"), g.same.map { it.entry.id }); assertTrue(g.differ.isEmpty())
        assertEquals(listOf("2"), g.missing.map { it.entry.id }); assertEquals(setOf("2"), g.unlink)
        // 夫が帳面にいなくても同じ
        val only = groups(listOf(e("2", "見本", "花子", a1, "c:1")), listOf(husband))
        assertTrue(only.differ.isEmpty()); assertEquals(setOf("2"), only.unlink)
        // 姓が変わった人は、住所と下の名前で見つける
        assertEquals("c:3", groups(listOf(e("3", "見本", "花子", a1)), listOf(c("c:3", "旧姓", "花子", a1))).differ.single().contact!!.key)
    }

    /** 帳面に同じ人が2回いても、1人目だけ比べる（交互に「違う」に戻らないように） */
    @Test fun sameNameTwiceInBook() {
        val g = groups(listOf(e("1", "見本", "太郎", a1), e("2", "見本", "太郎", a2)), listOf(c("c:1", "見本", "太郎", a1)))
        assertEquals(listOf("1"), g.same.map { it.entry.id }); assertTrue(g.differ.isEmpty() && g.missing.isEmpty()); assertEquals(listOf("2"), g.twice.map { it.id })
    }

    /** 本人が直した印は7日で消える。壊れていても空として読む */
    @Test fun ownEdits() {
        val day = 24L * 3600 * 1000
        assertEquals(setOf(2L), io.github.barista9409.meishi.contacts.OwnEdits.parse("""{"1":${day},"2":${9 * day}}""", 10 * day).keys)
        assertTrue(io.github.barista9409.meishi.contacts.OwnEdits.parse("x", 0).isEmpty())
    }
}
