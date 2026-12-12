package io.github.barista9409.meishi.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NengaTest {
    @Test fun years() {
        assertEquals(2027, Nenga.defaultYear(2026, 12)); assertEquals(2026, Nenga.defaultYear(2026, 1))
    }

    @Test fun book() {
        val b = Book(year = 2026, entries = listOf(
            Book.Entry("c:a", "見本 太郎", printed = true, got = true),
            Book.Entry("c:b", "見本 花子", got = true),
            Book.Entry("c:c", "見本 一郎", mourn = true),
            Book.Entry("c:d", "見本 次郎"),
            Book.Entry("c:e", "見本 三郎", skip = true),
        ))
        // 刷る人：刷っていない・外していない・喪中でない
        assertEquals(listOf("c:b", "c:d"), b.toPrint().map { it.key })
        assertEquals(1, b.count.reply)
        assertTrue(Book.Filter.REPLY.keep(b, b.entries[1])); assertFalse(Book.Filter.REPLY.keep(b, b.entries[0]))
        // 寒中見舞いの帳面なら喪中の人も刷る
        assertTrue(b.copy(kind = Book.Kind.KANCHU).toPrint().any { it.key == "c:c" })
        // 次の年へ：出した人と届いた人（印は空に）
        assertEquals(listOf("c:a", "c:b"), Book.carryOver(b).map { it.key })
        assertFalse(Book.carryOver(b)[0].printed)
        // 寒中見舞いへ：喪中の人と、届いたのに出していない人
        assertEquals(listOf("c:b", "c:c"), Book.forKanchu(listOf(b)).map { it.key })
        // JSON に書いて戻しても同じ
        assertEquals(b, Book.fromJson(b.toJson()))
    }

    @Test fun merge() {
        val b = Book(year = 2025, entries = listOf(Book.Entry("c:a", "見本 太郎", got = true)))
        val m = Book.merge(b, listOf(Book.Entry("c:a", "見本 太郎") to Nenga.Mark(sent = true), Book.Entry("c:b", "見本 花子") to Nenga.Mark(mourn = true)))
        assertEquals(Book.Entry("c:a", "見本 太郎", printed = true, got = true), m.entries[0])
        assertEquals(Book.Entry("c:b", "見本 花子", mourn = true), m.entries[1])
    }

    @Test fun parseList() {
        val t = listOf(
            listOf("2023", "着", "2025", "着", "姓", "名", "郵便番号", "住所", "建物名・部屋番号", "会社名", "部署名", "役職", "連名1", "連名2"),
            listOf("1.0", "1.0", "家族", null, "見本 太郎", "2.0", "1000001.0", " 東京都見本区1−2−3 ", "ｻﾝﾌﾟﾙﾊｲﾂ101", null, null, null, "花子", null),
            listOf(null, null, "喪中", null, "見本花子", null, "600001", "北海道見本市1", null, "株式会社サンプル", "営業部", null, null, null),
            listOf(null, null, null, null, null, null, null, null, null, null, null, null, null, null),
        )
        val r = NengaRow.parse(t)
        assertEquals(2, r.size)
        assertEquals("見本" to "太郎", r[0].family to r[0].given)
        assertEquals("1000001", r[0].postal)
        assertEquals("東京都見本区1−2−3", r[0].address)
        assertEquals("サンプルハイツ101", r[0].building)
        assertEquals(listOf("花子"), r[0].joint)
        assertEquals(mapOf(2023 to Nenga.Mark(sent = true, got = true), 2025 to Nenga.Mark(sent = true)), r[0].years)
        // 名が空白なしでつながっているときは姓にまとめて入る。郵便番号の頭の0を戻す。その年が喪中
        assertEquals("見本花子" to "", r[1].family to r[1].given)
        assertEquals("0600001", r[1].postal)
        assertEquals(mapOf(2025 to Nenga.Mark(mourn = true)), r[1].years)
        assertEquals("株式会社サンプル", r[1].company)
    }
}
