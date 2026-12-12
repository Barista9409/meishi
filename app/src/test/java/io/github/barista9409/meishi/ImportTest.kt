package io.github.barista9409.meishi

import io.github.barista9409.meishi.data.Normalizer
import io.github.barista9409.meishi.importer.CardImporter
import io.github.barista9409.meishi.importer.ColumnMapper
import io.github.barista9409.meishi.importer.Csv
import io.github.barista9409.meishi.importer.Field
import io.github.barista9409.meishi.importer.VCard
import io.github.barista9409.meishi.update.UpdateInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class ImportTest {
    @Test fun decodesShiftJisAndUtf8Bom() {
        val text = "氏名,会社名\n見本 太郎,株式会社サンプル\n"
        assertEquals(text, Csv.decode(text.toByteArray(Charset.forName("windows-31j"))))
        assertEquals(text, Csv.decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text.toByteArray()))
    }

    @Test fun parsesQuotedCells() {
        val rows = Csv.parse("a,b,c\r\n\"x,1\",\"he said \"\"hi\"\"\",\"line1\nline2\"\r\n")
        assertEquals(listOf("x,1", "he said \"hi\"", "line1\nline2"), rows[1])
    }

    @Test fun guessesColumns() {
        val headers = listOf("姓", "名", "姓（よみ）", "名（よみ）", "会社名", "会社名（フリガナ）", "部署名", "役職", "郵便番号", "都道府県", "住所1", "電話番号", "携帯電話", "FAX", "メールアドレス", "URL", "名刺交換日", "メモ", "電話番号2", "謎の列")
        val f = ColumnMapper.guess(headers)
        assertEquals(listOf(
            Field.LAST_NAME, Field.FIRST_NAME, Field.LAST_NAME_KANA, Field.FIRST_NAME_KANA, Field.COMPANY, Field.COMPANY_KANA,
            Field.DEPARTMENT, Field.TITLE, Field.POSTAL, Field.ADDRESS_PART, Field.ADDRESS, Field.PHONE, Field.MOBILE, Field.FAX,
            Field.EMAIL, Field.URL, Field.MET_AT, Field.MEMO, Field.OTHER, Field.OTHER,
        ), f)
    }

    @Test fun guessesAffiliationColumns() {
        // このアプリが書き出す CSV の見出し（所属先）も読める
        val f = ColumnMapper.guess(listOf("氏名", "所属先", "所属先（よみ）", "所属部署"))
        assertEquals(listOf(Field.NAME, Field.COMPANY, Field.COMPANY_KANA, Field.DEPARTMENT), f)
    }

    @Test fun buildsCardFromRow() {
        val headers = listOf("姓", "名", "会社名", "都道府県", "住所", "名刺交換日", "タグ", "謎の列", "名刺画像")
        val f = ColumnMapper.guess(headers)
        val row = CardImporter.build(headers, f, listOf("見本", "太郎", "株式会社サンプル", "東京都", "千代田区1-1", "2024/05/01", "展示会,取引先", "abc", "001.jpg"))!!
        assertEquals("見本 太郎", row.card.name)
        assertEquals("東京都千代田区1-1", row.card.address)
        assertEquals(listOf("展示会", "取引先"), row.card.tagList)
        assertEquals("謎の列: abc", row.card.other)
        assertEquals("001.jpg", row.frontRef)
        assertEquals(CardImporter.parseDate("2024-05-01"), row.card.metAt)
        assertNull(CardImporter.build(headers, f, listOf("", "", "", "", "", "", "", "", "")))
    }

    @Test fun parsesDates() {
        assertNotNull(CardImporter.parseDate("2024年5月1日"))
        assertNotNull(CardImporter.parseDate("2024/05/01 10:20"))
        assertNotNull(CardImporter.parseDate("２０２４/０５/０１"))
        assertNull(CardImporter.parseDate("不明"))
    }

    @Test fun parsesVCard() {
        val v = """
            BEGIN:VCARD
            VERSION:2.1
            N;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:=E8=A6=8B=E6=9C=AC;=E5=A4=AA=E9=83=8E;;;
            X-PHONETIC-LAST-NAME:みほん
            X-PHONETIC-FIRST-NAME:たろう
            ORG:株式会社サンプル;営業部
            TITLE:課長
            TEL;WORK:03-1111-2222
            TEL;CELL:090-1111-2222
            TEL;WORK;FAX:03-1111-3333
            EMAIL;WORK:taro@example.com
            ADR;WORK:;;千代田1-1;千代田区;東京都;100-0001;日本
            END:VCARD
        """.trimIndent()
        val e = VCard.parse(v).single()
        assertEquals("見本 太郎", e.name)
        assertEquals("みほん たろう", e.nameKana)
        assertEquals("株式会社サンプル", e.company)
        assertEquals("営業部", e.department)
        assertEquals("090-1111-2222", e.mobile)
        assertEquals("03-1111-3333", e.fax)
        assertEquals("東京都千代田区千代田1-1", e.address)
        assertEquals("100-0001", e.postalCode)
    }

    @Test fun updateInfo() {
        val json = """{"versionName":"0.2.0","versionCode":200,"apkUrl":"https://example.com/a.apk","sha256":"${"a".repeat(64)}","notes":"x"}"""
        val u = UpdateInfo.parse(json)!!
        assertEquals(200, u.versionCode)
        assertNull(UpdateInfo.parse(json.replace("https://", "http://")))
        assertEquals(10203, UpdateInfo.codeOf("1.2.3"))
    }

    @Test fun searchNormalization() {
        assertEquals(Normalizer.forSearch("ヤマダ"), Normalizer.forSearch("やまだ"))
        assertEquals(Normalizer.forSearch("ABC"), Normalizer.forSearch("ａｂｃ"))
        assertTrue(Normalizer.forSearch("株式会社 サンプル").contains(Normalizer.forSearch("さんぷる")))
        assertEquals("カ", Normalizer.indexLabel("かとう"))
    }
}
