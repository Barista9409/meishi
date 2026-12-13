package io.github.barista9409.meishi.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** GitHub との同期。アプリを開いたとき（画面に戻ったときも）・名刺を変えた少しあと・15分ごと */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ok = run(applicationContext)
        return if (ok || runAttemptCount >= 3) Result.success() else Result.retry()
    }

    companion object {
        private const val PERIODIC = "sync-periodic"
        private const val SOON = "sync-soon"
        private const val MORE = "sync-more"

        /** 同期の途中で名刺が変わったら、終わる前にもう1回まわす */
        @Volatile private var dirty = false

        /** 同期している最中の進み具合（設定の画面に出す）。していないときは null */
        @Volatile var status: String? = null
            private set

        suspend fun run(context: Context): Boolean {
            // 空になったラベルを、人が消えないよう確かめてから片付ける
            // ラベルをメモのハッシュタグへ写す（一度だけ。連絡先の同期より先に）
            runCatching { io.github.barista9409.meishi.contacts.Labels(context).migrate() }
            val s = SyncSettings(context)
            if (!s.configured) return true
            val gh = GitHub(s.repo, s.token, java.io.File(context.cacheDir, "github-blobs"))
            val engine = SyncEngine(context)
            val start = System.currentTimeMillis()
            val total = SyncEngine.Round()
            val contacts = io.github.barista9409.meishi.contacts.ContactsRepoSync.Result()
            val time = { SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN).format(Date()) }
            status = "同期しています…"
            return try {
                var rounds = 0
                var conflicts = 0
                while (true) {
                    dirty = false
                    val r = try { engine.syncOnce(gh) { status = "同期しています…（$it）" } } catch (e: GitHub.HttpError) {
                        // ほかから先に書き込まれていたら読み直してやり直す
                        if (e.code == 422 && conflicts < 5) { conflicts++; continue } else throw e
                    }
                    total.pulled += r.pulled; total.pushed += r.pushed; total.deletedLocal += r.deletedLocal; total.deletedRemote += r.deletedRemote
                    total.more = r.more
                    r.contacts?.let { c ->
                        val t = contacts
                        t.pushed += c.pushed; t.pulled += c.pulled; t.created += c.created; t.moved += c.moved
                        t.deletedLocal += c.deletedLocal; t.deletedRemote += c.deletedRemote; t.pending = c.pending; t.skipped += c.skipped
                    }
                    rounds++
                    if (!(r.more || dirty) || System.currentTimeMillis() - start > 7 * 60_000 || rounds >= 50) break
                }
                s.lastSync = System.currentTimeMillis()
                s.lastResult = buildString {
                    append("${time()} に同期しました")
                    val parts = listOfNotNull(
                        total.pulled.takeIf { it > 0 }?.let { "受け取り $it" }, total.pushed.takeIf { it > 0 }?.let { "送信 $it" },
                        total.deletedLocal.takeIf { it > 0 }?.let { "端末で削除 $it" }, total.deletedRemote.takeIf { it > 0 }?.let { "GitHub で削除 $it" },
                    )
                    if (parts.isNotEmpty()) append("（${parts.joinToString("・")}）")
                    val c = contacts
                    val cp = listOfNotNull(
                        c.pulled.takeIf { it > 0 }?.let { "直した $it" }, c.created.takeIf { it > 0 }?.let { "足した $it" },
                        c.moved.takeIf { it > 0 }?.let { "移した $it" }, c.deletedLocal.takeIf { it > 0 }?.let { "消した $it" },
                    )
                    if (cp.isNotEmpty()) append("。GitHub から連絡先を${cp.joinToString("・")}（「最近の変更」から戻せます）")
                    if (c.pushed > 0) append("。連絡先を ${c.pushed} 件送りました")
                    if (s.syncContacts && !io.github.barista9409.meishi.contacts.ContactsSync.hasPermission(context))
                        append("。連絡先は許可がないため同期していません（連絡先タブか、この画面の「連絡先の許可をもらう」から許可してください）")
                    if (c.pending > 0) append("。GitHub で消された連絡先 ${c.pending} 件は、消してよいか確かめ待ちです（連絡先のいちばん上で選べます）")
                    if (c.skipped > 0) append("。入れられなかった連絡先 ${c.skipped} 件（知らないフォルダなど）")
                    if (total.more) append("。続きはこのあと自動で行います")
                }
                if (total.more) WorkManager.getInstance(context).enqueueUniqueWork(MORE, ExistingWorkPolicy.KEEP,
                    OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(network).setInitialDelay(10, TimeUnit.SECONDS).build())
                true
            } catch (e: Exception) {
                s.lastResult = "${time()} に同期できませんでした：${e.message ?: e.javaClass.simpleName}"
                false
            } finally {
                status = null
            }
        }

        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            if (!SyncSettings(context).configured) { wm.cancelUniqueWork(PERIODIC); return }
            wm.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(network).build())
        }

        fun runNow(context: Context) {
            if (!SyncSettings(context).configured) return
            dirty = true
            WorkManager.getInstance(context).enqueueUniqueWork(SOON, ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(network).build())
        }

        /**
         * 今すぐ同期して、終わるまで待つ（引き下げて更新するとき）。終わったら結果の文、時間切れなら null
         */
        suspend fun runAndWait(context: Context, timeoutMs: Long = 90_000): String? {
            val wm = WorkManager.getInstance(context)
            fun busy() = runCatching { wm.getWorkInfosForUniqueWork(SOON).get() }.getOrDefault(emptyList())
                .any { !it.state.isFinished }
            // 送る途中のものがあれば、それが終わるのを待ってから新しく始める
            val start = System.currentTimeMillis()
            while (busy() && System.currentTimeMillis() - start < timeoutMs) kotlinx.coroutines.delay(400)
            runNow(context)
            kotlinx.coroutines.delay(300)
            while (busy()) {
                if (System.currentTimeMillis() - start > timeoutMs) return null
                kotlinx.coroutines.delay(400)
            }
            return SyncSettings(context).lastResult.ifBlank { "同期しました" }
        }

        /** 名刺を変えたら、少し待ってから送る（続けて変えたときにまとめるため。待つのは数秒） */
        fun requestSoon(context: Context) {
            if (!SyncSettings(context).configured) return
            dirty = true
            WorkManager.getInstance(context).enqueueUniqueWork(SOON, ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(network).setInitialDelay(5, TimeUnit.SECONDS).build())
        }
    }
}
