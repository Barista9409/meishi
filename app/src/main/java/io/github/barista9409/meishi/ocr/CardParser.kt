package io.github.barista9409.meishi.ocr

/** 文字認識の1行。height は文字の高さ（大きい文字ほど名前らしい） */
data class OcrLine(val text: String, val height: Int = 0, val top: Int = 0, val left: Int = 0)

/** 名刺の文字から読み取った項目 */
data class ParsedCard(
    val name: String = "",
    val nameKana: String = "",
    val company: String = "",
    val department: String = "",
    val title: String = "",
    val postalCode: String = "",
    val address: String = "",
    val phone: String = "",
    val mobile: String = "",
    val fax: String = "",
    val email: String = "",
    val url: String = "",
    val other: String = "",
)

/**
 * 名刺の文字を項目に分ける。端末内だけで動き、外には何も送らない。
 * 完璧には分けられないので、編集画面で直せる前提。
 */
object CardParser {

    private val EMAIL = Regex("""[A-Za-z0-9._%+\-]+\s?@\s?[A-Za-z0-9\-]+(?:\s?\.\s?[A-Za-z0-9\-]+)*\s?\.\s?[A-Za-z]{2,}""")
    private val URL = Regex(
        """(?i)(?:https?://[^\s、,]+|www\.[^\s、,]+|\b[a-z0-9][a-z0-9\-]*(?:\.[a-z0-9\-]+)*\.(?:co\.jp|ne\.jp|or\.jp|ac\.jp|go\.jp|lg\.jp|ed\.jp|com|jp|net|org|io|biz|info|co)(?:/[^\s、,]*)?)"""
    )
    private val PHONE = Regex("""(?:\+\s?81[\s\-.]?\(?0?\)?[\s\-.]?\d{1,4}|\(?0\d{1,4}\)?)[\s\-.()]{0,2}\d{1,4}[\s\-.()]{0,2}\d{3,4}""")
    private val POSTAL = Regex("""(?:〒|郵便番号|Zip|ZIP)?\s*(\d{3})\s?[-−ー‐]\s?(\d{4})""")

    private val PREFECTURES = listOf(
        "北海道", "青森県", "岩手県", "宮城県", "秋田県", "山形県", "福島県", "茨城県", "栃木県", "群馬県",
        "埼玉県", "千葉県", "東京都", "神奈川県", "新潟県", "富山県", "石川県", "福井県", "山梨県", "長野県",
        "岐阜県", "静岡県", "愛知県", "三重県", "滋賀県", "京都府", "大阪府", "兵庫県", "奈良県", "和歌山県",
        "鳥取県", "島根県", "岡山県", "広島県", "山口県", "徳島県", "香川県", "愛媛県", "高知県", "福岡県",
        "佐賀県", "長崎県", "熊本県", "大分県", "宮崎県", "鹿児島県", "沖縄県",
    )
    private val ADDRESS_HINT = Regex("""(?:[都道府県]|[市区町村郡]).*(?:\d|[一二三四五六七八九十]+丁目|番地|番|号)""")
    private val BUILDING_HINT = Regex("""(?:ビル|タワー|ハイツ|マンション|プラザ|センター|館|棟|\d+\s?[FＦ階]|号室|Bldg|Building|Floor)""", RegexOption.IGNORE_CASE)

    private val COMPANY_WORDS = listOf(
        "株式会社", "(株)", "（株）", "㈱", "有限会社", "(有)", "㈲", "合同会社", "合資会社", "合名会社",
        "一般社団法人", "公益社団法人", "一般財団法人", "公益財団法人", "社団法人", "財団法人", "学校法人", "医療法人",
        "社会福祉法人", "特定非営利活動法人", "NPO法人", "独立行政法人", "国立研究開発法人", "国立大学法人", "地方独立行政法人",
        "大学", "高等学校", "病院", "クリニック", "事務所", "協会", "組合", "銀行", "信用金庫", "証券", "保険",
        "研究所", "機構", "省", "庁", "市役所", "区役所", "町役場", "県庁", "グループ本社", "ホールディングス",
    )
    private val COMPANY_WORDS_EN = Regex(
        """(?i)\b(?:inc\.?|incorporated|corp\.?|corporation|co\.,?\s?ltd\.?|ltd\.?|limited|llc|l\.l\.c\.|k\.k\.|gmbh|company|holdings|university|bank)\b"""
    )
    private val DEPT_SUFFIX = Regex(
        """[^\s]*?(?:本部|事業部|事業本部|部門|部|課|室|局|係|グループ|チーム|センター|支店|支社|営業所|工場|研究所|ユニット|オフィス|Division|Department|Dept\.?|Section|Group|Team|Unit|Office)(?=$|\s)""",
        RegexOption.IGNORE_CASE,
    )
    private val TITLES = listOf(
        "代表取締役社長", "代表取締役会長", "代表取締役副社長", "代表取締役", "取締役副社長", "専務取締役", "常務取締役",
        "取締役", "執行役員", "上席執行役員", "常務執行役員", "専務執行役員", "執行役", "代表執行役", "監査役",
        "会長", "社長", "副社長", "専務", "常務", "理事長", "副理事長", "理事", "院長", "副院長", "所長", "副所長",
        "支店長", "支社長", "工場長", "本部長", "副本部長", "事業部長", "部長", "副部長", "部長代理", "次長",
        "室長", "課長", "課長代理", "副課長", "係長", "主任", "主査", "主幹", "参事", "副参事", "班長", "店長", "副店長",
        "マネージャー", "マネジャー", "シニアマネージャー", "ゼネラルマネージャー", "リーダー", "チーフ", "ディレクター",
        "プロデューサー", "エンジニア", "デザイナー", "コンサルタント", "アナリスト", "スペシャリスト", "アドバイザー",
        "教授", "准教授", "助教", "講師", "研究員", "主任研究員", "上席研究員", "弁護士", "弁理士", "税理士",
        "公認会計士", "司法書士", "行政書士", "社会保険労務士", "医師", "看護師", "薬剤師", "代表", "担当",
        "CEO", "CTO", "CFO", "COO", "CIO", "CMO", "CPO", "President", "Vice President", "VP", "Director",
        "Manager", "General Manager", "Senior Manager", "Engineer", "Designer", "Consultant", "Chairman", "Founder",
        "Co-Founder", "Partner", "Representative", "Leader", "Chief", "Officer", "Head", "Professor",
    ).sortedByDescending { it.length }

    private val KANA_ONLY = Regex("""^[ぁ-ゖァ-ヺー・\s]+$""")
    private val CJK_NAME = Regex("""^[一-龥々〆ヵヶぁ-ゖァ-ヺー]{1,5}\s?[一-龥々〆ヵヶぁ-ゖァ-ヺー]{1,6}$""")
    private val LATIN_NAME = Regex("""^[A-Z][a-zA-Z'\-]+(?:\s[A-Z][a-zA-Z'\-.]*){1,3}$""")
    private val LABEL_ONLY = Regex("""(?i)^(?:tel|fax|e-?mail|mail|url|web|mobile|携帯|電話|住所|〒)[\s:：.]*$""")

    fun parse(lines: List<OcrLine>): ParsedCard {
        val items = lines.map { it.copy(text = normalize(it.text)) }.filter { it.text.isNotBlank() }
        val used = BooleanArray(items.size)
        // 1行の中で使った部分を消していく（残りをほかの項目にあてる）
        val rest = items.map { it.text }.toMutableList()

        val emails = mutableListOf<String>()
        val urls = mutableListOf<String>()
        val phones = mutableListOf<String>()
        val mobiles = mutableListOf<String>()
        val faxes = mutableListOf<String>()
        val others = mutableListOf<String>()
        var postal = ""
        var address = ""

        // メール
        for (i in rest.indices) {
            EMAIL.findAll(rest[i]).toList().forEach { m ->
                emails += m.value.replace(" ", "")
                rest[i] = rest[i].replace(m.value, " ")
            }
        }
        // URL
        for (i in rest.indices) {
            URL.findAll(rest[i]).toList().forEach { m ->
                val v = m.value.trimEnd('.', ')', '）')
                if (v.any { it.isLetter() }) {
                    urls += v
                    rest[i] = rest[i].replace(m.value, " ")
                }
            }
        }
        // 郵便番号・住所（電話番号より先に。123-4567 を電話と間違えないように）
        for (i in rest.indices) {
            val line = rest[i]
            val pm = POSTAL.find(line)
            val looksPostal = pm != null && (line.contains('〒') || line.contains("郵便") || line.contains("zip", true) ||
                isAddressLike(line.substring(pm.range.last + 1)) || (i + 1 < rest.size && isAddressLike(rest[i + 1])))
            if (pm != null && looksPostal && postal.isEmpty() && !isPhoneContext(line, pm.range.first)) {
                postal = "${pm.groupValues[1]}-${pm.groupValues[2]}"
                val after = line.substring(pm.range.last + 1).trim().trimStart(':', '：').trim()
                rest[i] = line.substring(0, pm.range.first).replace("〒", "").trim()
                if (isAddressLike(after) && address.isEmpty()) {
                    address = cutAddress(after).also { rest[i] = (rest[i] + " " + after.removePrefix(it)).trim() }
                } else if (after.isNotEmpty()) {
                    rest[i] = (rest[i] + " " + after).trim()
                }
                if (address.isEmpty() && i + 1 < rest.size && isAddressLike(rest[i + 1])) {
                    address = cutAddress(rest[i + 1]); rest[i + 1] = rest[i + 1].removePrefix(address).trim()
                }
            }
        }
        if (address.isEmpty()) {
            for (i in rest.indices) {
                if (isAddressLike(rest[i])) {
                    address = cutAddress(rest[i].removePrefix("住所").trim().trimStart(':', '：').trim())
                    rest[i] = rest[i].replace(address, "").replace("住所", "").trim()
                    break
                }
            }
        }
        // 住所の次の行がビル名なら続ける
        if (address.isNotEmpty()) {
            val idx = items.indexOfFirst { normalize(it.text).contains(address.take(6)) }
            if (idx >= 0 && idx + 1 < rest.size) {
                val next = rest[idx + 1]
                if (next.isNotBlank() && BUILDING_HINT.containsMatchIn(next) && !PHONE.containsMatchIn(next) && !hasCompanyWord(next)) {
                    address = "$address ${next.trim()}"; rest[idx + 1] = ""
                }
            }
        }
        // 電話番号（ラベルで振り分け）
        for (i in rest.indices) {
            val line = rest[i]
            var prevEnd = 0
            val matches = PHONE.findAll(line).toList()
            for (m in matches) {
                val digits = m.value.count { it.isDigit() }
                if (digits < 9 || digits > 13) continue
                val label = line.substring(prevEnd, m.range.first)
                val number = cleanPhone(m.value)
                when (phoneKind(label, number)) {
                    PhoneKind.FAX -> faxes += number
                    PhoneKind.MOBILE -> mobiles += number
                    PhoneKind.PHONE -> phones += number
                }
                prevEnd = m.range.last + 1
            }
            if (matches.any { it.value.count(Char::isDigit) in 9..13 }) {
                var r = line
                matches.forEach { r = r.replace(it.value, " ") }
                rest[i] = stripLabels(r)
            }
        }

        // 会社名
        var company = ""
        run {
            var best = -1; var bestScore = 0
            for (i in rest.indices) {
                val s = companyScore(rest[i])
                if (s > bestScore) { bestScore = s; best = i }
            }
            if (best >= 0) {
                company = fixLatinLookalikes(rest[best].trim())
                rest[best] = ""
                used[best] = true
            }
        }

        // 役職と部署
        val titles = mutableListOf<String>()
        val depts = mutableListOf<String>()
        for (i in rest.indices) {
            var line = rest[i]
            if (line.isBlank()) continue
            var foundTitle = false
            for (t in TITLES) {
                val idx = indexOfWord(line, t)
                if (idx >= 0) {
                    val end = titleEnd(line, idx + t.length)
                    titles += line.substring(idx, end).trim()
                    var before = line.substring(0, idx)
                    // 「DX推進課長」→ 部署「DX推進課」＋役職「課長」（「〇〇担当課長」は「〇〇担当」＋「課長」）
                    val unit = t.removeSuffix("長")
                    if (t.endsWith("長") && unit in GLUED_UNITS && before.isNotEmpty() && !before.last().isWhitespace() && !before.endsWith("担当")) {
                        before += unit
                    }
                    line = (before + " " + line.substring(end)).replace(Regex("\\s+"), " ").trim()
                    foundTitle = true
                    break
                }
            }
            // 役職のある行の残りは部署（「開発戦略課技術戦略担当」のように部・課で終わらないものも）
            if (foundTitle && line.isNotEmpty() && !(isNameLike(line) && (line.contains(' ') || line.length <= 5)) && line.replace("兼", "").trim(' ', ',', '、', '/').length >= 2) {
                depts += line.trim(' ', ',', '、', '/')
                rest[i] = ""
                continue
            }
            val d = DEPT_SUFFIX.findAll(line).toList()
            // 「阿部 一郎」のような名前（部で終わる姓）は部署にしない
            val nameWithBu = d.isNotEmpty() && isNameLike(line) && line.contains(' ') && d.last().range.last + 1 < line.length
            if (d.isNotEmpty() && !nameWithBu) {
                val first = d.first().range.first
                val last = d.last().range.last + 1
                val dept = line.substring(first, last).trim()
                if (dept.isNotEmpty() && !hasCompanyWord(dept)) {
                    depts += dept
                    line = (line.substring(0, first) + " " + line.substring(last)).trim()
                }
            }
            if (foundTitle || d.isNotEmpty()) rest[i] = line
        }

        // ふりがな（かなだけの行）
        var kana = ""
        for (i in rest.indices) {
            val t = rest[i].trim()
            if (t.length in 2..20 && KANA_ONLY.matches(t) && t.count { it != ' ' } >= 3 && kana.isEmpty()) {
                kana = t.replace(Regex("\\s+"), " ")
                rest[i] = ""
            }
        }

        // 名前：名前らしい行のうち文字がいちばん大きいもの
        var name = ""
        run {
            var best = -1; var bestScore = Int.MIN_VALUE
            for (i in rest.indices) {
                val t = rest[i].trim()
                if (!isNameLike(t)) continue
                val cjk = CJK_NAME.matches(t)
                val score = items[i].height * 10 + (if (cjk) 50 else 0) + (if (t.contains(' ')) 5 else 0)
                if (score > bestScore) { bestScore = score; best = i }
            }
            if (best >= 0) {
                name = rest[best].trim().replace(Regex("\\s+"), " ")
                rest[best] = ""
                // 姓と名の間が広いと別々の行になる。同じ高さ・同じ大きさで横に並んだ漢字・かなをつなげる
                val b = items[best]
                if (b.height > 0 && !name.contains(' ') && SHORT_CJK.matches(name)) {
                    val partner = rest.indices.filter { j ->
                        val o = items[j]
                        val t = rest[j].trim()
                        j != best && SHORT_CJK.matches(t) && o.height > 0 &&
                            kotlin.math.abs(o.height - b.height) <= maxOf(o.height, b.height) * 0.3 &&
                            kotlin.math.abs(o.top - b.top) <= maxOf(o.height, b.height) * 0.6 && o.left != b.left
                    }.minByOrNull { kotlin.math.abs(items[it].left - b.left) }
                    if (partner != null) {
                        val p = rest[partner].trim()
                        name = if (items[partner].left < b.left) "$p $name" else "$name $p"
                        rest[partner] = ""
                    }
                }
            }
        }

        // 残りはその他へ
        for (i in rest.indices) {
            val t = stripLabels(rest[i]).trim()
            if (t.length >= 2 && !LABEL_ONLY.matches(t)) others += t
        }
        val extraEmails = emails.drop(1).map { "メール: $it" }
        val extraUrls = urls.drop(1).map { "URL: $it" }
        val extraPhones = phones.drop(1).map { "電話: $it" } + mobiles.drop(1).map { "携帯: $it" } + faxes.drop(1).map { "FAX: $it" }

        address = fixPrefecture(address.replace("|", "").replace("｜", ""))

        return ParsedCard(
            name = name,
            nameKana = kana,
            company = company,
            department = depts.joinToString(" "),
            title = titles.distinct().joinToString(" "),
            postalCode = postal,
            address = address.trim(),
            phone = phones.firstOrNull().orEmpty(),
            mobile = mobiles.firstOrNull().orEmpty(),
            fax = faxes.firstOrNull().orEmpty(),
            email = emails.firstOrNull().orEmpty(),
            url = urls.firstOrNull().orEmpty(),
            other = (extraEmails + extraUrls + extraPhones + others).joinToString("\n"),
        )
    }

    /** 全角英数を半角に、全角空白を半角に */
    fun normalize(s: String): String =
        java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKC)
            .replace('　', ' ')
            .replace(Regex("[ \\t]+"), " ")
            .trim()

    /** 部・課などに「長」がついた役職。「DX推進課長」を部署と役職に分けるのに使う */
    private val GLUED_UNITS = setOf("課", "部", "室", "本部", "事業部", "局", "係", "支店", "支社", "工場", "店", "所", "班", "センター", "グループ")
    private val SHORT_CJK = Regex("""^[一-龥々〆ヵヶぁ-ゖァ-ヺー]{1,4}$""")

    /** ロゴの書体で英字の O がカタカナの「ロ」に読まれるのを直す（英字のとなりだけ） */
    fun fixLatinLookalikes(s: String): String =
        s.replace(Regex("""(?<=[A-Za-z])ロ|ロ(?=[A-Za-z])"""), "O")

    /** 「石県」のように都道府県名の1文字が抜けたものを直す（「大府市」のような市の名前は直さない） */
    fun fixPrefecture(address: String): String {
        if (address.isEmpty() || PREFECTURES.any { address.startsWith(it) }) return address
        for (p in PREFECTURES) {
            for (k in 1 until p.length - 1) {
                val broken = p.removeRange(k, k + 1)
                if (address.startsWith(broken)) {
                    val next = address.getOrNull(broken.length)
                    if (next != null && next !in "市区町村郡") return p + address.substring(broken.length)
                }
            }
        }
        return address
    }

    private enum class PhoneKind { PHONE, MOBILE, FAX }

    private fun phoneKind(label: String, number: String): PhoneKind {
        val l = label.lowercase()
        return when {
            Regex("""fax|ファックス|ファクス|ﾌｧｯｸｽ|(^|[^a-z])f\s*[:.]?\s*$""").containsMatchIn(l) -> PhoneKind.FAX
            Regex("""mobile|mob|cell|携帯|ケータイ|(^|[^a-z])m\s*[:.]?\s*$""").containsMatchIn(l) -> PhoneKind.MOBILE
            Regex("""tel|phone|電話|代表|直通|(^|[^a-z])[tp]\s*[:.]?\s*$""").containsMatchIn(l) -> PhoneKind.PHONE
            Regex("""^(?:\+81[\s\-]?)?0?[789]0""").containsMatchIn(number) -> PhoneKind.MOBILE
            else -> PhoneKind.PHONE
        }
    }

    private fun isPhoneContext(line: String, pos: Int): Boolean {
        val before = line.substring(0, pos).lowercase()
        return Regex("""(tel|fax|phone|電話|携帯|mobile)\s*[:.]?\s*$""").containsMatchIn(before)
    }

    private fun cleanPhone(s: String): String =
        s.trim().replace(Regex("""\s*[-.]\s*"""), "-").replace(Regex("""\s+"""), "-")
            .replace("(", "").replace(")", "-").replace("--", "-").trim('-')

    private fun isAddressLike(s: String): Boolean {
        val t = s.trim()
        if (t.isEmpty()) return false
        if (PREFECTURES.any { t.startsWith(it) || t.startsWith("住所" + it) || t.startsWith("住所:$it") }) return true
        return ADDRESS_HINT.containsMatchIn(t) && !hasCompanyWord(t) && !EMAIL.containsMatchIn(t)
    }

    /** 住所の行から、電話番号などが続いていたら手前で切る */
    private fun cutAddress(s: String): String {
        val m = Regex("""(?i)\s(?:tel|fax|t|f|電話)\s*[:.]?\s*\d""").find(s)
        return (if (m != null) s.substring(0, m.range.first) else s).trim()
    }

    private fun hasCompanyWord(s: String): Boolean =
        COMPANY_WORDS.any { s.contains(it) } || COMPANY_WORDS_EN.containsMatchIn(s)

    private fun companyScore(s: String): Int {
        val t = s.trim()
        if (t.length < 2) return 0
        var score = 0
        if (listOf("株式会社", "(株)", "㈱", "有限会社", "合同会社", "法人").any { t.contains(it) }) score += 10
        else if (COMPANY_WORDS.any { t.contains(it) }) score += 6
        if (COMPANY_WORDS_EN.containsMatchIn(t)) score += 5
        if (score > 0 && DEPT_SUFFIX.containsMatchIn(t) && !t.contains("株式会社")) score -= 3
        return score
    }

    private fun isNameLike(s: String): Boolean {
        val t = s.trim()
        if (t.length < 2 || t.length > 25) return false
        if (t.any { it.isDigit() } || t.contains('@')) return false
        if (hasCompanyWord(t)) return false
        if (TITLES.any { it.length >= 2 && t == it }) return false
        if (KANA_ONLY.matches(t) && t.length > 7) return false
        return CJK_NAME.matches(t) || LATIN_NAME.matches(t)
    }

    /** 英語の役職は単語の切れ目でだけ一致させる */
    private fun indexOfWord(line: String, word: String): Int {
        if (word.first().isLetter() && word.first() < '\u0080') {
            val m = Regex("""(?i)(?<![A-Za-z])${Regex.escape(word)}(?![A-Za-z])""").find(line)
            return m?.range?.first ?: -1
        }
        return line.indexOf(word)
    }

    /** 役職の語に続く「代理」「補佐」や英語の続き（of Sales など）も役職に含める */
    private fun titleEnd(line: String, from: Int): Int {
        var end = from
        val tail = line.substring(from)
        Regex("""^(?:代理|補佐|心得|兼\S+)""").find(tail)?.let { end += it.value.length }
        if (from > 0 && line[from - 1].isLetter() && line[from - 1] < '\u0080') {
            Regex("""^(?:\s(?:of|,)\s?[A-Za-z&\s]+)""").find(tail)?.let { end += it.value.length }
        }
        return end.coerceAtMost(line.length)
    }

    private fun stripLabels(s: String): String =
        s.replace(Regex("""(?i)(?<![A-Za-z])(?:e-?mail|mail|tel|fax|url|web|mobile|phone|携帯電話|携帯|電話番号|電話|メール)\s*[:：.]?(?=\s|$)"""), " ")
            .replace(Regex("""(?<![A-Za-z])[TFMEP]\s*[:：]\s*(?=\s|$)"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim().trim('/', '|', ':', '：', '・').trim()
}
