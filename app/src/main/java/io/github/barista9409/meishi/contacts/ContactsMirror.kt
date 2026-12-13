package io.github.barista9409.meishi.contacts

import android.content.Context
import io.github.barista9409.meishi.sync.GitHub
import io.github.barista9409.meishi.sync.SyncSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * 選んだアカウントどうしで連絡先の中身をそろえる（GitHub のファイルの上で。端末へはふだんの同期で入る）。
 * 連絡先の同期（ContactsRepoSync.round）のあと、コミットの前に呼ぶ。決め方は MirrorPlan
 *
 * 組は contacts/mirror.json に書く（AI や一覧の画面が、どれとどれが同じ人かを知るため）
 */
class ContactsMirror(private val context: Context) {
    /** 前の回にそろえたときの、ファイルごとの sha（変わったかを見るため） */
    private val stateFile = File(context.filesDir, "sync/contacts-mirror.json")

    data class Result(var written: Int = 0, var deleted: Int = 0, var more: Boolean = false, val deletedNames: MutableList<String> = mutableListOf())

    private fun loadKnown(): Map<String, String> = runCatching {
        val j = JSONObject(stateFile.readText())
        j.keys().asSequence().associateWith { j.getString(it) }
    }.getOrDefault(emptyMap())

    private fun saveKnown(m: Map<String, String>) {
        stateFile.parentFile?.mkdirs()
        val tmp = File(stateFile.path + ".tmp")
        tmp.writeText(JSONObject(m).toString())
        tmp.renameTo(stateFile)
    }

    suspend fun round(gh: GitHub, tree: Map<String, String>, changes: MutableList<GitHub.Change>, progress: (String) -> Unit): Pair<Result, () -> Unit>? {
        val settings = SyncSettings(context)
        val chosen = settings.mirrorAccounts
        if (chosen.size < 2) {
            // そろえるのをやめたら、組の控えも消す（連絡先はそのまま）
            if (tree.containsKey(MIRROR_FILE) && changes.none { it.path == MIRROR_FILE }) changes += GitHub.Change(MIRROR_FILE, delete = true)
            stateFile.delete()
            return null
        }
        // 同期がオンで、端末にあるアカウントだけ（一時的に足りないときは何もしない。消えたと思って相手を消さないように）
        val device = DeviceContacts(context).accounts().values.filter { !it.isApp && settings.accountOn(it.folder, it.isApp) }.map { it.folder }
        val folders = chosen.filter { it in device }.sorted()
        if (folders.size < 2) return null

        // コミットしたあとの GitHub（今の tree に、この回の変更を重ねたもの）
        val eff = tree.filterKeys { it.startsWith(DIR) }.toMutableMap()
        val texts = mutableMapOf<String, String>()
        for (c in changes) {
            if (!c.path.startsWith(DIR)) continue
            if (c.delete) { eff.remove(c.path); texts.remove(c.path) }
            else if (c.content != null) { eff[c.path] = GitHub.blobSha(c.content.toByteArray()); texts[c.path] = c.content }
            else if (c.sha != null) { eff[c.path] = c.sha; texts.remove(c.path) }
        }
        fun path(r: MirrorPlan.Ref) = "$DIR${r.folder}/${r.id}.json"
        fun text(p: String): String? = texts[p] ?: eff[p]?.let { sha -> runCatching { gh.blob(sha).toString(Charsets.UTF_8) }.getOrNull() }

        val present = folders.associateWith { f ->
            eff.keys.mapNotNull { p -> p.removePrefix("$DIR$f/").takeIf { it != p && '/' !in it && it.endsWith(".json") }?.removeSuffix(".json") }.toSet()
        }
        val pairs = text(MIRROR_FILE)?.let { t ->
            runCatching {
                val a = JSONObject(t).optJSONArray("pairs") ?: JSONArray()
                (0 until a.length()).map { i -> a.getJSONObject(i).let { o -> o.keys().asSequence().associateWith { o.getString(it) } } }
            }.getOrNull()
        }.orEmpty()
        val known = loadKnown()
        val changed = present.flatMap { (f, ids) -> ids.map { MirrorPlan.Ref(f, it) } }.filter { known[path(it)] != eff[path(it)] }.toSet()

        // 要る中身：変わった組・足りない組の全員と、組のない全員
        val inPairs = mutableSetOf<MirrorPlan.Ref>()
        val need = mutableSetOf<MirrorPlan.Ref>()
        for (p in pairs) {
            val refs = p.filterKeys { it in folders }.map { (f, id) -> MirrorPlan.Ref(f, id) }
            inPairs += refs
            if (refs.size < folders.size || refs.any { it in changed }) need += refs.filter { it.id in present[it.folder].orEmpty() }
        }
        need += present.flatMap { (f, ids) -> ids.map { MirrorPlan.Ref(f, it) } }.filter { it !in inPairs }
        if (need.isNotEmpty()) progress("連絡先をそろえています")
        val data = java.util.concurrent.ConcurrentHashMap<MirrorPlan.Ref, ContactData>()
        val gate = Semaphore(8)
        coroutineScope {
            need.map { r ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        text(path(r))?.let { t -> runCatching { ContactData.fromJson(JSONObject(t), r.id) }.onSuccess { data[r] = it } }
                    }
                }
            }.awaitAll()
        }

        val plan = MirrorPlan.plan(folders, pairs, present, data, changed) { "new-" + UUID.randomUUID() }
        val r = Result(more = plan.more)
        fun put(p: String, content: String) {
            changes.removeAll { it.path == p }
            changes += GitHub.Change(p, content = content)
            eff[p] = GitHub.blobSha(content.toByteArray())
        }
        for ((ref, d) in plan.writes) { put(path(ref), d.fileText(ref.folder)); r.written++ }
        for (ref in plan.deletes) {
            changes.removeAll { it.path == path(ref) }
            changes += GitHub.Change(path(ref), delete = true)
            eff.remove(path(ref))
            r.deleted++
            r.deletedNames += data[ref]?.displayName ?: text(path(ref))?.let { t -> runCatching { ContactData.fromJson(JSONObject(t), ref.id).displayName }.getOrNull() } ?: ref.id
        }
        // 相手を消すのは、片方を消すと本人が確かめたあとなので、端末からも聞き直さずに消す（一度にたくさんのときは、念のため聞く）
        if (plan.deletes.isNotEmpty() && plan.deletes.size <= MASS) {
            val cur = text(ContactsRepoSync.APPROVED_FILE)?.let { t ->
                runCatching { JSONObject(t).optJSONArray("ids")?.let { a -> (0 until a.length()).map { a.getString(it) } } }.getOrNull()
            }.orEmpty()
            val ids = (cur + plan.deletes.map { it.id }).distinct()
            put(ContactsRepoSync.APPROVED_FILE, JSONObject().put("ids", JSONArray(ids)).toString(2) + "\n")
        }

        val mirror = JSONObject()
            .put("note", "アプリが書くファイルです。直さないでください。同じ人をアカウントごとに1件ずつ持つ組です（そろえるのはアプリ）")
            .put("accounts", JSONArray(folders))
            .put("pairs", JSONArray(plan.pairs.map { JSONObject(it.toSortedMap() as Map<*, *>) }))
            .toString(2) + "\n"
        if (text(MIRROR_FILE) != mirror) put(MIRROR_FILE, mirror)

        // 組の全員の、コミットのあとの sha を控える
        val after = plan.pairs.flatMap { m -> m.map { (f, id) -> "$DIR$f/$id.json" } }.mapNotNull { p -> eff[p]?.let { p to it } }.toMap()
        return r to { saveKnown(after) }
    }

    companion object {
        const val DIR = "contacts/"
        const val MIRROR_FILE = "contacts/mirror.json"
        /** これより多くの相手を一度に消すときは、端末で本人に確かめる */
        private const val MASS = 20
    }
}
