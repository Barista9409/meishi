package io.github.barista9409.meishi

import io.github.barista9409.meishi.sync.Spec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpecTest {
    private val v1 = "# 仕様\n仕様の版：1（2026-12-12）\n"
    private val v2 = "# 仕様\n仕様の版：2（2027-01-01）\n"

    @Test fun readsVersion() {
        assertEquals(1, Spec.version(v1))
        assertEquals(2, Spec.version(v2))
    }

    @Test fun newEntryHasMemoSection() {
        val e = Spec.entry(v1, null)
        assertTrue(e.contains("仕様.md"))
        assertTrue(e.contains("## 本人のメモ"))
    }

    @Test fun keepsOldRulesBelowWhenNoBlock() {
        val old = "# 古い決まり\n- 見本の決まり\n"
        val e = Spec.entry(v1, old)
        assertTrue(e.endsWith(old))
        assertTrue(e.indexOf("仕様.md") < e.indexOf("# 古い決まり"))
    }

    @Test fun replacesOnlyTheAppBlock() {
        val first = Spec.entry(v1, "メモ：敬称はつけない\n")
        val second = Spec.entry(v2, first)
        assertTrue(second.contains("仕様の版 2"))
        assertTrue(!second.contains("仕様の版 1"))
        assertTrue(second.endsWith("メモ：敬称はつけない\n"))
        // 同じ版なら変わらない
        assertEquals(second, Spec.entry(v2, second))
    }
}
