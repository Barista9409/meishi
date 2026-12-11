package io.github.barista9409.meishi

import io.github.barista9409.meishi.ocr.CardParser
import io.github.barista9409.meishi.ocr.OcrLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardParserTest {
    private fun lines(vararg p: Pair<String, Int>) = p.map { OcrLine(it.first, it.second) }

    @Test fun typicalJapaneseCard() {
        val r = CardParser.parse(lines(
            "株式会社サンプル商事" to 30,
            "営業本部 第一営業部" to 20,
            "課長" to 20,
            "見本 太郎" to 60,
            "みほん たろう" to 15,
            "〒100-0001 東京都千代田区千代田1-1-1" to 15,
            "見本ビル5F" to 15,
            "TEL 03-1234-5678 FAX 03-1234-5679" to 15,
            "携帯 090-1111-2222" to 15,
            "E-mail: taro.mihon@example.co.jp" to 15,
            "https://www.example.co.jp" to 15,
        ))
        assertEquals("見本 太郎", r.name)
        assertEquals("みほん たろう", r.nameKana)
        assertEquals("株式会社サンプル商事", r.company)
        assertEquals("営業本部 第一営業部", r.department)
        assertEquals("課長", r.title)
        assertEquals("100-0001", r.postalCode)
        assertEquals("東京都千代田区千代田1-1-1 見本ビル5F", r.address)
        assertEquals("03-1234-5678", r.phone)
        assertEquals("03-1234-5679", r.fax)
        assertEquals("090-1111-2222", r.mobile)
        assertEquals("taro.mihon@example.co.jp", r.email)
        assertEquals("https://www.example.co.jp", r.url)
    }

    @Test fun fullWidthAndTitleOnSameLine() {
        val r = CardParser.parse(lines(
            "見本工業株式会社" to 25,
            "代表取締役社長　見本　花子" to 40,
            "Ｔ：０６－１１１１－２２２２" to 12,
            "Ｍａｉｌ　ｈａｎａｋｏ＠ｅｘａｍｐｌｅ．ｃｏｍ" to 12,
            "大阪府大阪市北区梅田1丁目2番3号" to 12,
        ))
        assertEquals("見本 花子", r.name)
        assertEquals("代表取締役社長", r.title)
        assertEquals("見本工業株式会社", r.company)
        assertEquals("06-1111-2222", r.phone)
        assertEquals("hanako@example.com", r.email)
        assertEquals("大阪府大阪市北区梅田1丁目2番3号", r.address)
    }

    @Test fun englishCard() {
        val r = CardParser.parse(lines(
            "Example Corporation" to 25,
            "Taro Example" to 40,
            "Senior Manager, Sales Department" to 15,
            "Mobile +81-90-1234-5678" to 12,
            "taro@example.com" to 12,
        ))
        assertEquals("Taro Example", r.name)
        assertEquals("Example Corporation", r.company)
        assertTrue(r.title, r.title.startsWith("Senior Manager"))
        assertEquals("+81-90-1234-5678", r.mobile)
        assertEquals("taro@example.com", r.email)
    }

    @Test fun mobileWithoutLabel() {
        val r = CardParser.parse(lines("見本 次郎" to 40, "080-2222-3333" to 10, "03-3333-4444" to 10))
        assertEquals("080-2222-3333", r.mobile)
        assertEquals("03-3333-4444", r.phone)
    }

    @Test fun surnameEndingWithBuIsNotDepartment() {
        val r = CardParser.parse(lines("阿部 一郎" to 40, "総務部" to 15))
        assertEquals("阿部 一郎", r.name)
        assertEquals("総務部", r.department)
    }

    @Test fun extrasGoToOther() {
        val r = CardParser.parse(lines(
            "見本 三郎" to 40,
            "a@example.com" to 10,
            "b@example.com" to 10,
            "TEL 03-1111-1111" to 10,
            "TEL 03-2222-2222" to 10,
        ))
        assertEquals("a@example.com", r.email)
        assertTrue(r.other.contains("メール: b@example.com"))
        assertTrue(r.other.contains("電話: 03-2222-2222"))
    }
}
