package io.github.barista9409.meishi.ui

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Wantedly People（Web 版）をアプリの中で開き、全員分の名刺（情報と画像）を取り込む（移行のためだけに使う）。
 * ログインは本人がこの画面で行う。Wantedly から受け取るだけで、名刺のデータを外へ送らない
 */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WantedlyScreen(vm: MainViewModel, deleteMode: Boolean = false, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val probe = remember { ctx.assets.open("wantedly_probe.js").bufferedReader().use { it.readText() } }
    var web by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    // 準備の状態（見つけた人数・詳細の取り方が分かったか）
    var foundIds by remember { mutableIntStateOf(0) }
    var hasDetail by remember { mutableStateOf(false) }

    // 取り込みの進み具合
    var running by remember { mutableStateOf(false) }
    var total by remember { mutableIntStateOf(0) }
    var fetched by remember { mutableIntStateOf(0) }
    var added by remember { mutableIntStateOf(0) }
    var merged by remember { mutableIntStateOf(0) }
    var images by remember { mutableIntStateOf(0) }
    var failed by remember { mutableIntStateOf(0) }
    var resultText by remember { mutableStateOf<String?>(null) }

    val queue = remember { Channel<String>(Channel.UNLIMITED) }
    // 問い合わせの経過（件数と応答のコードだけ。名前などの値は入らない）
    val logs = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    var token by remember { mutableStateOf("") }
    var template by remember { mutableStateOf("") }
    var finishedFetching by remember { mutableStateOf(false) }
    var fetchFailures by remember { mutableIntStateOf(0) }

    fun summary() = buildString {
        append("Wantedly で見つかった ${total} 人を取り込みました。\n新しく ${added} 人を登録しました。")
        if (merged > 0) append("\nすでにいた ${merged} 人には、足りない項目と画像を足しました。")
        append("\n名刺の画像は ${images} 枚を取り込みました。")
        if (failed + fetchFailures > 0) append("\n${failed + fetchFailures} 人は取り込めませんでした（もう一度押すと、取り込めなかった人だけ足されます）。")
    }

    // 受け取った1人分ずつを名刺にする（画像のダウンロードもここ）
    LaunchedEffect(Unit) {
        for (json in queue) {
            val (outcome, gotImage) = runCatching { vm.importWantedly(json, token, template) }.getOrDefault(MainViewModel.WantedlyOutcome.FAILED to false)
            when (outcome) {
                MainViewModel.WantedlyOutcome.ADDED -> added++
                MainViewModel.WantedlyOutcome.MERGED -> merged++
                MainViewModel.WantedlyOutcome.FAILED -> failed++
            }
            if (gotImage) images++
            if (finishedFetching && added + merged + failed >= fetched - fetchFailures) { running = false; resultText = summary() }
        }
    }

    val bridge = remember {
        object {
            @JavascriptInterface fun begin(n: Int, t: String, tpl: String) {
                scope.launch { total = n; token = t; template = tpl }
            }
            @JavascriptInterface fun person(json: String) { queue.trySend(json) }
            @JavascriptInterface fun fetched(i: Int, n: Int) { scope.launch { fetched = i; total = n } }
            @JavascriptInterface fun end(fail: Int) {
                scope.launch {
                    fetchFailures = fail; finishedFetching = true
                    if (added + merged + failed >= fetched - fail) { running = false; resultText = summary() }
                }
            }
            @JavascriptInterface fun error(msg: String) { scope.launch { running = false; resultText = msg } }
            @JavascriptInterface fun log(msg: String) { scope.launch { logs += msg } }
        }
    }

    // 準備の状態を時々見る
    LaunchedEffect(web) {
        while (web != null) {
            web?.evaluateJavascript("(window.__wp && __wp.status ? __wp.status() : '')") { r ->
                runCatching { JSONObject(JSONObject("{\"v\":$r}").getString("v")) }.getOrNull()?.let {
                    foundIds = it.optInt("ids"); hasDetail = it.optBoolean("detail")
                }
            }
            delay(2000)
        }
    }
    DisposableEffect(Unit) { onDispose { queue.close() } }
    BackHandler(enabled = canGoBack && !running) { web?.goBack() }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (deleteMode) "Wantedly のデータを削除" else "Wantedly から取り込む") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "戻る") } },
            actions = {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "その他") }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("ログアウト（ログインの記録を消す）") }, onClick = {
                            menu = false
                            CookieManager.getInstance().removeAllCookies(null)
                            WebStorage.getInstance().deleteAllData()
                            web?.clearCache(true); web?.clearHistory(); web?.loadUrl(START_URL)
                            Toast.makeText(ctx, "ログインの記録を消しました", Toast.LENGTH_SHORT).show()
                        })
                        DropdownMenuItem(text = { Text("調べた結果をコピー（うまくいかないとき）") }, onClick = {
                            menu = false
                            web?.evaluateJavascript("(window.__wp ? __wp.report() : '')") { r ->
                                val text = runCatching { org.json.JSONArray("[$r]").getString(0) }.getOrDefault("")
                                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("調べた結果", text))
                                Toast.makeText(ctx, "コピーしました（${text.length} 文字）", Toast.LENGTH_SHORT).show()
                            }
                        })
                    }
                }
            },
        )
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    val hint = if (deleteMode) {
                        "自動で削除する機能は準備中です。ログインして名刺の一覧が出たら、下の「削除の方法を調べてコピー」を押してください（Web 版のプログラムの中を調べます。名前などの値はコピーされません）"
                    } else when {
                        running && total == 0 -> "つながっている人を数えています…（300人ずつ問い合わせます）"
                        running -> "取り込み中です。この画面を開いたままにしてください（1人1秒ほど）"
                        resultText != null -> resultText!!
                        foundIds == 0 -> "ログインして、名刺の一覧を開いてください（画面の見た目は崩れていてもかまいません）"
                        !hasDetail -> "${foundIds} 人を見つけました。だれか1人の名刺を開いてください"
                        else -> "${foundIds} 人を見つけました。「全員分を取り込む」を押してください"
                    }
                    Text(hint, style = MaterialTheme.typography.bodyMedium)
                    if (running && total > 0) {
                        Text("受け取り $fetched / $total　登録 ${added + merged}　画像 $images", style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(progress = { (added + merged + failed).toFloat() / total }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                    if (logs.isNotEmpty()) {
                        Text(logs.takeLast(4).joinToString("\n"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (resultText != null && !running) Row {
                        TextButton(onClick = onBack) { Text("一覧に戻る") }
                        if (logs.isNotEmpty()) TextButton(onClick = {
                            ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("経過", logs.joinToString("\n")))
                            Toast.makeText(ctx, "経過をコピーしました", Toast.LENGTH_SHORT).show()
                        }) { Text("経過をコピー") }
                    }
                }
            }
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { c ->
                    WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.useWideViewPort = true
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        // スマホの Chrome と同じ名乗りにする（スマホ版の画面が出る。「wv」を外して Google などのログインも通るようにする）
                        settings.userAgentString = android.webkit.WebSettings.getDefaultUserAgent(c)
                            .replace("; wv)", ")").replace(Regex("""Version/\S+ """), "")
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        addJavascriptInterface(bridge, "MeishiBridge")
                        val docStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
                        if (docStart) WebViewCompat.addDocumentStartJavaScript(this, probe, setOf("https://people.wantedly.com"))
                        // 「削除しますか？」などの確認ダイアログを出せるようにする
                        webChromeClient = android.webkit.WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                if (!docStart && url?.startsWith("https://people.wantedly.com") == true) view.evaluateJavascript(probe, null)
                            }
                            override fun onPageFinished(view: WebView, url: String?) {
                                if (url?.startsWith("https://people.wantedly.com") == true) view.evaluateJavascript(probe, null)
                                canGoBack = view.canGoBack()
                            }
                        }
                        loadUrl(START_URL)
                        web = this
                    }
                },
                onRelease = { it.destroy(); web = null },
            )
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (deleteMode) {
                    Button(onClick = {
                        Toast.makeText(ctx, "調べています…（10秒ほど）", Toast.LENGTH_SHORT).show()
                        web?.evaluateJavascript("(window.__wp ? (__wp.scanCode().then(r => { __wp.lastScan = r; }), 1) : 0)", null)
                        scope.launch {
                            var text = ""
                            for (k in 0 until 60) {
                                delay(1000)
                                val done = kotlinx.coroutines.CompletableDeferred<String>()
                                web?.evaluateJavascript("(window.__wp && __wp.lastScan) ? (__wp.lastScan + '\\n' + __wp.report()) : ''") { r ->
                                    done.complete(runCatching { org.json.JSONArray("[$r]").getString(0) }.getOrDefault(""))
                                }
                                text = done.await()
                                if (text.isNotBlank()) break
                            }
                            if (text.isBlank()) {
                                Toast.makeText(ctx, "調べられませんでした。ページを読み込み直してください", Toast.LENGTH_LONG).show()
                            } else {
                                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("調べた結果", text))
                                Toast.makeText(ctx, "コピーしました（${text.length} 文字）", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }, modifier = Modifier.weight(1f)) { Text("削除の方法を調べてコピー") }
                    return@Row
                }
                Button(
                    onClick = {
                        val w = web ?: return@Button
                        if (w.url?.startsWith("https://people.wantedly.com") != true) {
                            Toast.makeText(ctx, "Wantedly People の画面で押してください", Toast.LENGTH_SHORT).show(); return@Button
                        }
                        running = true; resultText = null; finishedFetching = false; logs.clear()
                        total = 0; fetched = 0; added = 0; merged = 0; images = 0; failed = 0; fetchFailures = 0
                        w.evaluateJavascript("__wp.exportAll(); 0", null)
                    },
                    enabled = !running && foundIds > 0 && hasDetail,
                    modifier = Modifier.weight(1f),
                ) { Text(if (running) "取り込み中…" else "全員分を取り込む（${foundIds} 人）") }
            }
        }
    }
}

private const val START_URL = "https://people.wantedly.com/login"
