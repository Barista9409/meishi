package io.github.barista9409.meishi.print

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.util.zip.ZipInputStream

/** 表のファイル（Excel の .xlsx の最初のシート、または CSV）を行と列の文字に読む。端末の中だけで読む */
object TableFile {
    fun read(bytes: ByteArray): List<List<String?>> =
        if (bytes.size > 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) xlsx(bytes) else csv(String(bytes, java.nio.charset.Charset.forName(charset(bytes))))

    /** BOM つき UTF-8 か、Excel が書く Shift_JIS か */
    private fun charset(b: ByteArray): String {
        if (b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte()) return "UTF-8"
        val utf = runCatching { java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b)) }.isSuccess
        return if (utf) "UTF-8" else "Shift_JIS"
    }

    fun csv(text: String): List<List<String?>> {
        val rows = mutableListOf<List<String?>>()
        var row = mutableListOf<String?>(); val cell = StringBuilder(); var quoted = false; var i = 0
        val t = text.removePrefix("﻿")
        while (i < t.length) {
            val ch = t[i]
            when {
                quoted && ch == '"' && i + 1 < t.length && t[i + 1] == '"' -> { cell.append('"'); i++ }
                ch == '"' -> quoted = !quoted
                !quoted && ch == ',' -> { row += cell.toString(); cell.clear() }
                !quoted && (ch == '\n' || ch == '\r') -> {
                    if (ch == '\r' && i + 1 < t.length && t[i + 1] == '\n') i++
                    row += cell.toString(); cell.clear(); rows += row; row = mutableListOf()
                }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString(); rows += row }
        return rows
    }

    private fun xlsx(bytes: ByteArray): List<List<String?>> {
        val files = mutableMapOf<String, ByteArray>()
        ZipInputStream(bytes.inputStream()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name == "xl/sharedStrings.xml" || e.name.startsWith("xl/worksheets/sheet")) files[e.name] = z.readBytes()
            }
        }
        val shared = files["xl/sharedStrings.xml"]?.let { sharedStrings(it.inputStream()) }.orEmpty()
        val sheet = files["xl/worksheets/sheet1.xml"] ?: files.keys.filter { it.startsWith("xl/worksheets/sheet") }.minOrNull()?.let { files[it] } ?: return emptyList()
        return sheet(sheet.inputStream(), shared)
    }

    private fun parser(i: InputStream) = Xml.newPullParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false); setInput(i, "UTF-8") }

    private fun sharedStrings(i: InputStream): List<String> {
        val out = mutableListOf<String>(); val p = parser(i); val sb = StringBuilder(); var inT = false; var inRph = false
        while (p.next() != XmlPullParser.END_DOCUMENT) when (p.eventType) {
            XmlPullParser.START_TAG -> when (p.name) { "si" -> sb.clear(); "t" -> inT = true; "rPh" -> inRph = true }
            XmlPullParser.TEXT -> if (inT && !inRph) sb.append(p.text)
            XmlPullParser.END_TAG -> when (p.name) { "si" -> out += sb.toString(); "t" -> inT = false; "rPh" -> inRph = false }   // rPh はふりがな（使わない）
        }
        return out
    }

    /** "C12" → 2（列の番号、0から） */
    private fun column(ref: String): Int = ref.takeWhile { it.isLetter() }.fold(0) { acc, c -> acc * 26 + (c.uppercaseChar() - 'A' + 1) } - 1

    private fun sheet(i: InputStream, shared: List<String>): List<List<String?>> {
        val rows = sortedMapOf<Int, MutableMap<Int, String>>(); val p = parser(i)
        var r = -1; var c = -1; var type = ""; val sb = StringBuilder(); var inV = false
        while (p.next() != XmlPullParser.END_DOCUMENT) when (p.eventType) {
            XmlPullParser.START_TAG -> when (p.name) {
                "row" -> r = (p.getAttributeValue(null, "r")?.toIntOrNull() ?: (r + 2)) - 1
                "c" -> { c = p.getAttributeValue(null, "r")?.let(::column) ?: (c + 1); type = p.getAttributeValue(null, "t").orEmpty(); sb.clear() }
                "v", "t" -> inV = true
            }
            XmlPullParser.TEXT -> if (inV) sb.append(p.text)
            XmlPullParser.END_TAG -> when (p.name) {
                "v", "t" -> inV = false
                "c" -> if (sb.isNotEmpty()) rows.getOrPut(r) { mutableMapOf() }[c] = if (type == "s") shared.getOrElse(sb.toString().toInt()) { "" } else sb.toString()
            }
        }
        return rows.values.map { m -> (0..(m.keys.maxOrNull() ?: -1)).map { m[it] } }
    }
}
