package io.github.barista9409.meishi.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.barista9409.meishi.Guide

/** 「このアプリを人に教える」（ai = false）と「AI と使う」（ai = true） */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuideScreen(ai: Boolean, onBack: () -> Unit) {
    val ctx = LocalContext.current
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (ai) "AI と使う（Claude・ChatGPT）" else "このアプリを人に教える") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "戻る") } },
        )
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            if (ai) {
                Guide.AI_PARTS.forEachIndexed { i, p ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Text(p.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    SelectionContainer { Text(p.body, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium) }
                }
            } else {
                Text("送る文", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    SelectionContainer { Text(Guide.SHARE_TEXT, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { share(ctx) }) { Text("共有する") }
                    OutlinedButton(onClick = { copy(ctx, Guide.APK_URL, "リンクをコピーしました") }) { Text("リンクをコピー") }
                    OutlinedButton(onClick = { copy(ctx, Guide.SHARE_TEXT, "文をコピーしました") }) { Text("文をコピー") }
                }
                Text("ダウンロードのリンク", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                SelectionContainer { Text(Guide.APK_URL, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium) }
                OutlinedButton(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Guide.PAGE_URL))) }, Modifier.padding(top = 8.dp)) {
                    Text("説明のページを開く")
                }
                Text("教えるときに", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Text(Guide.SHARE_HOW, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(48.dp))
        }
    }
}

private fun share(ctx: Context) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Guide.SHARE_TEXT)
    ctx.startActivity(Intent.createChooser(send, "アプリを教える"))
}

private fun copy(ctx: Context, text: String, done: String) {
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Contacts", text))
    Toast.makeText(ctx, done, Toast.LENGTH_SHORT).show()
}
