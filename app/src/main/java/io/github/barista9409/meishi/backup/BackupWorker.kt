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

/** 選んだ保存先（Google ドライブのフォルダなど）へ、画像つきのバックアップ zip を1日1回上書きで保存する */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ok = run(applicationContext)
        return if (ok || runAttemptCount >= 3) Result.success() else Result.retry()
    }

    companion object {
        private const val NAME = "auto-backup"
        private const val NOW = "auto-backup-now"

        /** すぐに1回保存する。成功したら true。結果は設定に残す */
        suspend fun run(context: Context): Boolean {
            val s = Settings(context)
            val uri = s.autoBackupUri.takeIf { it.isNotEmpty() }?.let(Uri::parse) ?: return false
            val time = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN).format(Date())
            return try {
                val n = Backup(context, CardRepository(context)).exportZipReplacing(uri)
                s.lastAutoBackup = System.currentTimeMillis()
                s.lastAutoBackupResult = "$time に $n 件を保存しました"
                true
            } catch (e: Exception) {
                s.lastAutoBackupResult = "$time に保存できませんでした：${e.message ?: e.javaClass.simpleName}"
                false
            }
        }

        fun schedule(context: Context) {
            val s = Settings(context)
            val wm = WorkManager.getInstance(context)
            if (!s.autoBackupDaily || s.autoBackupUri.isEmpty()) { wm.cancelUniqueWork(NAME); return }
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
