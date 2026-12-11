package io.github.barista9409.meishi.data

/** 検索のための文字のそろえ方 */
object Normalizer {
    /** 全角英数→半角、半角カナ→全角（NFKC）、小文字、ひらがな→カタカナ、空白を除く */
    fun forSearch(s: String): String {
        val nfkc = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKC).lowercase()
        val sb = StringBuilder(nfkc.length)
        for (ch in nfkc) {
            when {
                ch in 'ぁ'..'ゖ' -> sb.append(ch + 0x60)
                ch == ' ' || ch == '　' || ch == '\t' -> {}
                // 長音・ハイフンのゆれをそろえる
                ch == 'ー' || ch == '−' || ch == '‐' || ch == '–' || ch == '—' -> sb.append('-')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /** 検索語を空白で分ける（すべて含むものを探す） */
    fun queryTerms(q: String): List<String> =
        java.text.Normalizer.normalize(q, java.text.Normalizer.Form.NFKC)
            .split(' ', '　').map { forSearch(it) }.filter { it.isNotEmpty() }

    /** 見出し用：五十音の行（ア・カ・サ…）や英字 */
    fun indexLabel(s: String): String {
        val t = forSearch(s).firstOrNull() ?: return "#"
        val rows = listOf(
            "ア" to "アイウエオァィゥェォヴ", "カ" to "カキクケコガギグゲゴヵヶ", "サ" to "サシスセソザジズゼゾ",
            "タ" to "タチツテトダヂヅデドッ", "ナ" to "ナニヌネノ", "ハ" to "ハヒフヘホバビブベボパピプペポ",
            "マ" to "マミムメモ", "ヤ" to "ヤユヨャュョ", "ラ" to "ラリルレロ", "ワ" to "ワヲンヮ",
        )
        rows.forEach { (label, chars) -> if (t in chars) return label }
        if (t in 'a'..'z') return t.uppercaseChar().toString()
        if (t.isDigit()) return "#"
        return "漢字など"
    }
}
