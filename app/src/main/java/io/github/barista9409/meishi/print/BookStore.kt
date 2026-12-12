package io.github.barista9409.meishi.print

import android.content.Context
import org.json.JSONObject
import java.io.File

/** 帳面の置き場所（filesDir/books/<年>.json）。GitHub の同期は BookSync */
class BookStore(private val context: Context) {
    val dir = File(context.filesDir, "books").apply { mkdirs() }

    private fun read(): List<Book> = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        .mapNotNull { runCatching { Book.fromJson(JSONObject(it.readText())) }.getOrNull() }

    /** 年の新しい順。前の版の帳面（年×種類ごと、id が年でないもの）があれば、その年の1冊にまとめて古いほうを消す */
    fun all(): List<Book> {
        var list = read()
        val old = list.filter { it.id != Book.idOf(it.year) }
        if (old.isNotEmpty()) {
            for ((y, bs) in old.groupBy { it.year }) {
                val cur = list.firstOrNull { it.id == Book.idOf(y) }
                save(Book.combine(y, listOfNotNull(cur) + bs))
                bs.forEach { file(it.id).delete() }
            }
            list = read()
        }
        return list.sortedByDescending { it.year }
    }

    fun ofYear(year: Int): Book = get(Book.idOf(year)) ?: Book(year = year)

    fun get(id: String): Book? = runCatching { Book.fromJson(JSONObject(file(id).readText())) }.getOrNull()

    fun save(b: Book) {
        val tmp = File(dir, "${b.id}.json.tmp")
        tmp.writeText(json(b)); tmp.renameTo(file(b.id))
        io.github.barista9409.meishi.sync.SyncWorker.requestSoon(context)
    }

    fun delete(id: String) { file(id).delete(); io.github.barista9409.meishi.sync.SyncWorker.requestSoon(context) }

    fun file(id: String) = File(dir, "$id.json")

    /** この人が入っている帳面（連絡先の画面に年賀状の記録として出す） */
    fun of(key: String): List<Pair<Book, Book.Entry>> = all().mapNotNull { b -> b.entries.firstOrNull { it.key == key }?.let { b to it } }

    companion object {
        /** リポジトリに置く形（人が読み書きしやすいよう字下げ） */
        fun json(b: Book): String = b.toJson().toString(2) + "\n"
    }
}
