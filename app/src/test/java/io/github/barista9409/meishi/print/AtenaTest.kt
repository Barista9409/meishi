package io.github.barista9409.meishi.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AtenaTest {
    @Test fun honorific() {
        assertEquals("様", Atena.honorificFor("見本", "太郎"))
        assertEquals("様", Atena.honorificFor("見本", ""))
        assertEquals("御中", Atena.honorificFor("株式会社サンプル", ""))
        assertEquals("御中", Atena.honorificFor("サンプル歯科医院", ""))
        assertEquals("御中", Atena.honorificFor("見本商店", ""))
    }

    @Test fun kanjiNumbers() {
        assertEquals("見本町一二三―四五", Atena.vertical("見本町123-45"))
        assertEquals("サンプルハイツ一〇一", Atena.vertical("サンプルハイツ101"))
        // カタカナの長音はそのまま
        assertEquals("パーク", Atena.vertical("パーク"))
    }

    @Test fun splitsBuilding() {
        assertEquals(listOf("東京都見本区見本町1-2-3", "サンプルハイツ101"), Atena.splitAddress("〒100-0001 東京都見本区見本町1-2-3 サンプルハイツ101"))
        assertEquals(listOf("東京都見本区見本町1-2-3"), Atena.splitAddress("東京都見本区見本町1-2-3"))
        // 番地の中の空白は詰め、番地のあとの屋号・建物名は次の行に
        assertEquals(listOf("見本市見本町4丁目14-16"), Atena.printLines(listOf("見本市見本町　4　丁目　14-16")))
        assertEquals(listOf("見本県見本市五条6丁目4-1", "サンプル工房"), Atena.printLines(listOf("見本県見本市五条6丁目4-1　サンプル工房")))
        assertEquals(listOf("見本区見本町1-2-3", "サンプル ハイツ 101", "2行目"), Atena.printLines(listOf("見本区 見本町1-2-3 サンプル ハイツ 101", "2行目")))
        assertEquals(listOf("見本町1丁目2番3号", "株式会社サンプル"), Atena.printLines(listOf("見本町1丁目 2番 3号 株式会社サンプル")))
        assertEquals(listOf("見本市見本町四丁目一四ー一六"), Atena.printLines(listOf("見本市見本町　四　丁目　一四ー一六")))
        // 空白がなくても、番地のすぐあとのカタカナ・建物名は次の行に
        assertEquals(listOf("見本県見本市二番町3-5-2", "サンプルマンション見本二番町507号"), Atena.printLines(listOf("見本県見本市二番町3-5-2サンプルマンション見本二番町507号")))
        assertEquals(listOf("見本市見本町1丁目2番3号", "見本荘201"), Atena.printLines(listOf("見本市見本町1丁目2番3号見本荘201")))
        assertEquals(listOf("見本市中央区北1条西2丁目"), Atena.printLines(listOf("見本市中央区北1条西2丁目")))
        assertEquals(listOf("見本町123番地の4"), Atena.printLines(listOf("見本町123番地の4")))
    }

    @Test fun problems() {
        val a = Atena("k", "見本 太郎", "", emptyList(), "", "", "見本", "太郎", emptyList(), "様")
        assertTrue(a.problems.contains("住所がありません"))
        assertTrue(a.problems.contains("郵便番号がありません"))
        val b = a.copy(postal = "100-0001", address = listOf("東京都見本区1-2-3"))
        assertFalse(b.problems.isNotEmpty())
    }

    @Test fun joint() {
        assertEquals(listOf("花子", "一郎"), Atena.parseJoint("花子、一郎"))
        assertEquals(listOf("見本 花子"), Atena.parseJoint(" 見本 花子 ,"))
    }

    @Test fun splitByKnownSurname() {
        assertEquals("見本" to "太郎", Atena.splitKnown("見本太郎", listOf("見", "見本", "サンプル")))
        assertEquals(null, Atena.splitKnown("見本", listOf("見本")))            // 名が残らない
        assertEquals(null, Atena.splitKnown("見本 太郎", listOf("見本")))       // 空白があるものは別の決まりで
        assertEquals(null, Atena.splitKnown("見本株式会社", listOf("見本")))    // 組織は分けない
    }

    @Test fun diffKeepsOnlyChanges() {
        val a = Atena("k", "見本 太郎", "1000001", listOf("東京都見本区1-2-3"), "株式会社サンプル", "", "見本", "太郎", emptyList(), "様")
        assertEquals(null, a.diff(a))
        val f = a.diff(a.copy(honorific = "御家族様", postal = "1000002"))!!
        assertEquals("御家族様", f.honorific); assertEquals("1000002", f.postal); assertEquals(null, f.family)
        assertTrue(f.touchesSource)
        assertEquals(a.copy(honorific = "御家族様", postal = "1000002"), a.with(f))
        assertFalse(Atena.Fix(honorific = "様", joint = listOf("花子")).touchesSource)
    }
}
