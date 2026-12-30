package io.github.barista9409.meishi.contacts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.barista9409.meishi.MainActivity
import io.github.barista9409.meishi.R
import io.github.barista9409.meishi.data.ChangeLog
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

/**
 * 端末の全アカウントの連絡先を、GitHub の contacts/<アカウント>/<id>.json と同期する（名刺の同期と同じコミットに入れる）。
 * AI などが GitHub で直した・足した・消した・移した連絡先は端末に入れ、変える前の中身を ChangeLog に残す（30日は戻せる）。
 * 端末から消すときは1件でも通知で本人に確かめてから消す。アプリの外で端末から消えたものも、GitHub からは消さずに確かめる。通話の記録や SMS は扱わない
 */
class ContactsRepoSync(private val context: Context) {
    data class Result(
        var pushed: Int = 0, var pulled: Int = 0, var created: Int = 0, var moved: Int = 0,
        var deletedLocal: Int = 0, var deletedRemote: Int = 0, var pending: Int = 0, var skipped: Int = 0, var more: Boolean = false,
        /** GitHub から消した連絡先の名前（コミットの説明に書いて、履歴から探せるようにする） */
        val deletedNames: MutableList<String> = mutableListOf(),
        /** 端末から消えたが、たくさんなので GitHub には残して確かめ待ちにした数 */
        var vanishedHeld: Int = 0,
        /** 端末が古い中身に巻き戻ったので、GitHub の中身で直した数 */
        var reverted: Int = 0,
        /** 端末側でまとめて変わったので、送らずに確かめ待ちにした数 */
        var editsHeld: Int = 0,
        /** 消した Google のラベルの数（アカウントごと） */
        var googleLabelsDeleted: Int = 0,
    )

    private val device = DeviceContacts(context)
    private val log = ChangeLog(context)
    private val stateFile = File(context.filesDir, "sync/contacts.json")
    private val prefs = context.getSharedPreferences("contacts_sync", Context.MODE_PRIVATE)

    private fun loadState(): MutableMap<String, ContactsPlan.Known> {
        val out = mutableMapOf<String, ContactsPlan.Known>()
        runCatching {
            val j = JSONObject(stateFile.readText())
            j.keys().forEach { k -> j.getJSONObject(k).let { out[k] = ContactsPlan.Known(it.getLong("raw"), it.getString("key"), it.getString("sha"), it.getString("folder")) } }
        }
        return out
    }

    private fun saveState(s: Map<String, ContactsPlan.Known>) {
        val j = JSONObject()
        s.forEach { (k, v) -> j.put(k, JSONObject().put("raw", v.raw).put("key", v.key).put("sha", v.sha).put("folder", v.folder)) }
        stateFile.parentFile?.mkdirs()
        val tmp = File(stateFile.path + ".tmp")
        tmp.writeText(j.toString())
        tmp.renameTo(stateFile)
    }

    /** リポジトリを変えたとき */
    fun reset() { stateFile.delete(); prefs.edit().clear().apply() }

    private fun label(acc: DeviceContacts.Acc) = acc.name ?: DeviceContacts.DEVICE

    private fun keyOf(d: ContactData) = GitHub.blobSha(d.contentKey().toByteArray())

    /**
     * 1回分。changes に GitHub へ書くものを足す。返す関数はコミットできたあとに呼ぶ（送った分の記録を残す）
     * SyncEngine の鍵（lock）の中で呼ぶ
     */
    suspend fun round(gh: GitHub, tree: Map<String, String>, changes: MutableList<GitHub.Change>, progress: (String) -> Unit): Pair<Result, () -> Unit> {
        val r = Result()
        progress("連絡先を確かめています")
        // オフにしたアカウント（最初は Google Meet などのアプリ）は同期しない
        val settings = SyncSettings(context)
        // AI が本人にチャットで確かめて「端末に戻す」としたもの（contacts/approved-restores.json）は、聞き直さずに戻す
        tree[RESTORE_FILE]?.let { sha ->
            runCatching {
                val a = JSONObject(gh.blob(sha).toString(Charsets.UTF_8)).optJSONArray("ids") ?: JSONArray()
                val ids = (0 until a.length()).map { a.getString(it) }.toSet()
                if (ids.isNotEmpty()) restoreIds(ids)
            }
            changes += GitHub.Change(RESTORE_FILE, delete = true)
        }
        // AI が本人にチャットで確かめて「Google のラベルを消す」としたもの（contacts/approved-google-label-deletes.json）。
        // 先にメモのハッシュタグへ写してから（写していなければ）、ラベルごと消す。連絡先は残る
        tree[GOOGLE_LABEL_FILE]?.let { sha ->
            runCatching {
                val a = JSONObject(gh.blob(sha).toString(Charsets.UTF_8)).optJSONArray("labels") ?: JSONArray()
                val labels = Labels(context)
                labels.migrate()
                (0 until a.length()).map { a.getString(it).trim() }.filter { it.isNotEmpty() }.forEach { r.googleLabelsDeleted += labels.deleteGoogleLabel(it) }
            }
            changes += GitHub.Change(GOOGLE_LABEL_FILE, delete = true)
        }
        // ラベルをメモのハッシュタグへ写してから読む（一度だけ）。写す前に読むと、ラベルが外れたように GitHub へ送ってしまう
        Labels(context).migrate()
        val raws = device.readAll().filter { settings.accountOn(it.acc.folder, it.acc.isApp) }
        // 本人がこのアプリで直した連絡先（端末を読んだあとに見る。印は書く前に付けるので、読んだ中身に直しが入っていれば印も必ずある）
        val own = OwnEdits.get(context)
        val all = device.accounts()
        val accounts = all.filterValues { settings.accountOn(it.folder, it.isApp) }
        val offFolders = all.keys - accounts.keys
        val state = loadState()
        val removed = Removed(File(context.filesDir, "sync/contacts-removed.json"))
        val firstRun = !prefs.getBoolean(STARTED, false)
        val after = mutableMapOf<String, ContactsPlan.Known?>()

        // 端末の1件ごとに ID を決める（前に決めた ID → Google などの ID → 端末の番号）
        val byRaw = state.entries.associate { it.value.raw to it.key }
        val used = mutableSetOf<String>()
        val devs = mutableMapOf<String, D>()
        for (raw in raws) {
            var id = byRaw[raw.rawId] ?: raw.sourceId?.let { ContactData.safeName(it) } ?: "r${raw.rawId}"
            if (id in used) id = "$id-r${raw.rawId}"
            used += id
            devs[id] = make(id, raw)
        }

        // GitHub のファイル（contacts/<フォルダ>/<id>.json）
        val remote = mutableMapOf<String, ContactsPlan.Rem>()
        val dropped = mutableSetOf<String>()
        for ((path, sha) in tree) {
            if (!path.startsWith(DIR) || !path.endsWith(".json")) continue
            val parts = path.removePrefix(DIR).split('/')
            if (parts.size != 2) continue
            // オフにしたアカウントと、まったく扱わない種類（Google Meet。前の版で送ったもの）のファイルは GitHub から消す（端末の連絡先はそのまま）。
            // 扱わない種類は端末から読まないので、消えた連絡先として確かめ待ちにしない
            if (parts[0] in offFolders || ContactsReader.isExcluded(parts[0])) {
                val id = parts[1].removeSuffix(".json")
                changes += GitHub.Change(path, delete = true); r.deletedRemote++; state.remove(id); dropped += id
                continue
            }
            val id = parts[1].removeSuffix(".json")
            val known = state[id]
            // 同じ id が2つのフォルダにあるとき（移さずに写した）は、前回のフォルダのほうを使う
            if (id in remote && known?.folder != parts[0]) { r.skipped++; continue }
            remote[id] = ContactsPlan.Rem(sha, parts[0])
        }

        // 確かめ待ちに残っている、扱わなくなった連絡先は外す（前の版で Meet の連絡先が「端末から消えた」になっていた）
        if (dropped.isNotEmpty()) {
            val held = vanishedPending()
            val left = held.filter { it.first !in dropped }
            if (left.size != held.size) {
                saveVanished(left)
                if (left.isEmpty()) NotificationManagerCompat.from(context).cancel(NOTIFY_VANISHED)
            }
        }

        val ids = (devs.keys + remote.keys + state.keys).toSortedSet()
        val actions = ids.associateWith { id ->
            ContactsPlan.decide(devs[id]?.dev, remote[id], state[id], firstRun)
        }

        // 受け取るものは、まとめて同時に取りに行く
        val need = actions.filterValues { it == ContactsPlan.Action.PULL || it == ContactsPlan.Action.BOTH || it == ContactsPlan.Action.CREATE_LOCAL }.keys.toList()
        val fetch = need.take(FETCH_PER_ROUND)
        if (fetch.size < need.size) r.more = true
        val fetched = java.util.concurrent.ConcurrentHashMap<String, ContactData>()
        if (fetch.isNotEmpty()) {
            progress("連絡先を受け取っています")
            val gate = Semaphore(8)
            coroutineScope {
                fetch.map { id ->
                    async(Dispatchers.IO) {
                        gate.withPermit {
                            runCatching { ContactData.fromJson(JSONObject(gh.blob(remote[id]!!.sha).toString(Charsets.UTF_8)), id) }
                                .onSuccess { fetched[id] = it }
                        }
                    }
                }.awaitAll()
            }
        }

        val logs = mutableListOf<ChangeLog.Entry>()
        val touched = mutableMapOf<String, Long>()
        val toDelete = mutableListOf<String>()
        val gone = mutableListOf<String>()   // 端末になくなった（GitHub にはある）
        var pushes = PUSH_PER_ROUND
        fun path(folder: String, id: String) = "$DIR$folder/$id.json"
        /**
         * 端末に書いたらすぐ記録する（途中で止まっても、次の回に二重に作らない）。
         * 中身の印は空にしておくので、読み直せなかったときは次の回に端末の形で送り直す
         */
        fun wrote(id: String, raw: Long, rem: ContactsPlan.Rem) {
            state[id] = ContactsPlan.Known(raw, "", rem.sha, rem.folder)
            saveState(state)
        }
        fun push(id: String) {
            val d = devs[id]!!
            val rem = remote[id]
            if (pushes <= 0) { r.more = true; return }
            if (rem == null || rem.sha != d.dev.sha || rem.folder != d.dev.folder) {
                pushes--
                changes += GitHub.Change(path(d.dev.folder, id), content = d.text)
                if (rem != null && rem.folder != d.dev.folder) changes += GitHub.Change(path(rem.folder, id), delete = true)
                r.pushed++
            }
            after[id] = ContactsPlan.Known(d.raw.rawId, d.dev.key, d.dev.sha, d.dev.folder)
        }
        /** GitHub の中身を端末に入れる（フォルダが変わっていれば、そのアカウントへ移す） */
        fun pull(id: String) {
            val d = devs[id]!!
            val rem = remote[id]!!
            val data = fetched[id]?.copy(cardUid = null) ?: return
            // GitHub からの直しで端末から消える中身を覚えておく（あとで端末がそこへ戻ったら巻き戻りとわかるように）
            (ContactsPlan.tokens(d.data) - ContactsPlan.tokens(data)).takeIf { it.isNotEmpty() }?.let { gone ->
                removed.add(id, gone); removed.add(MirrorPlan.nameKey(data), gone)
            }
            val acc = accounts[rem.folder]
            if (acc == null) { r.skipped++; return }
            if (rem.folder == d.dev.folder) {
                device.update(d.raw.rawId, d.raw.acc, data)
                wrote(id, d.raw.rawId, rem)
                logs += ChangeLog.entry(ChangeLog.Kind.CONTACT, id, data.displayName, ChangeLog.EDITED, d.text, d.dev.folder)
                touched[id] = d.raw.rawId; r.pulled++
            } else {
                // 別のアカウントへ移す：移す先に作ってから、前のを消す（写真などは移らない）
                val raw = device.insert(acc, data)
                wrote(id, raw, rem)
                device.delete(d.raw.rawId)
                logs += ChangeLog.entry(ChangeLog.Kind.CONTACT, id, data.displayName, ChangeLog.MOVED, d.text, d.dev.folder, rem.folder)
                touched[id] = raw; r.moved++
            }
        }

        // 巻き戻り：端末の変化が、前に GitHub からの直しで消えた中身へ戻っただけなら（Google の同期で古い中身に戻った など）、
        // GitHub へは送らず、GitHub の中身で端末を直す（端末の中身は「最近の変更」に残り、30日は戻せる）
        val reverts = mutableSetOf<String>()
        val ownDone = mutableSetOf<Long>()
        for (id in ids) {
            val a = actions[id]
            if (state[id] == null || remote[id] == null || devs[id] == null) continue
            if (a != ContactsPlan.Action.PUSH && !(a == ContactsPlan.Action.BOTH && fetched[id]?.let { it.updatedAt <= devs[id]!!.data.updatedAt } == true)) continue
            if (devs[id]!!.dev.readOnly) continue
            val mine = devs[id]!!.raw.rawId in own
            if (mine) ownDone += devs[id]!!.raw.rawId
            val keys = removed.get(id)
            if (keys.isEmpty() && removed.isEmpty()) continue
            val rd = fetched[id] ?: runCatching { ContactData.fromJson(JSONObject(gh.blob(remote[id]!!.sha).toString(Charsets.UTF_8)), id) }.getOrNull() ?: continue
            // 本人が選んで入れた中身は、前に GitHub からの直しで消えたものと同じでも巻き戻りではない（戻さずに GitHub へ送る）
            if (mine) { ContactsPlan.tokens(devs[id]!!.data).let { t -> listOf(id, MirrorPlan.nameKey(rd), MirrorPlan.nameKey(devs[id]!!.data)).forEach { removed.forget(it, t) } }; continue }
            if (ContactsPlan.isRevert(devs[id]!!.data, rd, keys + removed.get(MirrorPlan.nameKey(rd)))) { fetched[id] = rd; reverts += id }
        }
        r.reverted = reverts.size

        // 端末側だけで、一度にたくさんの連絡先の中身が大きく変わったとき（Google の同期で古い中身に戻った など）は、
        // GitHub へ送らずに止めて本人に選んでもらう（AI が整理した中身を、知らないうちに上書きしないため）
        val editsOk = prefs.getStringSet(EDITS_OK, emptySet())!!
        val hold: Set<String> = run {
            val cand = ids.filter { id ->
                if (id in reverts) return@filter false
                val a = actions[id]
                state[id] != null && remote[id] != null && id !in editsOk && (a == ContactsPlan.Action.PUSH ||
                    (a == ContactsPlan.Action.BOTH && fetched[id]?.let { it.updatedAt <= devs[id]!!.data.updatedAt } == true))
            }
            if (cand.size < EDIT_CONFIRM) return@run emptySet()
            val edits = cand.filter { id ->
                val rd = fetched[id] ?: runCatching { ContactData.fromJson(JSONObject(gh.blob(remote[id]!!.sha).toString(Charsets.UTF_8)), id) }.getOrNull()
                rd != null && ContactsPlan.gist(rd) != ContactsPlan.gist(devs[id]!!.data)
            }
            if (edits.size >= EDIT_CONFIRM) edits.toSet() else emptySet()
        }
        if (hold.isNotEmpty()) {
            val before = editsPending().map { it.id }.toSet()
            saveEdits(hold.map { Held(it, devs[it]!!.data.displayName, devs[it]!!.dev.key, devs[it]!!.raw.rawId, devs[it]!!.dev.folder) })
            if (before != hold) notify(NOTIFY_EDITS, "端末で連絡先が ${hold.size} 件、まとめて変わりました",
                "GitHub にはまだ送っていません。タップして、GitHub の中身に戻すか、GitHub に送るかを選んでください")
            r.editsHeld = hold.size
        } else if (editsPending().isNotEmpty()) {
            saveEdits(emptyList()); NotificationManagerCompat.from(context).cancel(NOTIFY_EDITS)
        }
        if (editsOk.isNotEmpty()) prefs.edit().putStringSet(EDITS_OK, editsOk - ids.filter { actions[it] == ContactsPlan.Action.PUSH || actions[it] == ContactsPlan.Action.BOTH }.toSet()).apply()

        for (id in ids) {
            if (id in hold) continue
            if (id in reverts) { try { pull(id) } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; r.skipped++ }; continue }
            val known = state[id]
            try { when (actions[id]!!) {
                ContactsPlan.Action.NONE -> { val d = devs[id]!!; state[id] = ContactsPlan.Known(d.raw.rawId, d.dev.key, remote[id]!!.sha, remote[id]!!.folder) }
                ContactsPlan.Action.FORGET -> state.remove(id)
                ContactsPlan.Action.PUSH -> push(id)
                ContactsPlan.Action.PULL -> if (fetched.containsKey(id)) pull(id)
                ContactsPlan.Action.BOTH -> fetched[id]?.let { rd -> if (rd.updatedAt > devs[id]!!.data.updatedAt) pull(id) else push(id) }
                ContactsPlan.Action.CREATE_LOCAL -> {
                    val data = fetched[id]?.copy(cardUid = null) ?: continue
                    val acc = accounts[remote[id]!!.folder] ?: run { r.skipped++; null } ?: continue
                    val raw = device.insert(acc, data)
                    wrote(id, raw, remote[id]!!)
                    logs += ChangeLog.entry(ChangeLog.Kind.CONTACT, id, data.displayName, ChangeLog.ADDED, null, remote[id]!!.folder)
                    touched[id] = raw; r.created++
                }
                ContactsPlan.Action.DELETE_LOCAL -> toDelete += id
                ContactsPlan.Action.DELETE_REMOTE -> gone += id
            } } catch (e: Exception) {
                // 1件だけうまくいかなくても、ほかは続ける（例：アカウントが消えた・中身が壊れている）
                if (e is kotlinx.coroutines.CancellationException) throw e
                r.skipped++
            }
        }

        // 端末からなくなった連絡先：GitHub の中身を控えに取ってから（名前と「最近の変更」の戻す用）
        if (gone.isNotEmpty()) {
            val deletedHere = prefs.getStringSet(DELETED_HERE_IDS, emptySet())!!
            val keep = prefs.getStringSet(VANISHED_OK, emptySet())!!
            val copies = mutableMapOf<String, String>()
            for (id in gone) runCatching { copies[id] = gh.blob(remote[id]!!.sha).toString(Charsets.UTF_8) }
            fun nameOf(id: String) = copies[id]?.let { t -> runCatching { ContactData.fromJson(JSONObject(t), id).displayName }.getOrNull() }?.ifBlank { null } ?: id
            // このアプリで消したもの・本人が「GitHub からも消す」を選んだもの以外が、一度に何件も消えたら止める
            val vanished = gone.filter { it !in deletedHere && it !in keep && state[it] != null }
            val hold = if (vanished.size >= VANISH_CONFIRM) vanished.toSet() else emptySet()
            if (hold.isNotEmpty()) {
                val before = vanishedPending().map { it.first }.toSet()
                saveVanished(hold.map { it to nameOf(it) })
                if (before != hold) notifyVanished(hold.size)
                r.vanishedHeld = hold.size
            } else saveVanished(emptyList())
            for (id in gone) {
                if (id in hold) continue
                val rem = remote[id]!!
                changes += GitHub.Change(path(rem.folder, id), delete = true)
                after[id] = null; r.deletedRemote++
                r.deletedNames += nameOf(id)
                if (state[id] == null) state.remove(id)
                // アプリの外で消えたものは「最近の変更」に残し、GitHub の控えから戻せるようにする
                if (id !in deletedHere && copies[id] != null)
                    logs += ChangeLog.entry(ChangeLog.Kind.CONTACT, id, nameOf(id), ChangeLog.VANISHED, copies[id], rem.folder)
            }
            val done = gone.filter { it !in hold }.toSet()
            prefs.edit().putStringSet(DELETED_HERE_IDS, deletedHere - done).putStringSet(VANISHED_OK, keep - done).apply()
        }

        // 消す：1件でも、本人が通知から「消す」を選ぶまで待つ。
        // ただし AI が本人にチャットで確かめて消したもの（contacts/approved-deletes.json に id がある）は、そのまま端末からも消す
        // （「最近の変更」に残り30日戻せる。GitHub の履歴にも残る）
        val chatOk = tree[APPROVED_FILE]?.let { sha ->
            runCatching {
                val a = JSONObject(gh.blob(sha).toString(Charsets.UTF_8)).optJSONArray("ids") ?: JSONArray()
                (0 until a.length()).map { a.getString(it) }.toSet()
            }.getOrNull()
        } ?: emptySet()
        val approved = prefs.getStringSet(APPROVED, emptySet())!! + chatOk
        // 済んだ id（端末にも GitHub にもない）は approved-deletes.json から外す。空になればファイルごと消す
        if (tree.containsKey(APPROVED_FILE)) {
            val left = chatOk.filter { it in devs || it in remote }
            if (left.toSet() != chatOk || left.isEmpty()) changes += if (left.isEmpty()) GitHub.Change(APPROVED_FILE, delete = true)
            else GitHub.Change(APPROVED_FILE, content = JSONObject().put("ids", JSONArray(left)).toString(2) + "\n")
        }
        val now = toDelete.filter { it in approved }.toMutableList()
        val rest = toDelete.filter { it !in approved }
        if (rest.size >= ContactsPlan.CONFIRM_DELETES) {
            val before = pending().map { it.first }.toSet()
            savePending(rest.map { it to devs[it]!!.data.displayName })
            if (before != rest.toSet()) notifyPending(rest.size)
            r.pending = rest.size
        } else { now += rest; savePending(emptyList()) }
        for (id in now) {
            val d = devs[id]!!
            if (runCatching { device.delete(d.raw.rawId) }.isFailure) { r.skipped++; continue }
            logs += ChangeLog.entry(ChangeLog.Kind.CONTACT, id, d.data.displayName, ChangeLog.DELETED, d.text, d.dev.folder)
            state.remove(id); r.deletedLocal++
        }
        if (now.isNotEmpty()) prefs.edit().putStringSet(APPROVED, approved - now.toSet()).apply()

        // 入れたものを読み直す。端末で形が変わった（電話番号の書き方など）ときは、端末の形で GitHub も直す
        if (touched.isNotEmpty()) {
            val back = runCatching { device.readAll(touched.values) }.getOrDefault(emptyList()).associateBy { it.rawId }
            for ((id, raw) in touched) {
                val rr = back[raw] ?: continue
                val d = make(id, rr)
                devs[id] = d
                val rem = remote[id]!!
                state[id] = ContactsPlan.Known(raw, d.dev.key, rem.sha, rem.folder)
                if (d.dev.sha != rem.sha || d.dev.folder != rem.folder) push(id)
            }
        }
        log.add(logs)
        saveState(state)
        removed.save()
        OwnEdits.done(context, ownDone, own)
        return r to {
            val s = loadState()
            after.forEach { (k, v) -> if (v == null) s.remove(k) else s[k] = v }
            saveState(s)
            prefs.edit().putBoolean(STARTED, true).apply()
        }
    }

    /** 端末の1件と、それをファイルにしたもの */
    private class D(val raw: DeviceContacts.Raw, val data: ContactData, val text: String, val dev: ContactsPlan.Dev)

    private fun make(id: String, raw: DeviceContacts.Raw): D {
        val data = raw.data.copy(id = id)
        val text = data.fileText(label(raw.acc))
        return D(raw, data, text, ContactsPlan.Dev(GitHub.blobSha(text.toByteArray()), keyOf(data), raw.acc.folder, readOnly = data.cardUid != null))
    }

    /**
     * 受け取って入れた変更を戻す（SyncEngine の鍵の中で呼ぶ）。戻した中身は、次の同期で GitHub にも送る
     */
    fun undo(e: ChangeLog.Entry) {
        val id = e.target
        val state = loadState()
        val known = state[id]
        val alive = known?.raw?.takeIf { device.exists(it) }
        if (e.action == ChangeLog.ADDED) {
            // 足したのを戻す：消す（次の同期で GitHub のファイルも消える）
            alive?.let { device.delete(it) }
            return
        }
        val before = ContactData.fromJson(JSONObject(e.before ?: error("戻す中身がありません")), id).copy(cardUid = null)
        val acc = device.accounts()[e.folder] ?: error("アカウント「${e.folder}」が端末にありません")
        val raw = if (alive != null) {
            val now = device.readAll(listOf(alive)).firstOrNull()
            if (now != null && now.acc.folder == e.folder) { device.update(alive, acc, before); alive }
            else { val n = device.insert(acc, before); device.delete(alive); n }
        } else device.insert(acc, before)
        // 「端末で変わった」ことにして、次の同期で GitHub に送る
        state[id] = ContactsPlan.Known(raw, "", known?.sha ?: "", known?.folder ?: e.folder)
        saveState(state)
    }

    /**
     * 連絡先の画面で選んだ人を消す（Contact の ID。アカウントをまたいでまとめて消す）。
     * 消す前の中身を「最近の変更」に残すので、30日は戻せる。消した数を返す
     */
    fun deleteContacts(contactIds: Collection<Long>): Int {
        if (contactIds.isEmpty()) return 0
        val cr = context.contentResolver
        val raws = mutableListOf<Long>()
        cr.query(android.provider.ContactsContract.RawContacts.CONTENT_URI, arrayOf(android.provider.ContactsContract.RawContacts._ID),
            "${android.provider.ContactsContract.RawContacts.CONTACT_ID} IN (${contactIds.joinToString(",")}) AND ${android.provider.ContactsContract.RawContacts.DELETED} = 0",
            null, null)?.use { c -> while (c.moveToNext()) raws += c.getLong(0) }
        val byRaw = loadState().entries.associate { it.value.raw to it.key }
        val logs = runCatching { device.readAll(raws) }.getOrDefault(emptyList()).map { raw ->
            val d = raw.data.copy(id = byRaw[raw.rawId] ?: raw.sourceId?.let { ContactData.safeName(it) } ?: "r${raw.rawId}")
            ChangeLog.entry(ChangeLog.Kind.CONTACT, d.id, d.displayName, ChangeLog.DELETED_HERE, d.fileText(label(raw.acc)), raw.acc.folder)
        }
        log.add(logs)
        prefs.edit().putStringSet(DELETED_HERE_IDS, prefs.getStringSet(DELETED_HERE_IDS, emptySet())!! + logs.map { it.target }).apply()
        var n = 0
        for (id in contactIds) {
            n += cr.delete(android.content.ContentUris.withAppendedId(android.provider.ContactsContract.Contacts.CONTENT_URI, id), null, null).coerceAtMost(1)
        }
        return n
    }

    /** バックアップ用：端末の連絡先を、GitHub と同じ ID でフォルダ（アカウント）ごとに */
    fun snapshot(): List<Pair<DeviceContacts.Acc, ContactData>> {
        val byRaw = loadState().entries.associate { it.value.raw to it.key }
        val settings = SyncSettings(context)
        return device.readAll().filter { settings.accountOn(it.acc.folder, it.acc.isApp) }.map { raw -> raw.acc to raw.data.copy(id = byRaw[raw.rawId] ?: raw.sourceId?.let { ContactData.safeName(it) } ?: "r${raw.rawId}") }
    }

    /** 設定に出すアカウントの一覧（アカウント・人数） */
    fun accountList(): List<Pair<DeviceContacts.Acc, Int>> {
        val counts = device.readAll().groupingBy { it.acc.folder }.eachCount()
        return device.accounts().values.map { it to (counts[it.folder] ?: 0) }
            .filter { it.second > 0 || it.first.type == ContactsSync.GOOGLE }
            .sortedWith(compareBy({ it.first.isApp }, { it.first.folder == DeviceContacts.DEVICE }, { it.first.label }))
    }

    // ---- 消すのを待っているもの ----

    /** 確かめ待ちの (id, 名前) */
    fun pending(): List<Pair<String, String>> = runCatching {
        val a = JSONArray(prefs.getString(PENDING, "[]"))
        (0 until a.length()).map { a.getJSONArray(it).let { p -> p.getString(0) to p.getString(1) } }
    }.getOrDefault(emptyList())

    private fun savePending(list: List<Pair<String, String>>) {
        prefs.edit().putString(PENDING, JSONArray().apply { list.forEach { put(JSONArray().put(it.first).put(it.second)) } }.toString()).apply()
    }

    /** 本人が「消す」を選んだ：次の同期で消す */
    fun approvePending() {
        val ids = pending().map { it.first }.toSet()
        prefs.edit().putStringSet(APPROVED, prefs.getStringSet(APPROVED, emptySet())!! + ids).apply()
        savePending(emptyList())
        NotificationManagerCompat.from(context).cancel(NOTIFY_ID)
    }

    /** 本人が「消さない」を選んだ：端末の連絡先を GitHub に送り直す */
    fun rejectPending() {
        val ids = pending().map { it.first }.toSet()
        val s = loadState()
        ids.forEach { s.remove(it) }
        saveState(s)
        savePending(emptyList())
        NotificationManagerCompat.from(context).cancel(NOTIFY_ID)
    }

    /** GitHub からの直しで端末から消えた中身の印（人の id と名前ごと。30日で忘れる） */
    private class Removed(private val file: File) {
        private val map = mutableMapOf<String, MutableMap<String, Long>>()
        private var dirty = false
        init {
            runCatching {
                val j = JSONObject(file.readText())
                val old = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
                j.keys().forEach { k ->
                    val o = j.getJSONObject(k)
                    val m = mutableMapOf<String, Long>()
                    o.keys().forEach { t -> o.getLong(t).takeIf { it > old }?.let { m[t] = it } }
                    if (m.isNotEmpty()) map[k] = m
                }
            }
        }
        fun isEmpty() = map.isEmpty()
        fun get(key: String): Set<String> = map[key]?.keys.orEmpty()
        fun add(key: String, tokens: Set<String>) {
            if (key.isBlank()) return
            val now = System.currentTimeMillis()
            val m = map.getOrPut(key) { mutableMapOf() }
            tokens.forEach { m[it] = now }
            dirty = true
        }
        fun forget(key: String, tokens: Set<String>) {
            val m = map[key] ?: return
            if (m.keys.removeAll(tokens)) dirty = true
            if (m.isEmpty()) map.remove(key)
        }
        fun save() {
            if (!dirty) return
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(JSONObject().apply { map.forEach { (k, m) -> put(k, JSONObject(m as Map<*, *>)) } }.toString())
            tmp.renameTo(file)
        }
    }

    // ---- 端末側でまとめて変わったもの（GitHub へはまだ送っていない） ----

    data class Held(val id: String, val name: String, val key: String, val raw: Long, val folder: String)

    fun editsPending(): List<Held> = runCatching {
        val a = JSONArray(prefs.getString(EDITS, "[]"))
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Held(o.getString("id"), o.getString("name"), o.getString("key"), o.getLong("raw"), o.getString("folder")) } }
    }.getOrDefault(emptyList())

    private fun saveEdits(list: List<Held>) {
        prefs.edit().putString(EDITS, JSONArray().apply {
            list.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("key", it.key).put("raw", it.raw).put("folder", it.folder)) }
        }.toString()).apply()
    }

    /** 本人が「GitHub に送る」を選んだ：次の同期で端末の中身を送る */
    fun approveEdits() {
        val ids = editsPending().map { it.id }.toSet()
        prefs.edit().putStringSet(EDITS_OK, prefs.getStringSet(EDITS_OK, emptySet())!! + ids).apply()
        saveEdits(emptyList())
        NotificationManagerCompat.from(context).cancel(NOTIFY_EDITS)
    }

    /** 本人が「GitHub の中身に戻す」を選んだ：次の同期で GitHub の中身を端末に入れる（変える前は「最近の変更」に残る） */
    fun restoreEdits() {
        val held = editsPending()
        val s = loadState()
        // 端末の今の中身を「前回のもの」とし、GitHub のほうを「変わった」ことにすると、次の同期で GitHub に合わせる
        held.forEach { h -> s[h.id] = ContactsPlan.Known(h.raw, h.key, "", h.folder) }
        saveState(s)
        saveEdits(emptyList())
        NotificationManagerCompat.from(context).cancel(NOTIFY_EDITS)
    }

    // ---- 端末から一度にたくさん消えたもの（GitHub には残してある） ----

    fun vanishedPending(): List<Pair<String, String>> = runCatching {
        val a = JSONArray(prefs.getString(VANISHED, "[]"))
        (0 until a.length()).map { a.getJSONArray(it).let { p -> p.getString(0) to p.getString(1) } }
    }.getOrDefault(emptyList())

    private fun saveVanished(list: List<Pair<String, String>>) {
        prefs.edit().putString(VANISHED, JSONArray().apply { list.forEach { put(JSONArray().put(it.first).put(it.second)) } }.toString()).apply()
    }

    /** 本人が「GitHub からも消す」を選んだ：次の同期で消す（「最近の変更」から戻せる） */
    fun approveVanished() {
        val ids = vanishedPending().map { it.first }.toSet()
        prefs.edit().putStringSet(VANISHED_OK, prefs.getStringSet(VANISHED_OK, emptySet())!! + ids).apply()
        saveVanished(emptyList())
        NotificationManagerCompat.from(context).cancel(NOTIFY_VANISHED)
    }

    /** 本人が「端末に戻す」を選んだ：覚えている対応を忘れ、次の同期で GitHub の中身から端末に作り直す */
    fun restoreVanished() = restoreIds(vanishedPending().map { it.first }.toSet())

    /** 端末から消えて確かめ待ちのもののうち、only にあるものだけ戻す（端末にまだある連絡先は二重にしないよう触らない） */
    private fun restoreIds(only: Set<String>) {
        val held = vanishedPending()
        val ids = held.map { it.first }.filter { it in only }.toSet()
        if (ids.isEmpty()) return
        val s = loadState()
        ids.forEach { s.remove(it) }
        saveState(s)
        saveVanished(held.filter { it.first !in ids })
        NotificationManagerCompat.from(context).cancel(NOTIFY_VANISHED)
    }

    private fun notifyVanished(n: Int) = notify(NOTIFY_VANISHED, "連絡先が $n 件、端末から消えました",
        "GitHub には残してあります。タップして、端末に戻すか、GitHub からも消すかを選んでください")

    private fun notifyPending(n: Int) = notify(NOTIFY_ID, "連絡先を $n 件消してよいか確かめてください",
        "GitHub で $n 件の連絡先が消されました。タップして、消すか残すかを選んでください")

    private fun notify(id: Int, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 26) context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "連絡先の確認", NotificationManager.IMPORTANCE_HIGH))
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val intent = Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_CHANGES, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(context, 2, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi).setAutoCancel(true).build()
        NotificationManagerCompat.from(context).notify(id, note)
    }

    companion object {
        const val DIR = "contacts/"
        /** AI が本人にチャットで確かめて消した連絡先の id（{"ids": [...]}）。アプリは端末からもそのまま消し、済んだら外す */
        const val APPROVED_FILE = "contacts/approved-deletes.json"
        /** AI が本人にチャットで確かめて「端末に戻す」とした連絡先の id（{"ids": [...]}）。アプリは端末に作り直し、ファイルを消す */
        const val RESTORE_FILE = "contacts/approved-restores.json"
        /** 本人がチャットで確かめて、Google の連絡先のラベル（グループ）をラベルごと消すもの（`{"labels": ["…"]}`） */
        const val GOOGLE_LABEL_FILE = "contacts/approved-google-label-deletes.json"
        private const val FETCH_PER_ROUND = 300
        private const val PUSH_PER_ROUND = 1500
        private const val STARTED = "started"
        private const val PENDING = "pending"
        private const val APPROVED = "approved"
        private const val CHANNEL = "contacts"
        private const val NOTIFY_ID = 3
        private const val NOTIFY_VANISHED = 4
        private const val VANISHED = "vanished"
        private const val EDITS = "edits_held"
        private const val EDITS_OK = "edits_ok"
        private const val NOTIFY_EDITS = 5
        /** 端末側だけで中身が大きく変わった連絡先が、一度にこれ以上なら止めて本人に聞く */
        const val EDIT_CONFIRM = 30
        private const val VANISHED_OK = "vanished_ok"
        private const val DELETED_HERE_IDS = "deleted_here"
        /** アプリの外でこの数以上消えたら、GitHub からは消さずに本人に確かめる（1件でも確かめる） */
        const val VANISH_CONFIRM = 1

        /** バックアップ（ドライブなど）に連絡先も入れるか */
        fun backupEnabled(context: Context) = io.github.barista9409.meishi.Settings(context).backupContacts && ContactsSync.hasPermission(context)

        fun enabled(context: Context) = SyncSettings(context).syncContacts && ContactsSync.hasPermission(context)
    }
}
