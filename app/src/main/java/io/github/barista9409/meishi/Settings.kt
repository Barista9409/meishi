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

    /** 名刺を入れる Google アカウント（メールアドレスの形の名前）。空なら未設定 */
    var contactsAccount: String
        get() = p.getString("contacts_account", "").orEmpty()
        set(v) = p.edit { putString("contacts_account", v) }
    var lastContactsResult: String
        get() = p.getString("last_contacts_result", "").orEmpty()
        set(v) = p.edit { putString("last_contacts_result", v) }

    var appLock: Boolean
        get() = p.getBoolean("app_lock", false)
        set(v) = p.edit { putBoolean("app_lock", v) }
    var blockScreenshots: Boolean
        get() = p.getBoolean("block_screenshots", false)
        set(v) = p.edit { putBoolean("block_screenshots", v) }
    /** 画面の明るさ（ThemeMode の名前。最初は端末の設定に合わせる） */
    var themeMode: String
        get() = p.getString("theme_mode", "").orEmpty()
        set(v) = p.edit { putString("theme_mode", v) }

    var sortOrder: String
        get() = p.getString("sort", "met_desc").orEmpty()
        set(v) = p.edit { putString("sort", v) }

    /** 自動バックアップの保存先（選んだファイルの URI。Google ドライブのフォルダなど） */
    var autoBackupUri: String
        get() = p.getString("auto_backup_uri", "").orEmpty()
        set(v) = p.edit { putString("auto_backup_uri", v) }
    /** 名刺一覧（HTML）の保存先（選んだファイルの URI）。自動バックアップと一緒に上書きする */
    var listHtmlUri: String
        get() = p.getString("list_html_uri", "").orEmpty()
        set(v) = p.edit { putString("list_html_uri", v) }
    /** バックアップ（zip と名刺一覧）に、端末の全アカウントの連絡先も入れる */
    var backupContacts: Boolean
        get() = p.getBoolean("backup_contacts", true)
        set(v) = p.edit { putBoolean("backup_contacts", v) }
    var autoBackupDaily: Boolean
        get() = p.getBoolean("auto_backup_daily", true)
        set(v) = p.edit { putBoolean("auto_backup_daily", v) }
    var lastAutoBackup: Long
        get() = p.getLong("last_auto_backup", 0)
        set(v) = p.edit { putLong("last_auto_backup", v) }
    var lastAutoBackupResult: String
        get() = p.getString("last_auto_backup_result", "").orEmpty()
        set(v) = p.edit { putString("last_auto_backup_result", v) }
}
