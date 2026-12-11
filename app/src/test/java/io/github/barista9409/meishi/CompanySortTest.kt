package io.github.barista9409.meishi

import io.github.barista9409.meishi.data.Card
import org.junit.Assert.assertEquals
import org.junit.Test

class CompanySortTest {
    @Test fun latinCompanyIgnoresOldKana() {
        // 会社名を英字に直したら、古い読みではなく会社名で並べる
        assertEquals("XSAMPLE 見本大学", Card.companySortKey("XSAMPLE 見本大学", "サンプル"))
        assertEquals("株式会社ABC", Card.companySortKey("株式会社ABC", "えーびーしー"))
    }

    @Test fun japaneseCompanyUsesKana() {
        assertEquals("サンプル", Card.companySortKey("株式会社見本", "サンプル"))
        assertEquals("株式会社見本", Card.companySortKey("株式会社見本", ""))
    }
}
