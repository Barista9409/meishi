package io.github.barista9409.meishi.sync

import android.content.Context
import io.github.barista9409.meishi.backup.Backup
import io.github.barista9409.meishi.data.Card
import io.github.barista9409.meishi.data.CardRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import java.io.File

/**
 * 名刺のデータを GitHub の非公開リポジトリと同期する。
 * リポジトリには cards/<uid>.json（1枚1ファイル）と images/<ファイル名>（名刺の画像）を置く。
 * Claude などがリポジトリで名刺を足したり直したりしても、次の同期で端末に入る
 */
class SyncEngine(private val context: Context) {
    data class Round(var pulled: Int = 0, var pushed: Int = 0, var deletedLocal: Int = 0, var deletedRemote: Int = 0, var more: Boolean = false, var contacts: io.github.barista9409.meishi.contacts.ContactsRepoSync.Result? = null)

    private val repo = CardRepository(context)
    private val stateFile = File(context.filesDir, "sync/state.json")

    /** 前回の同期のときの状態（uid → GitHub の sha と端末の更新日時） */
    private fun loadState(): MutableMap<String, SyncPlan.Known> {
        val out = mutableMapOf<String, SyncPlan.Known>()
        runCatching {
            val j = JSONObject(stateFile.readText())
            j.keys().forEach { k -> j.getJSONObject(k).let { out[k] = SyncPlan.Known(it.getString("sha"), it.getLong("updatedAt")) } }
        }
        return out
    }

    private fun saveState(s: Map<String, SyncPlan.Known>) {
        val j = JSONObject()
        s.forEach { (k, v) -> j.put(k, JSONObject().put("sha", v.sha).put("updatedAt", v.updatedAt)) }
        stateFile.parentFile?.mkdirs()
        val tmp = File(stateFile.path + ".tmp")
        tmp.writeText(j.toString())
        tmp.renameTo(stateFile)
    }

    /** リポジトリを変えたときは、前の記録を捨てる（別のリポジトリの状態で端末の名刺を消さないため） */
    fun reset() { stateFile.delete(); io.github.barista9409.meishi.contacts.ContactsRepoSync(context).reset(); BookSync(context).reset() }

    /** 仕様書などで直すべきもの。GitHub の中身が前回確かめたときのままなら読みに行かない */
    private fun specChanges(gh: GitHub, tree: Map<String, String>): List<GitHub.Change> {
        val seen = context.getSharedPreferences("spec_seen", Context.MODE_PRIVATE)
        val spec = Spec.spec(context)
        val out = mutableListOf<GitHub.Change>()
        fun want(path: String, text: String) {
            if (GitHub.blobSha(text.toByteArray()) != tree[path]) out += GitHub.Change(path, content = text)
        }
        want(Spec.SPEC_FILE, spec)
        want(Spec.META_FILE, Spec.meta(spec))
        val key = Spec.version(spec).toString() + "/" + io.github.barista9409.meishi.BuildConfig.VERSION_NAME
        for (name in Spec.ENTRY_FILES) {
            val sha = tree[name]
            if (sha != null && seen.getString(name, null) == "$key/$sha") continue
            val old = sha?.let { gh.blob(it).toString(Charsets.UTF_8) }
            val new = Spec.entry(spec, old)
            if (new != old) out += GitHub.Change(name, content = new)
            else seen.edit().putString(name, "$key/$sha").apply()
        }
        return out
    }

    /** 1回分。通信や時間の都合で残ったものがあれば more = true。progress には進み具合の文を渡す */
    suspend fun syncOnce(gh: GitHub, progress: (String) -> Unit = {}): Round = lock.withLock {
        val r = Round()
        progress("GitHub を確かめています")
        val head = gh.head()
        val tree = gh.tree(head.tree)
        // 読むものが多いときは、まとめて1回で受け取っておく（うまくいかなければ1件ずつ）
        runCatching { gh.prefetch(head.commit, tree) }
        val remoteUids0 = tree.keys.filter { it.startsWith(CARDS) && it.endsWith(".json") }
        var state = loadState()
        // GitHub 側に名刺が1枚もないとき（別のリポジトリに変えた・作り直したなど）は、端末の名刺を消さずに全部送り直す
        if (remoteUids0.isEmpty() && state.isNotEmpty()) state = mutableMapOf()
        val locals = repo.getAll().associateBy { it.uid }
        val remoteUids = tree.keys.filter { it.startsWith(CARDS) && it.endsWith(".json") }
            .map { it.removePrefix(CARDS).removeSuffix(".json") }
        val uids = (remoteUids + locals.keys + state.keys).toSortedSet()

        val changes = mutableListOf<GitHub.Change>()
        val afterCommit = mutableMapOf<String, SyncPlan.Known?>()
        val queuedImages = mutableSetOf<String>()
        var downloads = DOWNLOADS_PER_ROUND
        var uploads = UPLOADS_PER_ROUND
        var shrunk = 0
        val cardLogs = mutableListOf<io.github.barista9409.meishi.data.ChangeLog.Entry>()
        // 初めての同期（全部受け取る）は記録しない
        val firstSync = state.isEmpty()

        // 受け取る名刺は、まとめて同時に取りに行く（1枚ずつだと数百枚で何分もかかる）
        val needed = uids.filter { uid ->
            SyncPlan.decide(tree["$CARDS$uid.json"], locals[uid]?.updatedAt, state[uid]).let { it == SyncPlan.Action.PULL || it == SyncPlan.Action.BOTH }
        }
        val fetch = needed.take(CARDS_PER_ROUND)
        if (fetch.size < needed.size) r.more = true
        val fetched = java.util.concurrent.ConcurrentHashMap<String, Card>()
        if (fetch.isNotEmpty()) {
            val done = java.util.concurrent.atomic.AtomicInteger()
            progress("受け取っています 0/${fetch.size}")
            val gate = Semaphore(PARALLEL)
            coroutineScope {
                fetch.map { uid ->
                    async(Dispatchers.IO) {
                        gate.withPermit {
                            fetched[uid] = Backup.fromJson(JSONObject(gh.blob(tree["$CARDS$uid.json"]!!).toString(Charsets.UTF_8)))
                            progress("受け取っています ${done.incrementAndGet()}/${fetch.size}")
                        }
                    }
                }.awaitAll()
            }
        }
        val fetchSet = fetch.toSet()

        for (uid in uids) {
            val path = "$CARDS$uid.json"
            val local = locals[uid]
            val rSha = tree[path]
            var action = SyncPlan.decide(rSha, local?.updatedAt, state[uid])
            // 受け取る分は上でまとめて取ってある。この回に入らなかった分は次の回へ
            if ((action == SyncPlan.Action.PULL || action == SyncPlan.Action.BOTH) && uid !in fetchSet) continue
            val remoteCard: Card? = fetched[uid]
            if (action == SyncPlan.Action.BOTH) action = SyncPlan.resolve(local!!.updatedAt, remoteCard!!.updatedAt)
            when (action) {
                SyncPlan.Action.NONE -> state[uid] = SyncPlan.Known(rSha!!, local!!.updatedAt)
                SyncPlan.Action.FORGET -> state.remove(uid)
                SyncPlan.Action.PULL -> {
                    val card = remoteCard!!.copy(uid = uid)
                    // 画像をそろえる。足りなければ次の回へ
                    var ok = true
                    fun image(name: String?): String? {
                        if (name.isNullOrBlank()) return null
                        if (repo.images.file(name).exists()) return name
                        val sha = tree["$IMAGES$name"] ?: return null
                        if (downloads <= 0) { ok = false; return name }
                        downloads--
                        val tmp = File(repo.images.dir, "$name.part")
                        tmp.writeBytes(gh.blob(sha)); tmp.renameTo(repo.images.file(name))
                        // 大きすぎる画像は縮めて、GitHub の画像も置き換える（AI などが大きいまま置いたとき）
                        repo.images.shrinkIfLarge(name)?.let { changes += GitHub.Change("$IMAGES$name", sha = gh.uploadBlob(it)); shrunk++ }
                        return name
                    }
                    val front = image(card.frontImage); val back = image(card.backImage)
                    if (!ok) { r.more = true; continue }
                    val saved = repo.putFromSync(card.copy(frontImage = front, backImage = back))
                    // 30日は戻せるように、変える前を残す
                    cardLogs += io.github.barista9409.meishi.data.ChangeLog.entry(io.github.barista9409.meishi.data.ChangeLog.Kind.CARD, uid, saved.displayName,
                        if (local == null) io.github.barista9409.meishi.data.ChangeLog.ADDED else io.github.barista9409.meishi.data.ChangeLog.EDITED,
                        local?.let { Backup.toJson(it).toString() })
                    // 前の画像が使われなくなったら消す
                    listOfNotNull(local?.frontImage, local?.backImage).filter { it != saved.frontImage && it != saved.backImage }.forEach { repo.images.delete(it) }
                    state[uid] = SyncPlan.Known(rSha!!, saved.updatedAt)
                    r.pulled++
                }
                SyncPlan.Action.PUSH -> {
                    val card = local!!
                    var ok = true
                    for (name in listOfNotNull(card.frontImage, card.backImage)) {
                        val p = "$IMAGES$name"
                        if (p in tree || name in queuedImages) continue
                        val f = repo.images.file(name)
                        if (!f.exists()) continue
                        if (uploads <= 0) { ok = false; break }
                        uploads--
                        changes += GitHub.Change(p, sha = gh.uploadBlob(f.readBytes()))
                        queuedImages += name
                    }
                    if (!ok) { r.more = true; continue }
                    val text = cardJson(card)
                    val sha = GitHub.blobSha(text.toByteArray())
                    if (sha != rSha) { changes += GitHub.Change(path, content = text); r.pushed++ }
                    afterCommit[uid] = SyncPlan.Known(sha, card.updatedAt)
                }
                SyncPlan.Action.DELETE_LOCAL -> {
                    cardLogs += io.github.barista9409.meishi.data.ChangeLog.entry(io.github.barista9409.meishi.data.ChangeLog.Kind.CARD, uid, local!!.displayName,
                        io.github.barista9409.meishi.data.ChangeLog.DELETED, Backup.toJson(local).toString())
                    repo.deleteFromSync(local); state.remove(uid); r.deletedLocal++
                }
                SyncPlan.Action.DELETE_REMOTE -> { changes += GitHub.Change(path, delete = true); afterCommit[uid] = null; r.deletedRemote++ }
                SyncPlan.Action.BOTH -> {}
            }
        }
        // 引いた・消した分の記録はここで残す（コミットに失敗しても、やり直しで二重にしない）
        saveState(state)
        if (!firstSync) io.github.barista9409.meishi.data.ChangeLog(context).add(cardLogs)
        if (r.pulled + r.deletedLocal > 0) repo.receivedFromSync()

        // どの名刺にも使われなくなった画像を GitHub から消す（全部そろったときだけ）
        if (!r.more) {
            val used = repo.getAll().flatMap { listOfNotNull(it.frontImage, it.backImage) }.toSet() + queuedImages
            tree.keys.filter { it.startsWith(IMAGES) && it.removePrefix(IMAGES) !in used }
                .forEach { changes += GitHub.Change(it, delete = true) }
        }

        // 端末の全アカウントの連絡先（設定でオフにしたとき・許可がないときはしない）
        val contacts = if (io.github.barista9409.meishi.contacts.ContactsRepoSync.enabled(context))
            io.github.barista9409.meishi.contacts.ContactsRepoSync(context).round(gh, tree, changes, progress) else null
        r.contacts = contacts?.first
        if (contacts?.first?.more == true) r.more = true
        // 選んだアカウントどうしで連絡先の中身をそろえる（家と仕事の Google アカウントなど）
        val mirror = if (contacts != null) runCatching { io.github.barista9409.meishi.contacts.ContactsMirror(context).round(gh, tree, changes, progress) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull() else null
        if (mirror?.first?.more == true) r.more = true

        // 宛名印刷の帳面
        val books = runCatching { BookSync(context).round(gh, tree, changes) }.getOrNull()

        // AI 向けの仕様書と入口（仕様.md・meishi.json は上書き。CLAUDE.md・AGENTS.md はアプリが書く部分だけ）
        changes += specChanges(gh, tree)

        if (changes.isNotEmpty()) {
            progress("送っています（名刺 ${r.pushed}）")
            val c = r.contacts
            val msg = "アプリから同期（送った名刺 ${r.pushed}・消した名刺 ${r.deletedRemote}" + (if (shrunk > 0) "・縮めた画像 $shrunk" else "") +
                (if (c != null && c.pushed + c.deletedRemote > 0) "・送った連絡先 ${c.pushed}・消した連絡先 ${c.deletedRemote}" else "") +
                (if (mirror != null && mirror.first.written > 0) "・そろえた連絡先 ${mirror.first.written}" else "") +
                (if (books != null && books.first.pushed > 0) "・送った帳面 ${books.first.pushed}" else "") +
                (if (c != null && c.googleLabelsDeleted > 0) "・消した Google のラベル ${c.googleLabelsDeleted}（連絡先は残す）" else "") +
                (if (c != null && c.reverted > 0) "・古い中身に巻き戻ったので GitHub の中身に戻した連絡先 ${c.reverted}" else "") +
                (if (c != null && c.editsHeld > 0) "・端末でまとめて変わった連絡先 ${c.editsHeld}（確かめ待ちなので送らない）" else "") +
                (if (c != null && c.vanishedHeld > 0) "・端末から消えた連絡先 ${c.vanishedHeld}（確かめ待ちなので GitHub には残す）" else "") + "）" +
                // 消した連絡先は名前を残す（GitHub の履歴から探して戻せるように）
                ((c?.deletedNames.orEmpty() + mirror?.first?.deletedNames.orEmpty()).let { n -> if (n.isNotEmpty()) "\n\n消した連絡先：" + n.joinToString("、") else "" })
            // 同じファイルへの変更は最後のものだけにし、GitHub にないファイルを消す指示は外す
            // （どちらも GitHub が 422 で断り、同期が先へ進めなくなるため）
            gh.commit(head, tidy(changes, tree), msg)
            contacts?.second?.invoke()
            mirror?.second?.invoke()
            books?.second?.invoke()
            afterCommit.forEach { (k, v) -> if (v == null) state.remove(k) else state[k] = v }
            saveState(state)
        } else {
            afterCommit.forEach { (k, v) -> if (v == null) state.remove(k) else state[k] = v }
            saveState(state)
            contacts?.second?.invoke()
            mirror?.second?.invoke()
            books?.second?.invoke()
        }
        r
    }

    companion object {
        /** コミットに入れる変更を整える：同じパスは最後の1つだけ、GitHub にないファイルの削除は入れない */
        internal fun tidy(changes: List<GitHub.Change>, tree: Map<String, String>): List<GitHub.Change> =
            changes.associateBy { it.path }.values.filter { !it.delete || it.path in tree }

        const val CARDS = "cards/"
        const val IMAGES = "images/"
        private const val DOWNLOADS_PER_ROUND = 60
        private const val UPLOADS_PER_ROUND = 40
        /** 1回で受け取る名刺の数と、同時に取りに行く数 */
        private const val CARDS_PER_ROUND = 400
        private const val PARALLEL = 8
        /** 同期と、変更を戻す操作が重ならないように */
        val lock = Mutex()

        /** リポジトリに置く形。人が読み書きしやすいよう字下げする（検索用の項目は入れない） */
        fun cardJson(c: Card): String = Backup.toJson(c).toString(2) + "\n"
    }
}
