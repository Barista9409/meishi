package io.github.barista9409.meishi.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NengaTest {
    @Test fun labels() {
        assertEquals("年賀2026", Nenga.sent(2026)); assertEquals("年賀2026着", Nenga.got(2026)); assertEquals("喪中2026", Nenga.mourn(2026))
        assertTrue(Nenga.isRecord("年賀2026着")); assertFalse(Nenga.isRecord("年賀状"))
        assertEquals(2027, Nenga.defaultYear(2026, 12)); assertEquals(2026, Nenga.defaultYear(2026, 1))
    }

    @Test fun filters() {
        val reply = Nenga.status(listOf("年賀2026着"), 2026)
        assertTrue(Nenga.Filter.REPLY.keep(reply)); assertTrue(Nenga.Filter.NOT_SENT.keep(reply))
        val sent = Nenga.status(listOf("年賀2026", "年賀2026着"), 2026)
        assertFalse(Nenga.Filter.REPLY.keep(sent)); assertFalse(Nenga.Filter.NOT_SENT.keep(sent))
        assertFalse(Nenga.Filter.NOT_SENT.keep(Nenga.status(listOf("喪中2026"), 2026)))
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
        assertEquals(listOf("年賀2023", "年賀2023着", "年賀2025"), r[0].records)
        // 名が空白なしでつながっているときは姓にまとめて入る。郵便番号の頭の0を戻す。その年が喪中
        assertEquals("見本花子" to "", r[1].family to r[1].given)
        assertEquals("0600001", r[1].postal)
        assertEquals(listOf("喪中2025"), r[1].records)
        assertEquals("株式会社サンプル", r[1].company)
    }
}
