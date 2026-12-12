package io.github.barista9409.meishi.print

import org.json.JSONArray
import org.json.JSONObject

/**
 * 帳面：その年の送り先の一覧（年ごとに1冊。id は年の数字）。
 * 1人ごとに自由なラベル（年賀状・寒中見舞い・喪中・家族・仕事 など）を付け、ラベルごとに「送った」「届いた」を付ける。
 * 刷るときは「送るラベル」（と絞り込むラベル）を選ぶ。差出人はその組み合わせごとに覚える。
 * 端末の中（filesDir/books/<id>.json）に置き、GitHub の同期を設定していれば books/<id>.json にもバックアップする
 */
data class Book(
    val id: String,
    val year: Int,
    /** 決めてあるラベルの並び（人がいなくても残す） */
    val labels: List<String> = emptyList(),
    /** 差出人：送るラベルと絞り込むラベルの組み合わせ（senderKey）ごと */
    val senders: Map<String, Sender> = emptyMap(),
    val entries: List<Entry> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    constructor(year: Int, entries: List<Entry> = emptyList(), labels: List<String> = emptyList()) : this(idOf(year), year, labels, emptyMap(), entries)

    /** 送り先1人分。key は連絡先なら "c:lookupKey"、名刺なら "n:uid"。name は見つからないときの手がかり */
    data class Entry(
        val key: String,
        val name: String,
        val labels: List<String> = emptyList(),
        /** 送ったラベル */
        val sent: Set<String> = emptySet(),
        /** 届いたラベル */
        val got: Set<String> = emptySet(),
    ) {
        val mourn: Boolean get() = MOURN in labels
    }

    val title: String get() = "${year}年"

    /** 使っているラベル（決めた順、そのあと人に付いている順） */
    val allLabels: List<String> get() = (labels + entries.flatMap { it.labels }).distinct()

    data class Count(val all: Int, val sent: Int, val got: Int, val left: Int)
    fun count(label: String): Count {
        val has = entries.filter { label in it.labels }
        return Count(has.size, has.count { label in it.sent }, has.count { label in it.got }, toPrint(label).size)
    }

    /** 刷る人：送るラベルと絞り込むラベルが全部付いていて、まだ送っていない人。年賀状なら喪中の人は外す */
    fun toPrint(send: String, filters: Collection<String> = emptyList()): List<Entry> = entries.filter { e ->
        send in e.labels && filters.all { it in e.labels } && send !in e.sent && !(isNenga(send) && e.mourn)
    }

    private fun touch(list: List<Entry>, labels: List<String> = this.labels) = copy(entries = list, labels = labels, updatedAt = System.currentTimeMillis())

    fun update(key: String, f: (Entry) -> Entry) = touch(entries.map { if (it.key == key) f(it) else it })
    fun add(list: List<Entry>) = touch(entries + list.filter { e -> entries.none { it.key == e.key } }.distinctBy { it.key })
    fun remove(key: String) = touch(entries.filter { it.key != key })

    /** この人たちにラベルを付ける・外す（外すと、そのラベルの送った・届いたも消える） */
    fun setLabel(keys: Collection<String>, label: String, on: Boolean): Book = touch(entries.map { e ->
        when {
            e.key !in keys -> e
            on -> if (label in e.labels) e else e.copy(labels = e.labels + label)
            else -> e.copy(labels = e.labels - label, sent = e.sent - label, got = e.got - label)
        }
    }, if (on) (labels + label).distinct() else labels)

    /** 送った・届いたを付ける・外す（付けるときはラベルも付ける） */
    fun mark(keys: Collection<String>, label: String, sent: Boolean? = null, got: Boolean? = null): Book = touch(entries.map { e ->
        if (e.key !in keys) e else e.copy(
            labels = if ((sent == true || got == true) && label !in e.labels) e.labels + label else e.labels,
            sent = when (sent) { true -> e.sent + label; false -> e.sent - label; null -> e.sent },
            got = when (got) { true -> e.got + label; false -> e.got - label; null -> e.got },
        )
    })

    fun renameLabel(old: String, new: String): Book {
        fun List<String>.r() = map { if (it == old) new else it }.distinct()
        fun Set<String>.r() = map { if (it == old) new else it }.toSet()
        return copy(labels = labels.r(), entries = entries.map { it.copy(labels = it.labels.r(), sent = it.sent.r(), got = it.got.r()) },
            senders = senders.mapKeys { (k, _) -> k.split(SEP).r().let { senderKey(it.first(), it.drop(1)) } }, updatedAt = System.currentTimeMillis())
    }

    fun deleteLabel(label: String) = setLabel(entries.map { it.key }, label, false).let { it.copy(labels = it.labels - label) }

    fun senderFor(send: String, filters: Collection<String>): Sender? = senders[senderKey(send, filters)]
    fun withSender(send: String, filters: Collection<String>, s: Sender) = copy(senders = senders + (senderKey(send, filters) to s), updatedAt = System.currentTimeMillis())

    /** 寒中見舞いにしたほうがよい人：喪中の人と、年賀状が届いたのに送っていない人（もう寒中見舞いが付いている人は除く） */
    fun kanchuCandidates(): List<Entry> = entries.filter { e ->
        KANCHU !in e.labels && (e.mourn || e.got.any { isNenga(it) && it !in e.sent })
    }

    /** 一覧の絞り方（選んだラベルについて） */
    enum class Filter(val title: String) {
        ALL("全員"), LEFT("まだ送っていない"), REPLY("届いたのに送っていない"), NOT_GOT("届いていない");
        fun keep(b: Book, label: String, e: Entry) = label in e.labels && when (this) {
            ALL -> true
            LEFT -> e in b.toPrint(label)
            REPLY -> label in e.got && label !in e.sent
            NOT_GOT -> label in e.sent && label !in e.got
        }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("year", year).put("labels", JSONArray(labels))
        .put("senders", JSONObject().apply { senders.forEach { (k, s) -> put(k, senderJson(s)) } })
        .put("entries", JSONArray(entries.map { e ->
            JSONObject().put("key", e.key).put("name", e.name).put("labels", JSONArray(e.labels)).apply {
                if (e.sent.isNotEmpty()) put("sent", JSONArray(e.labels.filter { it in e.sent } + e.sent.filter { it !in e.labels }.sorted()))
                if (e.got.isNotEmpty()) put("got", JSONArray(e.labels.filter { it in e.got } + e.got.filter { it !in e.labels }.sorted()))
            }
        }))
        .put("updatedAt", updatedAt)

    companion object {
        const val NENGA = "年賀状"
        const val KANCHU = "寒中見舞い"
        const val MOURN = "喪中"
        /** 差出人の組み合わせの区切り */
        private const val SEP = "・"

        fun idOf(year: Int) = year.toString()
        fun isNenga(label: String) = "年賀" in label
        fun senderKey(send: String, filters: Collection<String>) = (listOf(send) + filters.filter { it != send }.sorted()).joinToString(SEP)

        private fun strings(a: JSONArray?) = a?.let { (0 until it.length()).map(it::getString) }.orEmpty()

        fun senderJson(s: Sender): JSONObject = JSONObject().put("show", s.show).put("postal", s.postal).put("address", JSONArray(s.address))
            .put("family", s.family).put("given", s.given).put("joint", JSONArray(s.joint))
        fun senderOf(s: JSONObject?): Sender = if (s == null) Sender() else Sender(show = s.optBoolean("show", true), postal = s.optString("postal"),
            address = strings(s.optJSONArray("address")), family = s.optString("family"), given = s.optString("given"), joint = strings(s.optJSONArray("joint")))

        fun fromJson(o: JSONObject): Book {
            if (o.has("kind")) return legacy(o)
            val arr = o.optJSONArray("entries") ?: JSONArray()
            val ss = o.optJSONObject("senders") ?: JSONObject()
            return Book(
                id = o.getString("id"), year = o.getInt("year"), labels = strings(o.optJSONArray("labels")),
                senders = ss.keys().asSequence().associateWith { senderOf(ss.getJSONObject(it)) },
                entries = (0 until arr.length()).map { i -> arr.getJSONObject(i).let { e ->
                    Entry(e.getString("key"), e.optString("name"), strings(e.optJSONArray("labels")), strings(e.optJSONArray("sent")).toSet(), strings(e.optJSONArray("got")).toSet())
                } },
                updatedAt = o.optLong("updatedAt"),
            )
        }

        /**
         * 前の版（0.10）の帳面（年×種類×呼び名ごと）を、この年の帳面の形にする。
         * 種類（年賀状など）と呼び名（家族向けなど）をラベルにし、刷った・届いたは種類のラベルに、相手が喪中は「喪中」のラベルにする。id は前のまま
         */
        fun legacy(o: JSONObject): Book {
            val kind = when (o.optString("kind").lowercase()) { "nenga" -> NENGA; "kanchu" -> KANCHU; "mochu" -> "喪中はがき"; else -> "" }
            val name = o.optString("name").trim()
            val main = kind.ifEmpty { name.ifEmpty { "その他" } }
            val extra = listOfNotNull(name.takeIf { it.isNotEmpty() && it != main })
            val arr = o.optJSONArray("entries") ?: JSONArray()
            val entries = (0 until arr.length()).map { i -> arr.getJSONObject(i).let { e ->
                Entry(e.getString("key"), e.optString("name"), listOf(main) + extra + listOfNotNull(MOURN.takeIf { e.optBoolean("mourn") }),
                    if (e.optBoolean("printed")) setOf(main) else emptySet(), if (e.optBoolean("got")) setOf(main) else emptySet())
            } }
            return Book(o.getString("id"), o.getInt("year"), listOf(main) + extra, mapOf(senderKey(main, extra) to senderOf(o.optJSONObject("sender"))),
                entries, o.optLong("updatedAt"))
        }

        /** 同じ年の帳面をまとめる（前の版の種類ごとの帳面を1冊に）。同じ人はラベルと印を足し合わせる */
        fun combine(year: Int, books: List<Book>): Book {
            val map = LinkedHashMap<String, Entry>()
            for (b in books) for (e in b.entries) {
                val have = map[e.key]
                map[e.key] = if (have == null) e else have.copy(labels = (have.labels + e.labels).distinct(), sent = have.sent + e.sent, got = have.got + e.got)
            }
            return Book(idOf(year), year, books.flatMap { it.allLabels }.distinct(), books.fold(emptyMap()) { m, b -> m + b.senders }, map.values.toList(),
                System.currentTimeMillis())
        }

        /**
         * 取り込んだ記録を帳面に入れる。label（年賀状）に送った・届いた、喪中なら「喪中」、extra のラベル（家族 など）も付ける。
         * 同じ人がもういれば足す（消さない）
         */
        fun merge(book: Book, marks: List<Pair<Entry, Nenga.Mark>>, label: String = NENGA, extra: List<String> = emptyList()): Book {
            var b = book.copy(labels = (book.labels + label + extra).distinct())
            for ((e, m) in marks) {
                val add = listOf(label) + extra + listOfNotNull(MOURN.takeIf { m.mourn })
                if (b.entries.none { it.key == e.key }) b = b.add(listOf(Entry(e.key, e.name)))
                b = b.update(e.key) { it.copy(labels = (it.labels + add).distinct(),
                    sent = if (m.sent) it.sent + label else it.sent, got = if (m.got) it.got + label else it.got) }
            }
            return b
        }

        /** 年ごとに入れかわるラベル（次の年へ持ち越さない） */
        fun yearly(label: String) = label == MOURN || label == KANCHU || "喪中" in label

        /** 前の年の帳面から次の年へ：何か送ったか届いた人を、分けるラベル（家族・仕事・年賀状 など）ごと。喪中・寒中見舞いと送った・届いたは持ち越さない */
        fun carryOver(prev: Book): List<Entry> = prev.entries.filter { it.sent.isNotEmpty() || it.got.isNotEmpty() }.map { e ->
            val keep = e.labels.filter { !yearly(it) }.toMutableList()
            // 喪中で寒中見舞いにした人も、次の年は年賀状に戻す
            if (keep.none { isNenga(it) } && (e.mourn || KANCHU in e.labels) && prev.allLabels.any { it == NENGA }) keep.add(0, NENGA)
            Entry(e.key, e.name, keep)
        }
    }
}
