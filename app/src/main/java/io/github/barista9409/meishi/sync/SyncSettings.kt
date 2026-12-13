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

    /**
     * そのアカウント（GitHub のフォルダ名）の連絡先を同期するか。本人が切り替えていなければ、
     * Google アカウントと端末はオン、Google Meet などのアプリのアカウントはオフ
     */
    fun accountOn(folder: String, isApp: Boolean): Boolean = when (folder) {
        in p.getStringSet("accounts_off", emptySet())!! -> false
        in p.getStringSet("accounts_on", emptySet())!! -> true
        else -> !isApp
    }

    fun setAccountOn(folder: String, on: Boolean) {
        val off = p.getStringSet("accounts_off", emptySet())!!.toMutableSet()
        val yes = p.getStringSet("accounts_on", emptySet())!!.toMutableSet()
        if (on) { off -= folder; yes += folder } else { off += folder; yes -= folder }
        p.edit { putStringSet("accounts_off", off); putStringSet("accounts_on", yes) }
    }

    /**
     * 中身をそろえるアカウント（GitHub のフォルダ名）。2つ以上選ぶと、同じ連絡先を全部に入れて、いつも同じ内容にする
     * （家の Google アカウントと仕事の Google アカウントなど）
     */
    var mirrorAccounts: Set<String>
        get() = p.getStringSet("mirror_accounts", emptySet())!!.toSet()
        set(v) = p.edit { putStringSet("mirror_accounts", v) }

    val configured: Boolean get() = repo.contains('/') && token.isNotEmpty()
}
