package io.github.barista9409.meishi.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NengaTest {
    @Test fun years() {
        assertEquals(2027, Nenga.defaultYear(2026, 12)); assertEquals(2026, Nenga.defaultYear(2026, 1))
    }

    private fun e(id: String, name: String, labels: List<String>, sent: Set<String> = emptySet(), got: Set<String> = emptySet()) =
        Book.Entry(id, family = name.split(" ")[0], given = name.split(" ")[1], postal = "1000001", address = listOf("東京都見本区1-2-3"), labels = labels, sent = sent, got = got)

    @Test fun book() {
        val n = "年賀状"; val m = "喪中"
        val b = Book(year = 2026, name = "年賀状", entries = listOf(
            e("a", "見本 太郎", listOf(n, "家族"), sent = setOf(n), got = setOf(n)),
            e("b", "見本 花子", listOf(n, "仕事"), got = setOf(n)),
            e("c", "見本 一郎", listOf(n, "家族", m)),
            e("d", "見本 次郎", listOf(n, "家族")),
            e("e", "見本 三郎", listOf("家族")),
        ))
        assertEquals("2026年 年賀状", b.title)
        // 刷る人：送るラベルが付いていて、まだ送っていない。絞り込むラベルは全部、外すラベルはどれも付いていない人
        assertEquals(listOf("b", "c", "d"), b.toPrint(n).map { it.id })
        assertEquals(listOf("b", "d"), b.toPrint(n, exclude = listOf(m)).map { it.id })
        assertEquals(listOf("d"), b.toPrint(n, listOf("家族"), listOf(m)).map { it.id })
        assertEquals(Book.Count(4, 1, 2), b.count(n))
        assertTrue(Book.Filter.REPLY.keep(n, b.entries[1])); assertFalse(Book.Filter.REPLY.keep(n, b.entries[0]))
        // ラベルを付けて送ったを付ける・ラベルを外すと印も消える
        val k = b.setLabel(listOf("b", "c"), "寒中見舞い", true).mark(listOf("b"), "寒中見舞い", sent = true)
        assertEquals(listOf("c"), k.toPrint("寒中見舞い").map { it.id })
        assertEquals(emptySet<String>(), k.setLabel(listOf("b"), "寒中見舞い", false).entries[1].sent)
        // ほかの帳面へ写す：名前・住所ごと。選んだラベルだけ持ち越し、送った・届いたは持ち越さない
        val next = b.carryTo(setOf(n, "家族"), only = setOf("家族"))
        assertEquals(listOf("見本 太郎", "見本 一郎", "見本 次郎", "見本 三郎"), next.map { it.name })
        assertEquals(listOf(n, "家族"), next[1].labels)
        assertTrue(next[0].sent.isEmpty() && next[0].got.isEmpty())
        assertEquals(listOf("東京都見本区1-2-3"), next[0].address)
        assertFalse(next[0].id == "a")
        // 差出人は組み合わせごと（並びによらない）
        val s = Sender(family = "見本", given = "太郎")
        val w = b.withSender(n, listOf("家族"), s)
        assertEquals(s, w.senderFor(n, listOf("家族"))); assertEquals(null, w.senderFor(n, emptyList()))
        // ラベルの名前を変える
        val r = w.renameLabel("家族", "親戚")
        assertEquals(listOf("a", "c", "d", "e"), r.entries.filter { "親戚" in it.labels }.map { it.id })
        assertEquals(s, r.senderFor(n, listOf("親戚")))
        // JSON に書いて戻しても同じ
        assertEquals(w, Book.fromJson(w.toJson()))
    }

    @Test fun bookItself() {
        // 年賀状の帳面：年賀状のラベルはなくても、帳面そのものに送った・届いたを付けて刷れる
        val b = Book(year = 2026, name = "年賀状", entries = listOf(
            e("a", "見本 太郎", listOf("家族"), sent = setOf(Book.BOOK), got = setOf(Book.BOOK)),
            e("b", "見本 花子", listOf("作家活動"), got = setOf(Book.BOOK)),
            e("c", "見本 一郎", listOf("喪中", "寒中見舞い")),
        ))
        assertEquals(listOf("b", "c"), b.toPrint(Book.BOOK).map { it.id })
        assertEquals(listOf("b"), b.toPrint(Book.BOOK, exclude = listOf("喪中")).map { it.id })
        assertEquals(Book.Count(3, 1, 2), b.count())
        assertTrue(Book.Filter.REPLY.keep(Book.BOOK, b.entries[1]))
        assertEquals("年賀状", b.sendName(Book.BOOK))
        val m = b.mark(listOf("b"), Book.BOOK, sent = true)
        assertEquals(listOf("作家活動"), m.entries[1].labels)   // 帳面そのものはラベルに入らない
        assertEquals(m, Book.fromJson(m.toJson()))
        assertTrue(m.toJson().toString().contains("\"bookSent\":true"))
        val s = Sender(family = "見本")
        assertEquals(s, b.withSender(Book.BOOK, listOf("家族"), s).senderFor(Book.BOOK, listOf("家族")))
        // 0.13 までの帳面を読むと「喪中」の人は帳面そのもの（年賀状）を送らない
        val old = org.json.JSONObject(b.toJson().toString()).apply { remove("skipMarks") }
        val r = Book.fromJson(old)
        assertEquals(setOf(Book.BOOK), r.entries[2].skip)
        assertEquals(listOf("b"), r.toPrint(Book.BOOK).map { it.id })
        assertEquals(listOf("c"), r.toPrint("寒中見舞い").map { it.id })   // 寒中見舞いは別に送れる
        // 送らないは送るものごと。外すと刷れる。書き出して読んでも同じ（喪中の人を外したままにしても戻らない）
        val k = r.mark(listOf("c"), Book.BOOK, skip = false).mark(listOf("b"), "寒中見舞い", skip = true)
        assertEquals(listOf("b", "c"), k.toPrint(Book.BOOK).map { it.id })
        assertEquals(k, Book.fromJson(k.toJson()))
        assertTrue(k.toJson().toString().contains("\"skip\":[\"寒中見舞い\"]"))
        assertTrue(Book.Filter.SKIP.keep("寒中見舞い", k.entries[1]))
    }

    @Test fun legacyBooks() {
        // 0.10 の帳面（年×種類×呼び名ごと）
        val a = Book.fromJson(org.json.JSONObject("""{"id":"x1","year":2026,"kind":"nenga","name":"家族向け","sender":{"family":"見本"},
            "entries":[{"key":"c:a","name":"見本 太郎","printed":true,"got":true},{"key":"c:b","name":"見本 花子","mourn":true}]}"""))
        assertEquals("年賀状 家族向け", a.name)
        val e0 = a.entries[0]
        assertEquals(listOf("c:a", "見本", "太郎"), listOf(e0.link, e0.family, e0.given))
        assertEquals(listOf("年賀状", "家族向け"), e0.labels); assertEquals(setOf("年賀状"), e0.sent); assertTrue(e0.fill)
        assertEquals(listOf("年賀状", "家族向け", "喪中"), a.entries[1].labels)
        assertEquals("見本", a.senderFor("年賀状", listOf("家族向け"))?.family)
        // 0.11 の帳面（年ごと。人は key と name だけ）
        val b = Book.fromJson(org.json.JSONObject("""{"id":"2026","year":2026,"labels":["年賀状"],
            "entries":[{"key":"c:a","name":"見本 太郎","labels":["年賀状"],"sent":["年賀状"]}]}"""))
        assertEquals("c:a", b.entries[0].link); assertEquals(setOf("年賀状"), b.entries[0].sent); assertTrue(b.entries[0].fill)
    }

    @Test fun fromRowsAndMerge() {
        val rows = listOf(
            NengaRow("見本", "太郎", "1000001", "東京都見本区1-2-3", "サンプルハイツ101", "", "", "", listOf("花子"),
                mapOf(2025 to Nenga.Mark(sent = true, got = true), 2026 to Nenga.Mark(mourn = true))),
            NengaRow("見本", "次郎", "0600001", "北海道見本市1", "", "株式会社サンプル", "営業部", "", emptyList(), emptyMap()),
        )
        val by = Book.fromRows(rows, 2027, "喪中", listOf("家族"))
        assertEquals(listOf(2026, 2025), by.keys.toList())
        val t = by[2025]!!.single()
        assertEquals(listOf("東京都見本区1-2-3", "サンプルハイツ101"), t.address)
        assertEquals(listOf("花子"), t.joint)
        // 送った・届いたは帳面そのものに
        assertEquals(listOf("家族"), t.labels); assertEquals(setOf(Book.BOOK), t.sent); assertEquals(setOf(Book.BOOK), t.got)
        // 喪中の年は喪中のラベル。どの年にも印のない人はいちばん新しい年に
        assertEquals(listOf("見本 太郎", "見本 次郎"), by[2026]!!.map { it.name })
        assertEquals(listOf("喪中", "家族"), by[2026]!![0].labels)
        assertTrue(by[2026]!![0].sent.isEmpty())
        assertTrue(by[2026]!![1].showOrg)
        // 名前で同じ人に足す（空の項目だけ埋め、ラベルと印を足し合わせる）
        val have = Book(year = 2025, entries = listOf(Book.Entry("z", family = "見本", given = "太郎", labels = listOf("仕事"))))
        val merged = have.mergeEntries(by[2025]!!)
        assertEquals(1, merged.entries.size)
        assertEquals(listOf("仕事", "家族"), merged.entries[0].labels)
        assertEquals("1000001", merged.entries[0].postal)
    }

    @Test fun compareWithContact() {
        val e = Book.Entry("a", family = "見本", given = "太郎", postal = "100-0001", address = listOf("東京都見本区1丁目2番3号"))
        val same = Atena("c:x", "見本 太郎", "1000001", listOf("見本区1-2-3"), "", "", "見本", "太郎", emptyList(), "様")
        assertEquals(emptyList<String>(), BookLink.differences(e, BookLink.Contact(same)))
        val moved = same.copy(postal = "0600001", address = listOf("北海道見本市1"), family = "干物")
        assertEquals(listOf("名前", "郵便番号", "住所"), BookLink.differences(e, BookLink.Contact(moved)))
        val f = BookLink.settle(e.copy(honorific = "御家族様"), moved, false, listOf("名前", "郵便番号", "住所")).first
        assertEquals(listOf("干物", "0600001", "御家族様", "c:x"), listOf(f.family, f.postal, f.honorific, f.link))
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
