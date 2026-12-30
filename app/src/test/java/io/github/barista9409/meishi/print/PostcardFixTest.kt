package io.github.barista9409.meishi.print

import org.junit.Assert.assertEquals
import org.junit.Test

/** 印刷の直し：プリンターがまん中に向けて縮めて刷っても、紙の上でねらった位置に来る */
class PostcardFixTest {
    /** 縮めて刷るプリンター */
    private fun printed(v: Float, center: Float, shrink: Float) = center + (v - center) * shrink

    @Test fun 直しなしならそのまま() {
        assertEquals(12f, Postcard.corrected(12f, 74f, 1f, 0f), 0.001f)
        assertEquals(12.5f, Postcard.corrected(12f, 74f, 1f, 0.5f), 0.001f)
    }

    @Test fun 縮んで刷られても元の位置に戻る() {
        for (v in listOf(5.8f, 47.1f, 89.0f)) assertEquals(v, printed(Postcard.corrected(v, 50f, 1.12f, 0f), 50f, 1 / 1.12f), 0.01f)
    }

    @Test fun ずれの直しは紙の上のミリ() {
        assertEquals(15.5f, printed(Postcard.corrected(16f, 74f, 1.12f, -0.5f), 74f, 1 / 1.12f), 0.01f)
    }
}
