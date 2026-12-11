package io.github.barista9409.meishi

import io.github.barista9409.meishi.importer.Wantedly
import io.github.barista9409.meishi.ocr.CardParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WantedlyTest {
    // Web 版の詳細と同じ形のダミー
    private val json = """
    {"id": 123, "name": "見本 太郎",
     "user_names": [{"name": "見本 太郎", "first_name": "太郎", "middle_name": "", "last_name": "見本", "language": "ja"},
                    {"name": "Taro Mihon", "first_name": "Taro", "middle_name": "", "last_name": "Mihon", "language": "en"}],
     "user_name_sound": "みほん たろう", "company_name_sound": "さんぷる",
     "company": "株式会社サンプル", "position": "古い役職", "short_description": "よろしくお願いします",
     "unified_contact": {"phone_numbers": [{"phone_number": "090-0000-1111", "verified": true, "label": "mobile", "from_wantedly": true}],
                         "emails": [{"email": "taro@example.com", "from_wantedly": false}]},
     "editable_aux_profile": {"id": 999, "company": "株式会社サンプル", "position": "営業本部 第一営業部 部長",
       "memo": "展示会で", "card_image_url": "https://sync.example.com/aux_profiles/999/card_image", "card_added_at": 1710720000,
       "emails": ["taro@example.com"], "phone_numbers": ["03-0000-0000", "09000001111", "03-0000-0001"],
       "addresses": [{"id": 1, "zipcode": "1000001", "line_1": "東京都見本区見本町1-2-3", "line_2": "見本ビル5F"},
                     {"id": 2, "zipcode": "", "line_1": "大阪府見本市1-1", "line_2": null}],
       "detailed_emails": [{"id": 1, "email": "taro@example.com"}],
       "detailed_phone_numbers": [{"id": 1, "phone_number": "03-0000-0000", "verified": false, "label": "work"},
                                  {"id": 2, "phone_number": "03-0000-0001", "verified": false, "label": "fax"}]}}
    """.trimIndent()

    @Test fun parsesDetail() {
        val p = Wantedly.parse(json)!!
        val c = p.card
        assertEquals("wantedly-123", c.uid)
        assertEquals("見本 太郎", c.name)
        assertEquals("みほん たろう", c.nameKana)
        assertEquals("株式会社サンプル", c.company)
        assertEquals("さんぷる", c.companyKana)
        assertEquals("営業本部 第一営業部", c.department)
        assertEquals("部長", c.title)
        assertEquals("03-0000-0000", c.phone)
        assertEquals("03-0000-0001", c.fax)
        assertEquals("090-0000-1111", c.mobile)
        assertEquals("taro@example.com", c.email)
        assertEquals("100-0001", c.postalCode)
        assertEquals("東京都見本区見本町1-2-3 見本ビル5F", c.address)
        assertEquals("展示会で", c.memo)
        assertEquals(1710720000000L, c.metAt)
        assertTrue(c.other.contains("英語の名前: Taro Mihon"))
        assertTrue(c.other.contains("住所: 大阪府見本市1-1"))
        assertEquals("https://sync.example.com/aux_profiles/999/card_image", p.imageUrl)
    }

    @Test fun nullsAndMissing() {
        val p = Wantedly.parse("""{"id": 5, "name": "見本 花子", "company": null, "editable_aux_profile": {"memo": null, "card_image_url": null}}""")!!
        assertEquals("見本 花子", p.card.name)
        assertEquals("", p.card.company)
        assertEquals("", p.card.memo)
        assertNull(p.imageUrl)
        assertNull(Wantedly.parse("not json"))
    }

    @Test fun imageUrls() {
        val u = Wantedly.imageUrls("https://sync.example.com/aux_profiles/7/card_image", "TOKEN",
            "https://sync.example.com/aux_profiles/3/card_image/thumbnail/_png?geometry=910x&access_token=TOKEN")
        assertEquals("https://sync.example.com/aux_profiles/7/card_image?access_token=TOKEN", u[0])
        assertEquals("https://sync.example.com/aux_profiles/7/card_image/thumbnail/_png?geometry=910x&access_token=TOKEN", u[1])
    }

    @Test fun splitPosition() {
        assertEquals("次世代事業開発室 技術開発部" to "シニアマネージャー", CardParser.splitPosition("次世代事業開発室 技術開発部 シニアマネージャー"))
        assertEquals("営業部" to "部長", CardParser.splitPosition("営業部長"))
        assertEquals("" to "代表取締役社長", CardParser.splitPosition("代表取締役社長"))
        assertEquals("開発部" to "", CardParser.splitPosition("開発部"))
    }
}
