package io.github.barista9409.meishi.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.barista9409.meishi.contacts.ContactsReader
import io.github.barista9409.meishi.print.Atena
import io.github.barista9409.meishi.print.Postcard
import io.github.barista9409.meishi.print.PrintDoc
import io.github.barista9409.meishi.print.PrintStore
import io.github.barista9409.meishi.print.Sender
import io.github.barista9409.meishi.print.Sources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 宛名印刷（下のタブ）。連絡先か名刺のラベルを選び、はがきの宛名面（縦書き）を見本で確かめて、印刷か PDF にする。
 * 敬称は人なら「様」、組織だけなら「御中」。連名・住所・敬称は宛名ごとに直せて、覚えておく（端末の中だけ）
 */
@Composable
fun PrintScreen(vm: MainViewModel) {
    val c = ios()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { PrintStore(ctx) }
    var source by rememberSaveable { mutableIntStateOf(0) }   // 0 連絡先・1 名刺
    var label by rememberSaveable { mutableStateOf<String?>(null) }
    var people by remember { mutableStateOf<List<ContactsReader.Person>?>(null) }
    val cards by vm.all.collectAsState()
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { people = withContext(Dispatchers.IO) { runCatching { if (ContactsReader.canRead(ctx)) ContactsReader(ctx).all() else null }.getOrNull() } }

    val labels: Map<String, Int> = remember(source, people, cards) {
        (if (source == 0) people.orEmpty().flatMap { it.labels } else cards.flatMap { it.tagList }).groupingBy { it }.eachCount()
    }
    var base by remember { mutableStateOf<List<Atena>>(emptyList()) }
    LaunchedEffect(source, label, people, cards) {
        base = if (label == null) emptyList() else withContext(Dispatchers.IO) {
            runCatching {
                if (source == 0) Sources.fromContacts(ctx, people.orEmpty().filter { label in it.labels })
                else Sources.fromCards(cards.filter { label in it.tagList })
            }.getOrDefault(emptyList())
        }.sortedWith(compareBy({ it.problems.isEmpty() }, { it.label }))
    }
    val list = remember(base, version) { base.map { it to store.fix(it.key) } }
    val chosen = list.filter { it.second?.skip != true }.map { (a, f) -> a.with(f) }

    var pick by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Atena?>(null) }
    var senderOpen by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }

    if (preview && chosen.isNotEmpty()) { PreviewPane(chosen, store, label.orEmpty(), c) { preview = false }; return }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("宛名印刷", Modifier.weight(1f), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = c.label)
            IconButton(onClick = { senderOpen = true }) { Icon(Icons.Default.Settings, "差出人と印刷の設定", tint = c.blue) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Pill("連絡先", source == 0, c) { if (source != 0) { source = 0; label = null } }
            Pill("名刺", source == 1, c) { if (source != 1) { source = 1; label = null } }
            Row(Modifier.clip(RoundedCornerShape(50)).background(label?.let { labelColor(it) } ?: c.fill).clickable { pick = true }
                .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val fg = if (label != null) Color.White else c.label
                Text(label ?: "ラベルを選ぶ", color = fg, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Default.ArrowDropDown, null, Modifier.size(20.dp), tint = fg)
            }
        }
        when {
            label == null -> Hint(c, "送り先のラベルを選んでください（例：年賀状）。" +
                if (source == 0 && people == null) "\n連絡先を読む許可がないときは、連絡先のタブで許可してください" else "")
            base.isEmpty() -> Hint(c, "「$label」の${if (source == 0) "連絡先" else "名刺"}はありません")
            else -> {
                val warn = list.count { (a, f) -> f?.skip != true && a.with(f).problems.isNotEmpty() }
                if (warn > 0) Text("⚠ $warn 件は住所か郵便番号が足りません。押して直すか、チェックを外してください", Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    color = Color(0xFFFF9500), fontSize = 13.sp)
                LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    items(list, key = { it.first.key }) { (a0, f) ->
                        val a = a0.with(f)
                        val on = f?.skip != true
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(10.dp)).background(c.card).clickable { editing = a0 }
                            .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(24.dp).clip(CircleShape).background(if (on) c.blue else Color.Transparent)
                                .then(if (on) Modifier else Modifier.border(1.5.dp, c.sub, CircleShape))
                                .clickable { store.setFix(a0.key, (f ?: Atena.Fix()).copy(skip = on)); version++ }, contentAlignment = Alignment.Center) {
                                if (on) Icon(Icons.Default.Check, if (on) "印刷する" else "印刷しない", Modifier.size(16.dp), tint = Color.White)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                val names = (listOf(listOf(a.family, a.given).filter { it.isNotBlank() }.joinToString(" ")) + a.joint).joinToString("・")
                                Text("$names ${a.honorific}", color = if (on) c.label else c.sub, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val addr = (listOf(a.postal.takeIf { it.isNotBlank() }?.let { "〒$it" }) + a.address).filterNotNull().joinToString(" ")
                                if (addr.isNotBlank()) Text(addr, color = c.sub, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (on && a.problems.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Warning, null, Modifier.size(14.dp), tint = Color(0xFFFF9500))
                                    Text(" " + a.problems.joinToString("・"), color = Color(0xFFFF9500), fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
                Button(onClick = { preview = true }, enabled = chosen.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("見本を見て印刷する（${chosen.size}枚）")
                }
            }
        }
    }

    if (pick) LabelPickSheet(labels, label, c, onDismiss = { pick = false }, onEdit = {}, onNew = {}, noun = "送り先のラベル", total = null,
        editable = false) { pick = false; label = it }
    editing?.let { a -> AtenaDialog(a, store.fix(a.key), onDismiss = { editing = null }) { f -> store.setFix(a.key, f); editing = null; version++ } }
    if (senderOpen) SenderDialog(store, onDismiss = { senderOpen = false })
}

@Composable
private fun Hint(c: Ios, text: String) {
    Text(text, Modifier.fillMaxWidth().padding(32.dp), color = c.sub, fontSize = 15.sp, textAlign = TextAlign.Center)
}

/** 1人分の宛名を直す（敬称・連名・郵便番号・住所） */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AtenaDialog(a: Atena, f: Atena.Fix?, onDismiss: () -> Unit, onDone: (Atena.Fix?) -> Unit) {
    val now = a.with(f)
    var hon by remember { mutableStateOf(now.honorific) }
    var joint by remember { mutableStateOf(now.joint.joinToString("、")) }
    var postal by remember { mutableStateOf(now.postal) }
    var l1 by remember { mutableStateOf(now.address.getOrElse(0) { "" }) }
    var l2 by remember { mutableStateOf(now.address.getOrElse(1) { "" }) }
    var org by remember { mutableStateOf(now.showOrg) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(listOf(a.family, a.given).filter { it.isNotBlank() }.joinToString(" ")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("敬称", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("様", "御中", "殿", "先生", "御一同様", "御家族様").forEach { h -> FilterChip(hon == h, onClick = { hon = h }, label = { Text(h) }) }
                }
                if (a.company.isNotBlank() || a.department.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("所属先を宛名に入れる")
                        Text(listOf(a.company, a.department).filter { it.isNotBlank() }.joinToString(" "), fontSize = 12.sp)
                    }
                    Switch(org, { org = it })
                }
                OutlinedTextField(joint, { joint = it }, Modifier.fillMaxWidth(), label = { Text("連名（名だけ。「、」で区切る）") },
                    supportingText = { Text("例：花子、一郎。姓が違う人は「見本 花子」") })
                OutlinedTextField(postal, { postal = it }, Modifier.fillMaxWidth(), label = { Text("郵便番号") }, singleLine = true)
                OutlinedTextField(l1, { l1 = it }, Modifier.fillMaxWidth(), label = { Text("住所（番地まで）") })
                OutlinedTextField(l2, { l2 = it }, Modifier.fillMaxWidth(), label = { Text("住所の2行目（建物・部屋）") })
                Text("ここで直した分は宛名印刷だけで使い、連絡先・名刺は変えません。来年も使います", fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val addr = listOf(l1.trim(), l2.trim()).filter { it.isNotEmpty() }
                onDone(Atena.Fix(
                    honorific = hon.takeIf { it != a.honorific },
                    joint = Atena.parseJoint(joint).takeIf { it != a.joint },
                    postal = postal.trim().takeIf { it != a.postal },
                    address = addr.takeIf { it != a.address },
                    skip = f?.skip ?: false,
                    showOrg = org.takeIf { it != a.showOrg },
                ))
            }) { Text("決める") }
        },
        dismissButton = {
            Row {
                if (f != null) TextButton(onClick = { onDone(if (f.skip) Atena.Fix(skip = true) else null) }) { Text("元に戻す") }
                TextButton(onClick = onDismiss) { Text("やめる") }
            }
        },
    )
}

/** 差出人（はがきの左下）と、印刷のずれの直し */
@Composable
private fun SenderDialog(store: PrintStore, onDismiss: () -> Unit) {
    val s = remember { store.sender }
    var show by remember { mutableStateOf(s.show) }
    var family by remember { mutableStateOf(s.family) }
    var given by remember { mutableStateOf(s.given) }
    var joint by remember { mutableStateOf(s.joint.joinToString("、")) }
    var postal by remember { mutableStateOf(s.postal) }
    var l1 by remember { mutableStateOf(s.address.getOrElse(0) { "" }) }
    var l2 by remember { mutableStateOf(s.address.getOrElse(1) { "" }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("差出人") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("はがきの左下に差出人を入れる", Modifier.weight(1f))
                    Switch(show, { show = it })
                }
                Text("年賀状で裏面に差出人を書くときはオフに", fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(family, { family = it }, Modifier.weight(1f), label = { Text("姓") }, singleLine = true)
                    OutlinedTextField(given, { given = it }, Modifier.weight(1f), label = { Text("名") }, singleLine = true)
                }
                OutlinedTextField(joint, { joint = it }, Modifier.fillMaxWidth(), label = { Text("連名（名だけ。「、」で区切る）") })
                OutlinedTextField(postal, { postal = it }, Modifier.fillMaxWidth(), label = { Text("郵便番号") }, singleLine = true)
                OutlinedTextField(l1, { l1 = it }, Modifier.fillMaxWidth(), label = { Text("住所（番地まで）") })
                OutlinedTextField(l2, { l2 = it }, Modifier.fillMaxWidth(), label = { Text("住所の2行目（建物・部屋）") })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                store.sender = Sender(show, postal.trim(), listOf(l1.trim(), l2.trim()).filter { it.isNotEmpty() }, family.trim(), given.trim(), Atena.parseJoint(joint))
                onDismiss()
            }) { Text("決める") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("やめる") } },
    )
}

/** 見本（1枚ずつめくる）・ずれの直し・印刷・PDF */
@Composable
private fun PreviewPane(list: List<Atena>, store: PrintStore, title: String, c: Ios, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)
    var ox by remember { mutableFloatStateOf(store.offsetX) }
    var oy by remember { mutableFloatStateOf(store.offsetY) }
    val sender = remember { store.sender }
    var font by remember { mutableStateOf(store.font) }
    var fonts by remember { mutableStateOf(Postcard.fonts(ctx)) }
    // フォントを足す（本人が持っている .ttf / .otf。アプリの中に写す）
    val addFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val id = withContext(Dispatchers.IO) {
                runCatching {
                    val name = ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "font.ttf"
                    val dir = java.io.File(ctx.filesDir, "fonts").apply { mkdirs() }
                    val f = java.io.File(dir, name.replace(Regex("[/\\\\]"), "_"))
                    ctx.contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
                    android.graphics.Typeface.createFromFile(f)   // 読めないファイルならここで失敗
                    "file:${f.name}"
                }.getOrNull()
            }
            if (id == null) Toast.makeText(ctx, "フォントを読めませんでした（.ttf か .otf を選んでください）", Toast.LENGTH_LONG).show()
            else { fonts = Postcard.fonts(ctx); font = id; store.font = id }
        }
    }
    val pager = rememberPagerState { list.size }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { PrintDoc.write(ctx, list, sender, ox, oy, it, font) } }.isSuccess }
            Toast.makeText(ctx, if (ok) "PDF を保存しました（${list.size}枚）" else "PDF を保存できませんでした", Toast.LENGTH_SHORT).show()
        }
    }
    Column(Modifier.fillMaxSize().background(c.grouped).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("< 戻る") }
            Text("見本 ${pager.currentPage + 1} / ${list.size}", Modifier.weight(1f), textAlign = TextAlign.Center, color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(72.dp))
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
            val a = list[i]
            var bmp by remember(a, ox, oy, font) { mutableStateOf<android.graphics.Bitmap?>(null) }
            LaunchedEffect(a, ox, oy, font) { bmp = withContext(Dispatchers.Default) { Postcard.preview(ctx, a, sender, 800, ox, oy, font) } }
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                bmp?.let { Image(it.asImageBitmap(), "はがきの見本", Modifier.fillMaxHeight().aspectRatio(Postcard.W / Postcard.H).border(0.5.dp, c.line)) }
            }
        }
        // フォント
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("フォント", color = c.label, fontSize = 15.sp)
            fonts.forEach { (id, name) -> FilterChip(font == id, onClick = { font = id; store.font = id }, label = { Text(name, maxLines = 1) }) }
            AssistChip(onClick = { addFont.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-otf", "application/vnd.ms-opentype", "application/octet-stream")) },
                label = { Text("＋ 足す") })
        }
        Text("赤い枠は見本だけで、印刷されません。ずれるときは試し刷りして直します", Modifier.padding(horizontal = 16.dp), color = c.sub, fontSize = 12.sp)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("ずれの直し", color = c.label, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Nudge("←", c) { ox -= 0.5f; store.offsetX = ox }
            Nudge("→", c) { ox += 0.5f; store.offsetX = ox }
            Nudge("↑", c) { oy -= 0.5f; store.offsetY = oy }
            Nudge("↓", c) { oy += 0.5f; store.offsetY = oy }
            Text("%+.1f, %+.1f mm".format(ox, oy), color = c.sub, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { save.launch("宛名_$title.pdf") }, modifier = Modifier.weight(1f)) { Text("PDF で保存") }
            Button(onClick = { PrintDoc.print(ctx, list, sender, ox, oy, "宛名_$title", font) }, modifier = Modifier.weight(1f)) { Text("印刷する") }
        }
    }
}

@Composable
private fun Nudge(t: String, c: Ios, onClick: () -> Unit) {
    Text(t, Modifier.padding(horizontal = 2.dp).size(36.dp).clip(CircleShape).background(c.card).clickable(onClick = onClick).wrapContentSize(),
        color = c.blue, fontSize = 17.sp)
}
