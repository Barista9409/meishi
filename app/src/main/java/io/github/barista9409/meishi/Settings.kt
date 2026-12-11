package io.github.barista9409.meishi

import android.content.Context
import androidx.core.content.edit

/** アプリの設定（端末内だけ） */
class Settings(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var autoUpdateCheck: Boolean
        get() = p.getBoolean("auto_update", true)
        set(v) = p.edit { putBoolean("auto_update", v) }
    var updateWifiOnly: Boolean
        get() = p.getBoolean("update_wifi_only", false)
        set(v) = p.edit { putBoolean("update_wifi_only", v) }
    var lastUpdateCheck: Long
        get() = p.getLong("last_update_check", 0)
        set(v) = p.edit { putLong("last_update_check", v) }
    /** 見つかった新しい版（update.json の中身）。なければ空 */
    var availableUpdateJson: String
        get() = p.getString("available_update", "").orEmpty()
        set(v) = p.edit { putString("available_update", v) }

    var appLock: Boolean
        get() = p.getBoolean("app_lock", false)
        set(v) = p.edit { putBoolean("app_lock", v) }
    var blockScreenshots: Boolean
        get() = p.getBoolean("block_screenshots", false)
        set(v) = p.edit { putBoolean("block_screenshots", v) }

    var sortOrder: String
        get() = p.getString("sort", "met_desc").orEmpty()
        set(v) = p.edit { putString("sort", v) }
}
