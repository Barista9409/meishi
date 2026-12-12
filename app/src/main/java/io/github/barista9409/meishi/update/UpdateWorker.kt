package io.github.barista9409.meishi.update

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
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.barista9409.meishi.MainActivity
import io.github.barista9409.meishi.R
import io.github.barista9409.meishi.Settings
import java.util.concurrent.TimeUnit

/** 1日ごとに新しい版を確認し、あれば通知する */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val info = runCatching { Updater(applicationContext).check() }.getOrElse { return Result.retry() }
        if (info != null) notify(applicationContext, info)
        return Result.success()
    }

    companion object {
        private const val NAME = "update-check"
        const val CHANNEL = "update"

        fun schedule(context: Context) {
            val s = Settings(context)
            val wm = WorkManager.getInstance(context)
            if (!s.autoUpdateCheck) { wm.cancelUniqueWork(NAME); return }
            val req = PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder()
                    .setRequiredNetworkType(if (s.updateWifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= 26) {
                context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                    NotificationChannel(CHANNEL, "アップデート", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
        }

        fun notify(context: Context, info: UpdateInfo) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val intent = Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_UPDATE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pi = PendingIntent.getActivity(context, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Contacts の新しい版 ${info.versionName} があります")
                .setContentText(info.notes.lineSequence().firstOrNull().orEmpty().ifEmpty { "タップしてアップデート" })
                .setContentIntent(pi).setAutoCancel(true).build()
            NotificationManagerCompat.from(context).notify(1, n)
        }
    }
}
