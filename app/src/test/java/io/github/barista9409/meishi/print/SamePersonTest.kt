package io.github.barista9409.meishi.print

import org.junit.Assert.assertEquals
import org.junit.Test

class SamePersonTest {
    private fun one(key: String, name: String, phone: String = "", mail: String = "", company: String = "", address: String = "") = SamePerson.One(
        Atena(key, name, if (address.isEmpty()) "" else "1000001", listOf(address).filter { it.isNotEmpty() }, company, "", name.split(" ")[0], name.split(" ").getOrElse(1) { "" }, emptyList(), "様"),
        SamePerson.ids(listOf(phone), listOf(mail)))

    private fun keys(vararg o: SamePerson.One) = SamePerson.group(o.toList()).map { it.keys }

    @Test fun merges() {
        // アカウントごとの連絡先と名刺（空白・国番号の違いは気にしない）
        assertEquals(listOf(listOf("c:1", "c:2", "n:1"), listOf("c:3")), keys(
            one("c:1", "見本 太郎", phone = "090-0000-0001"), one("c:2", "見本太郎", phone = "+81 90-0000-0001"),
            one("c:3", "見本 花子"), one("n:1", "見本　太郎", phone = "09000000001", address = "東京都見本区1-2-3")))
        // 片方に名前しかない・住所が同じ
        assertEquals(1, keys(one("c:1", "見本 太郎"), one("c:2", "見本 太郎", mail = "a@example.com")).size)
        assertEquals(1, keys(one("c:1", "見本 太郎", address = "東京都見本区1-2-3"), one("c:2", "見本 太郎", address = "見本区1丁目2番3号")).size)
    }

    @Test fun keepsDifferentPeople() {
        // 同じ名前の別の人
        assertEquals(2, keys(one("c:1", "見本 太郎", phone = "09000000001"), one("c:2", "見本 太郎", phone = "09000000002")).size)
        assertEquals(2, keys(one("c:1", "見本 太郎", address = "東京都見本区1-2-3"), one("c:2", "見本 太郎", address = "大阪府見本市4-5-6")).size)
        // 名前だけの1件をはさんでも、別の人どうしはつながらない
        assertEquals(2, keys(one("c:0", "見本 太郎"), one("c:1", "見本 太郎", phone = "09000000001"), one("c:2", "見本 太郎", phone = "09000000002")).size)
        // 電話が同じでも名前が違えば別の人（家族）
        assertEquals(2, keys(one("c:1", "見本 太郎", phone = "0300000001"), one("c:2", "見本 花子", phone = "0300000001")).size)
    }

    @Test fun fillsAddress() {
        val g = SamePerson.group(listOf(one("c:1", "見本 太郎"), one("c:2", "見本 太郎", company = "見本商事", address = "東京都見本区1-2-3"))).single()
        assertEquals("c:1", g.atena.key)
        assertEquals("1000001", g.atena.postal); assertEquals(listOf("東京都見本区1-2-3"), g.atena.address); assertEquals("見本商事", g.atena.company)
    }
}
