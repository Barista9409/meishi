package io.github.barista9409.meishi.sync

import android.content.Context
import io.github.barista9409.meishi.print.Book
import io.github.barista9409.meishi.print.BookStore
import org.json.JSONObject
import java.io.File

/**
 * 帳面（宛名印刷の送り先の一覧）を GitHub の books/<id>.json と合わせる。名刺と同じ決まり（SyncPlan）で、
 * 片方だけ変わっていればそちらに、両方なら新しいほうに合わせ、前回あったのに消えていればもう片方も消す
 */
class BookSync(private val context: Context) {
    private val store = BookStore(context)
    private val stateFile = File(context.filesDir, "sync/books.json")

    private fun load(): MutableMap<String, SyncPlan.Known> = runCatching {
        val j = JSONObject(stateFile.readText())
        j.keys().asSequence().associateWith { k -> j.getJSONObject(k).let { SyncPlan.Known(it.getString("sha"), it.getLong("updatedAt")) } }.toMutableMap()
    }.getOrDefault(mutableMapOf())

    private fun save(s: Map<String, SyncPlan.Known>) {
        val j = JSONObject(); s.forEach { (k, v) -> j.put(k, JSONObject().put("sha", v.sha).put("updatedAt", v.updatedAt)) }
        stateFile.parentFile?.mkdirs(); stateFile.writeText(j.toString())
    }

    fun reset() { stateFile.delete() }

    data class Result(var pushed: Int = 0, var pulled: Int = 0)

    /** 送る分を changes に足す。コミットできたら返した関数を呼ぶ */
    fun round(gh: GitHub, tree: Map<String, String>, changes: MutableList<GitHub.Change>): Pair<Result, () -> Unit> {
        val r = Result()
        val state = load()
        val locals = store.all().associateBy { it.id }
        val remote = tree.keys.filter { it.startsWith(DIR) && it.endsWith(".json") }.map { it.removePrefix(DIR).removeSuffix(".json") }
        val after = mutableMapOf<String, SyncPlan.Known?>()
        for (id in (remote + locals.keys + state.keys).toSortedSet()) runCatching {
            val path = "$DIR$id.json"
            val rSha = tree[path]
            val local = locals[id]
            var action = SyncPlan.decide(rSha, local?.updatedAt, state[id])
            var remoteText: String? = null
            fun remoteBook(): Book { remoteText = remoteText ?: gh.blob(rSha!!).toString(Charsets.UTF_8); return Book.fromJson(JSONObject(remoteText!!)) }
            if (action == SyncPlan.Action.BOTH) action = SyncPlan.resolve(local!!.updatedAt, remoteBook().updatedAt)
            when (action) {
                SyncPlan.Action.NONE -> state[id] = SyncPlan.Known(rSha!!, local!!.updatedAt)
                SyncPlan.Action.FORGET -> state.remove(id)
                SyncPlan.Action.PULL -> {
                    val b = remoteBook().copy(id = id)
                    store.file(id).writeText(BookStore.json(b))
                    state[id] = SyncPlan.Known(rSha!!, b.updatedAt); r.pulled++
                }
                SyncPlan.Action.PUSH -> {
                    val text = BookStore.json(local!!)
                    val sha = GitHub.blobSha(text.toByteArray())
                    if (sha != rSha) { changes += GitHub.Change(path, content = text); r.pushed++ }
                    after[id] = SyncPlan.Known(sha, local.updatedAt)
                }
                SyncPlan.Action.DELETE_LOCAL -> { store.file(id).delete(); state.remove(id) }
                SyncPlan.Action.DELETE_REMOTE -> { changes += GitHub.Change(path, delete = true); after[id] = null }
                SyncPlan.Action.BOTH -> {}
            }
        }
        save(state)
        return r to {
            val s = load(); after.forEach { (k, v) -> if (v == null) s.remove(k) else s[k] = v }; save(s)
        }
    }

    companion object { const val DIR = "books/" }
}
