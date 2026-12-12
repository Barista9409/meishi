package io.github.barista9409.meishi.backup

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.barista9409.meishi.Settings
import io.github.barista9409.meishi.data.CardRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** 選んだ保存先（Google ドライブのフォルダなど）へ、名刺一覧（HTML）と画像つきのバックアップ zip を1日1回上書きで保存する */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // 名刺を変えたあとの書き直しは名刺一覧だけ（zip は1日1回）
        if (inputData.getBoolean(LIST_ONLY, false)) { runList(applicationContext); return Result.success() }
        val ok = run(applicationContext)
        return if (ok || runAttemptCount >= 3) Result.success() else Result.retry()
    }

    companion object {
        private const val NAME = "auto-backup"
        private const val NOW = "auto-backup-now"
        private const val LIST_SOON = "list-soon"
        private const val LIST_ONLY = "list_only"

        /** 名刺一覧（HTML）だけ書き直す。結果は設定に残す */
        suspend fun runList(context: Context): Boolean {
            val s = Settings(context)
            val uri = s.listHtmlUri.takeIf { it.isNotEmpty() }?.let(Uri::parse) ?: return false
            val time = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN).format(Date())
            return try {
                val n = ListHtml(context, CardRepository(context)).exportReplacing(uri)
                s.lastAutoBackupResult = "$time に名刺一覧（$n 件）を保存しました"
                true
            } catch (e: Exception) {
                s.lastAutoBackupResult = "$time に名刺一覧を保存できませんでした：${e.message ?: e.javaClass.simpleName}"
                false
            }
        }

        /**
         * 名刺が変わったら、名刺一覧をすぐ書き直す。
         * 続けて変えたとき（同期で何枚も受け取ったときなど）にまとめるため、最後の変更から 20 秒待つ
         */
        fun requestListSoon(context: Context) {
            if (Settings(context).listHtmlUri.isEmpty()) return
            WorkManager.getInstance(context).enqueueUniqueWork(LIST_SOON, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<BackupWorker>()
                    .setInputData(androidx.work.workDataOf(LIST_ONLY to true))
                    .setInitialDelay(20, TimeUnit.SECONDS).build())
        }

        /** すぐに1回保存する。成功したら true。結果は設定に残す */
        suspend fun run(context: Context): Boolean {
            val s = Settings(context)
            val zip = s.autoBackupUri.takeIf { it.isNotEmpty() }?.let(Uri::parse)
            val list = s.listHtmlUri.takeIf { it.isNotEmpty() }?.let(Uri::parse)
            if (zip == null && list == null) return false
            val time = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN).format(Date())
            val repo = CardRepository(context)
            val done = mutableListOf<String>()
            val failed = mutableListOf<String>()
            // 片方が失敗しても、もう片方は保存する
            list?.let {
                try { val n = ListHtml(context, repo).exportReplacing(it); done += "名刺一覧（$n 件）" }
                catch (e: Exception) { failed += "名刺一覧：${e.message ?: e.javaClass.simpleName}" }
            }
            zip?.let {
                try { val n = Backup(context, repo).exportZipReplacing(it); done += "データ（$n 件）" }
                catch (e: Exception) { failed += "データ：${e.message ?: e.javaClass.simpleName}" }
            }
            if (failed.isEmpty()) s.lastAutoBackup = System.currentTimeMillis()
            s.lastAutoBackupResult = buildString {
                append(time).append(" に")
                if (done.isNotEmpty()) append(done.joinToString("・")).append("を保存しました")
                if (failed.isNotEmpty()) { if (done.isNotEmpty()) append("。"); append("保存できませんでした（").append(failed.joinToString("／")).append("）") }
            }
            return failed.isEmpty()
        }

        fun schedule(context: Context) {
            val s = Settings(context)
            val wm = WorkManager.getInstance(context)
            if (!s.autoBackupDaily || (s.autoBackupUri.isEmpty() && s.listHtmlUri.isEmpty())) { wm.cancelUniqueWork(NAME); return }
            val req = PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build())
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        /** 画面を閉じても続くように、WorkManager で今すぐ1回 */
        fun runNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<BackupWorker>().build())
        }
    }
}
