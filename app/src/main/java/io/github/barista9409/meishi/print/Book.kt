package io.github.barista9409.meishi.print

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 帳面：宛先の一覧1冊（年賀状・DM など、用途ごとに何冊でも作れる）。年と名前を持つ。
 * 1人ごとの名前・住所などは帳面の中に持つ（連絡先とは別。住所が変わっても、その年に送った先が残る）。連絡先とは link でつなぐだけ。
 * 「送った」「届いた」は、帳面そのもの（年賀状の帳面なら年賀状）について1人ごとに付け、ほかにラベルごとにも付けられる。
 * ラベルはどれも自由（家族・作家活動・喪中・寒中見舞い など）。刷るときは「送るもの」（帳面そのものかラベル）と絞り込むラベル・外すラベルを選ぶ。
 * 差出人は送るラベルと絞り込むラベルの組み合わせごとに覚える。
 * 端末の中（filesDir/books/<id>.json）に置き、GitHub の同期を設定していれば books/<id>.json にもバックアップする。
 * 1冊をファイル（.json）に書き出し・読み込みできる（家族と分け合うため）
 */
data class Book(
    val id: String = newId(16),
    val year: Int,
    /** 帳面の名前（年賀状・DM など。空でもよい） */
    val name: String = "",
    /** 決めてあるラベルの並び（人がいなくても残す） */
    val labels: List<String> = emptyList(),
    /** 差出人：送るラベルと絞り込むラベルの組み合わせ（senderKey）ごと */
    val senders: Map<String, Sender> = emptyMap(),
    val entries: List<Entry> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    /** 宛先1人分。link は連絡先なら "c:lookupKey"、名刺なら "n:uid"、つないでいなければ空 */
    data class Entry(
        val id: String = newId(8),
        val link: String = "",
        val family: String = "",
        val given: String = "",
        val honorific: String = "様",
        val joint: List<String> = emptyList(),
        val company: String = "",
        val department: String = "",
        /** 会社・部署を宛名に入れるか */
        val showOrg: Boolean = false,
        val postal: String = "",
        /** 住所（1行目：番地まで、2行目：建物など） */
        val address: List<String> = emptyList(),
        val labels: List<String> = emptyList(),
        /** 送ったもの（ラベル。帳面そのものは BOOK） */
        val sent: Set<String> = emptySet(),
        /** 届いたもの（ラベル。帳面そのものは BOOK） */
        val got: Set<String> = emptySet(),
        /** 送らないもの（喪中・送付停止 など。ラベル。帳面そのものは BOOK）。刷るときに最初からチェックを外す */
        val skip: Set<String> = emptySet(),
        /** 前の版から移したばかりで、名前・住所を連絡先からまだ写していない */
        val fill: Boolean = false,
    ) {
        val name: String get() = listOf(family, given).filter { it.isNotBlank() }.joinToString(" ")

        fun atena(): Atena = Atena("b:$id", name, postal, address, company, department, family, given, joint, honorific, showOrg)

        /** 宛名の中身を入れかえる（ラベル・印・つながりはそのまま） */
        fun with(a: Atena): Entry = copy(family = a.family, given = a.given, honorific = a.honorific, joint = a.joint, company = a.company,
            department = a.department, showOrg = a.showOrg, postal = a.postal, address = a.address.filter { it.isNotBlank() }, fill = false)

        fun toJson(): JSONObject = JSONObject().put("id", id).apply {
            if (link.isNotEmpty()) put("link", link)
            put("family", family).put("given", given).put("honorific", honorific)
            if (joint.isNotEmpty()) put("joint", JSONArray(joint))
            if (company.isNotEmpty()) put("company", company)
            if (department.isNotEmpty()) put("department", department)
            if (showOrg) put("showOrg", true)
            put("postal", postal).put("address", JSONArray(address)).put("labels", JSONArray(labels))
            if (BOOK in sent) put("bookSent", true)
            if (BOOK in got) put("bookGot", true)
            if (BOOK in skip) put("bookSkip", true)
            val s = sent - BOOK; val g = got - BOOK; val k = skip - BOOK
            if (k.isNotEmpty()) put("skip", JSONArray(labels.filter { it in k } + k.filter { it !in labels }.sorted()))
            if (s.isNotEmpty()) put("sent", JSONArray(labels.filter { it in s } + s.filter { it !in labels }.sorted()))
            if (g.isNotEmpty()) put("got", JSONArray(labels.filter { it in g } + g.filter { it !in labels }.sorted()))
            if (fill) put("fill", true)
        }

        companion object {
            fun fromJson(e: JSONObject): Entry {
                // 前の版（0.10・0.11）の1人分：key と name だけ。名前・住所はあとで連絡先から写す
                if (!e.has("id") && e.has("key")) {
                    val (f, g) = splitName(e.optString("name"))
                    val main = e.optJSONArray("labels")
                    return Entry(link = e.getString("key"), family = f, given = g, labels = strings(main),
                        sent = strings(e.optJSONArray("sent")).toSet(), got = strings(e.optJSONArray("got")).toSet(), fill = true)
                }
                return Entry(e.getString("id"), e.optString("link"), e.optString("family"), e.optString("given"), e.optString("honorific", "様"),
                    strings(e.optJSONArray("joint")), e.optString("company"), e.optString("department"), e.optBoolean("showOrg"),
                    e.optString("postal"), strings(e.optJSONArray("address")), strings(e.optJSONArray("labels")),
                    strings(e.optJSONArray("sent")).toSet() + listOfNotNull(BOOK.takeIf { e.optBoolean("bookSent") }),
                    strings(e.optJSONArray("got")).toSet() + listOfNotNull(BOOK.takeIf { e.optBoolean("bookGot") }),
                    strings(e.optJSONArray("skip")).toSet() + listOfNotNull(BOOK.takeIf { e.optBoolean("bookSkip") }), e.optBoolean("fill"))
            }

            fun splitName(name: String): Pair<String, String> = name.trim().split(Regex("[ 　]+"), limit = 2).let { it[0] to it.getOrElse(1) { "" } }

            fun of(a: Atena, link: String = a.key): Entry = Entry(link = link).with(a)
        }
    }

    val title: String get() = "${year}年" + if (name.isNotBlank()) " $name" else ""

    /** 使っているラベル（決めた順、そのあと人に付いている順） */
    val allLabels: List<String> get() = (labels + entries.flatMap { it.labels }).distinct()

    data class Count(val all: Int, val sent: Int, val got: Int)
    fun count(label: String = BOOK): Count {
        val has = entries.filter { label == BOOK || label in it.labels }
        return Count(has.size, has.count { label in it.sent }, has.count { label in it.got })
    }

    /** 刷る人：送るもの（帳面そのものかラベル）と絞り込むラベルが全部付いていて、外すラベルがどれも付いておらず、まだ送っていない人 */
    fun toPrint(send: String, filters: Collection<String> = emptyList(), exclude: Collection<String> = emptyList()): List<Entry> = entries.filter { e ->
        (send == BOOK || send in e.labels) && filters.all { it in e.labels } && exclude.none { it in e.labels } && send !in e.sent && send !in e.skip
    }

    private fun touch(list: List<Entry>, labels: List<String> = this.labels) = copy(entries = list, labels = labels, updatedAt = System.currentTimeMillis())

    fun update(id: String, f: (Entry) -> Entry) = touch(entries.map { if (it.id == id) f(it) else it })
    fun add(list: List<Entry>) = touch(entries + list, (labels + list.flatMap { it.labels }).distinct())
    fun remove(ids: Collection<String>) = touch(entries.filter { it.id !in ids })

    /** この人たちにラベルを付ける・外す（外すと、そのラベルの送った・届いたも消える） */
    fun setLabel(ids: Collection<String>, label: String, on: Boolean): Book = touch(entries.map { e ->
        when {
            e.id !in ids -> e
            on -> if (label in e.labels) e else e.copy(labels = e.labels + label)
            else -> e.copy(labels = e.labels - label, sent = e.sent - label, got = e.got - label, skip = e.skip - label)
        }
    }, if (on) (labels + label).distinct() else labels)

    /** 送った・届いた・送らないを付ける・外す（付けるときはラベルも付ける） */
    fun mark(ids: Collection<String>, label: String, sent: Boolean? = null, got: Boolean? = null, skip: Boolean? = null): Book = touch(entries.map { e ->
        if (e.id !in ids) e else e.copy(
            labels = if ((sent == true || got == true || skip == true) && label != BOOK && label !in e.labels) e.labels + label else e.labels,
            sent = when (sent) { true -> e.sent + label; false -> e.sent - label; null -> e.sent },
            got = when (got) { true -> e.got + label; false -> e.got - label; null -> e.got },
            skip = when (skip) { true -> e.skip + label; false -> e.skip - label; null -> e.skip },
        )
    })

    fun renameLabel(old: String, new: String): Book {
        fun List<String>.r() = map { if (it == old) new else it }.distinct()
        fun Set<String>.r() = map { if (it == old) new else it }.toSet()
        return copy(labels = labels.r(), entries = entries.map { it.copy(labels = it.labels.r(), sent = it.sent.r(), got = it.got.r(), skip = it.skip.r()) },
            senders = senders.mapKeys { (k, _) -> k.split(SEP).r().let { senderKey(it.first(), it.drop(1)) } }, updatedAt = System.currentTimeMillis())
    }

    fun deleteLabel(label: String) = setLabel(entries.map { it.id }, label, false).let { it.copy(labels = it.labels - label) }

    /** 送るものの名前（帳面そのものなら帳面の名前） */
    fun sendName(send: String) = if (send == BOOK) name.ifBlank { "この帳面" } else send

    fun senderFor(send: String, filters: Collection<String>): Sender? = senders[senderKey(send, filters)]
    fun withSender(send: String, filters: Collection<String>, s: Sender) = copy(senders = senders + (senderKey(send, filters) to s), updatedAt = System.currentTimeMillis())

    /** 一覧の絞り方（選んだラベルについて） */
    enum class Filter(val title: String) {
        ALL("全員"), LEFT("まだ送っていない"), REPLY("届いたのに送っていない"), NOT_GOT("送ったのに届いていない"), SKIP("送らない");
        fun keep(label: String, e: Entry) = (label == BOOK || label in e.labels) && when (this) {
            ALL -> true
            LEFT -> label !in e.sent && label !in e.skip
            SKIP -> label in e.skip
            REPLY -> label in e.got && label !in e.sent
            NOT_GOT -> label in e.sent && label !in e.got
        }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("format", FORMAT).put("id", id).put("year", year).put("name", name).put("labels", JSONArray(labels))
        .put("senders", JSONObject().apply { senders.forEach { (k, s) -> put(k, senderJson(s)) } })
        .put("entries", JSONArray(entries.map { it.toJson() }))
        .put("skipMarks", true)
        .put("updatedAt", updatedAt)

    /**
     * 次の帳面へ：この帳面の人を、名前・住所ごと写す。送った・届いたは持ち越さず、ラベルは keep にあるものだけ。
     * only を選べば、そのラベルのどれかが付いた人だけ
     */
    fun carryTo(keep: Collection<String>, only: Collection<String> = emptyList()): List<Entry> =
        entries.filter { e -> only.isEmpty() || e.labels.any { it in only } }.map { e -> e.copy(id = newId(8), labels = e.labels.filter { it in keep }, sent = emptySet(), got = emptySet(), skip = emptySet()) }

    /**
     * 名前で同じ人を探して足す（いなければ新しく）。いる人は空の項目だけ埋め、ラベル・送った・届いたを足し合わせる
     */
    fun mergeEntries(list: List<Entry>): Book {
        val out = entries.toMutableList()
        for (e in list) {
            val i = out.indexOfFirst { Nenga.key(it.family + it.given) == Nenga.key(e.family + e.given) && (it.family + it.given).isNotBlank() }
            if (i < 0) { out += e; continue }
            val o = out[i]
            out[i] = o.copy(
                link = o.link.ifEmpty { e.link }, given = o.given.ifEmpty { e.given }, joint = o.joint.ifEmpty { e.joint },
                company = o.company.ifEmpty { e.company }, department = o.department.ifEmpty { e.department },
                postal = o.postal.ifEmpty { e.postal }, address = o.address.ifEmpty { e.address },
                labels = (o.labels + e.labels).distinct(), sent = o.sent + e.sent, got = o.got + e.got, skip = o.skip + e.skip,
            )
        }
        return touch(out, (labels + list.flatMap { it.labels }).distinct())
    }

    companion object {
        /** 送った・届いたで「帳面そのもの」を表すしるし（ラベルには入らない） */
        const val BOOK = ""
        /** 書き出したファイルのしるし */
        const val FORMAT = "meishi-book"
        /** 差出人の組み合わせの区切り */
        private const val SEP = "・"

        fun newId(n: Int) = UUID.randomUUID().toString().replace("-", "").take(n)
        fun senderKey(send: String, filters: Collection<String>) = (listOf(send.ifEmpty { "*" }) + filters.filter { it != send }.sorted()).joinToString(SEP)

        private fun strings(a: JSONArray?) = a?.let { (0 until it.length()).map(it::getString) }.orEmpty()

        fun senderJson(s: Sender): JSONObject = JSONObject().put("show", s.show).put("postal", s.postal).put("address", JSONArray(s.address))
            .put("family", s.family).put("given", s.given).put("joint", JSONArray(s.joint))
        fun senderOf(s: JSONObject?): Sender = if (s == null) Sender() else Sender(show = s.optBoolean("show", true), postal = s.optString("postal"),
            address = strings(s.optJSONArray("address")), family = s.optString("family"), given = s.optString("given"), joint = strings(s.optJSONArray("joint")))

        fun fromJson(o: JSONObject): Book {
            val b = read(o)
            // 「送らない」の印がなかった帳面（0.13 まで）：「喪中」の人は、帳面そのものを送らないとして読む
            return if (o.has("skipMarks")) b else b.copy(entries = b.entries.map { e ->
                if ("喪中" in e.labels && BOOK !in e.sent) e.copy(skip = e.skip + BOOK) else e
            })
        }

        private fun read(o: JSONObject): Book {
            if (o.has("kind")) return legacy(o)
            val arr = o.optJSONArray("entries") ?: JSONArray()
            val ss = o.optJSONObject("senders") ?: JSONObject()
            return Book(
                id = o.getString("id"), year = o.getInt("year"), name = o.optString("name"), labels = strings(o.optJSONArray("labels")),
                senders = ss.keys().asSequence().associateWith { senderOf(ss.getJSONObject(it)) },
                entries = (0 until arr.length()).map { Entry.fromJson(arr.getJSONObject(it)) },
                updatedAt = o.optLong("updatedAt"),
            )
        }

        /**
         * 0.10 の帳面（年×種類×呼び名ごと）。種類と呼び名を帳面の名前とラベルにし、刷った・届いたは種類のラベルに、相手が喪中は「喪中」のラベルにする
         */
        fun legacy(o: JSONObject): Book {
            val kind = when (o.optString("kind").lowercase()) { "nenga" -> "年賀状"; "kanchu" -> "寒中見舞い"; "mochu" -> "喪中はがき"; else -> "" }
            val name = o.optString("name").trim()
            val main = kind.ifEmpty { name.ifEmpty { "その他" } }
            val extra = listOfNotNull(name.takeIf { it.isNotEmpty() && it != main })
            val arr = o.optJSONArray("entries") ?: JSONArray()
            val entries = (0 until arr.length()).map { i -> arr.getJSONObject(i).let { e ->
                val (f, g) = Entry.splitName(e.optString("name"))
                Entry(link = e.getString("key"), family = f, given = g, labels = listOf(main) + extra + listOfNotNull("喪中".takeIf { e.optBoolean("mourn") }),
                    sent = if (e.optBoolean("printed")) setOf(main) else emptySet(), got = if (e.optBoolean("got")) setOf(main) else emptySet(), fill = true)
            } }
            return Book(o.getString("id"), o.getInt("year"), (listOf(main) + extra).joinToString(" "), listOf(main) + extra,
                mapOf(senderKey(main, extra) to senderOf(o.optJSONObject("sender"))), entries, o.optLong("updatedAt"))
        }

        /**
         * 年賀状リスト（Excel・CSV）の行を、年ごとの宛先にする。ある年に記録（送った・届いた・喪中）のある行をその年に入れ、
         * どの年にも記録がない行はいちばん新しい年（年の列がなければ fallbackYear）に入れる。
         * 送った・届いたは帳面そのものに付ける。喪中なら mourn のラベルを付ける。extra のラベルはみんなに付ける
         */
        fun fromRows(rows: List<NengaRow>, fallbackYear: Int, mourn: String, extra: List<String>): Map<Int, List<Entry>> {
            val latest = rows.flatMap { it.years.keys }.maxOrNull() ?: fallbackYear
            val out = sortedMapOf<Int, MutableList<Entry>>(compareByDescending { it })
            for (r in rows) {
                val years = r.years.ifEmpty { mapOf(latest to Nenga.Mark()) }
                for ((y, m) in years) {
                    val ls = (listOfNotNull(mourn.takeIf { it.isNotBlank() && m.mourn }) + extra).distinct()
                    out.getOrPut(y) { mutableListOf() } += Entry(
                        family = r.family, given = r.given, honorific = Atena.honorificFor(r.family, r.given), joint = r.joint,
                        company = r.company, department = r.department, showOrg = r.company.isNotBlank(), postal = r.postal,
                        address = listOf(r.address, r.building).filter { it.isNotBlank() }, labels = ls,
                        sent = if (m.sent) setOf(BOOK) else emptySet(), got = if (m.got) setOf(BOOK) else emptySet(),
                        skip = if (m.mourn && !m.sent) setOf(BOOK) else emptySet(),   // 喪中の人には帳面そのもの（年賀状）を送らない
                    )
                }
            }
            return out
        }
    }
}
