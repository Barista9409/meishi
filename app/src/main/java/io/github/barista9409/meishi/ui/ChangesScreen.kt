package io.github.barista9409.meishi.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import io.github.barista9409.meishi.backup.Backup
import io.github.barista9409.meishi.contacts.ContactsRepoSync
import io.github.barista9409.meishi.data.CardRepository
import io.github.barista9409.meishi.data.ChangeLog
import io.github.barista9409.meishi.sync.SyncEngine
import io.github.barista9409.meishi.sync.SyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** GitHub（AI など）から受け取って入れた変更の一覧。30日のあいだは1件ずつ戻せる。消すのを確かめ待ちの連絡先もここで選ぶ */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangesScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf<List<ChangeLog.Entry>>(emptyList()) }
    var pending by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var vanished by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var ask by remember { mutableStateOf<ChangeLog.Entry?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(reload) {
        withContext(Dispatchers.IO) {
            entries = ChangeLog(ctx).all()
            pending = ContactsRepoSync(ctx).pending()
            vanished = ContactsRepoSync(ctx).vanishedPending()
        }
    }
    val time = remember { SimpleDateFormat("M/d HH:mm", Locale.JAPAN) }

    fun undo(e: ChangeLog.Entry) = scope.launch {
        val r = withContext(Dispatchers.IO) {
            runCatching {
                when (e.kind) {
                    ChangeLog.Kind.CARD -> undoCard(CardRepository(ctx), e)
                    ChangeLog.Kind.CONTACT -> SyncEngine.lock.withLock { ContactsRepoSync(ctx).undo(e) }
                }
                ChangeLog(ctx).markUndone(e.key)
            }
        }
        message = r.fold({ "「${e.title}」を戻しました。GitHub にも送ります" }, { "戻せませんでした：${it.message ?: it.javaClass.simpleName}" })
        SyncWorker.requestSoon(ctx)
        reload++
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("最近の変更") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "戻る") } },
        )
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            if (vanished.isNotEmpty()) item {
                Card(Modifier.fillMaxWidth().padding(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("端末から連絡先が ${vanished.size} 件消えました", style = MaterialTheme.typography.titleMedium)
                        Text("このアプリの外（連絡先アプリ・Google の同期など）で一度に消えたので、GitHub には残してあります。間違いなら「端末に戻す」、消してよければ「GitHub からも消す」を押してください",
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.padding(4.dp))
                        Text(vanished.take(30).joinToString("、") { it.second } + if (vanished.size > 30) " ほか ${vanished.size - 30} 件" else "",
                            style = MaterialTheme.typography.bodyMedium)
                        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { ContactsRepoSync(ctx).restoreVanished(); SyncWorker.runNow(ctx); reload++; message = "次の同期で、GitHub の中身から端末に戻します（写真は戻りません）" }) { Text("端末に戻す") }
                            OutlinedButton(onClick = { ContactsRepoSync(ctx).approveVanished(); SyncWorker.runNow(ctx); reload++; message = "次の同期で GitHub からも消します。30日はここから戻せます" }) { Text("GitHub からも消す") }
                        }
                    }
                }
            }
            if (pending.isNotEmpty()) item {
                Card(Modifier.fillMaxWidth().padding(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("GitHub で連絡先が ${pending.size} 件消されました", style = MaterialTheme.typography.titleMedium)
                        Text("一度にたくさん消えたので、まだ端末からは消していません。消してよければ「消す」を、間違いなら「残す」を押してください（残すと GitHub に戻します）",
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.padding(4.dp))
                        Text(pending.take(30).joinToString("、") { it.second } + if (pending.size > 30) " ほか ${pending.size - 30} 件" else "",
                            style = MaterialTheme.typography.bodyMedium)
                        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { ContactsRepoSync(ctx).approvePending(); SyncWorker.runNow(ctx); reload++; message = "次の同期で消します。消したあとも30日はここから戻せます" }) { Text("消す") }
                            OutlinedButton(onClick = { ContactsRepoSync(ctx).rejectPending(); SyncWorker.runNow(ctx); reload++; message = "残します。GitHub にも送り直します" }) { Text("残す") }
                        }
                    }
                }
            }
            if (entries.isEmpty()) item {
                Text("まだありません。AI などが GitHub で名刺や連絡先を直したときと、連絡先の画面で連絡先を消したときに、ここに出ます（30日のあいだ戻せます）",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(entries, key = { it.key }) { e ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(e.title, style = MaterialTheme.typography.bodyLarge)
                        val where = when {
                            e.kind == ChangeLog.Kind.CARD -> "名刺"
                            e.action == ChangeLog.MOVED -> "連絡先（${e.folder} → ${e.after}）"
                            else -> "連絡先（${e.folder}）"
                        }
                        Text("${time.format(Date(e.at))}　$where を${e.action}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    if (e.undone) Text("戻しました", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else TextButton(onClick = { ask = e }) { Text("戻す") }
                }
                HorizontalDivider()
            }
        }
    }

    ask?.let { e ->
        AlertDialog(
            onDismissRequest = { ask = null },
            text = { Text(when (e.action) {
                ChangeLog.ADDED -> "足された「${e.title}」を消します。よろしいですか？"
                ChangeLog.DELETED, ChangeLog.DELETED_HERE -> "消した「${e.title}」を元に戻します。よろしいですか？"
                ChangeLog.VANISHED -> "消えた「${e.title}」を、GitHub に残っていた中身から端末に戻します（写真は戻りません）。よろしいですか？"
                ChangeLog.MOVED -> "「${e.title}」を ${e.folder} に戻します。よろしいですか？"
                else -> "「${e.title}」を直す前の中身に戻します。よろしいですか？"
            }) },
            confirmButton = { TextButton(onClick = { ask = null; undo(e) }) { Text("戻す") } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("やめる") } },
        )
    }
    message?.let { m -> AlertDialog(onDismissRequest = { message = null }, text = { Text(m) }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } }) }
}

/** 名刺の変更を戻す。画像がもうないときは今の画像のまま */
private suspend fun undoCard(repo: CardRepository, e: ChangeLog.Entry) {
    val now = repo.getByUid(e.target)
    if (e.action == ChangeLog.ADDED) { now?.let { repo.delete(it) }; return }
    val before = Backup.fromJson(JSONObject(e.before ?: error("戻す中身がありません"))).copy(uid = e.target)
    fun img(name: String?, cur: String?) = name?.takeIf { repo.images.file(it).exists() } ?: cur
    if (now != null) {
        val fixed = before.copy(id = now.id, frontImage = img(before.frontImage, now.frontImage), backImage = img(before.backImage, now.backImage), createdAt = now.createdAt)
        repo.save(fixed)
        listOfNotNull(now.frontImage, now.backImage).filter { it != fixed.frontImage && it != fixed.backImage }.forEach { repo.images.delete(it) }
    } else {
        repo.add(before.copy(frontImage = img(before.frontImage, null), backImage = img(before.backImage, null)))
    }
}
