package io.github.barista9409.meishi.print

/**
 * プリンターごとの直しの組（大きさ %・ずれ mm）。選ぶと「大きさの直し」「ずれの直し」にこの値が入る。
 * 値は、そのプリンターで刷ったはがきを測って決める
 */
data class PrinterPreset(val name: String, val zoomPercent: Int, val offsetX: Float, val offsetY: Float) {
    fun matches(zoom: Int, x: Float, y: Float) = zoom == zoomPercent && x == offsetX && y == offsetY

    companion object {
        val ALL = listOf(
            // 用紙「はがき」で約 89% に縮んで刷られる（2026-12-30 に実物で計測）
            PrinterPreset("Brother DCP-J988N", 112, 0f, -0.5f),
            PrinterPreset("ほかのプリンター（直しなし）", 100, 0f, 0f),
        )

        /** 刷る前にプリンターを聞くか：まだ一度も選んでおらず、手でも直していないとき（直しなしのまま黙って刷らないため） */
        fun shouldAsk(chosen: Boolean, zoom: Int, x: Float, y: Float) = !chosen && zoom == 100 && x == 0f && y == 0f
    }
}
