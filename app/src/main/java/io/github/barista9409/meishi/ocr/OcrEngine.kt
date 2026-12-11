package io.github.barista9409.meishi.ocr

import android.content.Context
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import kotlinx.coroutines.tasks.await
import java.io.File

/** 端末内の文字認識（ML Kit の日本語モデル。アプリに同梱され、通信しない） */
class OcrEngine(private val context: Context) {
    private val recognizer by lazy { TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build()) }

    data class Result(val lines: List<OcrLine>, val fullText: String)

    suspend fun recognize(file: File): Result {
        val bmp = BitmapFactory.decodeFile(file.path) ?: return Result(emptyList(), "")
        return recognize(bmp)
    }

    suspend fun recognize(bmp: android.graphics.Bitmap): Result {
        val text = recognizer.process(InputImage.fromBitmap(bmp, 0)).await()
        val lines = text.textBlocks.flatMap { block ->
            block.lines.map { line ->
                val box = line.boundingBox
                val h = box?.height() ?: 0
                // 1文字ずつの位置から、文字と文字のすき間（文字の高さに対する割合）を出す。姓と名の区切りを見つけるのに使う
                val symbols = line.elements.flatMap { it.symbols }.filter { it.text.isNotBlank() && it.boundingBox != null }
                val w = box?.width() ?: 0
                val vertical = w > 0 && h > w * 1.8
                // 縦書きなら上下のすき間を、文字の大きさ（行の幅）で割る
                val size = if (vertical) w else h
                val gaps = if (size > 0 && symbols.size >= 2) symbols.zipWithNext { a, b ->
                    (if (vertical) b.boundingBox!!.top - a.boundingBox!!.bottom else b.boundingBox!!.left - a.boundingBox!!.right).toFloat() / size
                } else emptyList()
                OcrLine(line.text, h, box?.top ?: 0, box?.left ?: 0, box?.width() ?: 0, gaps)
            }
        }.sortedWith(compareBy({ it.top / 12 }, { it.left }))
        return Result(lines, lines.joinToString("\n") { it.text })
    }
}
