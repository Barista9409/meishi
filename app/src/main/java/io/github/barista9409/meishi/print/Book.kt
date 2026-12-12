package io.github.barista9409.meishi.print

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 帳面：その年に、ある種類のはがき（年賀状・家族向け、年賀状・職場向け、寒中見舞い など）を誰に出すかの一覧。
 * 差出人の書き方は帳面ごとに持つ。1人ごとに「刷った」「届いた」「喪中（相手が喪中）」を付ける。
 * 端末の中（filesDir/books/<id>.json）に置き、GitHub の同期を設定していれば books/<id>.json にもバックアップする
 */
data class Book(
    val id: String = UUID.randomUUID().toString().replace("-", "").take(16),
    val year: Int,
    val kind: Kind = Kind.NENGA,
    /** 種類の呼び名（「家族向け」「職場向け」など。空でもよい） */
    val name: String = "",
    val sender: Sender = Sender(),
    val entries: List<Entry> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    enum class Kind(val title: String) { NENGA("年賀状"), KANCHU("寒中見舞い"), MOCHU("喪中はがき"), OTHER("その他") }

    /** 送り先1人分。key は連絡先なら "c:lookupKey"、名刺なら "n:uid"。name は見つからないときの手がかり */
    data class Entry(
        val key: String,
        val name: String,
        /** 刷った（出した） */
        val printed: Boolean = false,
        /** 相手から届いた */
        val got: Boolean = false,
        /** 相手が喪中（年賀状は出さず、寒中見舞いにする） */
        val mourn: Boolean = false,
        /** この帳面では刷らない */
        val skip: Boolean = false,
    )

    val title: String get() = "${year}年 ${kind.title}" + (if (name.isNotBlank()) "・$name" else "")

    /** 刷る人：刷っていない・外していない、年賀状なら喪中でない */
    fun toPrint(): List<Entry> = entries.filter { !it.printed && !it.skip && !(kind == Kind.NENGA && it.mourn) }

    data class Count(val all: Int, val printed: Int, val got: Int, val mourn: Int, val reply: Int, val left: Int)
    val count: Count get() = Count(entries.size, entries.count { it.printed }, entries.count { it.got }, entries.count { it.mourn },
        entries.count { it.got && !it.printed && !it.mourn }, toPrint().size)

    fun update(key: String, f: (Entry) -> Entry) = copy(entries = entries.map { if (it.key == key) f(it) else it }, updatedAt = System.currentTimeMillis())
    fun add(list: List<Entry>) = copy(entries = entries + list.filter { e -> entries.none { it.key == e.key } }.distinctBy { it.key }, updatedAt = System.currentTimeMillis())
    fun remove(key: String) = copy(entries = entries.filter { it.key != key }, updatedAt = System.currentTimeMillis())

    /** 一覧の絞り方 */
    enum class Filter(val title: String) {
        ALL("全員"), LEFT("まだ刷っていない"), REPLY("届いたのに出していない"), MOURN("喪中");
        fun keep(b: Book, e: Entry) = when (this) {
            ALL -> true
            LEFT -> e in b.toPrint()
            REPLY -> e.got && !e.printed && !e.mourn
            MOURN -> e.mourn
        }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("year", year).put("kind", kind.name.lowercase()).put("name", name)
        .put("sender", JSONObject().put("show", sender.show).put("postal", sender.postal).put("address", JSONArray(sender.address))
            .put("family", sender.family).put("given", sender.given).put("joint", JSONArray(sender.joint)))
        .put("entries", JSONArray(entries.map { e ->
            JSONObject().put("key", e.key).put("name", e.name).apply {
                if (e.printed) put("printed", true); if (e.got) put("got", true); if (e.mourn) put("mourn", true); if (e.skip) put("skip", true)
            }
        }))
        .put("updatedAt", updatedAt)

    companion object {
        private fun strings(a: JSONArray?) = a?.let { (0 until it.length()).map(it::getString) }.orEmpty()

        fun fromJson(o: JSONObject): Book {
            val s = o.optJSONObject("sender") ?: JSONObject()
            val arr = o.optJSONArray("entries") ?: JSONArray()
            return Book(
                id = o.getString("id"), year = o.getInt("year"),
                kind = Kind.entries.firstOrNull { it.name.equals(o.optString("kind"), true) } ?: Kind.OTHER,
                name = o.optString("name"),
                sender = Sender(show = s.optBoolean("show", true), postal = s.optString("postal"), address = strings(s.optJSONArray("address")),
                    family = s.optString("family"), given = s.optString("given"), joint = strings(s.optJSONArray("joint"))),
                entries = (0 until arr.length()).map { i -> arr.getJSONObject(i).let { e ->
                    Entry(e.getString("key"), e.optString("name"), e.optBoolean("printed"), e.optBoolean("got"), e.optBoolean("mourn"), e.optBoolean("skip"))
                } },
                updatedAt = o.optLong("updatedAt"),
            )
        }

        /**
         * 取り込んだ記録を帳面に入れる。同じ人がもういれば印を足す（消さない）
         */
        fun merge(book: Book, marks: List<Pair<Entry, Nenga.Mark>>): Book {
            var b = book
            for ((e, m) in marks) {
                val add = Entry(e.key, e.name, printed = m.sent, got = m.got, mourn = m.mourn)
                b = if (b.entries.any { it.key == e.key }) b.update(e.key) { it.copy(printed = it.printed || m.sent, got = it.got || m.got, mourn = it.mourn || m.mourn) }
                else b.add(listOf(add))
            }
            return b
        }

        /** 前の年の帳面から：出した人と届いた人（記録は空にして） */
        fun carryOver(prev: Book): List<Entry> = prev.entries.filter { it.printed || it.got }.map { Entry(it.key, it.name) }

        /** 同じ年の年賀状の帳面から寒中見舞いへ：喪中の人と、届いたのに出していない人 */
        fun forKanchu(nenga: List<Book>): List<Entry> = nenga.flatMap { b -> b.entries.filter { it.mourn || (it.got && !it.printed) } }
            .distinctBy { it.key }.map { Entry(it.key, it.name, mourn = it.mourn) }
    }
}
