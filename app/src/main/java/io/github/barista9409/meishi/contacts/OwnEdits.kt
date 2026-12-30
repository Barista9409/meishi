package io.github.barista9409.meishi.contacts

import android.content.Context
import org.json.JSONObject

/**
 * 本人がこのアプリの画面で直した連絡先（raw ID → 直した時刻）。次の同期で、巻き戻り（Google の同期で古い中身に戻った など）と
 * 取り違えて GitHub の中身に書き戻さないための印。連絡先に書く前に付ける
 */
object OwnEdits {
    private const val KEY = "own_edits"
    private const val KEEP = 7L * 24 * 3600 * 1000
    private fun prefs(context: Context) = context.getSharedPreferences("contacts_sync", Context.MODE_PRIVATE)

    fun parse(text: String?, now: Long): Map<Long, Long> = runCatching {
        val j = JSONObject(text ?: "{}")
        j.keys().asSequence().associate { it.toLong() to j.getLong(it) }.filterValues { it > now - KEEP }
    }.getOrDefault(emptyMap())

    private fun save(context: Context, m: Map<Long, Long>) =
        prefs(context).edit().putString(KEY, JSONObject().apply { m.forEach { (k, v) -> put(k.toString(), v) } }.toString()).apply()

    @Synchronized fun get(context: Context): Map<Long, Long> = parse(prefs(context).getString(KEY, null), System.currentTimeMillis())

    @Synchronized fun mark(context: Context, raws: Collection<Long>) = save(context, get(context) + raws.associateWith { System.currentTimeMillis() })

    /** 同期で扱ったものを外す。そのあいだにまた直していれば（時刻が変わっていれば）残す */
    @Synchronized fun done(context: Context, raws: Collection<Long>, seen: Map<Long, Long>) {
        if (raws.isNotEmpty()) save(context, get(context).filterNot { (k, v) -> k in raws && seen[k] == v })
    }
}
