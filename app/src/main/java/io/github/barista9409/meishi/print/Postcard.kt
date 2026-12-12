package io.github.barista9409.meishi.print

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import java.io.File

/** 差出人（はがきの左下）。送り主ごとに持つ（家族・仕事など） */
data class Sender(
    /** 送り主の呼び名（「家族」「仕事」など）。2つめからは年の記録の名前のうしろに付く（「年賀2026・仕事」） */
    val profile: String = "",
    /** この送り主でいつも使う送り先のラベル */
    val label: String? = null,
    val show: Boolean = true,
    val postal: String = "",
    val address: List<String> = emptyList(),
    val family: String = "",
    val given: String = "",
    /** 連名（名だけ） */
    val joint: List<String> = emptyList(),
)

/**
 * はがきの表（宛名面）を描く。単位は mm（はがき 100×148mm、左上が原点）。
 * 郵便番号の枠の位置は日本郵便の決まりに合わせ、プリンターのずれは offset（mm）で直す
 */
object Postcard {
    const val W = 100f
    const val H = 148f

    /** 受取人の郵便番号の枠（左端の x、mm）。上から 12mm、幅 5.7mm、高さ 8mm */
    private val TO_BOX_X = floatArrayOf(44.3f, 51.3f, 58.3f, 65.8f, 72.6f, 79.4f, 86.2f)
    private const val TO_BOX_Y = 12f; private const val TO_BOX_W = 5.7f; private const val TO_BOX_H = 8f
    /** 差出人の郵便番号の枠（左下） */
    private val FROM_BOX_X = floatArrayOf(5.8f, 9.8f, 13.8f, 18.6f, 22.6f, 26.6f, 30.6f)
    private const val FROM_BOX_Y = 128f; private const val FROM_BOX_W = 4f; private const val FROM_BOX_H = 6.5f

    /** 縦書きで横に倒す文字 */
    private const val ROTATE = "ー―－-‐−～〜…‥（）()「」『』【】［］[]〈〉《》＝=→←"
    /** 小さい字（右上に寄せる） */
    private const val SMALL = "ぁぃぅぇぉっゃゅょゎァィゥェォッャュョヮヵヶ"
    /** 句読点（右上に寄せる） */
    private const val PUNCT = "、。，．,."

    private val cache = mutableMapOf<String, Typeface>()

    /** アプリに入れてあるフォント（SIL OFL 1.1。JIS 第1・第2水準に絞ってある。ない字は端末の字で出る） */
    private val BUNDLED = listOf(
        "YujiSyuku.ttf" to "毛筆・楷書", "YujiBoku.ttf" to "毛筆・太字", "ZenKurenaido.ttf" to "筆ペン",
        "KleeOne.ttf" to "手書き", "ShipporiMincho.ttf" to "明朝・上品",
    )

    /** 選べるフォント（ID・名前）：明朝・ゴシック・アプリに入れたフォントと、本人が足したフォント */
    fun fonts(context: Context): List<Pair<String, String>> =
        listOf("serif" to "明朝", "sans" to "ゴシック") + BUNDLED.map { (f, n) -> "asset:$f" to n } + (File(context.filesDir, "fonts").listFiles()?.sortedBy { it.name }?.map { "file:${it.name}" to it.nameWithoutExtension }.orEmpty())

    /** フォント（id は fonts() の ID。なければ明朝。端末に明朝がなければふつうの字） */
    fun typeface(context: Context, id: String = "serif"): Typeface = cache.getOrPut(id) {
        runCatching {
            when {
                id.startsWith("file:") -> Typeface.createFromFile(File(File(context.filesDir, "fonts"), id.removePrefix("file:")))
                id.startsWith("asset:") -> Typeface.createFromAsset(context.assets, "fonts/" + id.removePrefix("asset:"))
                else -> {
                    val key = if (id == "sans") "SansCJK" else "SerifCJK"
                    if (Build.VERSION.SDK_INT >= 29) {
                        val f = android.graphics.fonts.SystemFonts.getAvailableFonts().firstOrNull { it.file?.name?.contains(key, true) == true }
                        f?.file?.let { file -> Typeface.Builder(file).setTtcIndex(f.ttcIndex).build() }
                    } else File("/system/fonts/Noto${key}-Regular.ttc").takeIf { it.exists() }?.let { Typeface.createFromFile(it) }
                }
            }
        }.getOrNull() ?: Typeface.create(if (id == "sans") Typeface.SANS_SERIF else Typeface.SERIF, Typeface.NORMAL)
    }

    /** 宛名面を描く。canvas は 1mm = scale ピクセル */
    fun draw(canvas: Canvas, a: Atena, s: Sender, tf: Typeface, scale: Float, offsetX: Float = 0f, offsetY: Float = 0f, guides: Boolean = false) {
        canvas.save()
        canvas.scale(scale, scale)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; typeface = tf }
        if (guides) {
            // 見本だけ：はがきの赤い枠（印刷はしない）
            val red = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(220, 60, 60); style = Paint.Style.STROKE; strokeWidth = 0.25f }
            TO_BOX_X.forEach { canvas.drawRect(it, TO_BOX_Y, it + TO_BOX_W, TO_BOX_Y + TO_BOX_H, red) }
            FROM_BOX_X.forEach { canvas.drawRect(it, FROM_BOX_Y, it + FROM_BOX_W, FROM_BOX_Y + FROM_BOX_H, red) }
            canvas.drawRect(8f, 8f, 30f, 34f, red)   // 切手の場所
        }
        canvas.translate(offsetX, offsetY)

        // 郵便番号
        Atena.digits(a.postal).take(7).forEachIndexed { i, ch -> centered(canvas, ch.toString(), TO_BOX_X[i] + TO_BOX_W / 2, TO_BOX_Y + TO_BOX_H / 2, 5.6f, ink) }

        // 住所（右から縦に）。1行目は郵便番号の枠の右端にそろえ、枠の少し下から。
        // 2行目（建物など）は1行目の左に、1字以上下げて、下を1行目の終わりにそろえる
        val lines = a.address.map { Atena.vertical(it) }.filter { it.isNotBlank() }
        val addrSize = 5.6f
        val addrTop = 25f
        val addrBottom = 118f
        val addrX = 88f
        val line1Len = minOf(lines.firstOrNull()?.length?.times(addrSize) ?: 0f, addrBottom - addrTop)
        lines.forEachIndexed { i, line ->
            val x = addrX - i * (addrSize + 1.6f)
            if (i == 0) vertical(canvas, line, x, addrTop, addrBottom - addrTop, addrSize, ink)
            else {
                val len = minOf(line.length * addrSize, addrBottom - addrTop - addrSize)
                val t = maxOf(addrTop + addrSize * 1.5f, addrTop + line1Len - len)
                vertical(canvas, line, x, t, addrBottom - t, addrSize, ink)
            }
        }
        // 会社・部署（住所の左に、住所より小さく、名前より上から）
        val org = (if (a.showOrg) listOf(a.company, a.department) else emptyList()).filter { it.isNotBlank() }.map { Atena.vertical(it) }
        val orgX0 = addrX - lines.size.coerceAtLeast(1) * (addrSize + 1.6f) - 1.5f
        org.forEachIndexed { i, t -> vertical(canvas, t, orgX0 - i * 5.6f, addrTop + addrSize * 2, 62f, 4.6f, ink) }

        // 名前（まん中に大きく、上下に均等に配る）。姓と名の間は少しあけ、敬称は同じ大きさで名のすぐ下に。
        // 連名は左に並べ、名の頭と敬称の高さをそろえる（姓が違う人は「姓 名」で同じ形に）
        val people = buildList {
            add(a.family to a.given)
            a.joint.forEach { j -> val p = j.trim().split(Regex("[ \u3000]+"), limit = 2); add(if (p.size == 2) p[0] to p[1] else "" to p[0]) }
        }
        val famLen = people.maxOf { it.first.length }
        val givLen = people.maxOf { it.second.length }
        val nameGap = if (givLen > 0 && famLen > 0) 0.4f else 0f
        val honGap = 0.4f
        val chars = famLen + givLen + a.honorific.length
        val units = chars + nameGap + honGap
        val top = 31f
        val span = 92f   // 名前から敬称までの長さのめやす（はがきの下から 25mm ほどあける）
        val nameSize = minOf(if (people.size >= 3) 11f else if (people.size == 2) 13f else 15f, span / units)
        // 短い名前は字の間を少しあけて、間延びしすぎない程度に長さをそろえる
        val track = ((span - units * nameSize) / maxOf(chars - 1, 1)).coerceIn(0f, nameSize * 0.35f)
        val step = nameSize + track
        val colGap = nameSize * 1.25f
        val centerX = (if (org.isEmpty()) 51f else 47f) + (people.size - 1) * colGap / 2
        val givenTop = top + famLen * step + nameGap * nameSize
        val honTop = givenTop + givLen * step + (honGap * nameSize)
        people.forEachIndexed { i, (fam, giv) ->
            val x = centerX - i * colGap
            // 姓は名の上にそろえて下づめ（連名で名だけの人は姓を書かない）
            if (fam.isNotEmpty()) spaced(canvas, fam, x, top + (famLen - fam.length) * step, nameSize, step, ink)
            if (giv.isNotEmpty()) spaced(canvas, giv, x, givenTop, nameSize, step, ink)
            spaced(canvas, a.honorific, x, honTop, nameSize, step, ink)
        }

        // 差出人（左下）。住所は右に小さく、名前は左に大きく。どちらも下を郵便番号の枠の上でそろえる
        if (s.show && (s.family.isNotBlank() || s.address.any { it.isNotBlank() })) {
            Atena.digits(s.postal).take(7).forEachIndexed { i, ch -> centered(canvas, ch.toString(), FROM_BOX_X[i] + FROM_BOX_W / 2, FROM_BOX_Y + FROM_BOX_H / 2, 4f, ink) }
            val bottom = 123f
            val sl = s.address.map { Atena.vertical(it) }.filter { it.isNotBlank() }
            val az = 3.6f
            sl.forEachIndexed { i, line ->
                val len = minOf(line.length * az, 48f)
                vertical(canvas, line, 32f - i * (az + 1f), if (i == 0) bottom - 4f - len else bottom - len, len, az, ink)
            }
            val me = listOf(s.family to s.given) + s.joint.map { "" to it }
            val fz = 5.4f
            val sx = 32f - sl.size.coerceAtLeast(1) * (az + 1f) - fz * 0.6f
            val sFam = s.family.length; val sGiv = me.maxOf { it.second.length }
            val sLen = (sFam + sGiv + (if (sFam > 0 && sGiv > 0) 0.4f else 0f)) * fz
            val sTop = bottom - sLen
            me.forEachIndexed { i, (fam, giv) ->
                val x = sx - i * fz * 1.3f
                if (fam.isNotEmpty()) spaced(canvas, fam, x, sTop, fz, fz, ink)
                if (giv.isNotEmpty()) spaced(canvas, giv, x, bottom - sGiv * fz, fz, fz, ink)
            }
        }
        canvas.restore()
    }

    /** 1文字を (cx, cy) のまん中に */
    private fun centered(canvas: Canvas, t: String, cx: Float, cy: Float, size: Float, p: Paint) {
        p.textSize = size; p.textAlign = Paint.Align.CENTER
        val fm = p.fontMetrics
        canvas.drawText(t, cx, cy - (fm.ascent + fm.descent) / 2, p)
    }

    /** 半角の英数字のかたまり（縦書きでは横に倒して書く） */
    private fun isLatin(ch: Char) = ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '.' || ch == '&' || ch == '\''

    /** 縦書き。x は列のまん中、上から maxH の中に収める（入らなければ字を小さくする）。半角の英字は横に倒す */
    private fun vertical(canvas: Canvas, text: String, x: Float, top: Float, maxH: Float, size: Float, p: Paint) {
        if (text.isEmpty()) return
        // かたまりに分ける（英字の続き・それ以外の1字）
        val parts = mutableListOf<String>()
        var k = 0
        while (k < text.length) {
            if (isLatin(text[k])) { var e = k; while (e < text.length && (isLatin(text[e]) || (text[e] == ' ' && e + 1 < text.length && isLatin(text[e + 1])))) e++; parts += text.substring(k, e); k = e }
            else { parts += text[k].toString(); k++ }
        }
        p.textAlign = Paint.Align.CENTER
        fun lenAt(sz: Float): Float { p.textSize = sz; return parts.sumOf { s -> (if (s.length > 1 || isLatin(s[0])) p.measureText(s) + sz * 0.1f else sz).toDouble() }.toFloat() }
        var sz = size
        if (lenAt(sz) > maxH) sz *= maxH / lenAt(sz)
        p.textSize = sz
        val fm = p.fontMetrics
        val base = -(fm.ascent + fm.descent) / 2
        var y = top
        for (s in parts) {
            val ch = s[0]
            if (s.length > 1 || isLatin(ch)) {
                val w = p.measureText(s)
                val cy = y + w / 2
                canvas.save(); canvas.rotate(90f, x, cy); canvas.drawText(s, x, cy + base, p); canvas.restore()
                y += w + sz * 0.1f
                continue
            }
            val cy = y + sz / 2
            when {
                ch == ' ' || ch == '\u3000' -> {}
                // 番地の区切り（―）は字の半分ほどの短い縦線に
                ch == '―' -> { val sp = Paint(p).apply { style = Paint.Style.STROKE; strokeWidth = sz * 0.07f }; canvas.drawLine(x, cy - sz * 0.28f, x, cy + sz * 0.28f, sp) }
                ch in ROTATE -> { canvas.save(); canvas.rotate(90f, x, cy); canvas.drawText(s, x, cy + base, p); canvas.restore() }
                ch in SMALL -> canvas.drawText(s, x + sz * 0.1f, cy + base - sz * 0.1f, p)
                ch in PUNCT -> canvas.drawText(s, x + sz * 0.6f, cy + base - sz * 0.55f, p)
                else -> canvas.drawText(s, x, cy + base, p)
            }
            y += sz
        }
    }

    /** 名前用：1字ずつ step の間隔で縦に置く */
    private fun spaced(canvas: Canvas, text: String, x: Float, top: Float, size: Float, step: Float, p: Paint) {
        text.forEachIndexed { i, ch -> vertical(canvas, ch.toString(), x, top + i * step, size, size, p) }
    }

    /** 見本の画像（幅 px） */
    fun preview(context: Context, a: Atena, s: Sender, widthPx: Int, offsetX: Float, offsetY: Float, font: String = "serif"): Bitmap {
        val scale = widthPx / W
        val bmp = Bitmap.createBitmap(widthPx, (H * scale).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        draw(c, a, s, typeface(context, font), scale, offsetX, offsetY, guides = true)
        return bmp
    }
}
