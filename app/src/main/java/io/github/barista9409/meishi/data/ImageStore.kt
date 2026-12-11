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

    /** 画像を取り込み、長辺 2000px・JPEG にそろえて保存する。ファイル名を返す */
    fun importFrom(uri: Uri): String? = runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        saveBytes(bytes)
    }.getOrNull()

    fun importFrom(input: InputStream): String? = runCatching { saveBytes(input.readBytes()) }.getOrNull()

    private fun saveBytes(bytes: ByteArray): String? {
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
        return save(bmp)
    }

    fun save(bmp: Bitmap): String {
        val name = "${java.util.UUID.randomUUID()}.jpg"
        file(name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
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

    companion object { const val MAX_SIDE = 2000 }
}
