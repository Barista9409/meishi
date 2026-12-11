package io.github.barista9409.meishi

import io.github.barista9409.meishi.ocr.CardParser
import io.github.barista9409.meishi.ocr.OcrLine
import io.github.barista9409.meishi.ocr.ParsedCard
import org.json.JSONObject
import org.junit.Test
import java.io.File

/**
 * 読み取りの規則の検証（tools/eval で作った名刺のデータで、項目ごとの正解率を出す）。
 * 環境変数 MEISHI_EVAL_DIR がないときは何もしない（ふだんのテストでは動かない）。
 *   MEISHI_EVAL_DIR/<組>/truth/NNN.json と <組>/<読み方>/NNN.json（oracle・tess など）
 * 結果は MEISHI_EVAL_DIR/report.txt に書く。
 */
class ParserEvalTest {
    private val fields = listOf("name", "nameKana", "company", "department", "title", "postalCode", "address", "phone", "mobile", "fax", "email", "url")

    private fun get(p: ParsedCard, f: String) = when (f) {
        "name" -> p.name; "nameKana" -> p.nameKana; "company" -> p.company; "department" -> p.department; "title" -> p.title
        "postalCode" -> p.postalCode; "address" -> p.address; "phone" -> p.phone; "mobile" -> p.mobile; "fax" -> p.fax
        "email" -> p.email; "url" -> p.url; else -> ""
    }

    private fun norm(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKC).lowercase().filter { !it.isWhitespace() }

    @Test fun evaluate() {
        val root = System.getenv("MEISHI_EVAL_DIR")?.let { File(it) } ?: return
        val report = StringBuilder()
        root.listFiles()!!.filter { File(it, "truth").isDirectory }.sortedBy { it.name }.forEach { set ->
            set.listFiles()!!.filter { it.isDirectory && it.name != "truth" && it.name != "img" }.sortedBy { it.name }.forEach { src ->
                val ok = fields.associateWith { 0 }.toMutableMap()
                val total = fields.associateWith { 0 }.toMutableMap()
                var nameSplitOk = 0; var nameTotal = 0
                val fails = StringBuilder()
                src.listFiles()!!.filter { it.name.endsWith(".json") }.sortedBy { it.name }.forEach { f ->
                    val truthFile = File(set, "truth/${f.name}")
                    if (!truthFile.exists()) return@forEach
                    val truth = JSONObject(truthFile.readText())
                    val arr = JSONObject(f.readText()).getJSONArray("lines")
                    val lines = (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        val g = o.optJSONArray("gaps")
                        OcrLine(o.getString("text"), o.optInt("height"), o.optInt("top"), o.optInt("left"), o.optInt("width"),
                            if (g == null) emptyList() else (0 until g.length()).map { g.getDouble(it).toFloat() })
                    }
                    val p = CardParser.parse(lines)
                    val miss = mutableListOf<String>()
                    for (field in fields) {
                        val want = truth.optString(field)
                        // 正解が空の項目は、読み取り結果も空なら正解
                        total[field] = total[field]!! + 1
                        if (norm(get(p, field)) == norm(want)) ok[field] = ok[field]!! + 1
                        else miss += "  $field: 正解「$want」 結果「${get(p, field)}」"
                    }
                    nameTotal++
                    if (p.name == truth.optString("name")) nameSplitOk++ else if (norm(p.name) == norm(truth.optString("name"))) miss += "  name の区切り: 正解「${truth.optString("name")}」 結果「${p.name}」"
                    if (miss.isNotEmpty()) {
                        fails.append("${set.name}/${src.name}/${f.name}\n").append(miss.joinToString("\n")).append("\n")
                        fails.append("  その他: ${p.other.replace("\n", " / ")}\n")
                    }
                }
                report.append("== ${set.name} / ${src.name}（${nameTotal} 枚）\n")
                fields.forEach { report.append("  %-11s %5.1f%%\n".format(it, 100.0 * ok[it]!! / maxOf(1, total[it]!!))) }
                report.append("  %-11s %5.1f%%\n".format("姓名の区切り", 100.0 * nameSplitOk / maxOf(1, nameTotal)))
                report.append("  全項目の平均 %5.1f%%\n".format(100.0 * ok.values.sum() / maxOf(1, total.values.sum())))
                File(root, "fails-${set.name}-${src.name}.txt").writeText(fails.toString())
            }
        }
        File(root, "report.txt").writeText(report.toString())
        println(report)
    }
}
