package io.github.barista9409.meishi

import android.app.Application
import io.github.barista9409.meishi.update.UpdateWorker

class MeishiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        UpdateWorker.createChannel(this)
        UpdateWorker.schedule(this)
        io.github.barista9409.meishi.backup.BackupWorker.schedule(this)
        io.github.barista9409.meishi.sync.SyncWorker.schedule(this)
        io.github.barista9409.meishi.sync.SyncWorker.runNow(this)
    }
}
