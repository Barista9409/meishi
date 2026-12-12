package io.github.barista9409.meishi.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoveToInbox
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.barista9409.meishi.backup.Backup
import io.github.barista9409.meishi.update.UpdateInfo
import io.github.barista9409.meishi.update.UpdateWorker
import io.github.barista9409.meishi.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit, onImport: () -> Unit, onWantedly: () -> Unit, onWantedlyDelete: () -> Unit, onGuide: (ai: Boolean) -> Unit, onSecurityChanged: () -> Unit, onUpdateFound: (UpdateInfo?) -> Unit, onChanges: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = vm.settings
    val updater = remember { Updater(ctx) }
    val backup = remember { Backup(ctx, vm.repo) }
    var dialog by remember { mutableStateOf<String?>(null) }
    val sync = remember { io.github.barista9409.meishi.sync.SyncSettings(ctx) }
    var syncRepo by remember { mutableStateOf(sync.repo) }
    var syncResult by remember { mutableStateOf(sync.lastResult) }
    var syncEdit by remember { mutableStateOf(false) }
    var syncContacts by remember { mutableStateOf(sync.syncContacts) }
    var backupContacts by remember { mutableStateOf(settings.backupContacts) }
    // 押してから同期が始まるまでの間（始まったら SyncWorker.status に進み具合が入る）
    var syncing by remember { mutableStateOf(false) }
    var syncStatus by remember { mutableStateOf(io.github.barista9409.meishi.sync.SyncWorker.status) }
    // 同期の進み具合と結果は裏で書き換わるので、ときどき読み直す
    LaunchedEffect(Unit) {
        var waited = 0
        while (true) {
            kotlinx.coroutines.delay(700)
            syncStatus = io.github.barista9409.meishi.sync.SyncWorker.status
            val now = sync.lastResult
            if (now != syncResult) { syncResult = now; syncing = false }
            // 始まらないまま（通信できないなど）なら、表示を戻す
            if (syncing && syncStatus == null) { waited += 700; if (waited > 15_000) { syncing = false; waited = 0 } } else waited = 0
            if (syncStatus != null) syncing = false
        }
    }
    var busy by remember { mutableStateOf<String?>(null) }

    // アップデート
    var pending by remember { mutableStateOf(updater.pending()) }
    var updateStatus by remember { mutableStateOf("") }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var autoCheck by remember { mutableStateOf(settings.autoUpdateCheck) }
    var wifiOnly by remember { mutableStateOf(settings.updateWifiOnly) }
    var appLock by remember { mutableStateOf(settings.appLock) }
    var noScreenshot by remember { mutableStateOf(settings.blockScreenshots) }

    fun checkUpdate() {
        updateStatus = "確認中…"
        scope.launch {
            updateStatus = try {
                val info = updater.check()
                pending = info; onUpdateFound(info)
                if (info == null) "最新の版です" else "新しい版 ${info.versionName} があります"
            } catch (e: Exception) { "確認できませんでした：${e.message}" }
        }
    }

    fun install(info: UpdateInfo) {
        if (!updater.canInstall()) { dialog = "install_permission"; return }
        downloading = true; progress = 0f
        scope.launch {
            try {
                updater.downloadAndInstall(info) { progress = it }
                updateStatus = "インストールしています…"
            } catch (e: Exception) {
                updateStatus = "アップデートできませんでした：${e.message}"
            } finally { downloading = false }
        }
    }

    val exportZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        busy = "書き出し中…"
        scope.launch {
            dialog = try { "バックアップを保存しました（${withContext(Dispatchers.IO) { backup.exportZip(uri) }} 件）" } catch (e: Exception) { "保存できませんでした：${e.message}" }
            busy = null
        }
    }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        busy = "書き出し中…"
        scope.launch {
            dialog = try { "CSV を保存しました（${withContext(Dispatchers.IO) { backup.exportCsv(uri) }} 件）" } catch (e: Exception) { "保存できませんでした：${e.message}" }
            busy = null
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        busy = "復元中…"
        scope.launch {
            dialog = try {
                val r = withContext(Dispatchers.IO) { backup.restoreZip(uri) }
                "復元しました：${r.added} 件を追加（すでにある ${r.skipped} 件はとばしました）"
            } catch (e: Exception) { "復元できませんでした：${e.message}" }
            busy = null
        }
    }

    // 自動バックアップ（保存先を選ぶ。Google ドライブのフォルダなど）
    var backupUri by remember { mutableStateOf(settings.autoBackupUri) }
    var backupDaily by remember { mutableStateOf(settings.autoBackupDaily) }
    var backupResult by remember { mutableStateOf(settings.lastAutoBackupResult) }
    fun backupNow() {
        busy = "バックアップ中…"
        scope.launch {
            withContext(Dispatchers.IO) { io.github.barista9409.meishi.backup.BackupWorker.run(ctx) }
            backupResult = settings.lastAutoBackupResult
            busy = null
        }
    }
    var listUri by remember { mutableStateOf(settings.listHtmlUri) }
    /** 選んだファイルに、あとから書き込む許可をもらって残す。前の保存先の許可は手放す */
    fun keepTarget(uri: android.net.Uri, old: String): Boolean {
        val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        old.takeIf { it.isNotEmpty() && it != uri.toString() }?.let { o ->
            runCatching { ctx.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(o), flags) }
        }
        val kept = runCatching { ctx.contentResolver.takePersistableUriPermission(uri, flags) }.isSuccess
        if (!kept) dialog = "この保存先は、あとから書き込む許可をもらえませんでした。別の場所を選んでください"
        return kept
    }
    val pickBackupTarget = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        if (!keepTarget(uri, settings.autoBackupUri)) return@rememberLauncherForActivityResult
        settings.autoBackupUri = uri.toString(); backupUri = uri.toString()
        io.github.barista9409.meishi.backup.BackupWorker.schedule(ctx)
        backupNow()
    }
    val pickListTarget = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        if (!keepTarget(uri, settings.listHtmlUri)) return@rememberLauncherForActivityResult
        settings.listHtmlUri = uri.toString(); listUri = uri.toString()
        io.github.barista9409.meishi.backup.BackupWorker.schedule(ctx)
        backupNow()
    }
    fun placeOf(u: String, fallback: String): String? = u.takeIf { it.isNotEmpty() }?.let {
        val uri = android.net.Uri.parse(it)
        val name = runCatching { ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull()
        val app = when {
            uri.authority?.contains("google.android.apps.docs") == true -> "Google ドライブ"
            uri.authority?.contains("externalstorage") == true -> "端末"
            else -> uri.authority.orEmpty()
        }
        "$app：${name ?: fallback}"
    }
    val backupPlace = remember(backupUri) { placeOf(backupUri, "meishi-backup.zip") }
    val listPlace = remember(listUri) { placeOf(listUri, "名刺一覧.html") }

    LaunchedEffect(Unit) { if (pending != null) updateStatus = "新しい版 ${pending!!.versionName} があります" }
    val today = SimpleDateFormat("yyyyMMdd", Locale.JAPAN).format(Date())

    // Google の連絡先
    var contactsAccount by remember { mutableStateOf(settings.contactsAccount) }
    var contactsResult by remember { mutableStateOf(settings.lastContactsResult) }
    var contactsCount by remember { mutableStateOf(0) }
    var contactsAllowed by remember { mutableStateOf(io.github.barista9409.meishi.contacts.ContactsSync.hasPermission(ctx)) }
    var confirmUnlinkAll by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            contactsCount = withContext(Dispatchers.IO) { io.github.barista9409.meishi.data.CardRepository(ctx).getAll().count { it.inContacts } }
            contactsResult = settings.lastContactsResult
            contactsAllowed = io.github.barista9409.meishi.contacts.ContactsSync.hasPermission(ctx)
            kotlinx.coroutines.delay(2000)
        }
    }
    fun contactsNow() {
        busy = "連絡先を合わせています…"
        scope.launch {
            withContext(Dispatchers.IO) { io.github.barista9409.meishi.contacts.ContactsWorker.run(ctx) }
            contactsResult = settings.lastContactsResult
            busy = null
        }
    }
    val contactsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        contactsAllowed = res.values.all { it }
        if (contactsAllowed) { contactsNow(); io.github.barista9409.meishi.sync.SyncWorker.runNow(ctx) }
        else dialog = "連絡先の許可がないため入れられません。端末の設定の「アプリ → 名刺と連絡先 → 権限」で「連絡先」を許可してください"
    }
    val chooseAccount = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val name = r.data?.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME)
        if (name.isNullOrEmpty() || name == settings.contactsAccount) return@rememberLauncherForActivityResult
        val old = settings.contactsAccount
        busy = "アカウントを切り替えています…"
        scope.launch {
            // 前のアカウントから、このアプリが入れた連絡先をはずしてから、新しいアカウントに入れる
            val n = withContext(Dispatchers.IO) { io.github.barista9409.meishi.contacts.ContactsSync(ctx).removeAll(old) }
            settings.contactsAccount = name; contactsAccount = name
            busy = null
            if (old.isNotEmpty() && n > 0) dialog = "$old から $n 人をはずしました。$name に入れ直します"
            if (io.github.barista9409.meishi.contacts.ContactsSync.hasPermission(ctx)) contactsNow()
            else contactsPermission.launch(io.github.barista9409.meishi.contacts.ContactsSync.PERMISSIONS)
        }
    }

    // 設定は種類ごとのページに分ける。null は一覧（トップ）
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = page != null) { page = null }
    val pageTitle = when (page) {
        "sync" -> "GitHub で同期・AI"
        "backup" -> "バックアップ・書き出し"
        "contacts" -> "Google の連絡先"
        "import" -> "取り込み・Wantedly People"
        "security" -> "セキュリティ"
        "update" -> "アップデート"
        "about" -> "このアプリについて"
        else -> "設定"
    }
    val onOff = { b: Boolean -> if (b) "オン" else "オフ" }
    val canLock = remember {
        BiometricManager.from(ctx).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text(pageTitle) }, navigationIcon = {
            IconButton(onClick = { if (page != null) page = null else onBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "戻る") }
        })
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
            busy?.let { Column(Modifier.padding(16.dp)) { Text(it); LinearProgressIndicator(Modifier.fillMaxWidth()) } }

            when (page) {
            null -> {
                pending?.let { info ->
                    NavRow(Icons.Default.NewReleases, "新しい版 ${info.versionName} があります", "押すとアップデートの画面を開きます", highlight = true) { page = "update" }
                    HorizontalDivider()
                }
                NavRow(
                    Icons.Default.Sync, "GitHub で同期・AI",
                    if (syncRepo.isEmpty()) "未設定。設定すると Claude・ChatGPT に名刺の登録や整理を頼めます"
                    else listOfNotNull("同期先 $syncRepo", syncStatus ?: syncResult.ifEmpty { null }).joinToString("\n"),
                ) { page = "sync" }
                NavRow(
                    Icons.Default.CloudUpload, "バックアップ・書き出し",
                    if (backupPlace == null && listPlace == null) "毎日の保存先が未設定。Google ドライブに名刺一覧とデータを保存できます"
                    else backupResult.ifEmpty { "Google ドライブなどへ毎日保存" },
                ) { page = "backup" }
                NavRow(
                    Icons.Default.Contacts, "Google の連絡先",
                    if (contactsAccount.isEmpty()) "名刺ごとにオンにすると、Google の連絡先に入れられます（最初は全部オフ）"
                    else "$contactsAccount に $contactsCount 人",
                ) { page = "contacts" }
                NavRow(Icons.Default.MoveToInbox, "取り込み・Wantedly People", "Wantedly People・CSV・vCard から取り込む、Wantedly のデータを削除する") { page = "import" }
                NavRow(Icons.Default.Lock, "セキュリティ", "開くときのロック：${onOff(appLock)}　スクリーンショットの禁止：${onOff(noScreenshot)}") { page = "security" }
                NavRow(Icons.Default.SystemUpdate, "アップデート", "今の版 ${updater.currentVersionName}　毎日の確認：${onOff(autoCheck)}") { page = "update" }
                NavRow(Icons.Default.Info, "このアプリについて", "人に教える・AI と使う手引き・使っているライブラリ") { page = "about" }
            }

            "sync" -> {
                Note("名刺のデータと画像を、あなたの GitHub の非公開リポジトリと同期します。同期しておくと、Claude や ChatGPT に名刺の写真から登録してもらったり、データを整理してもらったりできます")
                Section("同期")
                ClickRow(
                    if (syncRepo.isEmpty()) "同期の設定" else "同期先 → $syncRepo",
                    if (syncRepo.isEmpty()) "リポジトリと鍵を入れます"
                    else "名刺を変えると数秒あとに送ります。アプリを開いたときと15分ごとに受け取ります",
                ) { syncEdit = true }
                if (syncRepo.isNotEmpty()) {
                    ClickRow(syncStatus ?: if (syncing) "同期を始めています…" else "今すぐ同期", syncResult.ifEmpty { null }) {
                        syncing = true; io.github.barista9409.meishi.sync.SyncWorker.runNow(ctx)
                    }
                }
                Section("連絡先")
                SwitchRow(
                    "全アカウントの連絡先も同期する",
                    "端末の連絡先（Google アカウントごと・端末）を contacts/ に置きます。AI が直した・足した・消した連絡先は端末にも入ります（通話の記録と SMS は送りません）",
                    syncContacts,
                ) { syncContacts = it; sync.syncContacts = it; if (it) io.github.barista9409.meishi.sync.SyncWorker.runNow(ctx) }
                if (syncContacts && !contactsAllowed) {
                    ClickRow("連絡先の許可をもらう", "許可がないと連絡先は同期しません") { contactsPermission.launch(io.github.barista9409.meishi.contacts.ContactsSync.PERMISSIONS) }
                }
                if (syncContacts && contactsAllowed) {
                    // アカウントごとのオン・オフ（Google Meet などのアプリが作る連絡先は最初オフ）
                    var accountRows by remember { mutableStateOf<List<Pair<io.github.barista9409.meishi.contacts.DeviceContacts.Acc, Int>>>(emptyList()) }
                    var accountVersion by remember { mutableStateOf(0) }
                    LaunchedEffect(accountVersion) {
                        accountRows = withContext(Dispatchers.IO) { runCatching { io.github.barista9409.meishi.contacts.ContactsRepoSync(ctx).accountList() }.getOrDefault(emptyList()) }
                    }
                    if (accountRows.isNotEmpty()) Note("同期するアカウント。オフにすると、そのアカウントの連絡先を GitHub から消します（端末の連絡先は消えません）")
                    accountRows.forEach { (acc, n) ->
                        val on = sync.accountOn(acc.folder, acc.isApp)
                        SwitchRow(
                            "${acc.label}（$n 人）",
                            when {
                                acc.isApp -> "アプリが自動で作る連絡先（GitHub のフォルダ：${acc.folder}）"
                                acc.folder == io.github.barista9409.meishi.contacts.DeviceContacts.DEVICE -> "この端末だけの連絡先（フォルダ：${acc.folder}）"
                                else -> "Google アカウント（フォルダ：${acc.folder}）"
                            },
                            on,
                        ) { sync.setAccountOn(acc.folder, it); accountVersion++; io.github.barista9409.meishi.sync.SyncWorker.runNow(ctx) }
                    }
                }
                ClickRow("最近の変更", "GitHub（AI など）から受け取って入れた名刺と連絡先の変更。30日のあいだは元に戻せます", onChanges)
                Section("AI")
                ClickRow("AI と使う（Claude・ChatGPT）", "名刺の写真から登録・読み取りの直し・整理を AI に頼む手引き") { onGuide(true) }
            }

            "backup" -> {
                Section("Google ドライブなどへ毎日保存")
                Note(
                    "Google ドライブに「名刺」フォルダを作り、その中に「データ」フォルダを作っておくと分かりやすいです。" +
                        "名刺一覧は「名刺」フォルダに、データは「データ」フォルダに保存してください。保存の画面では左上のメニューから「ドライブ」を選びます（フォルダは保存の画面のメニューからも作れます）",
                )
                ClickRow(
                    if (listPlace == null) "名刺一覧の保存先を選ぶ" else "名刺一覧の保存先を変える",
                    listPlace?.let { "今の保存先 → $it" }
                        ?: "検索・所属先ごとの一覧・名刺画像の拡大ができる1つの HTML（名刺一覧.html）。パソコンでも見られます",
                ) { pickListTarget.launch("名刺一覧.html") }
                ClickRow(
                    if (backupPlace == null) "データの保存先を選ぶ" else "データの保存先を変える",
                    backupPlace?.let { "今の保存先 → $it" }
                        ?: "復元に使う、名刺のデータと画像をまとめたファイル（meishi-backup.zip）",
                ) { pickBackupTarget.launch("meishi-backup.zip") }
                if (backupPlace != null || listPlace != null) {
                    SwitchRow("毎日自動で保存する", "1日1回、同じファイルに上書きします。電池が少ないときは待ちます。名刺一覧は、名刺を変えるとすぐ書き直します", backupDaily) {
                        backupDaily = it; settings.autoBackupDaily = it; io.github.barista9409.meishi.backup.BackupWorker.schedule(ctx)
                    }
                    SwitchRow("全アカウントの連絡先も入れる", "名刺一覧に「連絡先」タブを足し、データ（zip）にアカウントごとの vCard を入れます（連絡先の許可があるときだけ。写真は入れません）", backupContacts) {
                        backupContacts = it; settings.backupContacts = it
                        if (it && !contactsAllowed) contactsPermission.launch(io.github.barista9409.meishi.contacts.ContactsSync.PERMISSIONS)
                    }
                    ClickRow("今すぐ保存", backupResult.ifEmpty { null }) { backupNow() }
                }
                if (listPlace != null) {
                    Note(
                        "パソコンで見るとき：ドライブの画面では HTML をそのまま開けないので、名刺一覧.html をダウンロードしてブラウザで開きます（パソコン版ドライブを入れていれば、そのフォルダからダブルクリックで開けます）。" +
                            "名刺の情報と画像（入れる設定なら連絡先も）がすべて入っているので、人に共有しないでください",
                    )
                }

                Section("手動で保存・戻す（機種変更など）")
                ClickRow("バックアップを保存", "画像つき zip。機種変更のときはこれを新しい端末で復元します") { exportZip.launch("meishi-backup-$today.zip") }
                ClickRow("バックアップから復元", "このアプリで保存したバックアップ（zip）。足りない名刺と画像を戻します") { restore.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }
                ClickRow("CSV で書き出す", "画像は含みません（Excel で開けます）") { exportCsv.launch("meishi-$today.csv") }

                Section("Android の標準バックアップ")
                ClickRow(
                    "端末のバックアップの設定を開く",
                    "名刺の文字の情報と設定を、Google アカウントへ自動で控えます（画像は大きすぎるため入りません。画像は上の保存で控えます）。" +
                        "機種変更でデータを移すときは画像も移ります。端末の設定の「Google → バックアップ」でオンにしてください",
                ) {
                    val tries = listOf(android.content.Intent("android.settings.BACKUP_AND_RESET_SETTINGS"), android.content.Intent(android.provider.Settings.ACTION_PRIVACY_SETTINGS), android.content.Intent(android.provider.Settings.ACTION_SETTINGS))
                    tries.firstOrNull { runCatching { ctx.startActivity(it) }.isSuccess }
                }
            }

            "contacts" -> {
                Note(
                    "名刺の詳細の「Google の連絡先に入れる」をオンにした人だけ、選んだ Google アカウントの連絡先に入れます（最初は全部オフ）。" +
                        "入れるのは名前・所属先・部署・役職・電話・メール・住所・URL だけで、メモ・タグ・画像は入れません。" +
                        "名刺を直すと連絡先も直り、オフにするか名刺を消すと連絡先から消えます。連絡先アプリで直しても名刺には戻らないので、直すときはこのアプリで直してください",
                )
                ClickRow(
                    if (contactsAccount.isEmpty()) "入れる Google アカウントを選ぶ" else "入れる Google アカウント → $contactsAccount",
                    if (contactsAccount.isEmpty()) "最初に名刺をオンにしたときにも聞きます" else "変えると、前のアカウントから はずして入れ直します",
                ) { chooseAccount.launch(io.github.barista9409.meishi.contacts.chooseGoogleAccountIntent()) }
                if (contactsAccount.isNotEmpty()) {
                    if (!contactsAllowed) {
                        ClickRow("連絡先の許可をもらう", "許可がないと連絡先に入れられません") { contactsPermission.launch(io.github.barista9409.meishi.contacts.ContactsSync.PERMISSIONS) }
                    }
                    ClickRow("連絡先に入れている人：$contactsCount 人", "名刺の一覧の「連絡先」で絞り込めます", ) {}
                    ClickRow("今すぐ連絡先を合わせる", contactsResult.ifEmpty { "名刺を変えると数秒あとに自動で合わせます" }) { contactsNow() }
                    ClickRow("名刺ごとの入れる先", "名刺の詳細で、名刺ごとに別のアカウントを選べます（選ばなければこのアカウント）") {}
                    if (contactsCount > 0) ClickRow("すべての名刺をオフにする", "このアプリが入れた連絡先を全部はずします（名刺は消えません）") { confirmUnlinkAll = true }
                }
            }

            "import" -> {
                Section("Wantedly People")
                ClickRow("Wantedly People から取り込む", "アプリの中で Wantedly にログインし、全員の情報と名刺の画像を取り込みます（何度でも。足りない人だけ足します）", onWantedly)
                ClickRow("Wantedly People のデータを削除", "このアプリに取り込み済みの人を Wantedly のつながりから消します", onWantedlyDelete)
                Section("ファイルから")
                ClickRow("ほかのサービスから取り込む", "Wantedly People などの CSV、vCard（.vcf）、CSV と画像の zip", onImport)
                ClickRow("バックアップから復元", "このアプリで保存したバックアップ（zip）") { restore.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }
            }

            "security" -> {
                SwitchRow("アプリを開くときにロックする", if (canLock) "指紋・顔・画面ロックで解除" else "端末に画面ロックを設定すると使えます", appLock, enabled = canLock || appLock) {
                    appLock = it; settings.appLock = it; onSecurityChanged()
                }
                SwitchRow("スクリーンショットを禁止する", "履歴（最近使ったアプリ）の画面にも中身を出さない", noScreenshot) {
                    noScreenshot = it; settings.blockScreenshots = it; onSecurityChanged()
                }
            }

            "update" -> {
                Text("今の版：${updater.currentVersionName}", Modifier.padding(16.dp, 16.dp, 16.dp, 0.dp))
                if (settings.lastUpdateCheck > 0) {
                    Text("前回の確認：${SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN).format(Date(settings.lastUpdateCheck))}",
                        Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (updateStatus.isNotEmpty()) Text(updateStatus, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.primary)
                pending?.let { info ->
                    if (info.notes.isNotBlank()) Text(info.notes, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
                    if (downloading) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(16.dp))
                    else Button(onClick = { install(info) }, Modifier.padding(horizontal = 16.dp)) { Text("${info.versionName} にアップデート") }
                }
                OutlinedButton(onClick = ::checkUpdate, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { Text("今すぐ確認") }
                SwitchRow("毎日自動で確認する", "新しい版があれば通知します", autoCheck) {
                    autoCheck = it; settings.autoUpdateCheck = it; UpdateWorker.schedule(ctx)
                }
                SwitchRow("Wi-Fi のときだけ確認する", null, wifiOnly, enabled = autoCheck) {
                    wifiOnly = it; settings.updateWifiOnly = it; UpdateWorker.schedule(ctx)
                }
            }

            "about" -> {
                Note(
                    "名刺のデータと画像は、この端末のアプリ専用の場所に保存します。文字の読み取りも端末の中で行います。" +
                        "外へ出すのは、設定したときの GitHub の同期・自動バックアップ・Android の標準バックアップ（文字の情報だけ）です。",
                )
                ClickRow("このアプリを人に教える", "ダウンロードのリンクと説明を表示・共有します（名刺のデータは送りません）") { onGuide(false) }
                ClickRow("AI と使う（Claude・ChatGPT）", "使い方の手引き") { onGuide(true) }
                ClickRow("使っているライブラリ", null) { dialog = LICENSES }
            }
            }
            Spacer(Modifier.height(48.dp))
        }
    }

    if (confirmUnlinkAll) {
        AlertDialog(
            onDismissRequest = { confirmUnlinkAll = false },
            text = { Text("$contactsCount 人を Google の連絡先からはずします。名刺はそのまま残ります。よろしいですか？") },
            confirmButton = {
                TextButton(onClick = {
                    confirmUnlinkAll = false
                    busy = "連絡先からはずしています…"
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            val repo = io.github.barista9409.meishi.data.CardRepository(ctx)
                            repo.getAll().filter { it.inContacts }.forEach { repo.save(it.copy(inContacts = false)) }
                            io.github.barista9409.meishi.contacts.ContactsWorker.run(ctx)
                        }
                        contactsResult = settings.lastContactsResult; contactsCount = 0
                        busy = null
                    }
                }) { Text("はずす") }
            },
            dismissButton = { TextButton(onClick = { confirmUnlinkAll = false }) { Text("やめる") } },
        )
    }

    if (syncEdit) {
        var r by remember { mutableStateOf(sync.repo) }
        var t by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { syncEdit = false },
            title = { Text("GitHub で同期") },
            text = {
                Column {
                    Text("非公開リポジトリの「持ち主/名前」と、そのリポジトリだけに使える鍵（Fine-grained token。Contents の Read and write）を入れてください。鍵はこの端末の中だけに置き、Google のバックアップにも入れません。",
                        style = MaterialTheme.typography.bodySmall)
                    androidx.compose.material3.OutlinedTextField(r, { r = it }, label = { Text("リポジトリ（例：your-name/meishi-data）") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    androidx.compose.material3.OutlinedTextField(t, { t = it },
                        label = { Text(if (sync.token.isEmpty()) "鍵" else "鍵（変えるときだけ入れる）") }, singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(enabled = r.trim().matches(Regex("""[\w.-]+/[\w.-]+""")) && (t.isNotBlank() || sync.token.isNotEmpty()), onClick = {
                    if (r.trim() != sync.repo) io.github.barista9409.meishi.sync.SyncEngine(ctx).reset()
                    sync.repo = r; if (t.isNotBlank()) sync.token = t
                    syncRepo = sync.repo; syncEdit = false; syncing = true
                    io.github.barista9409.meishi.sync.SyncWorker.schedule(ctx)
                    io.github.barista9409.meishi.sync.SyncWorker.runNow(ctx)
                }) { Text("保存して同期") }
            },
            dismissButton = {
                Row {
                    if (sync.repo.isNotEmpty()) TextButton(onClick = {
                        sync.repo = ""; sync.token = ""; sync.lastResult = ""
                        io.github.barista9409.meishi.sync.SyncEngine(ctx).reset()
                        io.github.barista9409.meishi.sync.SyncWorker.schedule(ctx)
                        syncRepo = ""; syncResult = ""; syncEdit = false
                    }) { Text("同期をやめる") }
                    TextButton(onClick = { syncEdit = false }) { Text("閉じる") }
                }
            },
        )
    }

    when (val d = dialog) {
        null -> {}
        "install_permission" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("インストールの許可が必要です") },
            text = { Text("アプリ内でアップデートするには、このアプリに「不明なアプリのインストール」を許可してください。許可したら、もう一度アップデートを押してください。") },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    ctx.startActivity(Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
                }) { Text("設定を開く") }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("やめる") } },
        )
        else -> AlertDialog(onDismissRequest = { dialog = null }, text = { Text(d) }, confirmButton = { TextButton(onClick = { dialog = null }) { Text("OK") } })
    }
}

@Composable
private fun Section(title: String) {
    HorizontalDivider(Modifier.padding(top = 16.dp))
    Text(title, Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

/** 一覧（トップ）の行：アイコン・名前・今の状態 */
@Composable
private fun NavRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, highlight: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.padding(end = 20.dp), tint = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** ページの頭などに置く、小さな説明 */
@Composable
private fun Note(text: String) {
    Text(text, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ClickRow(title: String, sub: String?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun SwitchRow(title: String, sub: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked, onChange, enabled = enabled)
    }
}

private const val LICENSES = """・AndroidX（Compose、Room、WorkManager、Biometric ほか）— Apache License 2.0
・Kotlin、kotlinx.coroutines — Apache License 2.0
・Coil — Apache License 2.0
・ML Kit 文字認識（日本語）・Document Scanner — ML Kit 利用規約（Google APIs Terms of Service）"""
