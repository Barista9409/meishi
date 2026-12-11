package io.github.barista9409.meishi.importer

import io.github.barista9409.meishi.data.Card
import io.github.barista9409.meishi.data.Normalizer

/**
 * ほかの名刺アプリの画面写真（スクリーンショット）から名刺の画像を取り出し、登録ずみの名刺に結びつける。
 * Wantedly People の CSV には名刺の画像が入らないため、名刺を大きく表示した画面を写真に撮って使う。
 */
object Screenshot {
    data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left
        val height get() = bottom - top
    }

    /**
     * 画面写真の中で名刺が写っている四角を探す。見つからなければ null（そのときは画像全体を使う）。
     * 背景（画面の端の色）と大きく違う色が、横にも縦にも続いている範囲を名刺とみなす。
     * pixels は ARGB（Bitmap.getPixels と同じ並び）
     */
    fun findCard(pixels: IntArray, width: Int, height: Int): Box? {
        if (width < 50 || height < 50) return null
        val bg = background(pixels, width, height)
        val diff = BooleanArray(pixels.size) { far(pixels[it], bg) }

        // 名刺の行：横幅の半分以上が背景と違う
        val rowRuns = runs(height) { y -> count(width) { x -> diff[y * width + x] } >= width * 0.5 }
        var best: Box? = null
        for ((top, bottom) in rowRuns) {
            if (bottom - top < height * 0.08) continue
            val cols = runs(width) { x -> count(bottom - top) { i -> diff[(top + i) * width + x] } >= (bottom - top) * 0.6 }
            for ((left, right) in cols) {
                val b = Box(left, top, right, bottom)
                val ratio = maxOf(b.width, b.height).toFloat() / minOf(b.width, b.height)
                if (ratio !in 1.3f..2.1f) continue
                if (b.width.toLong() * b.height < width.toLong() * height * 0.08) continue
                if (best == null || b.width.toLong() * b.height > best.width.toLong() * best.height) best = b
            }
        }
        return best
    }

    /** 画面の端（上の 12% は通知の帯なので除く）で一番多い色 */
    private fun background(p: IntArray, w: Int, h: Int): Int {
        val counts = HashMap<Int, Int>()
        fun add(c: Int) { val k = (c shr 4) and 0x0F0F0F; counts[k] = (counts[k] ?: 0) + 1 }
        val y0 = (h * 0.12).toInt()
        for (y in y0 until h) { add(p[y * w + 1]); add(p[y * w + w - 2]) }
        for (x in 0 until w) add(p[(h - 2) * w + x])
        val k = counts.maxBy { it.value }.key
        return (k shl 4) or 0x080808
    }

    private fun far(a: Int, b: Int): Boolean {
        val dr = kotlin.math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF))
        val dg = kotlin.math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF))
        val db = kotlin.math.abs((a and 0xFF) - (b and 0xFF))
        return maxOf(dr, dg, db) > 45
    }

    private inline fun count(n: Int, f: (Int) -> Boolean): Int { var c = 0; for (i in 0 until n) if (f(i)) c++; return c }

    /** 条件を満たす連続した範囲（少しの切れ目はつなげる） */
    private inline fun runs(n: Int, f: (Int) -> Boolean): List<Pair<Int, Int>> {
        val out = mutableListOf<Pair<Int, Int>>()
        val gap = maxOf(2, n / 100)
        var start = -1; var last = -1
        for (i in 0 until n) {
            if (!f(i)) continue
            if (start < 0) start = i
            else if (i - last > gap) { out += start to last + 1; start = i }
            last = i
        }
        if (start >= 0) out += start to last + 1
        return out
    }

    /**
     * 画面写真の文字（画面の見出しの名前も含む）から、どの名刺のものかを決める。
     * メール・電話番号・名前・会社名が合うほど点を足し、一番高い1枚を返す（同点が複数なら決めない）
     */
    fun match(text: String, cards: List<Card>): Card? {
        val norm = Normalizer.forSearch(text)
        val flat = norm.replace(Regex("""\s"""), "")
        val digits = text.filter { it.isDigit() }
        val scored = cards.map { c ->
            var s = 0
            val email = c.email.trim().lowercase()
            if (email.length >= 6 && flat.contains(Normalizer.forSearch(email).replace(" ", ""))) s += 3
            listOf(c.phone, c.mobile).map { p -> p.filter { it.isDigit() } }.filter { it.length >= 10 }.forEach { if (digits.contains(it)) s += 2 }
            val name = Normalizer.forSearch(c.name).replace(Regex("""\s"""), "")
            if (name.length >= 2 && flat.contains(name)) s += 2
            val company = Normalizer.forSearch(MainCorp.strip(c.company)).replace(Regex("""\s"""), "")
            if (company.length >= 2 && flat.contains(company)) s += 1
            c to s
        }.filter { it.second >= 2 }.sortedByDescending { it.second }
        if (scored.isEmpty()) return null
        if (scored.size > 1 && scored[1].second == scored[0].second) return null
        return scored[0].first
    }

    private object MainCorp {
        fun strip(s: String) = s.replace(Regex("""株式会社|有限会社|合同会社|\(株\)|（株）|㈱"""), "").trim()
    }
}
