package io.github.barista9409.meishi.contacts

import android.accounts.AccountManager
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.barista9409.meishi.Settings

/** 名刺を入れる Google アカウントを選ぶ画面（端末の標準の画面。アカウントを見る許可は要らない） */
fun chooseGoogleAccountIntent(): Intent = AccountManager.newChooseAccountIntent(
    null, null, arrayOf(ContactsSync.GOOGLE), "名刺を入れる Google アカウントを選んでください", null, null, null,
)

/**
 * 連絡先に入れる前の準備：まだなら Google アカウントを選んでもらい、連絡先の許可をもらう。
 * そろったら then を呼ぶ。返す関数に then を渡して使う
 */
@Composable
fun rememberContactsGate(onError: (String) -> Unit): (then: () -> Unit) -> Unit {
    val ctx = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.all { it }) pending?.invoke()
        else onError("連絡先の許可がないため入れられません。端末の設定の「アプリ → Contacts → 権限」で「連絡先」を許可してください")
        pending = null
    }
    fun next() {
        if (ContactsSync.hasPermission(ctx)) { pending?.invoke(); pending = null }
        else permission.launch(ContactsSync.PERMISSIONS)
    }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val name = r.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
        if (name.isNullOrEmpty()) { pending = null; return@rememberLauncherForActivityResult }
        Settings(ctx).contactsAccount = name
        next()
    }
    return { then ->
        pending = then
        if (Settings(ctx).contactsAccount.isEmpty()) choose.launch(chooseGoogleAccountIntent()) else next()
    }
}
