package io.github.barista9409.meishi.sync

import android.content.Context
import androidx.core.content.edit

/**
 * GitHub 同期の設定。鍵が入るので、Android の標準バックアップに入れない別のファイル（sync.xml）に置く
 */
class SyncSettings(context: Context) {
    private val p = context.getSharedPreferences("sync", Context.MODE_PRIVATE)

    /** 「持ち主/リポジトリ名」 */
    var repo: String
        get() = p.getString("repo", "").orEmpty()
        set(v) = p.edit { putString("repo", v.trim()) }
    var token: String
        get() = p.getString("token", "").orEmpty()
        set(v) = p.edit { putString("token", v.trim()) }
    var lastSync: Long
        get() = p.getLong("last_sync", 0)
        set(v) = p.edit { putLong("last_sync", v) }
    var lastResult: String
        get() = p.getString("last_result", "").orEmpty()
        set(v) = p.edit { putString("last_result", v) }

    /** 端末の全アカウントの連絡先も同期する（連絡先の許可があるときだけ） */
    var syncContacts: Boolean
        get() = p.getBoolean("sync_contacts", true)
        set(v) = p.edit { putBoolean("sync_contacts", v) }

    val configured: Boolean get() = repo.contains('/') && token.isNotEmpty()
}
