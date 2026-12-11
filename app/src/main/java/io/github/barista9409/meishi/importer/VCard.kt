package io.github.barista9409.meishi.importer

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/** vCard（.vcf）から読み取った1件 */
data class VCardEntry(
    val name: String = "", val nameKana: String = "", val company: String = "", val department: String = "",
    val title: String = "", val postalCode: String = "", val address: String = "",
    val phone: String = "", val mobile: String = "", val fax: String = "", val email: String = "",
    val url: String = "", val note: String = "", val other: String = "",
)

object VCard {
    fun parse(text: String): List<VCardEntry> {
        // 折り返しをつなげる（行頭の空白／QUOTED-PRINTABLE の行末 =）
        val unfolded = text.replace("\r\n", "\n").replace(Regex("""=\n"""), "").replace(Regex("""\n[ \t]"""), "")
        val result = mutableListOf<VCardEntry>()
        var props: MutableList<Pair<String, String>>? = null
        for (line in unfolded.split('\n')) {
            val t = line.trimEnd()
            when {
                t.equals("BEGIN:VCARD", true) -> props = mutableListOf()
                t.equals("END:VCARD", true) -> { props?.let { result += build(it) }; props = null }
                props != null && t.contains(':') -> {
                    val idx = t.indexOf(':')
                    props.add(t.substring(0, idx) to t.substring(idx + 1))
                }
            }
        }
        return result
    }

    private fun build(props: List<Pair<String, String>>): VCardEntry {
        var e = VCardEntry()
        val others = mutableListOf<String>()
        var lastKana = ""; var firstKana = ""
        var nName = ""
        for ((rawKey, rawValue) in props) {
            val params = rawKey.split(';')
            val name = params[0].substringAfter('.').uppercase()
            val paramStr = rawKey.uppercase()
            val value = decodeValue(rawValue, paramStr)
            when (name) {
                "FN" -> if (e.name.isEmpty()) e = e.copy(name = value.trim())
                "N" -> {
                    val p = splitStructured(value)
                    nName = listOf(p.getOrElse(0) { "" }, p.getOrElse(1) { "" }).filter { it.isNotBlank() }.joinToString(" ")
                }
                "X-PHONETIC-LAST-NAME" -> lastKana = value.trim()
                "X-PHONETIC-FIRST-NAME" -> firstKana = value.trim()
                "SORT-STRING" -> if (e.nameKana.isEmpty()) e = e.copy(nameKana = value.trim())
                "ORG" -> {
                    val p = splitStructured(value)
                    e = e.copy(company = p.getOrElse(0) { "" }.trim(), department = p.drop(1).filter { it.isNotBlank() }.joinToString(" "))
                }
                "TITLE", "ROLE" -> if (e.title.isEmpty()) e = e.copy(title = value.trim())
                "TEL" -> {
                    val v = value.trim()
                    when {
                        paramStr.contains("FAX") -> if (e.fax.isEmpty()) e = e.copy(fax = v) else others += "FAX: $v"
                        paramStr.contains("CELL") -> if (e.mobile.isEmpty()) e = e.copy(mobile = v) else others += "携帯: $v"
                        else -> if (e.phone.isEmpty()) e = e.copy(phone = v) else others += "電話: $v"
                    }
                }
                "EMAIL" -> if (e.email.isEmpty()) e = e.copy(email = value.trim()) else others += "メール: ${value.trim()}"
                "URL" -> if (e.url.isEmpty()) e = e.copy(url = value.trim()) else others += "URL: ${value.trim()}"
                "ADR" -> {
                    // ;;番地;市区町村;都道府県;郵便番号;国
                    val p = splitStructured(value)
                    val addr = listOf(p.getOrElse(4) { "" }, p.getOrElse(3) { "" }, p.getOrElse(2) { "" }, p.getOrElse(1) { "" })
                        .filter { it.isNotBlank() }.joinToString("")
                    if (e.address.isEmpty()) e = e.copy(address = addr, postalCode = p.getOrElse(5) { "" }.trim())
                    else others += "住所: $addr"
                }
                "NOTE" -> e = e.copy(note = listOf(e.note, value.trim()).filter { it.isNotBlank() }.joinToString("\n"))
            }
        }
        if (e.name.isEmpty()) e = e.copy(name = nName)
        val kana = listOf(lastKana, firstKana).filter { it.isNotBlank() }.joinToString(" ")
        if (kana.isNotEmpty()) e = e.copy(nameKana = kana)
        return e.copy(other = others.joinToString("\n"))
    }

    private fun splitStructured(v: String): List<String> {
        val out = mutableListOf<String>(); val sb = StringBuilder(); var i = 0
        while (i < v.length) {
            val c = v[i]
            if (c == '\\' && i + 1 < v.length) { sb.append(v[i + 1]); i += 2; continue }
            if (c == ';') { out += sb.toString(); sb.clear() } else sb.append(c)
            i++
        }
        out += sb.toString()
        return out
    }

    private fun decodeValue(v: String, params: String): String {
        val charset = Regex("""CHARSET=([A-Za-z0-9_\-]+)""").find(params)?.groupValues?.get(1)
            ?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
        val raw = if (params.contains("QUOTED-PRINTABLE")) {
            val out = ByteArrayOutputStream(); var i = 0
            while (i < v.length) {
                if (v[i] == '=' && i + 2 < v.length) {
                    val hex = v.substring(i + 1, minOf(i + 3, v.length))
                    val b = hex.toIntOrNull(16)
                    if (b != null && hex.length == 2) { out.write(b); i += 3; continue }
                }
                out.write(v[i].code.toByte().toInt()); i++
            }
            String(out.toByteArray(), charset)
        } else v
        return raw.replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",")
    }
}
