package io.github.barista9409.meishi.print

/**
 * 宛名の中身（はがきの表に書くもの）と、その作り方の決まり。Android に頼らない（テストできるように）
 */
data class Atena(
    /** 覚えておく鍵（連絡先は "c:lookupKey"、名刺は "n:uid"） */
    val key: String,
    /** 一覧に出す名前 */
    val label: String,
    val postal: String,
    /** 住所（1行目：番地まで、2行目：建物など） */
    val address: List<String>,
    /** 会社・部署（名前の右に小さく） */
    val company: String,
    val department: String,
    /** 名前（姓・名）。組織だけのときは姓に組織名を入れ、名は空 */
    val family: String,
    val given: String,
    /** 連名（名だけ。姓が違う人は「姓 名」） */
    val joint: List<String>,
    /** 敬称（様・御中・殿・先生・御一同様など） */
    val honorific: String,
    /** 会社・部署を宛名に入れるか（自宅あての年賀状では入れないことが多い） */
    val showOrg: Boolean = true,
) {
    /** 足りないもの（あれば警告） */
    val problems: List<String> get() = buildList {
        if (address.all { it.isBlank() }) add("住所がありません")
        if (Atena.digits(postal).length != 7) add("郵便番号がありません")
        if (family.isBlank() && given.isBlank()) add("名前がありません")
    }

    /** 本人が手で直した分 */
    data class Fix(
        val honorific: String? = null,
        val joint: List<String>? = null,
        val postal: String? = null,
        val address: List<String>? = null,
        val skip: Boolean = false,
        val showOrg: Boolean? = null,
    )

    fun with(f: Fix?): Atena = if (f == null) this else copy(
        honorific = f.honorific ?: honorific, joint = f.joint ?: joint,
        postal = f.postal ?: postal, address = f.address ?: address, showOrg = f.showOrg ?: showOrg,
    )

    companion object {
        fun digits(s: String) = s.map { if (it in '０'..'９') '0' + (it - '０') else it }.filter { it.isDigit() }.joinToString("")

        private val ORG_END = listOf("株式会社", "有限会社", "合同会社", "会社", "協会", "組合", "法人", "大学", "学校", "高校", "中学", "小学校", "幼稚園", "保育園",
            "病院", "医院", "クリニック", "歯科", "店", "館", "院", "所", "局", "課", "部", "室", "センター", "事務所", "役場", "役所", "市", "町", "村", "会", "団", "社", "寺", "神社", "教会")
        private val ORG_START = listOf("株式会社", "有限会社", "合同会社", "一般社団法人", "公益社団法人", "一般財団法人", "公益財団法人", "学校法人", "医療法人", "社会福祉法人", "特定非営利活動法人", "NPO法人")

        /** 名前が組織らしいか（「〇〇店」「株式会社〇〇」など） */
        fun looksOrg(name: String): Boolean {
            val n = name.replace(Regex("[\\s　]"), "")
            return n.isNotEmpty() && (ORG_START.any { n.startsWith(it) } || ORG_END.any { n.endsWith(it) } || n.any { it in 'A'..'Z' || it in 'a'..'z' } && n.length > 3)
        }

        /** 決まった敬称：人なら「様」、組織だけなら「御中」 */
        fun honorificFor(family: String, given: String): String =
            if (given.isBlank() && looksOrg(family)) "御中" else "様"

        private const val KANJI = "〇一二三四五六七八九"

        /**
         * 縦書き用の住所：数字は漢数字（1つずつ。12 → 一二）、ハイフンは「―」、空白の連続は1つに。
         * 全角・半角の英字はそのまま
         */
        fun vertical(s: String): String = buildString {
            for (ch in s) when (ch) {
                in '0'..'9' -> append(KANJI[ch - '0'])
                in '０'..'９' -> append(KANJI[ch - '０'])
                '-', '－', '‐', '−', 'ー', '―', '–', '—' -> if (isNotEmpty() && (last() in KANJI || last() == '丁')) append('―') else append(ch)
                else -> append(ch)
            }
        }.replace(Regex("[ 　]+"), " ").trim()

        /**
         * 住所を2行に分ける。空白のあと（建物名など）を2行目に。都道府県・郵便番号の「〒」は消さない
         */
        fun splitAddress(s: String): List<String> {
            val t = s.replace(Regex("^〒?\\s*\\d{3}-?\\d{4}\\s*"), "").replace('\n', ' ').trim()
            if (t.isEmpty()) return emptyList()
            val parts = t.split(Regex("[ 　]+"), limit = 2)
            return if (parts.size == 2 && parts[0].any { it.isDigit() || it in "０１２３４５６７８９" }) listOf(parts[0], parts[1]) else listOf(t)
        }

        /** 「花子、一郎」などを連名の並びに */
        fun parseJoint(s: String): List<String> = s.split(Regex("[,、，\n]")).map { it.trim() }.filter { it.isNotEmpty() }
    }
}
