package io.github.barista9409.meishi.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * GitHub（AI など）から受け取って端末に入れた変更の記録。30日のあいだは元に戻せる。端末の中だけ
 */
class ChangeLog(context: Context) {
    private val file = File(context.filesDir, "sync/changes.json")

    enum class Kind { CARD, CONTACT }

    /**
     * 1件の変更。before は変える前の中身（名刺なら名刺の JSON、連絡先なら連絡先の JSON）。足したときは null。
     * folder は連絡先の変える前のアカウント（フォルダ名）、after は移したあとのアカウント
     */
    data class Entry(
        val key: String, val at: Long, val kind: Kind, val target: String, val title: String, val action: String,
        val before: String?, val folder: String = "", val after: String = "", val undone: Boolean = false,
    )

    @Synchronized fun all(): List<Entry> = load().filter { System.currentTimeMillis() - it.at < KEEP }.sortedByDescending { it.at }

    @Synchronized fun add(items: List<Entry>) {
        if (items.isEmpty()) return
        save((load() + items).filter { System.currentTimeMillis() - it.at < KEEP }.takeLast(MAX))
    }

    @Synchronized fun markUndone(key: String) = save(load().map { if (it.key == key) it.copy(undone = true) else it })

    private fun load(): List<Entry> = runCatching {
        val a = JSONArray(file.readText())
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Entry(o.getString("key"), o.getLong("at"), Kind.valueOf(o.getString("kind")), o.getString("target"), o.optString("title"),
                o.optString("action"), o.optString("before").takeIf { !o.isNull("before") && it.isNotEmpty() },
                o.optString("folder"), o.optString("after"), o.optBoolean("undone"))
        }
    }.getOrDefault(emptyList())

    private fun save(list: List<Entry>) {
        val a = JSONArray()
        list.forEach { e ->
            a.put(JSONObject().put("key", e.key).put("at", e.at).put("kind", e.kind.name).put("target", e.target).put("title", e.title)
                .put("action", e.action).put("before", e.before ?: JSONObject.NULL).put("folder", e.folder).put("after", e.after).put("undone", e.undone))
        }
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(a.toString())
        tmp.renameTo(file)
    }

    companion object {
        const val KEEP = 30L * 24 * 60 * 60 * 1000
        private const val MAX = 5000
        const val EDITED = "直した"
        const val DELETED = "消した"
        const val ADDED = "足した"
        const val MOVED = "移した"
        /** 本人がこのアプリの連絡先の画面で消した */
        const val DELETED_HERE = "この端末で消した"
        /** このアプリの外（連絡先アプリ・Google の同期など）で端末から消えた。GitHub の控えから戻せる */
        const val VANISHED = "端末から消えた"

        fun entry(kind: Kind, target: String, title: String, action: String, before: String?, folder: String = "", after: String = "") =
            Entry(java.util.UUID.randomUUID().toString(), System.currentTimeMillis(), kind, target, title, action, before, folder, after)
    }
}
