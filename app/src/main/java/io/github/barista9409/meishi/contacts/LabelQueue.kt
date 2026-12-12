package io.github.barista9409.meishi.contacts

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray

/**
 * v0.8.6 で「Google に届くのを待って付けるラベル」を覚えていた場所（もう使わない）。
 * ラベルはメモのハッシュタグにしたので、[Labels.migrate] で一度だけ読んでハッシュタグへ移し、空にする
 */
class LabelQueue(context: Context) {
    private val prefs = context.getSharedPreferences("label_queue", Context.MODE_PRIVATE)

    fun all(): List<Pair<Long, String>> = runCatching {
        val a = JSONArray(prefs.getString("q", "[]"))
        (0 until a.length()).map { a.getJSONArray(it).let { p -> p.getLong(0) to p.getString(1) } }
    }.getOrDefault(emptyList())

    fun clear() { prefs.edit().remove("q").commit() }

    /** v0.8.6 で予約された仕事。何もしない（Google のラベルには触らない） */
    class Flush(context: Context, params: WorkerParameters) : Worker(context, params) {
        override fun doWork(): Result = Result.success()
    }
}
