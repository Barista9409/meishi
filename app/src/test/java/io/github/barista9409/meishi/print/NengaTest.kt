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
        val n = Book.NENGA
        val b = Book(year = 2026, entries = listOf(
            Book.Entry("c:a", "見本 太郎", listOf(n, "家族"), sent = setOf(n), got = setOf(n)),
            Book.Entry("c:b", "見本 花子", listOf(n, "仕事"), got = setOf(n)),
            Book.Entry("c:c", "見本 一郎", listOf(n, "家族", Book.MOURN)),
            Book.Entry("c:d", "見本 次郎", listOf(n, "家族")),
            Book.Entry("c:e", "見本 三郎", listOf("家族")),
        ))
        assertEquals("2026", b.id)
        // 刷る人：送るラベルが付いていて、まだ送っていない。年賀状なら喪中の人は外す。絞り込むラベルは全部付いている人だけ
        assertEquals(listOf("c:b", "c:d"), b.toPrint(n).map { it.key })
        assertEquals(listOf("c:d"), b.toPrint(n, listOf("家族")).map { it.key })
        assertEquals(Book.Count(4, 1, 2, 2), b.count(n))
        assertTrue(Book.Filter.REPLY.keep(b, n, b.entries[1])); assertFalse(Book.Filter.REPLY.keep(b, n, b.entries[0]))
        // 寒中見舞いへ：喪中の人と、届いたのに送っていない人
        assertEquals(listOf("c:b", "c:c"), b.kanchuCandidates().map { it.key })
        val k = b.setLabel(listOf("c:b", "c:c"), Book.KANCHU, true)
        assertTrue(k.kanchuCandidates().isEmpty())
        // 寒中見舞いなら喪中の人も刷る
        assertEquals(listOf("c:b", "c:c"), k.toPrint(Book.KANCHU).map { it.key })
        // 送ったを付ける・ラベルを外すと印も消える
        val m = k.mark(listOf("c:b"), Book.KANCHU, sent = true)
        assertEquals(listOf("c:c"), m.toPrint(Book.KANCHU).map { it.key })
        assertEquals(emptySet<String>(), m.setLabel(listOf("c:b"), Book.KANCHU, false).entries[1].sent)
        // 次の年へ：何か送った・届いた人を、分けるラベルごと。喪中・寒中見舞い・印は持ち越さない
        val next = Book.carryOver(m)
        assertEquals(listOf("c:a", "c:b"), next.map { it.key })
        assertEquals(listOf(n, "仕事"), next[1].labels)
        assertTrue(next[0].sent.isEmpty() && next[0].got.isEmpty())
        // 差出人は組み合わせごと（並びによらない）
        val s = Sender(family = "見本", given = "太郎")
        val w = b.withSender(n, listOf("家族"), s)
        assertEquals(s, w.senderFor(n, listOf("家族"))); assertEquals(null, w.senderFor(n, emptyList()))
        // ラベルの名前を変える
        val r = w.renameLabel("家族", "親戚")
        assertEquals(listOf("c:a", "c:c", "c:d", "c:e"), r.entries.filter { "親戚" in it.labels }.map { it.key })
        assertEquals(s, r.senderFor(n, listOf("親戚")))
        // JSON に書いて戻しても同じ
        assertEquals(w, Book.fromJson(w.toJson()))
    }

    @Test fun legacyBooks() {
        // 前の版の帳面（年×種類×呼び名ごと）を年の帳面にまとめる
        val a = Book.fromJson(org.json.JSONObject("""{"id":"x1","year":2026,"kind":"nenga","name":"家族向け","sender":{"family":"見本"},
            "entries":[{"key":"c:a","name":"見本 太郎","printed":true,"got":true},{"key":"c:b","name":"見本 花子","mourn":true}]}"""))
        val k = Book.fromJson(org.json.JSONObject("""{"id":"x2","year":2026,"kind":"kanchu","name":"",
            "entries":[{"key":"c:b","name":"見本 花子","printed":true}]}"""))
        assertEquals(Book.Entry("c:a", "見本 太郎", listOf(Book.NENGA, "家族向け"), setOf(Book.NENGA), setOf(Book.NENGA)), a.entries[0])
        assertEquals("見本", a.senderFor(Book.NENGA, listOf("家族向け"))?.family)
        val c = Book.combine(2026, listOf(a, k))
        assertEquals("2026", c.id)
        assertEquals(Book.Entry("c:b", "見本 花子", listOf(Book.NENGA, "家族向け", Book.MOURN, Book.KANCHU), setOf(Book.KANCHU)), c.entries[1])
    }

    @Test fun merge() {
        val n = Book.NENGA
        val b = Book(year = 2025, entries = listOf(Book.Entry("c:a", "見本 太郎", listOf(n), got = setOf(n))))
        val m = Book.merge(b, listOf(Book.Entry("c:a", "見本 太郎") to Nenga.Mark(sent = true), Book.Entry("c:b", "見本 花子") to Nenga.Mark(mourn = true)), n, listOf("家族"))
        assertEquals(Book.Entry("c:a", "見本 太郎", listOf(n, "家族"), setOf(n), setOf(n)), m.entries[0])
        assertEquals(Book.Entry("c:b", "見本 花子", listOf(n, "家族", Book.MOURN)), m.entries[1])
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
