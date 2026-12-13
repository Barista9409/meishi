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
    /** 端末の連絡先の ID（連絡先から作ったときだけ。連絡先そのものを直すのに使う） */
    val contactId: Long = 0,
    /** ラベル（年賀状の年ごとの記録を見るのに使う） */
    val labels: List<String> = emptyList(),
) {
    /** 足りないもの（あれば警告） */
    val problems: List<String> get() = buildList {
        if (address.all { it.isBlank() }) add("住所がありません")
        if (Atena.digits(postal).length != 7) add("郵便番号がありません")
        if (family.isBlank() && given.isBlank()) add("名前がありません")
    }

    /** 本人が手で直した分（宛名印刷だけで使う。null はもとのまま） */
    data class Fix(
        val honorific: String? = null,
        val joint: List<String>? = null,
        val postal: String? = null,
        val address: List<String>? = null,
        val skip: Boolean = false,
        val showOrg: Boolean? = null,
        val family: String? = null,
        val given: String? = null,
        val company: String? = null,
        val department: String? = null,
    ) {
        /** 連絡先・名刺そのものに書ける項目を直しているか */
        val touchesSource: Boolean get() = listOf(postal, family, given, company, department).any { it != null } || address != null

        /** 連絡先の画面に出す説明（「敬称：御家族様」など） */
        fun describe(): List<String> = buildList {
            if (family != null || given != null) add("名前：" + listOfNotNull(family, given).joinToString(" "))
            honorific?.let { add("敬称：$it") }
            joint?.let { add("連名：" + it.joinToString("、").ifEmpty { "なし" }) }
            showOrg?.let { add(if (it) "所属先を入れる" else "所属先を入れない") }
            if (company != null || department != null) add("所属先：" + listOfNotNull(company, department).joinToString(" "))
            postal?.let { add("郵便番号：$it") }
            address?.let { add("住所：" + it.joinToString(" ")) }
            if (skip) add("印刷しない")
        }
    }

    fun with(f: Fix?): Atena = if (f == null) this else copy(
        honorific = f.honorific ?: honorific, joint = f.joint ?: joint,
        postal = f.postal ?: postal, address = f.address ?: address, showOrg = f.showOrg ?: showOrg,
        family = f.family ?: family, given = f.given ?: given, company = f.company ?: company, department = f.department ?: department,
    )

    /** 直したあと（edited）との違い。skip はそのまま引き継ぐ */
    fun diff(edited: Atena, skip: Boolean = false): Fix? = Fix(
        honorific = edited.honorific.takeIf { it != honorific },
        joint = edited.joint.takeIf { it != joint },
        postal = edited.postal.takeIf { it != postal },
        address = edited.address.takeIf { it != address },
        skip = skip,
        showOrg = edited.showOrg.takeIf { it != showOrg },
        family = edited.family.takeIf { it != family },
        given = edited.given.takeIf { it != given },
        company = edited.company.takeIf { it != company },
        department = edited.department.takeIf { it != department },
    ).takeIf { it != Fix() }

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
         * 住所を2行に分ける。番地までを1行目に（中の空白は詰める）、そのあとの建物名・屋号などを2行目に。郵便番号は消す
         */
        fun splitAddress(s: String): List<String> {
            val t = s.replace(Regex("^〒?\\s*\\d{3}-?\\d{4}\\s*"), "").replace('\n', ' ').trim()
            if (t.isEmpty()) return emptyList()
            val (head, rest) = cut(t)
            return listOfNotNull(head, rest)
        }

        /**
         * 宛名に書く住所の行：1行ずつ、番地の中の空白（「涌波 4 丁目 14-16」）を詰め、
         * 番地のあとに空白をはさんで続く建物名・屋号（「4-1 サンプル工房」）は次の行へ
         */
        fun printLines(address: List<String>): List<String> = address.flatMap { l -> cut(l.trim()).let { (h, r) -> listOfNotNull(h.takeIf { it.isNotBlank() }, r) } }

        private const val NUM = "0123456789０１２３４５６７８９〇一二三四五六七八九十"
        private const val DASH = "-－‐−ー―–—"

        /** 番地までと、そのあと（建物名など。なければ null） */
        private fun cut(line: String): Pair<String, String?> {
            val (h, r) = cutAtSpace(line)
            if (r != null) return h to r
            return cutAtBuilding(h)
        }

        private const val ARABIC = "0123456789０１２３４５６７８９"
        /** 建物名・屋号らしい言葉 */
        private val BUILDING = Regex("ビル|マンション|ハイツ|コーポ|アパート|レジデンス|ハウス|メゾン|ヴィラ|タワー|プラザ|パレス|ガーデン|テラス|荘|寮|棟|館|工房|会社|事務所|団地|住宅|号室|階|病院|学校|センター")
        private val NUMBER_RUN = Regex("[0-9０-９]+(?:(?:丁目|番地|番|号|の|[-－‐−ー―–—])[0-9０-９]+)*(?:丁目|番地|番|号)?")

        /**
         * 空白のない住所（「見本町3-5-2サンプルマンション見本507号」）で、番地（算用数字のかたまり）のすぐあとに
         * カタカナか建物名らしい言葉が続くなら、そこから次の行へ。「北1条西2丁目」のような番地の続きは分けない
         */
        private fun cutAtBuilding(line: String): Pair<String, String?> {
            for (m in NUMBER_RUN.findAll(line)) {
                val rest = line.substring(m.range.last + 1)
                if (rest.isEmpty()) break
                val c = rest[0]
                val kata = c in 'ァ'..'ヺ' && c != 'ー'
                if (kata || BUILDING.containsMatchIn(rest) && rest[0] !in ARABIC && !rest.startsWith("条") && !rest.startsWith("線"))
                    return line.substring(0, m.range.last + 1) to rest
            }
            return line to null
        }

        /** 空白のあとの建物名など */
        private fun cutAtSpace(line: String): Pair<String, String?> {
            val tokens = line.split(Regex("[ 　]+")).filter { it.isNotEmpty() }
            if (tokens.size < 2) return line to null
            val head = StringBuilder(tokens[0])
            for (i in 1 until tokens.size) {
                val t = tokens[i]
                val done = head.last() in NUM || head.endsWith("番地") || head.endsWith("号") || head.endsWith("番")
                // 番地まで書き終わっていて、次が数字・丁目・番・号・「の」・ハイフンで始まらないなら、そこからは建物名など
                val goesOn = t[0] in NUM || t[0] in DASH || t.startsWith("丁目") || t.startsWith("番") || t.startsWith("号") || t.startsWith("の")
                if (done && !goesOn && head.any { it in NUM }) return head.toString() to tokens.drop(i).joinToString(" ")
                head.append(t)
            }
            return head.toString() to null
        }

        /**
         * 姓と名がつながった名前（「見本太郎」）を、ほかの人の姓（「見本」）で分ける。長い姓を先に。分けられなければ null
         */
        fun splitKnown(name: String, surnames: Collection<String>): Pair<String, String>? {
            val n = name.trim()
            if (n.isEmpty() || n.any { it == ' ' || it == '　' } || looksOrg(n)) return null
            return surnames.filter { it.length in 1 until n.length && n.startsWith(it) }.maxByOrNull { it.length }?.let { it to n.substring(it.length) }
        }

        /** 「花子、一郎」などを連名の並びに */
        fun parseJoint(s: String): List<String> = s.split(Regex("[,、，\n]")).map { it.trim() }.filter { it.isNotEmpty() }
    }
}
