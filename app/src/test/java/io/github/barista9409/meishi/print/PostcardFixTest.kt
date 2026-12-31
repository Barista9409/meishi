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

    @Test fun ブラザーの組で郵便番号が枠のまん中に来る() {
        val b = PrinterPreset.ALL.first { it.name == "Brother DCP-J988N" }
        val zoom = b.zoomPercent / 100f
        // 実物で測った刷り上がり：横は 0.8933 倍＋5.45mm、縦は 0.892 倍＋8.63mm
        fun x(v: Float) = 0.8933f * Postcard.corrected(v, 50f, zoom, b.offsetX) + 5.45f
        fun y(v: Float) = 0.892f * Postcard.corrected(v, 74f, zoom, b.offsetY) + 8.63f
        for (v in listOf(7.8f, 32.6f, 47.15f, 89.05f)) assertEquals(v, x(v), 0.4f)
        for (v in listOf(16f, 126.45f)) assertEquals(v, y(v), 0.4f)
    }

    @Test fun プリンターを選ぶまでは刷る前に聞く() {
        assertEquals(true, PrinterPreset.shouldAsk(false, 100, 0f, 0f))
        assertEquals(false, PrinterPreset.shouldAsk(true, 100, 0f, 0f))
        assertEquals(false, PrinterPreset.shouldAsk(false, 112, 0f, -0.5f))   // 前の版で選んだ人には聞かない
    }
}
