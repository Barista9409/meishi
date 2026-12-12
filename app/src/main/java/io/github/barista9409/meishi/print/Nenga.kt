package io.github.barista9409.meishi.print

import java.text.Normalizer

/** 年賀状まわりの決まり（帳面の年・時期の案内・名前の比べ方） */
object Nenga {
    /** 作る年賀状の年（10月からは次の年） */
    fun defaultYear(year: Int, month: Int) = if (month >= 10) year + 1 else year

    /** 1人の、ある年の記録 */
    data class Mark(val sent: Boolean = false, val got: Boolean = false, val mourn: Boolean = false)

    /** 今の時期にすること（一年の流れ） */
    fun season(month: Int, day: Int): String = when {
        month in 10..11 -> "今年の帳面を去年の帳面から作りましょう。喪中はがきが届いたら、その人に「喪中」のラベルを付けます"
        month == 12 -> "「年賀状」を選んで刷り、刷り終わったら「送った」を付けます。差出人は家族・仕事などの組み合わせごとに覚えます"
        month == 1 && day <= 7 -> "届いた年賀状に「届いた」を付けると、「届いたのに送っていない」人がわかります。返事を出しましょう"
        month == 1 || month == 2 -> "寒中見舞いの時期です。帳面の上の「寒中見舞いを付ける」で、喪中の人と返事がまだの人に付けられます"
        else -> "年賀状の準備は10月ごろから。連絡先の住所を整えておきます"
    }

    /** 名前の比べ方（空白・全角半角の違いを無視） */
    fun key(name: String) = Normalizer.normalize(name, Normalizer.Form.NFKC).replace(Regex("\\s"), "")
}

/**
 * 年賀状リスト（Excel・CSV）の1行。見出しの行で列を決める：姓・名（または名前・氏名）・郵便番号・住所・建物名・会社名・部署名・役職・連名1〜。
 * 4桁の年の列（2025 など）があれば、いちばん新しい年をそのリストの年とし、載っている人は「送った」（その列が「喪中」なら喪中）。
 * 年の列のすぐ右が「着」の列なら、何か書いてあればその年に「届いた」。古い年の列は、数字なら「送った」、「喪中」なら喪中
 */
data class NengaRow(
    val family: String, val given: String, val postal: String, val address: String, val building: String,
    val company: String, val department: String, val title: String, val joint: List<String>,
    /** 年ごとの記録（出した・届いた・喪中） */
    val years: Map<Int, Nenga.Mark>,
) {
    val name: String get() = listOf(family, given).filter { it.isNotBlank() }.joinToString(" ")

    companion object {
        private fun clean(s: String?) = Normalizer.normalize(s.orEmpty(), Normalizer.Form.NFKC).replace('　', ' ').replace(Regex(" +"), " ").trim()
        private fun yearOf(s: String?) = clean(s).removeSuffix(".0").takeIf { Regex("^(19|20)\\d{2}$").matches(it) }?.toInt()

        /** 郵便番号：数字だけにして7桁（Excel で数にされて頭の0が消えたものも戻す） */
        fun postal(s: String?): String {
            val d = Atena.digits(clean(s).removeSuffix(".0"))
            return if (d.isEmpty() || d.length > 7) d else d.padStart(7, '0')
        }

        fun parse(table: List<List<String?>>): List<NengaRow> {
            val h = table.indexOfFirst { row -> row.any { clean(it) in listOf("姓", "名前", "氏名", "宛名") } }
            if (h < 0) return emptyList()
            val head = table[h].map { clean(it) }
            fun col(vararg names: String) = head.indexOfFirst { c -> names.any { c == it || c.startsWith(it) } }
            val cFam = col("姓", "名前", "氏名", "宛名"); val cGiven = head.indexOf("名")
            val cZip = col("郵便番号", "〒"); val cAddr = head.indexOfFirst { it == "住所" || it == "住所1" }; val cBld = col("建物", "住所2")
            val cCo = col("会社"); val cDept = col("部署"); val cTitle = col("役職")
            val cJoint = head.indices.filter { head[it].startsWith("連名") }
            val years = head.indices.mapNotNull { i -> yearOf(head[i])?.let { i to it } }
            val listYear = years.maxOfOrNull { it.second }
            return table.drop(h + 1).mapNotNull { r ->
                fun at(i: Int) = if (i < 0) "" else clean(r.getOrNull(i))
                val whole = at(cFam)
                if (whole.isEmpty()) return@mapNotNull null
                // 名の列に数（枚数など）が入っていることがあるので、字のときだけ名とする
                val g = at(cGiven).takeIf { s -> s.isNotEmpty() && s.removeSuffix(".0").any { !it.isDigit() } }.orEmpty()
                val (fam, giv) = if (g.isNotEmpty()) whole to g else whole.split(' ', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                // 「喪中」は相手が喪中（その年は年賀状を出さない）
                val records = years.associate { (i, y) ->
                    val v = at(i)
                    val mourn = v == "喪中"
                    val sent = !mourn && (y == listYear || v.removeSuffix(".0").let { s -> s.isNotEmpty() && s.all { it.isDigit() } })
                    val got = head.getOrNull(i + 1) == "着" && at(i + 1).isNotEmpty()
                    y to Nenga.Mark(sent, got, mourn)
                }.filterValues { it != Nenga.Mark() }
                NengaRow(fam, giv, postal(r.getOrNull(cZip)), at(cAddr), at(cBld), at(cCo), at(cDept), at(cTitle),
                    cJoint.map { at(it) }.filter { it.isNotEmpty() }, records)
            }
        }
    }
}
