package io.github.barista9409.meishi.contacts

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.barista9409.meishi.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** 名刺が変わったら、少しあとに Google の連絡先を合わせる（設定してあるときだけ） */
class ContactsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        run(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "contacts"

        /** すぐに合わせる。結果は設定に残す */
        suspend fun run(context: Context): ContactsSync.Result? {
            val s = Settings(context)
            val time = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN).format(Date())
            return try {
                ContactsSync(context).run()?.also { r ->
                    val parts = listOfNotNull(
                        r.added.takeIf { it > 0 }?.let { "$it 人を入れました" },
                        r.updated.takeIf { it > 0 }?.let { "$it 人を直しました" },
                        r.removed.takeIf { it > 0 }?.let { "$it 人をはずしました" },
                        r.turnedOff.takeIf { it > 0 }?.let { "連絡先アプリで消された $it 人をオフにしました" },
                    )
                    if (parts.isNotEmpty()) s.lastContactsResult = "$time に" + parts.joinToString("・")
                }
            } catch (e: Exception) {
                s.lastContactsResult = "$time に連絡先を合わせられませんでした：${e.message ?: e.javaClass.simpleName}"
                null
            }
        }

        /** 続けて変えたときにまとめるため、数秒待ってから */
        fun requestSoon(context: Context) {
            if (Settings(context).contactsAccount.isEmpty()) return
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<ContactsWorker>().setInitialDelay(3, TimeUnit.SECONDS).build())
        }
    }
}
