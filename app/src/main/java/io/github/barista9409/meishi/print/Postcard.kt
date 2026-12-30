package io.github.barista9409.meishi.print

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import java.io.File

/** 差出人（はがきの左下）。帳面ごとに持つ */
data class Sender(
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
 * 郵便番号の枠の位置は日本郵便の決まりに合わせ、プリンターのずれは offset（mm）、縮んで刷られる分は zoom（倍率）で直す
 */
object Postcard {
    const val W = 100f
    const val H = 148f

    /** 受取人の郵便番号の枠（左端の x、mm）。上から 12mm、幅 5.7mm、高さ 8mm */
    private val TO_BOX_X = floatArrayOf(44.3f, 51.3f, 58.3f, 65.8f, 72.6f, 79.4f, 86.2f)
    private const val TO_BOX_Y = 12f; private const val TO_BOX_W = 5.7f; private const val TO_BOX_H = 8f
    /** 差出人の郵便番号の枠（左下）。上下の位置は 2027年用の年賀はがきの実物で測った（枠は上から 123.2〜129.7mm） */
    private val FROM_BOX_X = floatArrayOf(5.8f, 9.8f, 13.8f, 18.6f, 22.6f, 26.6f, 30.6f)
    private const val FROM_BOX_Y = 123.2f; private const val FROM_BOX_W = 4f; private const val FROM_BOX_H = 6.5f

    /** 縦書きで横に倒す文字 */
    private const val ROTATE = "ー―－-‐−～〜…‥（）()「」『』【】［］[]〈〉《》＝=→←"
    /** 小さい字（右上に寄せる） */
    private const val SMALL = "ぁぃぅぇぉっゃゅょゎァィゥェォッャュョヮヵヶ"
    /** 句読点（右上に寄せる） */
    private const val PUNCT = "、。，．,."

    private val cache = mutableMapOf<String, Typeface>()

    /** アプリに入れてあるフォント（ライセンスは assets/fonts/README_fonts.txt） */
    private val BUNDLED = listOf(
        "KouzanMouhitsu.ttf" to "毛筆（衡山毛筆）", "Harenosora.otf" to "明朝（はれのそら明朝）", "Kokoro.otf" to "明朝・細身（こころ明朝体）",
        "ShipporiMincho.ttf" to "明朝・上品（しっぽり明朝）",
    )
    private val BUNDLED_AFTER = listOf("KleeOne.ttf" to "手書き風（Klee One）")

    /** 最初に選んでおくフォント */
    const val DEFAULT_FONT = "asset:KouzanMouhitsu.ttf"

    /** 選べるフォント（ID・名前）：アプリに入れたフォント・ゴシック（端末の Noto Sans）と、本人が足したフォント */
    fun fonts(context: Context): List<Pair<String, String>> =
        BUNDLED.map { (f, n) -> "asset:$f" to n } + ("sans" to "ゴシック（Noto Sans）") + BUNDLED_AFTER.map { (f, n) -> "asset:$f" to n } +
            (File(context.filesDir, "fonts").listFiles()?.sortedBy { it.name }?.map { "file:${it.name}" to it.nameWithoutExtension }.orEmpty())

    /** 選べなくなったフォント（前の版の明朝・毛筆など）は最初のフォントに */
    fun usable(context: Context, id: String): String = if (fonts(context).any { it.first == id }) id else DEFAULT_FONT

    /** フォント（id は fonts() の ID。なければ明朝。端末に明朝がなければふつうの字） */
    fun typeface(context: Context, id: String = DEFAULT_FONT): Typeface = cache.getOrPut(id) {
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

    /**
     * 直しを入れた位置（mm）：はがきのまん中（center）から zoom 倍に広げる。プリンターが余白の分だけ縮めて刷ると、ちょうど元の位置に戻る。
     * offset は縮んだあとの紙の上での mm
     */
    internal fun corrected(v: Float, center: Float, zoom: Float, offset: Float): Float = center + (v - center + offset) * zoom

    /** 宛名面を描く。canvas は 1mm = scale ピクセル。zoom は大きさの直し（1 = そのまま） */
    fun draw(canvas: Canvas, a: Atena, s: Sender, tf: Typeface, scale: Float, offsetX: Float = 0f, offsetY: Float = 0f, guides: Boolean = false, zoom: Float = 1f) {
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
        canvas.translate(corrected(0f, W / 2, zoom, offsetX), corrected(0f, H / 2, zoom, offsetY))
        canvas.scale(zoom, zoom)

        // 郵便番号
        Atena.digits(a.postal).take(7).forEachIndexed { i, ch -> centered(canvas, ch.toString(), TO_BOX_X[i] + TO_BOX_W / 2, TO_BOX_Y + TO_BOX_H / 2, 5.6f, ink) }

        // 決まりはパイロットの「はがきを書こう」に合わせる：
        // 宛名は郵便番号の1桁目と2桁目の間を中心に、姓と名をあけず等分に。「様」をいちばん大きく。
        // 住所は7桁目の枠を中心に宛名より小さく。2行目は半字下げて、さらに小さく。
        // 差出人は名前の中心を差出人の郵便番号の2桁目と3桁目の間に、左端を切手の左端にそろえ（左に寄せる）、全体で2番目に大きく。
        // 住所は名前の右に、1字ほど上から（斜めに）、差出人の郵便番号の枠の右端より出ないように
        val addrSize = 5.4f
        val addrTop = TO_BOX_Y + TO_BOX_H + 4f
        val addrBottom = 120f
        // 字を小さくしすぎない：1行目は 4.4mm、2行目からは 3.8mm より小さくなるなら、区切りのよいところで折り返す
        val lines = Atena.printLines(a.address).map { Atena.vertical(it) }.filter { it.isNotBlank() }.let { ls ->
            ls.flatMapIndexed { i, l -> wrap(l, ((addrBottom - addrTop - if (i == 0) 0f else addrSize) / (if (i == 0) 4.4f else 3.8f)).toInt()) }
        }
        val addrX = TO_BOX_X[6] + TO_BOX_W / 2
        lines.forEachIndexed { i, line ->
            if (i == 0) vertical(canvas, line, addrX, addrTop, addrBottom - addrTop, addrSize, ink)
            else {
                val sz = addrSize * 0.85f
                val t = addrTop + addrSize * (0.5f + i * 0.5f)
                vertical(canvas, line, addrX - addrSize - 1.2f - (i - 1) * (sz + 1f), t, addrBottom - t, sz, ink)
            }
        }
        // 会社・部署（住所の左に、住所より小さく）
        val org = (if (a.showOrg) listOf(a.company, a.department) else emptyList()).filter { it.isNotBlank() }.map { Atena.vertical(it) }
            .flatMap { wrap(it, (60f / 3.6f).toInt()) }   // 3.6mm より小さくしない
        val orgX0 = addrX - lines.size.coerceAtLeast(1) * (addrSize + 1.2f) - 1f
        org.forEachIndexed { i, t -> vertical(canvas, t, orgX0 - i * 5.4f, addrTop + addrSize * 1.5f, 60f, 4.4f, ink) }

        // 宛名：1人1列。名前（姓＋名）は下づめで「様」の上に続け、敬称は全員そろえる。
        // 字の大きさは、高さ（字数）と幅（人数。右の住所・会社と左の差出人の住所の間に入るように）の両方で決める。
        // 短い名前は間をあけすぎない。かたまりははがきの真ん中（郵便番号の1桁目と2桁目の間）に置き、住所や差出人にかかるときだけずらす
        val people = buildList {
            add(a.family + a.given)
            a.joint.forEach { j -> add(j.trim().replace(Regex("[ \u3000]+"), "")) }
        }
        val n = people.size
        val nameLen = people.maxOf { it.length }
        val slots = nameLen + a.honorific.length
        val top = TO_BOX_Y + TO_BOX_H + 7f
        val bottom = FROM_BOX_Y - 6f
        val addrLeft = (listOf(addrX - addrSize / 2) + lines.indices.drop(1).map { i -> addrX - addrSize - 1.2f - (i - 1) * (addrSize * 0.85f + 1f) - addrSize * 0.85f / 2 } +
            org.indices.map { i -> orgX0 - i * 5.4f - 2.2f }).min()
        val right = addrLeft - 2.5f
        val left = if (s.show && (s.family.isNotBlank() || s.address.any { it.isNotBlank() })) FROM_BOX_X[6] + FROM_BOX_W + 2.5f else 8f
        val stepMax = (bottom - top) / maxOf(slots, 1)
        val nameSize = minOf(if (n == 1) 12.5f else 11f, (right - left) / ((n - 1) * 1.3f + 1f), stepMax * 0.9f).coerceAtLeast(5f)   // 5mm より小さくしない
        val honSize = minOf(stepMax * 0.98f, nameSize * 1.1f)   // 「様」をいちばん大きく
        val step = minOf(stepMax, nameSize * 1.4f)
        val blockTop = top + (bottom - top - step * slots) * 0.35f
        val colGap = nameSize * 1.3f
        val half = (n - 1) * colGap / 2
        val nameCenter = TO_BOX_X[0] + TO_BOX_W + (TO_BOX_X[1] - TO_BOX_X[0] - TO_BOX_W) / 2
        val centerX = maxOf(minOf(nameCenter, right - nameSize / 2 - half), left + nameSize / 2 + half)
        fun slotTop(k: Int, sz: Float) = blockTop + k * step + (step - sz) / 2
        people.forEachIndexed { i, name ->
            val x = centerX + half - i * colGap
            name.forEachIndexed { k, ch -> glyph(canvas, ch, x, slotTop(nameLen - name.length + k, nameSize), nameSize, ink) }
            a.honorific.forEachIndexed { k, ch -> glyph(canvas, ch, x, slotTop(nameLen + k, honSize), honSize, ink) }
        }

        // 差出人（左下）
        if (s.show && (s.family.isNotBlank() || s.address.any { it.isNotBlank() })) {
            Atena.digits(s.postal).take(7).forEachIndexed { i, ch -> centered(canvas, ch.toString(), FROM_BOX_X[i] + FROM_BOX_W / 2, FROM_BOX_Y + FROM_BOX_H / 2, 4f, ink) }
            val me = listOf(s.family to s.given) + s.joint.map { "" to it.trim() }
            val sFam = s.family.length; val sGiv = me.maxOf { it.second.length }
            val sBottom = FROM_BOX_Y - 4f
            val sl = Atena.printLines(s.address).map { Atena.vertical(it) }.filter { it.isNotBlank() }
                .flatMap { wrap(it, ((sBottom - 60f) / 3.0f).toInt()) }   // 3mm より小さくしない
            // 差出人の場所：差出人の郵便番号の枠の左端から右端まで。名前の列（連名は人数分）と住所の列をこの幅に収める
            val areaL = FROM_BOX_X[0]; val areaR = FROM_BOX_X[6] + FROM_BOX_W
            val cols = (me.size - 1) * 1.25f + 1f                     // 名前の列の幅（字の大きさの何倍か）
            fun addrW(az: Float) = sl.size * (az + 0.8f) + if (sl.isEmpty()) 0f else 1.5f
            var az = 3.8f
            fun fit(az: Float) = minOf(7f, 52f / maxOf(sFam + sGiv, 1), (areaR - areaL - addrW(az)) / cols)   // 全体で2番目に大きく
            var fz = fit(az)
            if (fz < 3.6f) { az = 3.2f; fz = fit(az) }                 // 連名が多いときは住所も少し小さく
            fz = fz.coerceAtLeast(3f)   // 3mm より小さくしない
            val sGap = fz * 1.25f
            // いちばん左の名前の中心は郵便番号の2桁目と3桁目の間に（左端が切手の左端あたり）。連名は右へ。入らなければ左へ寄せる
            val namesW = fz * cols
            val leftX = minOf(FROM_BOX_X[2], areaR - addrW(az) - namesW + fz / 2).coerceAtLeast(areaL + fz / 2)
            val sTop = sBottom - (sFam + sGiv) * fz
            me.forEachIndexed { i, (fam, giv) ->
                val x = leftX + (me.size - 1 - i) * sGap
                fam.forEachIndexed { k, ch -> vertical(canvas, ch.toString(), x, sTop + k * fz, fz, fz, ink) }
                giv.forEachIndexed { k, ch -> vertical(canvas, ch.toString(), x, sTop + (sFam + k) * fz, fz, fz, ink) }
            }
            // 住所：名前の右に、名前より1字ほど上から。差出人の郵便番号の枠の右端より出ない
            val right = areaR
            val nameRight = leftX + (me.size - 1) * sGap + fz / 2
            sl.forEachIndexed { i, line ->
                val sz = if (i == 0) az else az * 0.9f
                val x = minOf(right - az / 2, nameRight + 1.5f + az / 2 + (sl.size - 1) * (az + 0.8f)) - i * (az + 0.8f)
                // 名前より1字ほど上から。長い住所はさらに上から始めて、字を縮めない
                val t = minOf(sTop - fz + i * az, sBottom - line.length * sz).coerceAtLeast(60f)
                vertical(canvas, line, x, t, sBottom - t, sz, ink)
            }
        }
        canvas.restore()
    }

    /**
     * 縦書きの1行が max 字を超えるなら折り返す。区切りは市・区・郡・町・村・丁目・番地・号のあとか、算用数字・漢数字の番地の前を選ぶ
     */
    internal fun wrap(line: String, max: Int): List<String> {
        if (max < 4 || line.length <= max) return listOf(line)
        val head = line.substring(0, max + 1)
        val good = (max downTo max / 2).firstOrNull { k ->
            val prev = head[k - 1]; val next = line[k]
            prev in "都道府県市区郡町村目地号" || (prev !in "〇一二三四五六七八九十―" && next in "〇一二三四五六七八九十") || prev == ' ' 
        } ?: max
        return listOf(line.substring(0, good).trim()) + wrap(line.substring(good).trim(), max)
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

    /**
     * 宛名の1字：字の枠ではなく、字の形（インクの広がり）のまん中を列のまん中に置く。
     * フォントによっては「様」などの形が枠の右に寄っていて、名前の字と列がずれて見えるため
     */
    private fun glyph(canvas: Canvas, ch: Char, x: Float, top: Float, size: Float, p: Paint) {
        if (ch == ' ' || ch == '\u3000' || ch == '―' || ch in ROTATE || ch in SMALL || ch in PUNCT || isLatin(ch)) { vertical(canvas, ch.toString(), x, top, size, size, p); return }
        p.textSize = size * inkScale(p); p.textAlign = Paint.Align.LEFT
        val path = android.graphics.Path()
        p.getTextPath(ch.toString(), 0, 1, 0f, 0f, path)
        val b = android.graphics.RectF(); path.computeBounds(b, true)
        if (b.isEmpty) { p.textAlign = Paint.Align.CENTER; vertical(canvas, ch.toString(), x, top, size, size, p); return }
        canvas.drawText(ch.toString(), x - b.centerX(), top + size / 2 - b.centerY(), p)
        p.textAlign = Paint.Align.CENTER
    }

    private val inkScales = mutableMapOf<Typeface?, Float>()

    /** フォントごとの字の見た目の大きさをそろえる倍率（「国」の形が字の枠の 0.92 ほどになるように。0.95〜1.2 倍） */
    private fun inkScale(p: Paint): Float = inkScales.getOrPut(p.typeface) {
        val q = Paint(p).apply { textSize = 100f; textAlign = Paint.Align.LEFT }
        val path = android.graphics.Path(); q.getTextPath("国", 0, 1, 0f, 0f, path)
        val b = android.graphics.RectF(); path.computeBounds(b, true)
        val ink = maxOf(b.width(), b.height()) / 100f
        if (ink <= 0f) 1f else (0.92f / ink).coerceIn(0.95f, 1.2f).let { if (it < 1.03f) 1f else it }
    }

    /** 名前用：1字ずつ step の間隔で縦に置く */
    private fun spaced(canvas: Canvas, text: String, x: Float, top: Float, size: Float, step: Float, p: Paint) {
        text.forEachIndexed { i, ch -> vertical(canvas, ch.toString(), x, top + i * step, size, size, p) }
    }

    /** 見本の画像（幅 px） */
    fun preview(context: Context, a: Atena, s: Sender, widthPx: Int, offsetX: Float, offsetY: Float, font: String = DEFAULT_FONT): Bitmap {
        val scale = widthPx / W
        val bmp = Bitmap.createBitmap(widthPx, (H * scale).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        draw(c, a, s, typeface(context, font), scale, offsetX, offsetY, guides = true)
        return bmp
    }
}
