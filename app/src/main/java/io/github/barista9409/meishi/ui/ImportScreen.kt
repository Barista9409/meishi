package io.github.barista9409.meishi.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.barista9409.meishi.backup.Backup
import io.github.barista9409.meishi.importer.ColumnMapper
import io.github.barista9409.meishi.importer.Field
import io.github.barista9409.meishi.importer.ImportRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** ほかのサービスから書き出したファイルを取り込む */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(vm: MainViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val runner = remember { ImportRunner(ctx, vm.repo) }
    var fileName by remember { mutableStateOf("") }
    var source by remember { mutableStateOf<ImportRunner.Source?>(null) }
    val fields = remember { mutableStateListOf<Field>() }
    var skipDup by remember { mutableStateOf(true) }
    var downloadUrls by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }

    DisposableEffect(Unit) { onDispose { runner.cleanup() } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        error = null; result = null; source = null; pickedUri = uri
        scope.launch {
            try {
                fileName = runner.displayName(uri)
                val s = withContext(Dispatchers.IO) { runner.load(uri) }
                source = s
                if (s is ImportRunner.Source.Table) { fields.clear(); fields.addAll(ColumnMapper.guess(s.headers)) }
            } catch (e: Exception) { error = e.message ?: "読み込めませんでした" }
        }
    }

    fun run() {
        val s = source ?: return
        val opt = ImportRunner.Options(skipDuplicates = skipDup, downloadImageUrls = downloadUrls)
        progress = 0 to 1
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) {
                    when (s) {
                        is ImportRunner.Source.Table -> runner.importTable(s, fields.toList(), opt) { i, n -> progress = i to n }
                        is ImportRunner.Source.VCards -> runner.importVCards(s, opt) { i, n -> progress = i to n }
                        ImportRunner.Source.Backup -> {
                            val b = Backup(ctx, vm.repo).restoreZip(pickedUri!!)
                            ImportRunner.Result(b.added, b.skipped, 0, 0, 0)
                        }
                    }
                }
                result = buildString {
                    append("${r.added} 件を取り込みました。")
                    if (r.duplicates > 0) append("\n同じ人がすでにいたため ${r.duplicates} 件をとばしました。")
                    if (r.images > 0) append("\n名刺の画像 ${r.images} 枚を取り込みました。")
                    if (r.imageFailures > 0) append("\n画像 ${r.imageFailures} 枚は見つからないか、読み込めませんでした。")
                    if (r.emptyRows > 0) append("\n空の行 ${r.emptyRows} 件をとばしました。")
                }
                source = null
            } catch (e: Exception) { error = e.message ?: "取り込めませんでした" }
            progress = null
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("取り込み") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "戻る") } })
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            val s = source
            if (s == null) {
                Column(Modifier.padding(16.dp)) {
                    Text("Wantedly People から移すとき", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "1. パソコンで Wantedly People（Web 版）を開き、名刺データを CSV でダウンロードする\n" +
                            "2. その CSV をこの端末に入れる（Google ドライブ・USB・メールで自分あてなど）\n" +
                            "3. 下の「ファイルを選ぶ」で CSV を選ぶ。列の対応を確かめて取り込む\n" +
                            "4. 名刺の画像も移すときは、CSV と画像ファイルを1つの zip にまとめて選ぶ（CSV の画像の列のファイル名と結びつけます）\n" +
                            "5. 件数と中身を確かめてから解約する",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("文字コード（UTF-8 / Shift_JIS）は自動で判定します。vCard（.vcf）や、このアプリのバックアップ zip も選べます。",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = progress == null) { Text("ファイルを選ぶ") }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp)) }
                    result?.let {
                        Text(it, modifier = Modifier.padding(top = 16.dp), style = MaterialTheme.typography.bodyLarge)
                        TextButton(onClick = onBack) { Text("一覧に戻る") }
                    }
                    progress?.let { (i, n) ->
                        Text("取り込み中… $i / $n", Modifier.padding(top = 12.dp))
                        LinearProgressIndicator(progress = { if (n > 0) i.toFloat() / n else 0f }, modifier = Modifier.fillMaxWidth())
                    }
                }
                return@Column
            }

            Column(Modifier.padding(16.dp)) {
                Text(fileName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                when (s) {
                    is ImportRunner.Source.Table -> Text("${s.rows.size} 件。列ごとに入れる項目を確かめてください" + if (s.zipImages != null) "（zip 内の画像を使います）" else "")
                    is ImportRunner.Source.VCards -> Text("vCard ${s.entries.size} 件")
                    ImportRunner.Source.Backup -> Text("このアプリのバックアップです。同じ名刺はとばして復元します")
                }
                if (s !is ImportRunner.Source.Backup) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { skipDup = !skipDup }) {
                        Checkbox(skipDup, { skipDup = it }); Text("同じ人（メールが同じ、または名前と会社が同じ）はとばす")
                    }
                }
                if (s is ImportRunner.Source.Table && fields.any { it == Field.FRONT_IMAGE || it == Field.BACK_IMAGE }) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { downloadUrls = !downloadUrls }) {
                        Checkbox(downloadUrls, { downloadUrls = it }); Text("画像の列が URL なら、そこからダウンロードする")
                    }
                }
                Row {
                    OutlinedButton(onClick = { source = null }) { Text("やめる") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = ::run, enabled = progress == null) { Text("取り込む") }
                }
                progress?.let { (i, n) ->
                    Text("取り込み中… $i / $n")
                    LinearProgressIndicator(progress = { if (n > 0) i.toFloat() / n else 0f }, modifier = Modifier.fillMaxWidth())
                }
            }
            HorizontalDivider()
            if (s is ImportRunner.Source.Table) {
                LazyColumn(contentPadding = PaddingValues(bottom = 48.dp)) {
                    itemsIndexed(s.headers) { i, h ->
                        val sample = s.rows.asSequence().map { it.getOrElse(i) { "" } }.firstOrNull { it.isNotBlank() }.orEmpty()
                        var menu by remember { mutableStateOf(false) }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(h.ifBlank { "（見出しなし）" }, style = MaterialTheme.typography.bodyLarge)
                                Text(sample.ifBlank { "（空）" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Box {
                                TextButton(onClick = { menu = true }) {
                                    Text(fields.getOrElse(i) { Field.SKIP }.label); Icon(Icons.Default.ArrowDropDown, null)
                                }
                                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                                    Field.entries.forEach { f ->
                                        DropdownMenuItem(text = { Text(f.label) }, onClick = { fields[i] = f; menu = false })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
