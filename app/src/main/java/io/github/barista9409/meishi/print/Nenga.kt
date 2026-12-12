package io.github.barista9409.meishi.print

import java.text.Normalizer

/**
 * 年賀状の年ごとの記録。連絡先・名刺のラベルとして持つ（GitHub の同期にもそのまま乗る）。
 * - 「年賀2026」：2026年に送った
 * - 「年賀2026着」：2026年に届いた
 * - 「喪中2026」：2026年は喪中（出さない）
 */
object Nenga {
    /**
     * 送り主ごとの記録の名前のうしろ。最初の送り主は空（「年賀2026」）、ほかは「・仕事」（「年賀2026・仕事」）。
     * 喪中は相手のことなので送り主によらない
     */
    fun suffix(profile: String?) = if (profile.isNullOrBlank()) "" else "・$profile"

    fun sent(y: Int, p: String? = null) = "年賀$y${suffix(p)}"
    fun got(y: Int, p: String? = null) = "年賀${y}着${suffix(p)}"
    fun mourn(y: Int) = "喪中$y"
    fun kanchu(y: Int, p: String? = null) = "寒中$y${suffix(p)}"

    private val RECORD = Regex("^(年賀\\d{4}着?|喪中\\d{4}|寒中\\d{4})(・.+)?$")
    fun isRecord(label: String) = RECORD.matches(label)

    /** 作る年賀状の年（10月からは次の年） */
    fun defaultYear(year: Int, month: Int) = if (month >= 10) year + 1 else year

    /** その人のその年の記録（送り主ごと） */
    data class Status(val sent: Boolean, val got: Boolean, val mourn: Boolean, val kanchu: Boolean = false)
    fun status(labels: Collection<String>, y: Int, p: String? = null) =
        Status(sent(y, p) in labels, got(y, p) in labels, mourn(y) in labels, kanchu(y, p) in labels)

    /** 出すはがきの種類 */
    enum class Kind(val title: String) { NENGA("年賀状"), KANCHU("寒中見舞い") }

    /**
     * 一覧の絞り方。年賀状と寒中見舞いで出すものが違う。
     * 寒中見舞い：喪中の人（年賀状の代わり）と、年賀状が届いたのに出していない人（松の内を過ぎた返事）
     */
    enum class Filter(val title: String, val kind: Kind) {
        ALL("全員", Kind.NENGA), NOT_SENT("まだ出していない", Kind.NENGA), REPLY("届いたのに出していない", Kind.NENGA), GOT("届いた人", Kind.NENGA),
        K_TODO("寒中見舞いを出す人", Kind.KANCHU), K_MOURN("喪中の人", Kind.KANCHU), K_LATE("届いたのに出していない", Kind.KANCHU), K_ALL("全員", Kind.KANCHU);
        fun keep(s: Status) = when (this) {
            ALL, K_ALL -> true
            NOT_SENT -> !s.sent && !s.mourn
            REPLY -> s.got && !s.sent && !s.mourn
            GOT -> s.got
            K_TODO -> (s.mourn || (s.got && !s.sent)) && !s.kanchu
            K_MOURN -> s.mourn
            K_LATE -> s.got && !s.sent && !s.mourn
        }
        companion object { fun of(k: Kind) = entries.filter { it.kind == k } }
    }

    /** 今の時期にすること（一年の流れ） */
    fun season(month: Int, day: Int): String = when {
        month in 10..11 -> "喪中はがきが届いたら「喪中」を付けておきます。去年送った人・届いた人を見直して、住所を確かめます"
        month == 12 -> "「まだ出していない」で絞って年賀状を刷り、刷り終わったら「送った」を付けます"
        month == 1 && day <= 7 -> "届いた年賀状に「届いた」を付け、「届いたのに出していない」で絞って返事を出します"
        month == 1 || month == 2 -> "寒中見舞いの時期です。喪中の人と、松の内を過ぎた返事は寒中見舞いで出します"
        else -> "年賀状の準備は10月ごろから。送り先のラベルと住所を整えておきます"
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
    /** ラベルにする記録（Nenga.sent など） */
    val records: List<String>,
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

        fun parse(table: List<List<String?>>, profile: String? = null): List<NengaRow> {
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
                val records = buildList {
                    for ((i, y) in years) {
                        val v = at(i)
                        when {
                            v == "喪中" -> add(Nenga.mourn(y))
                            y == listYear -> add(Nenga.sent(y, profile))
                            v.removeSuffix(".0").let { s -> s.isNotEmpty() && s.all { it.isDigit() } } -> add(Nenga.sent(y, profile))
                        }
                        if (head.getOrNull(i + 1) == "着" && at(i + 1).isNotEmpty()) add(Nenga.got(y, profile))
                    }
                }.distinct()
                NengaRow(fam, giv, postal(r.getOrNull(cZip)), at(cAddr), at(cBld), at(cCo), at(cDept), at(cTitle),
                    cJoint.map { at(it) }.filter { it.isNotEmpty() }, records)
            }
        }
    }
}
