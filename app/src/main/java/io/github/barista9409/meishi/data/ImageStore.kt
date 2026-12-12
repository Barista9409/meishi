package io.github.barista9409.meishi.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.InputStream

/** 名刺の画像はアプリ専用の領域（filesDir/cards）だけに置く。ほかのアプリからは見えない */
class ImageStore(private val context: Context) {
    val dir: File = File(context.filesDir, "cards").apply { mkdirs() }

    fun file(name: String): File = File(dir, name)

    /** 画像を取り込み、長辺 1600px・JPEG にそろえて保存する。ファイル名を返す */
    fun importFrom(uri: Uri): String? = runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        saveBytes(bytes)
    }.getOrNull()

    fun importFrom(input: InputStream): String? = runCatching { saveBytes(input.readBytes()) }.getOrNull()

    /**
     * 大きすぎる画像（AI などが GitHub に置いたもの）を、同じ名前のまま MAX_SIDE・QUALITY に縮める。
     * 縮めたら新しい中身を返す（GitHub の画像も置き換えるため）。縮める必要がなければ null
     */
    fun shrinkIfLarge(name: String): ByteArray? = runCatching {
        val f = file(name)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        if (bounds.outWidth <= 0) return null
        if (maxOf(bounds.outWidth, bounds.outHeight) <= MAX_SIDE && f.length() <= MAX_BYTES) return null
        val bmp = decodeFitted(f.readBytes()) ?: return null
        val tmp = File(dir, "$name.part")
        tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        // 縮めても小さくならないときはそのまま
        if (tmp.length() >= f.length()) { tmp.delete(); return null }
        tmp.renameTo(f)
        f.readBytes()
    }.getOrNull()

    private fun saveBytes(bytes: ByteArray): String? = decodeFitted(bytes)?.let { save(it) }

    /** 向き（EXIF）を直し、長辺 MAX_SIDE 以内にした画像 */
    private fun decodeFitted(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        // 写真の向き（EXIF）を反映
        val rotation = runCatching {
            ExifInterface(bytes.inputStream()).rotationDegrees
        }.getOrDefault(0)
        if (rotation != 0) bmp = rotate(bmp, rotation)
        val scale = MAX_SIDE.toFloat() / maxOf(bmp.width, bmp.height)
        if (scale < 1f) bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
        return bmp
    }

    /** JPEG で保存する。長辺が MAX_SIDE より大きければ縮める（名刺の文字が読める大きさで、容量を抑える） */
    fun save(bmp: Bitmap): String {
        val name = "${java.util.UUID.randomUUID()}.jpg"
        val scale = MAX_SIDE.toFloat() / maxOf(bmp.width, bmp.height)
        val out = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        file(name).outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        return name
    }

    /** 画像を90度回す（向きが違ったとき用） */
    fun rotateFile(name: String, degrees: Int): String? {
        val bmp = BitmapFactory.decodeFile(file(name).path) ?: return null
        val newName = save(rotate(bmp, degrees))
        delete(name)
        return newName
    }

    fun delete(name: String?) {
        if (name.isNullOrBlank()) return
        file(name).delete()
    }

    private fun rotate(bmp: Bitmap, degrees: Int): Bitmap =
        Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)

    companion object {
        /** 長辺 1600px（名刺の幅 91mm で約 450dpi。小さな文字も読める）・画質 85 で、1枚 150KB 前後 */
        const val MAX_SIDE = 1600
        const val QUALITY = 85
        /** これより大きいファイルは、長辺が小さくても画質 85 で保存し直す */
        const val MAX_BYTES = 400_000L
    }
}
