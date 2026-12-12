package io.github.barista9409.meishi.print

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import java.io.File

/** 差出人（はがきの左下） */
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

    private var serif: Typeface? = null

    /** 明朝体（端末に入っているもの。なければふつうの字） */
    fun typeface(context: Context): Typeface {
        serif?.let { return it }
        val tf = runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val f = android.graphics.fonts.SystemFonts.getAvailableFonts().firstOrNull { it.file?.name?.contains("SerifCJK", true) == true }
                    ?: android.graphics.fonts.SystemFonts.getAvailableFonts().firstOrNull { it.file?.name?.contains("Serif", true) == true && it.file?.name?.contains("CJK", true) == true }
                f?.file?.let { file -> Typeface.Builder(file).setTtcIndex(f.ttcIndex).build() }
            } else listOf("/system/fonts/NotoSerifCJK-Regular.ttc").map(::File).firstOrNull { it.exists() }?.let { Typeface.createFromFile(it) }
        }.getOrNull() ?: Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        serif = tf
        return tf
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

        // 住所（右から縦に。1行目は右端、2行目は少し下げて左に）
        val lines = a.address.map { Atena.vertical(it) }.filter { it.isNotBlank() }
        lines.forEachIndexed { i, line ->
            val x = 90f - i * 7.5f
            vertical(canvas, line, x, 26f + if (i == 0) 0f else 12f, 108f - if (i == 0) 0f else 12f, 6.2f, ink)
        }
        // 会社・部署（住所の左に小さく）
        val org = listOf(a.company, a.department).filter { it.isNotBlank() }.map { Atena.vertical(it) }
        val orgX0 = 90f - lines.size.coerceAtLeast(1) * 7.5f - 1f
        org.forEachIndexed { i, t -> vertical(canvas, t, orgX0 - i * 6f, 32f, 70f, 5f, ink) }

        // 名前（まん中に大きく）。連名は左に並べ、敬称の高さをそろえる
        val names = buildList {
            add(listOf(a.family, a.given).filter { it.isNotBlank() }.joinToString(" "))
            a.joint.forEach { add(it) }
        }
        val nameSize = if (names.size >= 3) 8.5f else 10f
        val gap = nameSize * 1.35f
        val centerX = (if (org.isEmpty()) 50f else 47f) + (names.size - 1) * gap / 2
        val top = 30f
        val honH = a.honorific.length * nameSize
        val familyLen = a.family.length
        names.forEachIndexed { i, n ->
            val x = centerX - i * gap
            // 連名で名だけのときは、姓の分だけ下げて名の頭をそろえる
            val text = if (i > 0 && !n.contains(' ') && familyLen > 0 && a.given.isNotBlank()) " ".repeat(familyLen + 1) + n else n
            vertical(canvas, text.replace(" ", "　"), x, top, 112f - honH - 4f, nameSize, ink)
            vertical(canvas, a.honorific, x, top + 112f - honH, honH, nameSize, ink)
        }

        // 差出人（左下）
        if (s.show && (s.family.isNotBlank() || s.address.any { it.isNotBlank() })) {
            Atena.digits(s.postal).take(7).forEachIndexed { i, ch -> centered(canvas, ch.toString(), FROM_BOX_X[i] + FROM_BOX_W / 2, FROM_BOX_Y + FROM_BOX_H / 2, 4f, ink) }
            val sl = s.address.map { Atena.vertical(it) }.filter { it.isNotBlank() }
            sl.forEachIndexed { i, line -> vertical(canvas, line, 31f - i * 4.6f, 76f + if (i == 0) 0f else 5f, 47f - if (i == 0) 0f else 5f, 3.8f, ink) }
            val me = listOf(listOf(s.family, s.given).filter { it.isNotBlank() }.joinToString("　")) + s.joint
            val sx = 31f - sl.size.coerceAtLeast(1) * 4.6f - 1.5f
            me.forEachIndexed { i, n ->
                val t = if (i > 0 && s.family.isNotBlank() && s.given.isNotBlank()) "　".repeat(s.family.length + 1) + n else n
                vertical(canvas, t, sx - i * 5.5f, 84f, 40f, 4.8f, ink)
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

    /** 縦書き。x は列のまん中、上から maxH の中に収める（入らなければ字を小さくする） */
    private fun vertical(canvas: Canvas, text: String, x: Float, top: Float, maxH: Float, size: Float, p: Paint) {
        if (text.isEmpty()) return
        val n = text.length
        val sz = minOf(size, maxH / n)
        p.textSize = sz; p.textAlign = Paint.Align.CENTER
        val fm = p.fontMetrics
        var y = top
        for (ch in text) {
            val cy = y + sz / 2
            val s = ch.toString()
            when {
                ch == ' ' || ch == '　' -> {}
                ch in ROTATE -> { canvas.save(); canvas.rotate(90f, x, cy); canvas.drawText(s, x, cy - (fm.ascent + fm.descent) / 2, p); canvas.restore() }
                ch in SMALL -> canvas.drawText(s, x + sz * 0.1f, cy - (fm.ascent + fm.descent) / 2 - sz * 0.1f, p)
                ch in PUNCT -> canvas.drawText(s, x + sz * 0.6f, cy - (fm.ascent + fm.descent) / 2 - sz * 0.55f, p)
                else -> canvas.drawText(s, x, cy - (fm.ascent + fm.descent) / 2, p)
            }
            y += sz
        }
    }

    /** 見本の画像（幅 px） */
    fun preview(context: Context, a: Atena, s: Sender, widthPx: Int, offsetX: Float, offsetY: Float): Bitmap {
        val scale = widthPx / W
        val bmp = Bitmap.createBitmap(widthPx, (H * scale).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        draw(c, a, s, typeface(context), scale, offsetX, offsetY, guides = true)
        return bmp
    }
}
