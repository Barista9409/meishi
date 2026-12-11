package io.github.barista9409.meishi.ui

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.delay

/**
 * Wantedly People（Web 版）をアプリの中で開き、データの受け取り方を調べる（移行のためだけに使う）。
 * ログインは本人がこの画面で行う。調べた結果には値（名前・連絡先など）を含めず、項目の名前と種類だけをコピーする。
 * この画面から外へ送るものはない（Wantedly との通信だけ）
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WantedlyScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val probe = remember { ctx.assets.open("wantedly_probe.js").bufferedReader().use { it.readText() } }
    var web by remember { mutableStateOf<WebView?>(null) }
    var recorded by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }

    // 記録した数を時々見る
    LaunchedEffect(web) {
        while (web != null) {
            web?.evaluateJavascript("(window.__wp ? __wp.count() : 0)") { r -> recorded = r?.toIntOrNull() ?: 0 }
            delay(2000)
        }
    }
    BackHandler(enabled = canGoBack) { web?.goBack() }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Wantedly から移す") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "戻る") } })
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(
                    "ログインして名刺の一覧を下までスクロールし、だれか1人の名刺を開いてから「調べた結果をコピー」を押してください。" +
                        "コピーされるのは項目の名前と種類だけで、名前や連絡先の値は入りません。",
                    Modifier.fillMaxWidth().padding(12.dp), style = MaterialTheme.typography.bodySmall,
                )
            }
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { c ->
                    WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        // パソコン版の画面を出す（スマホ向けの画面はアプリへの案内だけのことがあるため）。
                        // 「wv」の付かない名乗りにして、Google などのログインも通るようにする
                        settings.userAgentString = DESKTOP_UA
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        val docStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
                        if (docStart) WebViewCompat.addDocumentStartJavaScript(this, probe, setOf("https://people.wantedly.com", "https://www.wantedly.com"))
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                if (!docStart) view.evaluateJavascript(probe, null)
                            }
                            override fun onPageFinished(view: WebView, url: String?) {
                                if (url?.contains("wantedly.com") == true) view.evaluateJavascript(probe, null)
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
                OutlinedButton(onClick = {
                    CookieManager.getInstance().removeAllCookies(null)
                    WebStorage.getInstance().deleteAllData()
                    web?.clearCache(true); web?.clearHistory(); web?.loadUrl(START_URL)
                    Toast.makeText(ctx, "ログインの記録を消しました", Toast.LENGTH_SHORT).show()
                }) { Text("ログアウト") }
                Button(onClick = {
                    web?.evaluateJavascript("(window.__wp ? __wp.report() : '')") { r ->
                        val text = runCatching { org.json.JSONArray("[$r]").getString(0) }.getOrDefault("")
                        if (text.isBlank()) {
                            Toast.makeText(ctx, "まだ何も記録できていません。ページを読み込み直してください", Toast.LENGTH_LONG).show()
                        } else {
                            ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("調べた結果", text))
                            Toast.makeText(ctx, "コピーしました（${text.length} 文字）", Toast.LENGTH_SHORT).show()
                        }
                    }
                }, modifier = Modifier.weight(1f)) { Text("調べた結果をコピー（$recorded）") }
            }
        }
    }
}

private const val START_URL = "https://people.wantedly.com/login"
private const val DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
