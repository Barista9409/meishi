package io.github.barista9409.meishi.ocr

/** 文字認識の1行。height は文字の高さ（大きい文字ほど名前らしい） */
data class OcrLine(
    val text: String,
    val height: Int = 0,
    val top: Int = 0,
    val left: Int = 0,
    val width: Int = 0,
    /** 空白以外の文字どうしのすき間（文字の高さに対する割合）。文字数－1 個 */
    val gaps: List<Float> = emptyList(),
)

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
    /**
     * 「部署 役職」が1つになった文字列（ほかのサービスの「役職」欄など）を部署と役職に分ける。
     * 後ろから、役職の言葉で終わる区切りを役職にする
     */
    fun splitPosition(s: String): Pair<String, String> {
        val parts = s.trim().split(Regex("""[\s　]+""")).filter { it.isNotEmpty() }.toMutableList()
        val titles = ArrayDeque<String>()
        while (parts.isNotEmpty()) {
            val t = parts.last()
            if (TITLES.any { it == t }) { titles.addFirst(t); parts.removeAt(parts.lastIndex); continue }
            val end = TITLES.filter { it.length >= 2 && t.endsWith(it) }.maxByOrNull { it.length } ?: break
            val prefix = t.dropLast(end.length)
            if (Regex("""[部課室局所署科班隊店門]$""").containsMatchIn(prefix)) {
                // 「営業部長」のような続き書き：部署と役職に分けて終わる
                parts[parts.lastIndex] = prefix; titles.addFirst(end); break
            }
            if (prefix.length >= 2 && end.first() in "部課室局所署科班店") {
                // 「営業部長」：部署は「営業部」、役職は「部長」と書くのがふつう
                parts[parts.lastIndex] = prefix + end.first(); titles.addFirst(end); break
            }
            if (prefix.length > 2) break
            titles.addFirst(t); parts.removeAt(parts.lastIndex)
        }
        return parts.joinToString(" ") to titles.joinToString(" ")
    }

    private val TITLES = listOf(
        "代表取締役社長", "代表取締役会長", "代表取締役副社長", "代表取締役", "取締役副社長", "専務取締役", "常務取締役",
        "取締役", "執行役員", "上席執行役員", "常務執行役員", "専務執行役員", "執行役", "代表執行役", "監査役",
        "会長", "社長", "副社長", "専務", "常務", "理事長", "副理事長", "理事", "院長", "副院長", "所長", "副所長",
        "支店長", "支社長", "工場長", "本部長", "副本部長", "事業部長", "部長", "副部長", "部長代理", "次長",
        "室長", "審査官", "上席審査官", "主任上席審査官", "主任審査官", "調査官", "専門官", "企画官", "担当部長", "担当課長", "担当次長", "担当係長", "課長", "課長代理", "副課長", "係長", "主任", "主査", "主幹", "参事", "副参事", "班長", "店長", "副店長",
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

    private val LEGAL_FORM_ONLY = Regex("""^(?:国立大学|公立大学|学校|医療|社会福祉|独立行政|地方独立行政|一般社団|公益社団|一般財団|公益財団|特定非営利活動|宗教|社会医療)法人$""")
    /** 「○○省」と、その下の「○○庁」などはつなげて1つの会社名にする */
    private val MINISTRY = Regex("""^\S{1,8}省$""")
    private val AGENCY = Regex("""^\S{1,8}(?:庁|局|院|研究所)$""")
    private val INSTITUTION = Regex("""(?:大学|大学校|学校|学園|学院|病院|医院|クリニック|機構|協会|財団|センター|研究所|研究機構|会)$""")

    /**
     * 縦書きの名刺で、1つの列が「後」「藤富」「朗」のように切れ切れに返ってくることがある。
     * 横の位置と文字の大きさがそろっていて、上下にすぐ続く短い漢字・かなの切れ端を、上から順に1つの行につなげる
     */
    fun mergeVerticalPieces(lines: List<OcrLine>): List<OcrLine> {
        val short = Regex("""^[\p{IsHan}\p{IsHiragana}\p{IsKatakana}ー々]{1,3}$""")
        val list = lines.toMutableList()
        // ふつうの文字の大きさ（横に並んだ切れ端をつなげるのは、これよりはっきり大きい字だけ）
        val median = lines.map { minOf(it.width.takeIf { w -> w > 0 } ?: it.height, it.height) }.filter { it > 0 }.sorted()
            .let { if (it.isEmpty()) 0 else it[it.size / 2] }
        var merged = true
        while (merged) {
            merged = false
            // 横に並んだ大きな字の切れ端（字間の広い氏名「見 本 一 郎」が1字ずつ返ってくるとき）
            hloop@ for (i in list.indices) for (j in list.indices) {
                if (i == j) continue
                val a = list[i]; val b = list[j]  // a が左、b が右
                val ta = a.text.replace(" ", ""); val tb = b.text.replace(" ", "")
                if (!short.matches(ta) || !short.matches(tb)) continue
                if (a.width <= 0 || b.width <= 0 || a.height <= 0 || b.height <= 0) continue
                if (a.height > a.width * 1.8 || b.height > b.width * 1.8) continue  // 縦書きは下で
                val sa = a.height; val sb = b.height
                if (median <= 0 || minOf(sa, sb) < median * 1.3) continue
                if (kotlin.math.abs(sa - sb) > maxOf(sa, sb) * 0.3) continue
                if (kotlin.math.abs(a.top - b.top) > maxOf(sa, sb) * 0.35) continue
                val gap = b.left - (a.left + a.width)
                if (gap < -sa * 0.2 || gap > maxOf(sa, sb) * 2.5) continue
                val ga = if (a.gaps.size == ta.length - 1) a.gaps else List(ta.length - 1) { 0f }
                val gb = if (b.gaps.size == tb.length - 1) b.gaps else List(tb.length - 1) { 0f }
                val size = (sa + sb) / 2f
                val joined = OcrLine(ta + tb, maxOf(sa, sb), minOf(a.top, b.top), a.left, b.left + b.width - a.left,
                    ga + listOf(gap / size) + gb)
                list[i] = joined; list.removeAt(j)
                merged = true
                break@hloop
            }
            if (merged) continue
            loop@ for (i in list.indices) for (j in list.indices) {
                if (i == j) continue
                val a = list[i]; val b = list[j]  // a が上、b が下
                val ta = a.text.replace(" ", ""); val tb = b.text.replace(" ", "")
                if (!short.matches(ta) && !(a.height > a.width * 1.8 && ta.length <= 8)) continue
                if (!short.matches(tb)) continue
                if (a.width <= 0 || b.width <= 0 || a.height <= 0 || b.height <= 0) continue
                val sa = minOf(a.width, a.height); val sb = minOf(b.width, b.height)
                if (kotlin.math.abs(sa - sb) > maxOf(sa, sb) * 0.35) continue
                val ca = a.left + a.width / 2.0; val cb = b.left + b.width / 2.0
                if (kotlin.math.abs(ca - cb) > maxOf(sa, sb) * 0.4) continue
                val gap = b.top - (a.top + a.height)
                if (gap < -sa * 0.3 || gap > maxOf(sa, sb) * 1.2) continue
                // 横書きの行（横に長い）どうしはつなげない
                if (a.width > a.height * 1.5 || b.width > b.height * 1.5) continue
                val left = minOf(a.left, b.left); val right = maxOf(a.left + a.width, b.left + b.width)
                val joined = OcrLine(ta + tb, b.top + b.height - a.top, a.top, left, right - left)
                list[i] = joined; list.removeAt(j)
                merged = true
                break@loop
            }
        }
        return list
    }

    fun parse(lines: List<OcrLine>): ParsedCard {
        // 縦書きの行（縦に長い）は、文字の大きさが行の幅になる。高さと幅を入れ替えて横書きと同じに扱う
        val items = mergeVerticalPieces(lines.map { it.copy(text = normalize(it.text)) }).map { l ->
            val t = normalize(l.text)
            val vertical = l.width > 0 && l.height > l.width * 1.8 && t.replace(" ", "").length >= 2
            if (vertical) l.copy(text = t, height = l.width, width = l.height) else l.copy(text = t)
        }.filter { it.text.isNotBlank() }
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
                emails += fixJpDomain(m.value.replace(" ", ""))
                rest[i] = rest[i].replace(m.value, " ")
            }
        }
        // URL
        for (i in rest.indices) {
            URL.findAll(rest[i]).toList().forEach { m ->
                val v = m.value.trimEnd('.', ')', '）')
                if (v.any { it.isLetter() }) {
                    urls += fixJpDomain(v)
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
            // 「076-233-65 11」のように数字の間に空白が入って読まれることがある（電話のラベルがある行だけつめる）
            val line = if (PHONE_LABEL.containsMatchIn(rest[i])) rest[i].replace(Regex("""(?<=\d) (?=\d)"""), "") else rest[i]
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
        var branch = ""
        run {
            var best = -1; var bestScore = 0
            for (i in rest.indices) {
                val s = companyScore(rest[i])
                if (s > bestScore) { bestScore = s; best = i }
            }
            if (best >= 0) {
                var text = rest[best].trim()
                // 「国立大学法人」「学校法人」のように法人の種類だけの行なら、すぐ隣の「○○大学」などをつなげる
                val ministry = MINISTRY.matches(text)
                if (LEGAL_FORM_ONLY.matches(text) || ministry) {
                    val b0 = items[best]
                    val near = rest.indices.filter { it != best && rest[it].isNotBlank() && (if (ministry) AGENCY else INSTITUTION).containsMatchIn(rest[it].trim()) }
                        .minByOrNull { kotlin.math.abs(items[it].top - b0.top) + kotlin.math.abs(items[it].left - b0.left) }
                    if (near != null) { text = "$text ${rest[near].trim()}"; rest[near] = ""; used[near] = true }
                }
                val (c, b) = splitBranch(fixLatinLookalikes(text))
                company = c
                branch = b
                rest[best] = ""
                used[best] = true
            }
        }

        // 文字の高さの中央値（ふつうの文字の大きさ）と、名刺全体の範囲
        val medianHeight = items.map { it.height }.filter { it > 0 }.sorted().let { if (it.isEmpty()) 0 else it[it.size / 2] }
        val maxHeight = items.maxOfOrNull { it.height } ?: 0
        val cardLeft = items.minOfOrNull { it.left } ?: 0
        val cardRight = items.maxOfOrNull { it.left + it.width } ?: 0
        val cardTop = items.minOfOrNull { it.top } ?: 0
        val cardBottom = items.maxOfOrNull { it.top + it.height } ?: 0

        // 役職と部署
        val titles = mutableListOf<String>()
        val depts = mutableListOf<String>()
        for (i in rest.indices) {
            var line = rest[i]
            if (line.isBlank()) continue
            var foundTitle = false
            var glued = false
            for (t in TITLES) {
                val idx = indexOfWord(line, t)
                if (idx >= 0) {
                    val end = titleEnd(line, idx + t.length)
                    var before = line.substring(0, idx)
                    var titleText = line.substring(idx, end).trim()
                    // 「技術戦略担当課長」のように前の言葉にくっついた「担当〇〇」は、「担当」までを部署にする
                    if (t.startsWith("担当") && before.isNotEmpty() && !before.last().isWhitespace()) {
                        before += "担当"; titleText = titleText.removePrefix("担当")
                    }
                    titles += titleText
                    // 「DX推進課長」→ 部署「DX推進課」＋役職「課長」（「〇〇担当課長」は「〇〇担当」＋「課長」）
                    val unit = t.removeSuffix("長")
                    if (t.endsWith("長") && unit in GLUED_UNITS && before.isNotEmpty() && !before.last().isWhitespace() && !before.endsWith("担当")) {
                        before += unit
                        glued = true
                    }
                    line = (before + " " + line.substring(end)).replace(Regex("\\s+"), " ").trim()
                    foundTitle = true
                    break
                }
            }
            // 役職のある行の残りは部署（「開発戦略課技術戦略担当」のように部・課で終わらないものも）
            val personLike = !glued && !line.contains("兼") && isNameLike(line) && (line.contains(' ') || line.length <= 5)
            if (foundTitle && line.isNotEmpty() && !personLike && line.replace("兼", "").trim(' ', ',', '、', '/').length >= 2) {
                depts += line.trim(' ', ',', '、', '/')
                rest[i] = ""
                continue
            }
            val d = DEPT_SUFFIX.findAll(line).toList()
            // 「阿部 一郎」のような名前（部で終わる姓）は部署にしない。ふつうの文字よりずっと大きい文字（名前）も部署にしない
            val big = items[i].height > 0 && medianHeight > 0 && items[i].height >= medianHeight * 1.6
            val nameWithBu = d.isNotEmpty() && ((isNameLike(line) && line.contains(' ') && line.replace(" ", "").length <= 5 && d.last().range.last + 1 < line.length) || (big && SHORT_CJK.matches(line.replace(" ", ""))))
            if (d.isNotEmpty() && !nameWithBu) {
                val first = d.first().range.first
                var last = d.last().range.last + 1
                var dept = line.substring(first, last).trim()
                // 「審査第四部 映像システム」のように、部署の後ろに続く言葉も部署に入れる（名前・数字・会社名らしいものは除く）
                val tail = line.substring(last).trim()
                if (tail.isNotEmpty() && !foundTitle && tail.none { it.isDigit() || it == '@' } && !hasCompanyWord(tail) &&
                    !(SHORT_CJK.matches(tail.replace(" ", "")) && Regex("""^[一-龥々 ]+$""").matches(tail))) {
                    dept = line.substring(first).trim(); last = line.length
                }
                if (dept.isNotEmpty() && !hasCompanyWord(dept)) {
                    depts += dept
                    line = (line.substring(0, first) + " " + line.substring(last)).trim()
                }
            }
            if (foundTitle || d.isNotEmpty()) rest[i] = line
        }

        // ふりがな（かなだけの行）。姓と名で分かれて読まれたら、同じ高さに並んだものをつなげる
        var kana = ""
        var kanaGroups = emptyList<String>()
        var kanaBox: OcrLine? = null
        run {
            val kanaIdx = rest.indices.filter { val t = rest[it].trim(); t.length in 2..20 && KANA_ONLY.matches(t) && t !in KANA_LABELS }
            for (i in kanaIdx) {
                if (rest[i].isBlank()) continue
                val a = items[i]
                val row = kanaIdx.filter { j ->
                    rest[j].isNotBlank() && (j == i || (a.height > 0 && kotlin.math.abs(items[j].top - a.top) <= a.height * 0.6 &&
                        kotlin.math.abs(items[j].height - a.height) <= a.height * 0.4))
                }.sortedBy { items[it].left }
                val parts = row.flatMap { rest[it].trim().split(Regex("\\s+")) }.filter { it.isNotEmpty() }
                if (parts.sumOf { it.length } < 3 || parts.size > 4) continue
                kana = parts.joinToString(" ")
                kanaGroups = parts
                kanaBox = a.copy(top = row.minOf { items[it].top }, left = row.minOf { items[it].left })
                row.forEach { rest[it] = "" }
                break
            }
        }

        // 名前：名前らしいもののうち、ふりがなのすぐ下にあるもの・文字が大きいものを選ぶ
        var name = ""
        run {
            var best = -1; var bestScore = Int.MIN_VALUE; var bestText = ""
            for (i in rest.indices) {
                val t = nameCandidate(rest[i].trim()) ?: continue
                val it0 = items[i]
                var score = it0.height * 10 + (if (CJK_NAME.matches(t)) 50 else 0) + (if (t.contains(' ')) 5 else 0)
                val k = kanaBox
                if (k != null && it0.height > 0 && it0.top > k.top && it0.top - (k.top + k.height) < it0.height * 1.5) score += 1000
                if (NOT_NAME_WORDS.any { t.contains(it) }) score -= 2000
                // 名刺でいちばん大きな字は、たいてい名前
                if (maxHeight > 0 && it0.height >= maxHeight * 0.85) score += 300
                // 真ん中に近いほど名前らしい
                if (cardRight > cardLeft && cardBottom > cardTop && it0.width > 0) {
                    val cx = (it0.left + it0.width / 2.0 - cardLeft) / (cardRight - cardLeft)
                    val cy = (it0.top + it0.height / 2.0 - cardTop) / (cardBottom - cardTop)
                    score += ((1.0 - kotlin.math.min(1.0, kotlin.math.hypot(cx - 0.5, cy - 0.5) * 2)) * 150).toInt()
                }
                if (score > bestScore) { bestScore = score; best = i; bestText = t }
            }
            if (best >= 0) {
                val raw = rest[best].trim()
                name = bestText.replace(Regex("\\s+"), " ")
                // ロゴなど名前の前にあったものは残す
                rest[best] = raw.substring(0, maxOf(0, raw.length - spacedTailLength(raw, bestText))).trim()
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
                // 空白のない漢字の名前は、文字のすき間 → ふりがなの長さの割合 の順で姓と名に分ける
                if (!name.contains(' ') && CJK_ONLY.matches(name) && (name.length in 3..6 || (name.length == 2 && kanaGroups.size == 2))) {
                    val nonSpace = normalize(items[best].text).count { !it.isWhitespace() }
                    val g = items[best].gaps
                    val gaps = if (g.size == nonSpace - 1 && g.size >= name.length - 1) g.takeLast(name.length - 1) else emptyList()
                    val split = splitByGap(gaps) ?: Surnames.prefixLength(name).takeIf { it > 0 && (name.length > 2 || kanaGroups.size == 2) } ?: if (kanaGroups.size == 2) {
                        val ratio = kanaGroups[0].length.toDouble() / (kanaGroups[0].length + kanaGroups[1].length)
                        Math.round(name.length * ratio).toInt().coerceIn(1, name.length - 1)
                    } else null
                    if (split != null) name = name.substring(0, split) + " " + name.substring(split)
                }
            }
        }

        // ロゴ（メール・URL のドメインと同じ英字）はその他に入れない
        val domainWords = (emails.map { it.substringAfter('@') } + urls.map { it.substringAfter("://").substringBefore('/') })
            .flatMap { it.lowercase().split('.') }.filter { it.length >= 3 && it !in setOf("www", "com", "net", "org", "info") }.toSet()
        for (i in rest.indices) {
            rest[i] = rest[i].split(' ').filterNot { w ->
                val l = w.lowercase().replace('ロ', 'o')
                l.length >= 3 && l.all { it in 'a'..'z' } && l in domainWords
            }.joinToString(" ")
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
            department = (if (branch.isNotEmpty() && depts.none { it.contains(branch) }) listOf(branch) + depts else depts).joinToString(" "),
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

    private val KANA_LABELS = setOf("メール", "ファックス", "ファクス", "ケータイ", "ホームページ", "アドレス", "メールアドレス", "ウェブ", "サイト")
    private val PHONE_LABEL = Regex("""(?i)tel|fax|phone|mobile|電話|携帯|(?<![A-Za-z])[TFM]\s*[:：.]""")
    private val CJK_ONLY = Regex("""^[一-龥々〆ヵヶ]+$""")
    /** 名前に選ばない言葉（名刺の端に小さく書かれたものなど） */
    private val NOT_NAME_WORDS = listOf("認証", "再生紙", "古紙", "印刷", "用紙", "非木材", "FSC", "※")

    /** 「co.jp」の点が抜けて「cojp」と読まれたものを直す */
    fun fixJpDomain(s: String): String = s.replace(Regex("""(?i)\.(co|ne|or|ac|go|ed|lg)jp(?=$|/|[^a-z])"""), ".$1.jp")

    /** 「サンプル株式会社 大阪支店」「株式会社サンプル 大阪支店」の支店・支社を分ける */
    fun splitBranch(company: String): Pair<String, String> {
        val branchRe = Regex("""^\S+(?:支社|支店|営業所|事業所|出張所|本社|本店|工場|センター|研究所|オフィス)$""")
        val sp = company.lastIndexOf(' ')
        if (sp > 0) {
            val head = company.substring(0, sp).trim(); val tail = company.substring(sp + 1).trim()
            if (branchRe.matches(tail) && hasCompanyWord(head)) return head to tail
        }
        Regex("""^(\S+?(?:株式会社|有限会社|合同会社))(\S+?(?:支社|支店|営業所|事業所|出張所|工場))$""").find(company)?.let {
            return it.groupValues[1] to it.groupValues[2]
        }
        return company to ""
    }

    /** 行から名前の部分を取り出す（「見 本 一 郎」のように1文字ずつ離れたもの、ロゴのあとの名前も） */
    private fun nameCandidate(t: String): String? {
        if (t.isEmpty()) return null
        val tokens = t.split(' ')
        val joined = if (tokens.size >= 3 && tokens.all { it.length == 1 && CJK_ONLY.matches(it) }) tokens.joinToString("") else t
        if (isNameLike(joined)) return joined
        // ロゴ（英字）のあとに名前がある行
        Regex("""^[A-Za-zロ][A-Za-z0-9.&'\-ロ ]*\s+([一-龥々〆ヵヶ](?: ?[一-龥々〆ヵヶぁ-ゖァ-ヺー]){1,6})$""").find(t)?.let {
            val n = it.groupValues[1]
            val nt = n.split(' ')
            val c = if (nt.size >= 3 && nt.all { x -> x.length == 1 }) nt.joinToString("") else n
            if (isNameLike(c)) return c
        }
        return null
    }

    /** 名前として取り出した部分が、元の行の末尾で何文字ぶん（空白を含む）か */
    private fun spacedTailLength(raw: String, picked: String): Int {
        if (raw.replace(" ", "") == picked.replace(" ", "")) return raw.length
        var need = picked.count { it != ' ' }; var i = raw.length
        while (i > 0 && need > 0) { i--; if (raw[i] != ' ') need-- }
        return raw.length - i
    }

    /** すき間がほかよりはっきり広いところで分ける位置（なければ null） */
    private fun splitByGap(gaps: List<Float>): Int? {
        if (gaps.isEmpty()) return null
        val maxI = gaps.indices.maxBy { gaps[it] }
        val others = gaps.filterIndexed { i, _ -> i != maxI }
        val ref = if (others.isEmpty()) 0f else others.sorted()[others.size / 2]
        return if (gaps[maxI] >= 0.25f && gaps[maxI] >= ref * 1.6f + 0.05f) maxI + 1 else null
    }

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
            // 070・080・090 で始まる番号は「TEL」と書いてあっても携帯
            Regex("""^(?:\+81-?)?0?[789]0-""").containsMatchIn(number) -> PhoneKind.MOBILE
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
        if (listOf("株式会社", "(株)", "㈱", "有限会社", "合同会社").any { t.contains(it) } || Regex("""(?:社団|財団|学校|医療|福祉|行政|NPO|活動|大学|研究開発)法人""").containsMatchIn(t)) score += 10
        else if (COMPANY_WORDS.any { t.contains(it) }) score += 6
        if (COMPANY_WORDS_EN.containsMatchIn(t)) score += 5
        if (score > 0 && DEPT_SUFFIX.containsMatchIn(t) && !t.contains("株式会社")) score -= 3
        // 役職や「兼」がある行は会社名ではない（「株式会社」などがあるときを除く）
        if (score in 1..9 && (t.contains("兼") || TITLES.any { it.length >= 2 && t.contains(it) })) score = 0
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
