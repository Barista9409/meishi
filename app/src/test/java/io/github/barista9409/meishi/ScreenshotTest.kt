package io.github.barista9409.meishi

import io.github.barista9409.meishi.data.Card
import io.github.barista9409.meishi.importer.Screenshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class ScreenshotTest {
    private class Img(val w: Int, val h: Int) {
        val p = IntArray(w * h)
        fun fill(x: Int, y: Int, rw: Int, rh: Int, rgb: Int) {
            for (j in y until y + rh) for (i in x until x + rw) p[j * w + i] = rgb or (0xFF shl 24)
        }
    }

    /** 灰色の画面の中ほどに白い名刺（文字とロゴ入り）、その上に少し明るい灰色の帯 */
    @Test fun findsWhiteCardOnGray() {
        val img = Img(900, 2000)
        img.fill(0, 0, 900, 2000, 0x828282)
        img.fill(0, 0, 900, 90, 0x1E1E1E)
        img.fill(33, 700, 834, 48, 0x969696)
        img.fill(33, 748, 834, 503, 0xFFFFFF)
        img.fill(60, 780, 200, 80, 0x143CB4)
        for (k in 0 until 4) img.fill(300 + k * 90, 950, 70, 70, 0x101010)
        val b = Screenshot.findCard(img.p, 900, 2000)
        assertNotNull(b)
        assertEquals(748.0, b!!.top.toDouble(), 6.0)
        assertEquals(1251.0, b.bottom.toDouble(), 6.0)
        assertEquals(33.0, b.left.toDouble(), 6.0)
        assertEquals(867.0, b.right.toDouble(), 6.0)
    }

    @Test fun noCardInPlainScreen() {
        val img = Img(400, 800)
        img.fill(0, 0, 400, 800, 0xFFFFFF)
        assertNull(Screenshot.findCard(img.p, 400, 800))
    }

    @Test fun matchByNameAndEmail() {
        val a = Card(id = 1, name = "見本 太郎", company = "株式会社サンプル", email = "taro@example.com")
        val b = Card(id = 2, name = "見本 花子", company = "株式会社サンプル", email = "hanako@example.com")
        val text = "見本 太郎\n株式会社サンプル, 営業部\nプロフィール\n見 本 太 郎\nE-mail: taro@example.com"
        assertEquals(1L, Screenshot.match(text, listOf(a, b))?.id)
        assertNull(Screenshot.match("株式会社サンプル", listOf(a, b)))
    }

    /**
     * 手元の画面写真で確かめる（リポジトリには入れない）。SCREENSHOT_DIR を指定したときだけ。
     * 画像は *.rgb（1行目に「幅 高さ」、続けて RGB のバイト列）にしておく
     */
    @Test fun localScreenshots() {
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        File(dir).listFiles { f -> f.extension == "rgb" }!!.sorted().forEach { f ->
            val bytes = f.readBytes()
            val nl = bytes.indexOf('\n'.code.toByte())
            val (w, h) = String(bytes, 0, nl).split(" ").map { it.toInt() }
            val px = IntArray(w * h) { i ->
                val o = nl + 1 + i * 3
                ((bytes[o].toInt() and 0xFF) shl 16) or ((bytes[o + 1].toInt() and 0xFF) shl 8) or (bytes[o + 2].toInt() and 0xFF)
            }
            println("SHOT ${f.name} ${w}x$h -> ${Screenshot.findCard(px, w, h)}")
        }
    }
}
