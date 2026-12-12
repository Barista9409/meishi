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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.ArrowBackIos
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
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

    fun undoAll(l: List<ChangeLog.Entry>) = scope.launch {
        var ok = 0
        withContext(Dispatchers.IO) {
            for (e in l) runCatching {
                when (e.kind) {
                    ChangeLog.Kind.CARD -> undoCard(CardRepository(ctx), e)
                    ChangeLog.Kind.CONTACT -> SyncEngine.lock.withLock { ContactsRepoSync(ctx).undo(e) }
                }
                ChangeLog(ctx).markUndone(e.key); ok++
            }
        }
        message = if (ok == l.size) "${ok}件を戻しました。GitHub にも送ります" else "${l.size}件のうち${ok}件を戻しました（戻せなかったものがあります）"
        SyncWorker.requestSoon(ctx)
        reload++
    }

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

    val c = ios()
    val clock = remember { SimpleDateFormat("HH:mm", Locale.JAPAN) }
    // 日付ごとにまとめる（今日・昨日・それより前は「12月11日（木）」）
    val days = remember(entries) { entries.groupBy { dayOf(it.at) }.toList().map { (d, l) -> d to batches(l) } }
    var open by remember { mutableStateOf(setOf<String>()) }
    var askMany by remember { mutableStateOf<List<ChangeLog.Entry>?>(null) }
    Column(Modifier.fillMaxSize().background(c.grouped).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.ArrowBackIos, null, Modifier.size(20.dp), tint = c.blue)
                Text("設定", color = c.blue, fontSize = 17.sp)
            }
        }
        Text("最近の変更", Modifier.padding(horizontal = 16.dp), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = c.label)
        Text("30日のあいだ、1件ずつ戻せます", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = c.sub, fontSize = 15.sp)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            if (vanished.isNotEmpty()) item {
                Confirm(c, "端末から ${vanished.size} 件消えました", "GitHub には残してあります", vanished.map { it.second },
                    "端末に戻す", { ContactsRepoSync(ctx).restoreVanished(); SyncWorker.runNow(ctx); reload++; message = "次の同期で端末に戻します（写真は戻りません）" },
                    "GitHub からも消す", { ContactsRepoSync(ctx).approveVanished(); SyncWorker.runNow(ctx); reload++; message = "次の同期で GitHub からも消します" })
            }
            if (pending.isNotEmpty()) item {
                Confirm(c, "GitHub で ${pending.size} 件消されました", "端末からはまだ消していません", pending.map { it.second },
                    "残す", { ContactsRepoSync(ctx).rejectPending(); SyncWorker.runNow(ctx); reload++; message = "残します。GitHub にも戻します" },
                    "端末からも消す", { ContactsRepoSync(ctx).approvePending(); SyncWorker.runNow(ctx); reload++; message = "次の同期で消します。ここから戻せます" })
            }
            if (entries.isEmpty()) item {
                Text("まだありません", Modifier.fillMaxWidth().padding(32.dp), color = c.sub, fontSize = 17.sp, textAlign = TextAlign.Center)
            }
            days.forEach { (day, list) ->
                item(key = "d_$day") {
                    Text(day, Modifier.padding(start = 32.dp, top = 20.dp, bottom = 6.dp), color = c.sub, fontSize = 13.sp)
                }
                item(key = "g_$day") {
                    Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card)) {
                        list.forEachIndexed { i, b ->
                            val e = b.first()
                            val (word, color) = actionOf(e.action)
                            val many = b.size > 1
                            val isOpen = e.key in open
                            val left = b.filter { !it.undone }
                            // 同じ操作でまとめて起きた変更は1行に（押すと中身が開く）
                            Row(Modifier.fillMaxWidth().clickable(enabled = many) { open = if (isOpen) open - e.key else open + e.key }
                                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(word, Modifier.width(56.dp).clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.18f)).padding(vertical = 2.dp),
                                    color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(if (many) "${e.title.ifBlank { "（名前なし）" }} ほか${b.size - 1}件" else e.title.ifBlank { "（名前なし）" },
                                        color = if (left.isEmpty()) c.sub else c.label, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(clock.format(Date(e.at)) + "・" + (if (e.kind == ChangeLog.Kind.CARD) "名刺" else "連絡先") + if (many) "・${b.size}件" + (if (isOpen) "　▲" else "　▼") else "",
                                        color = c.sub, fontSize = 13.sp)
                                }
                                if (left.isEmpty()) Text("戻した", Modifier.padding(horizontal = 8.dp), color = c.sub, fontSize = 15.sp)
                                else Text(if (many && left.size > 1) "まとめて戻す" else "戻す", Modifier.clip(RoundedCornerShape(50)).background(c.fill)
                                    .clickable { if (left.size == 1) ask = left.first() else askMany = left }.padding(horizontal = 14.dp, vertical = 6.dp),
                                    color = c.blue, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (many && isOpen) b.forEach { x ->
                                Row(Modifier.fillMaxWidth().padding(start = 84.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(x.title.ifBlank { "（名前なし）" }, Modifier.weight(1f), color = if (x.undone) c.sub else c.label, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (x.undone) Text("戻した", Modifier.padding(horizontal = 8.dp), color = c.sub, fontSize = 13.sp)
                                    else Text("戻す", Modifier.clip(RoundedCornerShape(50)).clickable { ask = x }.padding(horizontal = 12.dp, vertical = 4.dp), color = c.blue, fontSize = 15.sp)
                                }
                            }
                            if (i < list.lastIndex) Box(Modifier.fillMaxWidth().padding(start = 84.dp).height(0.5.dp).background(c.line))
                        }
                    }
                }
            }
        }
    }

    askMany?.let { l ->
        AlertDialog(
            onDismissRequest = { askMany = null },
            text = { Text("「${l.first().title}」ほか${l.size - 1}件を、まとめて元に戻しますか？") },
            confirmButton = { TextButton(onClick = { askMany = null; undoAll(l) }) { Text("まとめて戻す") } },
            dismissButton = { TextButton(onClick = { askMany = null }) { Text("やめる") } },
        )
    }
    ask?.let { e ->
        AlertDialog(
            onDismissRequest = { ask = null },
            text = { Text(when (e.action) {
                ChangeLog.ADDED -> "足された「${e.title}」を消して、足す前に戻しますか？"
                ChangeLog.MOVED -> "「${e.title}」を前のアカウントに戻しますか？"
                ChangeLog.EDITED -> "「${e.title}」を直す前に戻しますか？"
                else -> "「${e.title}」を元に戻しますか？"
            }) },
            confirmButton = { TextButton(onClick = { ask = null; undo(e) }) { Text("戻す") } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("やめる") } },
        )
    }
    message?.let { m -> AlertDialog(onDismissRequest = { message = null }, text = { Text(m) }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } }) }
}

/** 日付の見出し */
private fun dayOf(t: Long): String {
    val cal = java.util.Calendar.getInstance()
    val today = cal.apply { timeInMillis = System.currentTimeMillis() }.get(java.util.Calendar.DAY_OF_YEAR) to cal.get(java.util.Calendar.YEAR)
    val c = java.util.Calendar.getInstance().apply { timeInMillis = t }
    val d = c.get(java.util.Calendar.DAY_OF_YEAR) to c.get(java.util.Calendar.YEAR)
    val y = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -1) }
    return when {
        d == today -> "今日 " + SimpleDateFormat("M月d日（E）", Locale.JAPAN).format(Date(t))
        d == (y.get(java.util.Calendar.DAY_OF_YEAR) to y.get(java.util.Calendar.YEAR)) -> "昨日 " + SimpleDateFormat("M月d日（E）", Locale.JAPAN).format(Date(t))
        else -> SimpleDateFormat("M月d日（E）", Locale.JAPAN).format(Date(t))
    }
}

/** 同じ操作でまとめて起きた変更（同じ種類・同じこと・2分以内に続いたもの）を1つにまとめる */
private fun batches(list: List<ChangeLog.Entry>): List<List<ChangeLog.Entry>> {
    val out = mutableListOf<MutableList<ChangeLog.Entry>>()
    for (e in list) {
        val last = out.lastOrNull()?.last()
        if (last != null && last.kind == e.kind && last.action == e.action && kotlin.math.abs(last.at - e.at) <= 2 * 60 * 1000) out.last() += e
        else out += mutableListOf(e)
    }
    return out
}

/** 何をしたか（短いことばと色） */
private fun actionOf(a: String): Pair<String, Color> = when (a) {
    ChangeLog.ADDED -> "追加" to Color(0xFF34C759)
    ChangeLog.EDITED -> "変更" to Color(0xFF007AFF)
    ChangeLog.MOVED -> "移動" to Color(0xFFAF52DE)
    ChangeLog.VANISHED -> "消えた" to Color(0xFFFF9500)
    ChangeLog.DELETED_HERE -> "削除" to Color(0xFFFF3B30)
    else -> "削除" to Color(0xFFFF3B30)
}

/** 確かめ待ちのまとまり（白い角丸） */
@Composable
internal fun Confirm(c: Ios, title: String, note: String, names: List<String>, first: String, onFirst: () -> Unit, second: String, onSecond: () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card).padding(16.dp)) {
        Text(title, color = Color(0xFFFF9500), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(note, color = c.sub, fontSize = 13.sp)
        Text(names.take(30).joinToString("、") + if (names.size > 30) " ほか ${names.size - 30} 件" else "", Modifier.padding(vertical = 8.dp), color = c.label, fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(first, Modifier.clip(RoundedCornerShape(10.dp)).background(c.blue).clickable(onClick = onFirst).padding(horizontal = 16.dp, vertical = 8.dp),
                color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(second, Modifier.clip(RoundedCornerShape(10.dp)).background(c.fill).clickable(onClick = onSecond).padding(horizontal = 16.dp, vertical = 8.dp),
                color = Color(0xFFFF3B30), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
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
