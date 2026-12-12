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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UploadFile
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
import io.github.barista9409.meishi.print.ContactWrite
import io.github.barista9409.meishi.print.Nenga
import io.github.barista9409.meishi.print.NengaImport
import io.github.barista9409.meishi.print.NengaRow
import io.github.barista9409.meishi.print.TableFile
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
    // 送り主（家族・仕事など）。送り主ごとに差出人・送り先のラベル・年の記録を分ける
    var senderIdx by rememberSaveable { mutableIntStateOf(store.current) }
    var senders by remember { mutableStateOf(store.senders) }
    val profile = if (senderIdx == 0) null else senders.getOrNull(senderIdx)?.profile
    var label by rememberSaveable { mutableStateOf(store.sender.label) }
    var people by remember { mutableStateOf<List<ContactsReader.Person>?>(null) }
    val cards by vm.all.collectAsState()
    var version by remember { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) { people = withContext(Dispatchers.IO) { runCatching { if (ContactsReader.canRead(ctx)) ContactsReader(ctx).all() else null }.getOrNull() } }

    val labels: Map<String, Int> = remember(source, people, cards) {
        linkedMapOf(ALL to (if (source == 0) people.orEmpty().size else cards.size)) +
            (if (source == 0) people.orEmpty().flatMap { it.labels } else cards.flatMap { it.tagList }).groupingBy { it }.eachCount()
    }
    // 年賀状の年（10月からは次の年）と、一覧の絞り方
    val today = remember { java.time.LocalDate.now() }
    var year by rememberSaveable { mutableIntStateOf(Nenga.defaultYear(today.year, today.monthValue)) }
    var kind by rememberSaveable { mutableStateOf(if (today.monthValue in 1..2 && today.dayOfMonth > 7 || today.monthValue == 2) Nenga.Kind.KANCHU else Nenga.Kind.NENGA) }
    var filter by rememberSaveable { mutableStateOf(Nenga.Filter.of(kind).first()) }
    var base by remember { mutableStateOf<List<Atena>>(emptyList()) }
    LaunchedEffect(source, label, people, cards) {
        base = if (label == null) emptyList() else withContext(Dispatchers.IO) {
            runCatching {
                if (source == 0) Sources.fromContacts(ctx, people.orEmpty().filter { label == ALL || label in it.labels })
                else Sources.fromCards(cards.filter { label == ALL || label in it.tagList })
            }.getOrDefault(emptyList())
        }.sortedWith(compareBy({ it.problems.isEmpty() }, { it.label }))
    }
    val list = remember(base, version, year, filter, profile) { base.filter { filter.keep(Nenga.status(it.labels, year, profile)) }.map { it to store.fix(it.key) } }
    // 喪中の人には年賀状を出さない（寒中見舞いで出す）
    fun blocked(a: Atena) = kind == Nenga.Kind.NENGA && Nenga.status(a.labels, year).mourn
    val chosen = list.filter { (a, f) -> f?.skip != true && !blocked(a) }.map { (a, f) -> a.with(f) }
    val sentLabel = if (kind == Nenga.Kind.NENGA) Nenga.sent(year, profile) else Nenga.kanchu(year, profile)

    /** 年の記録（ラベル）を付け外す。連絡先はメモのハッシュタグ、名刺はタグ */
    fun mark(targets: List<Atena>, l: String, on: Boolean) = scope.launch {
        withContext(Dispatchers.IO) {
            runCatching {
                if (source == 0) io.github.barista9409.meishi.contacts.Labels(ctx).set(targets.map { it.contactId }.filter { it != 0L }, l, on)
                else targets.forEach { t -> cards.firstOrNull { "n:${it.uid}" == t.key }?.let { card ->
                    val now = if (on) card.tagList + l else card.tagList - l
                    if (now != card.tagList) vm.save(card.copy(tags = io.github.barista9409.meishi.data.Card.joinTags(now)))
                } }
            }
        }
        if (source == 0) reload++
        io.github.barista9409.meishi.sync.SyncWorker.requestSoon(ctx)
    }

    // Excel・CSV の取り込み
    var importing by remember { mutableStateOf<List<NengaImport.Item>?>(null) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val items = withContext(Dispatchers.IO) {
                runCatching {
                    val rows = NengaRow.parse(TableFile.read(ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }), profile)
                    NengaImport(ctx).plan(rows, people.orEmpty())
                }.getOrNull()
            }
            if (items.isNullOrEmpty()) Toast.makeText(ctx, "読めませんでした。1行目に「姓」「郵便番号」「住所」などの見出しがある .xlsx か .csv を選んでください", Toast.LENGTH_LONG).show()
            else importing = items
        }
    }

    var pick by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Atena?>(null) }
    var senderOpen by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }

    if (preview && chosen.isNotEmpty()) { PreviewPane(chosen, store, label.orEmpty(), c, sentLabel, onMarkSent = { mark(chosen, sentLabel, true) }) { preview = false }; return }
    importing?.let { items -> ImportPane(items, year, c, onDismiss = { importing = null }) { create, acc ->
        importing = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { NengaImport(ctx).apply(items, create, acc) }.getOrNull() }
            Toast.makeText(ctx, if (r == null) "取り込めませんでした" else "取り込みました：記録 ${r.updated}人・住所を埋めた ${r.filled}人・新しく作った ${r.created}人", Toast.LENGTH_LONG).show()
            reload++; version++
            io.github.barista9409.meishi.sync.SyncWorker.requestSoon(ctx)
        }
    }; return }

    editing?.let { a ->
        AtenaEditor(a, store.fix(a.key), store, c, if (source == 0) "連絡先" else "名刺", onDismiss = { editing = null },
            onReset = { val f = store.fix(a.key); store.setFix(a.key, if (f?.skip == true) Atena.Fix(skip = true) else null); editing = null; version++ }) { edited, toSource ->
            val skip = store.fix(a.key)?.skip ?: false
            editing = null
            if (!toSource) { store.setFix(a.key, a.diff(edited, skip)); version++; return@AtenaEditor }
            // 連絡先・名刺も直す：もとの側に書き、宛名印刷だけのもの（敬称・連名・所属先を入れるか）だけ覚えておく
            val printOnly = a.diff(edited, skip)?.let { Atena.Fix(honorific = it.honorific, joint = it.joint, showOrg = it.showOrg, skip = skip) }
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        if (source == 0) ContactWrite.apply(ctx, a, edited)
                        else cards.firstOrNull { "n:${it.uid}" == a.key }?.let { card ->
                            vm.save(card.copy(name = listOf(edited.family, edited.given).filter { it.isNotBlank() }.joinToString(" "), company = edited.company,
                                department = edited.department, postalCode = edited.postal, address = edited.address.joinToString(" "))); true
                        } ?: false
                    }.getOrDefault(false)
                }
                if (ok) {
                    store.setFix(a.key, printOnly)
                    if (source == 0) io.github.barista9409.meishi.sync.SyncWorker.requestSoon(ctx)
                    reload++
                } else {
                    store.setFix(a.key, a.diff(edited, skip))
                    Toast.makeText(ctx, "連絡先を直せなかったので、宛名印刷だけに覚えました（読むだけのアカウントかもしれません）", Toast.LENGTH_LONG).show()
                }
                version++
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding()) {
        // 見出しは連絡先・名刺のタブと同じ位置（上に 8dp あけて左 16dp）。歯車は右に重ねる
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth()) {
            Text("宛名印刷", Modifier.padding(horizontal = 16.dp), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = c.label)
            Row(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)) {
                IconButton(onClick = { if (people == null) Toast.makeText(ctx, "連絡先を読む許可がありません", Toast.LENGTH_SHORT).show()
                    else pickFile.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "text/csv", "text/comma-separated-values", "application/octet-stream", "*/*")) }) {
                    Icon(Icons.Default.UploadFile, "年賀状リスト（Excel・CSV）を取り込む", tint = c.blue)
                }
                IconButton(onClick = { senderOpen = true }) { Icon(Icons.Default.Settings, "送り主（差出人）の設定", tint = c.blue) }
            }
        }
        // だれとして・何年の・何を出すか
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            var senderMenu by remember { mutableStateOf(false) }
            var yearMenu by remember { mutableStateOf(false) }
            Box {
                MenuPill("送り主：" + (senders.getOrNull(senderIdx)?.profile ?: ""), c) { senderMenu = true }
                DropdownMenu(senderMenu, { senderMenu = false }) {
                    senders.forEachIndexed { i, sd -> DropdownMenuItem({ Text(sd.profile.ifEmpty { "（名前なし）" }) }, onClick = {
                        senderMenu = false; senderIdx = i; store.current = i; label = sd.label
                    }) }
                    HorizontalDivider()
                    DropdownMenuItem({ Text("＋ 送り主を足す（仕事用など）") }, onClick = {
                        senderMenu = false
                        val base0 = store.sender
                        store.senders = store.senders + Sender(profile = "仕事", show = base0.show, postal = base0.postal, address = base0.address, family = base0.family, given = base0.given)
                        senders = store.senders; senderIdx = senders.lastIndex; store.current = senderIdx; label = null; senderOpen = true
                    })
                }
            }
            Box {
                MenuPill("${year}年", c) { yearMenu = true }
                DropdownMenu(yearMenu, { yearMenu = false }) {
                    (today.year - 3..today.year + 1).reversed().forEach { y -> DropdownMenuItem({ Text("${y}年") }, onClick = { year = y; yearMenu = false }) }
                }
            }
            Nenga.Kind.entries.forEach { k -> Pill(k.title, kind == k, c) { if (kind != k) { kind = k; filter = Nenga.Filter.of(k).first() } } }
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
        if (label != null) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            var filterMenu by remember { mutableStateOf(false) }
            Box {
                MenuPill(filter.title, c) { filterMenu = true }
                DropdownMenu(filterMenu, { filterMenu = false }) {
                    Nenga.Filter.of(kind).forEach { f -> DropdownMenuItem({ Text(f.title) }, onClick = { filter = f; filterMenu = false }) }
                }
            }
            Text("${list.size}人", color = c.sub, fontSize = 13.sp)
        }
        // 今の時期にすること
        Text(Nenga.season(today.monthValue, today.dayOfMonth), Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp), color = c.sub, fontSize = 12.sp)
        when {
            label == null -> Hint(c, "送り先のラベルを選んでください（例：年賀状）。" +
                if (source == 0 && people == null) "\n連絡先を読む許可がないときは、連絡先のタブで許可してください" else "")
            base.isEmpty() -> Hint(c, "「$label」の${if (source == 0) "連絡先" else "名刺"}はありません")
            list.isEmpty() -> Hint(c, "${year}年で「${filter.title}」の人はいません")
            else -> {
                val warn = list.count { (a, f) -> f?.skip != true && a.with(f).problems.isNotEmpty() }
                if (warn > 0) Text("⚠ $warn 件は住所か郵便番号が足りません。押して直すか、チェックを外してください", Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    color = Color(0xFFFF9500), fontSize = 13.sp)
                LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    items(list, key = { it.first.key }) { (a0, f) ->
                        val a = a0.with(f)
                        val st = Nenga.status(a0.labels, year, profile)
                        val on = f?.skip != true && !blocked(a0)
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(10.dp)).background(c.card).clickable { editing = a0 }
                            .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(24.dp).clip(CircleShape).background(if (on) c.blue else Color.Transparent)
                                .then(if (on) Modifier else Modifier.border(1.5.dp, c.sub, CircleShape))
                                .clickable(enabled = !blocked(a0)) { store.setFix(a0.key, (f ?: Atena.Fix()).copy(skip = on)); version++ }, contentAlignment = Alignment.Center) {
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
                            // その年の記録：送った・届いた・喪中（押して付け外し）
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                if (kind == Nenga.Kind.NENGA) Mark("送った", st.sent, c.blue, c) { mark(listOf(a0), Nenga.sent(year, profile), !st.sent) }
                                else Mark("寒中", st.kanchu, c.blue, c) { mark(listOf(a0), Nenga.kanchu(year, profile), !st.kanchu) }
                                Mark("届いた", st.got, Color(0xFF34C759), c) { mark(listOf(a0), Nenga.got(year, profile), !st.got) }
                                Mark("喪中", st.mourn, Color(0xFF8E8E93), c) { mark(listOf(a0), Nenga.mourn(year), !st.mourn) }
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
        editable = false) { pick = false; label = it; store.sender = store.sender.copy(label = it); senders = store.senders }
    if (senderOpen) SenderDialog(store, canDelete = senderIdx > 0, onDelete = {
        store.senders = store.senders.filterIndexed { i, _ -> i != senderIdx }; senders = store.senders; senderIdx = 0; store.current = 0; label = store.sender.label; senderOpen = false
    }, onDismiss = { senderOpen = false; senders = store.senders })
}

/** ラベル「すべて」の代わり（連絡先・名刺の全員） */
private const val ALL = "すべての人"

@Composable
private fun MenuPill(text: String, c: Ios, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(c.fill).clickable(onClick = onClick).padding(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = c.label, fontSize = 14.sp, maxLines = 1)
        Icon(Icons.Default.ArrowDropDown, null, Modifier.size(18.dp), tint = c.label)
    }
}

/** 年の記録の小さな印（付いていれば色つき） */
@Composable
private fun Mark(text: String, on: Boolean, color: Color, c: Ios, onClick: () -> Unit) {
    Text(text, Modifier.clip(RoundedCornerShape(6.dp)).background(if (on) color else Color.Transparent)
        .then(if (on) Modifier else Modifier.border(1.dp, c.line, RoundedCornerShape(6.dp))).clickable(onClick = onClick)
        .padding(horizontal = 6.dp, vertical = 1.dp), color = if (on) Color.White else c.sub, fontSize = 11.sp)
}

/** 取り込みの確かめ：連絡先にある人は記録と空の住所を入れ、ない人は選んだ人だけ作る */
@Composable
private fun ImportPane(items: List<NengaImport.Item>, year: Int, c: Ios, onDismiss: () -> Unit, onDone: (Set<Int>, io.github.barista9409.meishi.contacts.DeviceContacts.Acc?) -> Unit) {
    val ctx = LocalContext.current
    BackHandler(onBack = onDismiss)
    val accounts = remember { runCatching { io.github.barista9409.meishi.contacts.DeviceContacts(ctx).accounts().values.toList() }.getOrDefault(emptyList()) }
    var acc by remember { mutableStateOf(accounts.firstOrNull { it.type == io.github.barista9409.meishi.contacts.ContactsSync.GOOGLE } ?: accounts.firstOrNull()) }
    var create by remember { mutableStateOf(setOf<Int>()) }
    val found = items.withIndex().filter { it.value.person != null }
    val missing = items.withIndex().filter { it.value.person == null }
    val years = items.flatMap { it.row.records }.distinct().sorted()
    Column(Modifier.fillMaxSize().background(c.grouped).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDismiss) { Text("やめる") }
            Text("年賀状リストの取り込み", Modifier.weight(1f), textAlign = TextAlign.Center, color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { onDone(create, acc) }) { Text("取り込む", fontWeight = FontWeight.Bold) }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            item {
                Text("${items.size}人を読みました。付ける記録：" + years.joinToString("・").ifEmpty { "なし（年の列がありません）" }, color = c.sub, fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 8.dp))
                Text("連絡先にある人（${found.size}人）", color = c.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                Text("記録をラベルにし、郵便番号・住所が空なら埋めます。連名は宛名印刷に覚えます。住所が違うときは書きかえません", color = c.sub, fontSize = 12.sp)
            }
            items(found.size) { k ->
                val it = found[k].value
                Column(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(8.dp)).background(c.card).padding(10.dp)) {
                    Text(it.row.name + if (it.byAddress) "　→ ${it.person!!.name}（住所が同じ）" else "", color = c.label, fontSize = 15.sp)
                    val note = when {
                        it.atena?.address.isNullOrEmpty() && it.row.address.isNotEmpty() -> "住所を入れる"
                        it.addressDiffers -> "住所が違う（リスト：${it.row.address}）"
                        else -> null
                    }
                    if (note != null) Text(note, color = if (it.addressDiffers) Color(0xFFFF9500) else c.sub, fontSize = 12.sp)
                }
            }
            item {
                Text("連絡先にない人（${missing.size}人）", color = c.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp))
                Text("チェックした人だけ、新しく連絡先に作ります", color = c.sub, fontSize = 12.sp)
                if (missing.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { create = missing.map { it.index }.toSet() }) { Text("全部選ぶ") }
                    TextButton(onClick = { create = emptySet() }) { Text("全部外す") }
                }
                if (create.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("入れる先", color = c.label, fontSize = 13.sp)
                    accounts.forEach { a -> FilterChip(acc == a, onClick = { acc = a }, label = { Text(a.label) }) }
                }
            }
            items(missing.size) { k ->
                val (i, it) = missing[k]
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(8.dp)).background(c.card)
                    .clickable { create = if (i in create) create - i else create + i }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(i in create, { create = if (i in create) create - i else create + i })
                    Column(Modifier.weight(1f)) {
                        Text(it.row.name, color = c.label, fontSize = 15.sp)
                        Text(listOf(it.row.postal.takeIf { s -> s.isNotEmpty() }?.let { s -> "〒$s" }, it.row.address).filterNotNull().joinToString(" "), color = c.sub, fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun Hint(c: Ios, text: String) {
    Text(text, Modifier.fillMaxWidth().padding(32.dp), color = c.sub, fontSize = 15.sp, textAlign = TextAlign.Center)
}

/**
 * 1人分の宛名を直す画面。上に見本（打つたびに変わる）、下に全部の項目。
 * 名前・所属先・郵便番号・住所は「宛名印刷だけ」か「連絡先（名刺）も直す」かを選べる。敬称・連名・所属先を入れるかは宛名印刷だけのもの
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AtenaEditor(a: Atena, f: Atena.Fix?, store: PrintStore, c: Ios, sourceName: String, onDismiss: () -> Unit,
                        onReset: () -> Unit, onDone: (edited: Atena, toSource: Boolean) -> Unit) {
    val ctx = LocalContext.current
    BackHandler(onBack = onDismiss)
    val now = remember(a, f) { a.with(f) }
    var family by remember { mutableStateOf(now.family) }
    var given by remember { mutableStateOf(now.given) }
    var hon by remember { mutableStateOf(now.honorific) }
    var joint by remember { mutableStateOf(now.joint) }
    var newJoint by remember { mutableStateOf("") }
    var org by remember { mutableStateOf(now.showOrg) }
    var company by remember { mutableStateOf(now.company) }
    var dept by remember { mutableStateOf(now.department) }
    var postal by remember { mutableStateOf(now.postal) }
    var l1 by remember { mutableStateOf(now.address.getOrElse(0) { "" }) }
    var l2 by remember { mutableStateOf(now.address.getOrElse(1) { "" }) }
    var toSource by remember { mutableStateOf(store.toSource) }
    val edited = now.copy(family = family.trim(), given = given.trim(), honorific = hon, joint = (joint + Atena.parseJoint(newJoint)).distinct(), showOrg = org,
        company = company.trim(), department = dept.trim(), postal = postal.trim(), address = listOf(l1.trim(), l2.trim()).filter { it.isNotEmpty() })
    // もとの連絡先・名刺に書ける項目を変えたか
    val sourceChanged = a.diff(edited)?.touchesSource == true
    val sender = remember { store.sender }
    val font = remember { store.font }
    var bmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(edited) {
        kotlinx.coroutines.delay(150)
        bmp = withContext(Dispatchers.Default) { Postcard.preview(ctx, edited, sender, 700, store.offsetX, store.offsetY, font) }
    }
    Column(Modifier.fillMaxSize().background(c.grouped).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDismiss) { Text("やめる") }
            Text(a.label, Modifier.weight(1f), textAlign = TextAlign.Center, color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = { onDone(edited, toSource && sourceChanged) }) { Text("保存", fontWeight = FontWeight.Bold) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // 見本
            Box(Modifier.fillMaxWidth().height(300.dp).padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                bmp?.let { Image(it.asImageBitmap(), "この人の見本", Modifier.fillMaxHeight().aspectRatio(Postcard.W / Postcard.H).border(0.5.dp, c.line)) }
            }
            val warn = edited.problems
            if (warn.isNotEmpty()) Text("⚠ " + warn.joinToString("・"), Modifier.padding(horizontal = 16.dp), color = Color(0xFFFF9500), fontSize = 13.sp)

            Section("名前", c) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(family, { family = it }, Modifier.weight(1f), label = { Text("姓") }, singleLine = true)
                    OutlinedTextField(given, { given = it }, Modifier.weight(1f), label = { Text("名") }, singleLine = true)
                }
                // 姓と名がつながっているとき：区切る場所を押すだけで分ける
                val joined = (family + given).replace(Regex("[ 　]"), "")
                if (given.isBlank() && joined.length in 2..8 && !Atena.looksOrg(joined)) {
                    Text("姓と名が分かれていません。区切る場所を選んでください", color = c.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1 until joined.length).forEach { i ->
                            AssistChip(onClick = { family = joined.substring(0, i); given = joined.substring(i) }, label = { Text(joined.substring(0, i) + "｜" + joined.substring(i)) })
                        }
                    }
                }
            }
            Section("敬称", c) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("様", "御中", "殿", "先生", "御一同様", "御家族様").forEach { h -> FilterChip(hon == h, onClick = { hon = h }, label = { Text(h) }) }
                }
            }
            Section("連名（同じはがきに並べる人）", c) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    joint.forEach { j -> InputChip(true, onClick = { joint = joint - j }, label = { Text(j) },
                        trailingIcon = { Icon(Icons.Default.Close, "外す", Modifier.size(16.dp)) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newJoint, { newJoint = it }, Modifier.weight(1f), label = { Text("名を足す（姓が違う人は「姓 名」）") }, singleLine = true)
                    TextButton(onClick = { joint = (joint + Atena.parseJoint(newJoint)).distinct(); newJoint = "" }, enabled = newJoint.isNotBlank()) { Text("足す") }
                }
            }
            Section("所属先", c) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("宛名に入れる（自宅あてなら外す）", Modifier.weight(1f), color = c.label)
                    Switch(org, { org = it })
                }
                if (org) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(company, { company = it }, Modifier.weight(1f), label = { Text("会社など") }, singleLine = true)
                    OutlinedTextField(dept, { dept = it }, Modifier.weight(1f), label = { Text("部署") }, singleLine = true)
                }
            }
            Section("住所", c) {
                OutlinedTextField(postal, { postal = it }, Modifier.width(180.dp), label = { Text("郵便番号") }, singleLine = true, placeholder = { Text("100-0001") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                OutlinedTextField(l1, { l1 = it }, Modifier.fillMaxWidth(), label = { Text("住所（番地まで）") })
                OutlinedTextField(l2, { l2 = it }, Modifier.fillMaxWidth(), label = { Text("2行目（建物・部屋）") })
            }
            if (sourceChanged) Section("直す先", c) {
                listOf(false to "宛名印刷だけ（$sourceName はそのまま）", true to "$sourceName も直す").forEach { (v, t) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { toSource = v; store.toSource = v }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(toSource == v, { toSource = v; store.toSource = v }); Text(t, color = c.label)
                    }
                }
                Text(if (toSource) "名前・所属先・住所を$sourceName に書きます。敬称・連名は宛名印刷だけに残ります"
                     else "宛名印刷だけの直しは$sourceName の画面の「宛名印刷」にも出ます", color = c.sub, fontSize = 12.sp)
            }
            Text("直した分は覚えておき、次に印刷するときも使います（端末の中だけ）", Modifier.padding(16.dp), color = c.sub, fontSize = 12.sp)
            if (f != null && f != Atena.Fix(skip = f.skip)) TextButton(onClick = onReset, modifier = Modifier.padding(horizontal = 8.dp)) { Text("宛名印刷だけの直しを消して、もとに戻す", color = Color(0xFFFF3B30)) }
        }
    }
}

@Composable
private fun Section(title: String, c: Ios, content: @Composable ColumnScope.() -> Unit) {
    Text(title, Modifier.padding(start = 32.dp, top = 16.dp, bottom = 4.dp), color = c.sub, fontSize = 13.sp)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(10.dp)).background(c.card).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
}

/** 差出人（はがきの左下）と、印刷のずれの直し */
@Composable
private fun SenderDialog(store: PrintStore, canDelete: Boolean, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val s = remember { store.sender }
    var profile by remember { mutableStateOf(s.profile) }
    var show by remember { mutableStateOf(s.show) }
    var family by remember { mutableStateOf(s.family) }
    var given by remember { mutableStateOf(s.given) }
    var joint by remember { mutableStateOf(s.joint.joinToString("、")) }
    var postal by remember { mutableStateOf(s.postal) }
    var l1 by remember { mutableStateOf(s.address.getOrElse(0) { "" }) }
    var l2 by remember { mutableStateOf(s.address.getOrElse(1) { "" }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("送り主") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(profile, { profile = it }, Modifier.fillMaxWidth(), label = { Text("呼び名（家族・仕事など）") }, singleLine = true,
                    supportingText = { Text(if (canDelete) "記録のラベルは「年賀2026・${profile.trim()}」のようになります。あとで名前を変えると前の記録とつながりません" else "いつもの送り主。記録のラベルは「年賀2026」") })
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
                store.sender = Sender(profile.trim().replace(Regex("[\\s#]"), "").ifEmpty { "いつもの" }, s.label, show, postal.trim(), listOf(l1.trim(), l2.trim()).filter { it.isNotEmpty() },
                    family.trim(), given.trim(), Atena.parseJoint(joint))
                onDismiss()
            }) { Text("決める") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("やめる") } },
    )
}

/** 見本（1枚ずつめくる）・ずれの直し・印刷・PDF */
@Composable
private fun PreviewPane(list: List<Atena>, store: PrintStore, title: String, c: Ios, sentLabel: String, onMarkSent: () -> Unit, onBack: () -> Unit) {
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
        // 刷り終わったら、この人たちに「送った」の記録を付ける
        var marked by remember { mutableStateOf(false) }
        TextButton(onClick = { onMarkSent(); marked = true; Toast.makeText(ctx, "${list.size}人に「${sentLabel}」を付けました", Toast.LENGTH_SHORT).show() },
            enabled = !marked, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp)) {
            Text(if (marked) "「${sentLabel}」を付けました" else "刷り終わったら：この${list.size}人に「${sentLabel}」（送った）を付ける")
        }
    }
}

@Composable
private fun Nudge(t: String, c: Ios, onClick: () -> Unit) {
    Text(t, Modifier.padding(horizontal = 2.dp).size(36.dp).clip(CircleShape).background(c.card).clickable(onClick = onClick).wrapContentSize(),
        color = c.blue, fontSize = 17.sp)
}
