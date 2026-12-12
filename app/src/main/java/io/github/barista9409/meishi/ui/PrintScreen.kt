package io.github.barista9409.meishi.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.automirrored.filled.ArrowBackIos
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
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
import io.github.barista9409.meishi.print.Book
import io.github.barista9409.meishi.print.BookStore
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
 * 宛名印刷（下のタブ）。帳面は年ごとに1冊（その年の送り先の一覧）。
 * 1人ごとに自由なラベル（年賀状・寒中見舞い・喪中・家族・仕事 など）を付け、ラベルごとに「送った」「届いた」を付ける。
 * 刷るときは「送るラベル」と絞り込むラベルを選び、差出人はその組み合わせごとに覚える。
 * 一年の流れ：去年の帳面から今年の帳面を作る → 年賀状を刷る → 届いたら印を付けて返事 → 喪中の人と遅れた返事に寒中見舞い
 */
@Composable
fun PrintScreen(vm: MainViewModel) {
    val c = ios()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { PrintStore(ctx) }
    val bookStore = remember { BookStore(ctx) }
    var books by remember { mutableStateOf(bookStore.all()) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var people by remember { mutableStateOf<List<ContactsReader.Person>?>(null) }
    val cards by vm.all.collectAsState()
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) { people = withContext(Dispatchers.IO) { runCatching { if (ContactsReader.canRead(ctx)) ContactsReader(ctx).all() else null }.getOrNull() } }
    // 同期で帳面が変わったときのために、画面に戻るたびに読み直す
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { books = bookStore.all(); onPauseOrDispose { } }
    fun save(b: Book) { bookStore.save(b); books = bookStore.all() }

    // 前の版でラベル（年賀2026・年賀2026着・喪中2026）にしていた記録を帳面に移す（一度だけ）
    LaunchedEffect(people) {
        val ps = people ?: return@LaunchedEffect
        val moved = withContext(Dispatchers.IO) { runCatching { migrateLabels(ctx, ps, bookStore) }.getOrDefault(0) }
        if (moved > 0) { books = bookStore.all(); reload++; Toast.makeText(ctx, "年賀状のラベルを帳面に移しました（$moved 年分）", Toast.LENGTH_LONG).show() }
    }

    val open = books.firstOrNull { it.id == openId }
    if (open != null) {
        YearScreen(open, people, vm, store, c, onSave = ::save, onReload = { reload++ }, onDelete = { bookStore.delete(open.id); books = bookStore.all(); openId = null }) { openId = null }
        return
    }

    var creating by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf<List<NengaImport.Item>?>(null) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val items = withContext(Dispatchers.IO) {
                runCatching {
                    val rows = NengaRow.parse(TableFile.read(ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }))
                    NengaImport(ctx).plan(rows, people.orEmpty())
                }.getOrNull()
            }
            if (items.isNullOrEmpty()) Toast.makeText(ctx, "読めませんでした。1行目に「姓」「郵便番号」「住所」などの見出しがある .xlsx か .csv を選んでください", Toast.LENGTH_LONG).show()
            else importing = items
        }
    }
    importing?.let { items ->
        ImportPane(items, books, c, onDismiss = { importing = null }) { create, acc, label ->
            importing = null
            scope.launch {
                val r = withContext(Dispatchers.IO) {
                    runCatching {
                        val r = NengaImport(ctx).apply(items, create, acc)
                        // 年ごとの帳面へ：年賀状に送った・届いた、喪中なら「喪中」、選んだラベル（家族 など）も付ける
                        val years = r.linked.flatMap { it.first.years.keys }.toSortedSet()
                        for (y in years) {
                            val marks = r.linked.mapNotNull { (row, e) -> row.years[y]?.let { m -> e?.let { it to m } } }
                            if (marks.isEmpty()) continue
                            bookStore.save(Book.merge(bookStore.ofYear(y), marks, Book.NENGA, listOfNotNull(label.takeIf { it.isNotBlank() })))
                        }
                        r
                    }.getOrNull()
                }
                books = bookStore.all(); reload++
                Toast.makeText(ctx, if (r == null) "取り込めませんでした" else "取り込みました：帳面に ${r.linked.count { it.second != null }}人・住所を埋めた ${r.filled}人・新しく作った ${r.created}人", Toast.LENGTH_LONG).show()
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding()) {
        // 見出しは連絡先・名刺のタブと同じ位置（上に 8dp あけて左 16dp）
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth()) {
            Text("宛名印刷", Modifier.padding(horizontal = 16.dp), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = c.label)
            IconButton(onClick = { if (people == null) Toast.makeText(ctx, "連絡先を読む許可がありません（連絡先のタブで許可してください）", Toast.LENGTH_SHORT).show()
                else pickFile.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "text/csv", "text/comma-separated-values", "application/octet-stream", "*/*")) },
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)) {
                Icon(Icons.Default.UploadFile, "年賀状リスト（Excel・CSV）を取り込む", tint = c.blue)
            }
        }
        val today = remember { java.time.LocalDate.now() }
        Text(Nenga.season(today.monthValue, today.dayOfMonth), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = c.sub, fontSize = 13.sp)
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            if (books.isEmpty()) item {
                Hint(c, "帳面はまだありません。\n「＋ 新しい年の帳面」で作り、送る人にラベル（年賀状・家族 など）を付けます。\n前に使っていた年賀状リスト（Excel）は右上から取り込めます")
            }
            items(books, key = { it.id }) { b ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp)).background(c.card).clickable { openId = b.id }
                    .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${b.title}（${b.entries.size}人）", color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        b.allLabels.filter { l -> b.entries.any { l in it.labels } }.forEach { l ->
                            val n = b.count(l)
                            Text("$l ${n.all}人" + listOfNotNull(n.sent.takeIf { it > 0 }?.let { "送った $it" }, n.got.takeIf { it > 0 }?.let { "届いた $it" })
                                .joinToString("・").let { if (it.isEmpty()) "" else "（$it）" }, color = c.sub, fontSize = 13.sp)
                        }
                    }
                    Text("›", color = c.sub, fontSize = 24.sp)
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
        Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text("＋ 新しい年の帳面") }
    }
    if (creating) NewBookDialog(books, people.orEmpty(), cards, c, onDismiss = { creating = false }) { b ->
        creating = false
        // もうある年なら、その年の帳面に足す
        val have = books.firstOrNull { it.id == b.id }
        save(if (have == null) b else have.add(b.entries).copy(labels = (have.labels + b.labels).distinct())); openId = b.id
    }
}

/** 前の版のラベル（年賀2026・年賀2026着・喪中2026）をその年の帳面に移し、ラベルは消す。移した年の数 */
private fun migrateLabels(ctx: android.content.Context, people: List<ContactsReader.Person>, bookStore: BookStore): Int {
    val prefs = ctx.getSharedPreferences("print", android.content.Context.MODE_PRIVATE)
    if (prefs.getBoolean("labels_to_books", false)) return 0
    val re = Regex("^(年賀|喪中)(\\d{4})(着)?$")
    val hits = people.flatMap { p -> p.labels.mapNotNull { l -> re.find(l)?.let { m -> Triple(p, l, m) } } }
    val byYear = hits.groupBy { it.third.groupValues[2].toInt() }
    var n = 0
    for ((y, list) in byYear) {
        val marks = list.groupBy { it.first }.map { (p, ls) ->
            val kinds = ls.map { it.third.groupValues[1] + it.third.groupValues[3] }
            Book.Entry("c:${p.lookupKey}", p.name) to Nenga.Mark(sent = "年賀" in kinds, got = "年賀着" in kinds, mourn = "喪中" in kinds)
        }
        bookStore.save(Book.merge(bookStore.ofYear(y), marks)); n++
    }
    val labels = io.github.barista9409.meishi.contacts.Labels(ctx)
    hits.map { it.second }.distinct().forEach { runCatching { labels.delete(it) } }
    prefs.edit().putBoolean("labels_to_books", true).apply()
    return n
}

/** 帳面1冊（1年分）：ラベルで絞る・ラベルと送った・届いたを付ける・刷る */
@OptIn(ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun YearScreen(book: Book, people: List<ContactsReader.Person>?, vm: MainViewModel, store: PrintStore, c: Ios,
                       onSave: (Book) -> Unit, onReload: () -> Unit, onDelete: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)
    val cards by vm.all.collectAsState()
    var version by remember { mutableIntStateOf(0) }
    // 帳面の人を、今の連絡先・名刺から宛名にする（lookup キーで。見つからなければ名前で探す）
    var atenas by remember { mutableStateOf<Map<String, Atena>>(emptyMap()) }
    LaunchedEffect(book.entries.map { it.key }, people, cards) {
        val ps = people.orEmpty()
        val byLookup = ps.associateBy { "c:${it.lookupKey}" }
        val byName = ps.groupBy { Nenga.key(it.name) }
        val found = book.entries.filter { it.key.startsWith("c:") }.mapNotNull { e -> (byLookup[e.key] ?: byName[Nenga.key(e.name)]?.singleOrNull())?.let { e.key to it } }
        val map = withContext(Dispatchers.IO) {
            runCatching {
                val a = Sources.fromContacts(ctx, found.map { it.second }.distinct()).associateBy { it.contactId }
                val n = Sources.fromCards(cards.filter { cd -> book.entries.any { it.key == "n:${cd.uid}" } }).associateBy { it.key }
                found.mapNotNull { (k, p) -> a[p.id]?.let { k to it } }.toMap() + n
            }.getOrDefault(emptyMap())
        }
        atenas = map
        // 連絡先がつながり直して lookup キーが変わった人は、帳面の鍵を新しくする
        val renamed = found.filter { (k, p) -> k != "c:${p.lookupKey}" && book.entries.none { it.key == "c:${p.lookupKey}" } }
        if (renamed.isNotEmpty()) onSave(renamed.fold(book) { b, (k, p) -> b.update(k) { it.copy(key = "c:${p.lookupKey}", name = p.name) } })
    }
    val labels = book.allLabels
    var sel by rememberSaveable { mutableStateOf<String?>(null) }
    if (sel != null && sel !in labels) sel = null
    var filter by rememberSaveable { mutableStateOf(Book.Filter.ALL) }
    var editing by remember { mutableStateOf<Atena?>(null) }
    var menu by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Book.Entry?>(null) }
    var printing by remember { mutableStateOf(false) }
    var newLabelFor by remember { mutableStateOf<Collection<String>?>(null) }
    var arranging by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val fixes = remember(atenas, version) { atenas.mapValues { (_, a) -> a.with(store.fix(a.key)) } }

    if (printing) {
        PrintSetup(book, fixes, store, c, sel, onSave = onSave) { printing = false }
        return
    }
    editing?.let { a ->
        AtenaEditor(a, store.fix(a.key), store, store.sender, c, if (a.key.startsWith("c:")) "連絡先" else "名刺", onDismiss = { editing = null },
            onReset = { store.setFix(a.key, null); editing = null; version++ }) { edited, toSource ->
            editing = null
            if (!toSource) { store.setFix(a.key, a.diff(edited)); version++; return@AtenaEditor }
            // 連絡先・名刺も直す：もとの側に書き（連絡先なら Google の連絡先にも入る）、宛名印刷だけのもの（敬称・連名・所属先を入れるか）だけ覚えておく
            val printOnly = a.diff(edited)?.let { Atena.Fix(honorific = it.honorific, joint = it.joint, showOrg = it.showOrg) }
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        if (a.key.startsWith("c:")) ContactWrite.apply(ctx, a, edited)
                        else cards.firstOrNull { "n:${it.uid}" == a.key }?.let { card ->
                            vm.save(card.copy(name = listOf(edited.family, edited.given).filter { it.isNotBlank() }.joinToString(" "), company = edited.company,
                                department = edited.department, postalCode = edited.postal, address = edited.address.joinToString(" "))); true
                        } ?: false
                    }.getOrDefault(false)
                }
                if (ok) {
                    store.setFix(a.key, printOnly?.takeIf { it != Atena.Fix() })
                    io.github.barista9409.meishi.sync.SyncWorker.requestSoon(ctx)
                    onReload()
                } else {
                    store.setFix(a.key, a.diff(edited))
                    Toast.makeText(ctx, "連絡先を直せなかったので、宛名印刷だけに覚えました（読むだけのアカウントかもしれません）", Toast.LENGTH_LONG).show()
                }
                version++
            }
        }
        return
    }

    val list = book.entries.filter { e -> sel?.let { filter.keep(book, it, e) } ?: true }
    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.ArrowBackIos, null, Modifier.size(20.dp), tint = c.blue)
                Text("帳面", color = c.blue, fontSize = 17.sp)
            }
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "そのほか", tint = c.blue) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("表示中の${list.size}人にラベルを付ける") }, enabled = list.isNotEmpty(), onClick = { menu = false; newLabelFor = list.map { it.key } })
                    DropdownMenuItem(text = { Text("ラベルの名前を変える・消す") }, enabled = labels.isNotEmpty(), onClick = { menu = false; arranging = true })
                    DropdownMenuItem(text = { Text("この帳面を消す", color = Color(0xFFFF3B30)) }, onClick = { menu = false; confirmDelete = true })
                }
            }
        }
        Text("${book.title}の宛先", Modifier.padding(horizontal = 16.dp), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = c.label)
        // ラベルで絞る
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("全員 ${book.entries.size}", sel == null, c) { sel = null }
            labels.forEach { l -> Pill("$l ${book.entries.count { l in it.labels }}", sel == l, c) { sel = l; filter = Book.Filter.ALL } }
            Pill("＋ ラベル", false, c) { newLabelFor = emptyList() }
        }
        sel?.let { l ->
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Book.Filter.entries.forEach { f ->
                    val n = book.entries.count { f.keep(book, l, it) }
                    if (f == Book.Filter.ALL || n > 0 || filter == f) Pill("${f.title} $n", filter == f, c) { filter = f }
                }
            }
        }
        // 喪中の人・年賀状が届いたのに送っていない人には寒中見舞い
        val kanchu = book.kanchuCandidates()
        if (kanchu.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp).clip(RoundedCornerShape(10.dp)).background(c.card)
            .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("喪中の人・年賀状が届いたのに送っていない人が${kanchu.size}人います", Modifier.weight(1f), color = c.label, fontSize = 13.sp)
            TextButton(onClick = { onSave(book.setLabel(kanchu.map { it.key }, Book.KANCHU, true)); sel = Book.KANCHU; filter = Book.Filter.ALL }) { Text("寒中見舞いを付ける") }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            if (book.entries.isEmpty()) item { Hint(c, "まだ誰もいません。下の「＋ 人を足す」から足します") }
            items(list, key = { it.key }) { e ->
                val a = fixes[e.key]
                Column(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(10.dp)).background(c.card)
                    .combinedClickable(onClick = { if (a != null) editing = atenas[e.key] }, onLongClick = { removing = e })
                    .padding(horizontal = 12.dp, vertical = 10.dp)) {
                    val names = if (a == null) e.name else (listOf(listOf(a.family, a.given).filter { it.isNotBlank() }.joinToString(" ")) + a.joint).joinToString("・") + " " + a.honorific
                    Text(names, color = c.label, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (a == null) Text("連絡先が見つかりません（消されたか、名前が変わったかもしれません）", color = Color(0xFFFF9500), fontSize = 12.sp)
                    else {
                        val addr = (listOf(a.postal.takeIf { it.isNotBlank() }?.let { "〒$it" }) + a.address).filterNotNull().joinToString(" ")
                        if (addr.isNotBlank()) Text(addr, color = c.sub, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (a.problems.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Warning, null, Modifier.size(14.dp), tint = Color(0xFFFF9500))
                            Text(" " + a.problems.joinToString("・"), color = Color(0xFFFF9500), fontSize = 13.sp)
                        }
                    }
                    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        e.labels.forEach { l -> EntryLabel(book, e, l, c, onSave) }
                        AddLabelChip(book, e, c, onNew = { newLabelFor = listOf(e.key) }) { l -> onSave(book.setLabel(listOf(e.key), l, true)) }
                    }
                }
            }
        }
        val left = sel?.takeIf { it != Book.MOURN }?.let { book.toPrint(it).size }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { adding = true }, modifier = Modifier.weight(1f)) { Text("＋ 人を足す") }
            Button(onClick = { printing = true }, enabled = labels.any { it != Book.MOURN }, modifier = Modifier.weight(1.4f)) {
                Text(if (left != null) "${sel}を刷る（${left}枚）" else "刷る…", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (adding) AddPeopleSheet(book, people.orEmpty(), cards, sel, c, onDismiss = { adding = false }) { picked, ls, got ->
        adding = false
        var b = book.add(picked)
        ls.forEach { l -> b = b.setLabel(picked.map { it.key }, l, true) }
        if (got) ls.filter { it != Book.MOURN }.forEach { l -> b = b.mark(picked.map { it.key }, l, got = true) }
        onSave(b)
    }
    removing?.let { e ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("「${e.name}」を${book.title}の帳面から外しますか？") },
            text = { Text("連絡先は消えません。この年のラベルと送った・届いたは消えます") },
            confirmButton = { TextButton(onClick = { onSave(book.remove(e.key)); removing = null }) { Text("外す", color = Color(0xFFFF3B30)) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("やめる") } })
    }
    newLabelFor?.let { keys ->
        LabelNameDialog(if (keys.isEmpty()) "新しいラベル" else "${keys.size}人にラベルを付ける", "", labels.filter { l -> keys.isNotEmpty() && keys.any { k -> book.entries.first { it.key == k }.labels.none { it == l } } },
            c, onDismiss = { newLabelFor = null }, onDelete = null) { name ->
            newLabelFor = null
            onSave(if (keys.isEmpty()) book.copy(labels = (book.labels + name).distinct(), updatedAt = System.currentTimeMillis()) else book.setLabel(keys, name, true))
            if (keys.isEmpty()) sel = name
        }
    }
    if (arranging) LabelsDialog(book, c, onDismiss = { arranging = false }) { b -> onSave(b) }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("${book.title}の帳面を消しますか？") },
        text = { Text("この年のラベルと送った・届いたも消えます。連絡先は消えません") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("消す", color = Color(0xFFFF3B30)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("やめる") } })
}

/** 1人に付いたラベル。押すと送った・届いたを付けたり、ラベルを外したりできる */
@Composable
private fun EntryLabel(book: Book, e: Book.Entry, l: String, c: Ios, onSave: (Book) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val sent = l in e.sent; val got = l in e.got
    val color = when { l == Book.MOURN -> Color(0xFF8E8E93); sent -> c.blue; got -> Color(0xFF34C759); else -> Color.Transparent }
    Box {
        Text(l + listOfNotNull("送✓".takeIf { sent }, "届✓".takeIf { got }).joinToString(" ", prefix = " ").trimEnd(),
            Modifier.clip(RoundedCornerShape(6.dp)).background(color).then(if (color == Color.Transparent) Modifier.border(1.dp, c.line, RoundedCornerShape(6.dp)) else Modifier)
                .clickable { open = true }.padding(horizontal = 8.dp, vertical = 3.dp),
            color = if (color == Color.Transparent) c.label else Color.White, fontSize = 13.sp)
        DropdownMenu(open, { open = false }) {
            if (l != Book.MOURN) {
                DropdownMenuItem(text = { Text((if (sent) "✓ " else "　") + "送った") }, onClick = { open = false; onSave(book.mark(listOf(e.key), l, sent = !sent)) })
                DropdownMenuItem(text = { Text((if (got) "✓ " else "　") + "届いた") }, onClick = { open = false; onSave(book.mark(listOf(e.key), l, got = !got)) })
            }
            DropdownMenuItem(text = { Text("「$l」を外す", color = Color(0xFFFF3B30)) }, onClick = { open = false; onSave(book.setLabel(listOf(e.key), l, false)) })
        }
    }
}

/** 1人にラベルを足す小さなボタン */
@Composable
private fun AddLabelChip(book: Book, e: Book.Entry, c: Ios, onNew: () -> Unit, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Text("＋", Modifier.clip(RoundedCornerShape(6.dp)).border(1.dp, c.line, RoundedCornerShape(6.dp)).clickable { open = true }
            .padding(horizontal = 10.dp, vertical = 3.dp), color = c.blue, fontSize = 13.sp)
        DropdownMenu(open, { open = false }) {
            book.allLabels.filter { it !in e.labels }.forEach { l -> DropdownMenuItem(text = { Text(l) }, onClick = { open = false; onPick(l) }) }
            DropdownMenuItem(text = { Text("新しいラベル…", color = c.blue) }, onClick = { open = false; onNew() })
        }
    }
}

/** ラベルの名前を入れる（よく使うものはボタンで） */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LabelNameDialog(title: String, initial: String, have: List<String>, c: Ios, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val common = (have + listOf(Book.NENGA, Book.KANCHU, Book.MOURN, "喪中はがき", "暑中見舞い", "家族", "仕事", "親戚", "友人")).distinct()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("ラベル") }, singleLine = true)
                if (initial.isEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { common.forEach { l -> AssistChip(onClick = { name = l }, label = { Text(l) }) } }
                Text("「喪中」を付けた人は、年賀状を刷るときに外します", color = c.sub, fontSize = 12.sp)
                if (onDelete != null) TextButton(onClick = onDelete) { Text("このラベルを消す", color = Color(0xFFFF3B30)) }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(name.trim()) }, enabled = name.isNotBlank()) { Text("決める") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("やめる") } },
    )
}

/** この年のラベルの一覧：名前を変える・消す */
@Composable
private fun LabelsDialog(book: Book, c: Ios, onDismiss: () -> Unit, onSave: (Book) -> Unit) {
    var editing by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ラベル") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                book.allLabels.forEach { l ->
                    Row(Modifier.fillMaxWidth().clickable { editing = l }.padding(vertical = 10.dp)) {
                        Text(l, Modifier.weight(1f), color = c.label); Text("${book.entries.count { l in it.labels }}人", color = c.sub)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("閉じる") } },
    )
    editing?.let { l ->
        LabelNameDialog("「$l」", l, emptyList(), c, onDismiss = { editing = null }, onDelete = { editing = null; onSave(book.deleteLabel(l)) }) { name ->
            editing = null; if (name != l) onSave(book.renameLabel(l, name))
        }
    }
}

/**
 * 刷る：送るラベル（年賀状 など）と、絞り込むラベル（家族 など）を選ぶ。差出人はその組み合わせごとに覚える。
 * 刷る人を確かめて見本へ。刷り終わったら送るラベルに「送った」を付ける
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PrintSetup(book: Book, fixes: Map<String, Atena>, store: PrintStore, c: Ios, initial: String?, onSave: (Book) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val choices = book.allLabels.filter { it != Book.MOURN }
    var send by rememberSaveable { mutableStateOf(initial?.takeIf { it in choices } ?: choices.firstOrNull { Book.isNenga(it) } ?: choices.firstOrNull().orEmpty()) }
    var filters by remember { mutableStateOf(setOf<String>()) }
    var off by remember { mutableStateOf(setOf<String>()) }
    var senderEdit by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }
    // 本人が変えた差出人（この組み合わせで、まだ帳面に入れていないもの）
    var senderOverride by remember(send, filters) { mutableStateOf<Sender?>(null) }
    val sender = senderOverride ?: book.senderFor(send, filters) ?: book.senders.entries.firstOrNull { it.key.startsWith(send) }?.value ?: store.sender
    val targets = book.toPrint(send, filters)
    val picked = targets.filter { it.key !in off }
    val printList = picked.mapNotNull { fixes[it.key] }
    val title = "${book.year}年 " + (listOf(send) + filters.sorted()).joinToString("・")

    if (preview && printList.isNotEmpty()) {
        PreviewPane(printList, store, sender, title, c, "刷り終わったら：この${printList.size}人の「$send」に「送った」を付ける",
            onMarkSent = { onSave(book.withSender(send, filters, sender).mark(picked.filter { fixes.containsKey(it.key) }.map { it.key }, send, sent = true)) }) { preview = false }
        return
    }
    Column(Modifier.fillMaxSize().background(c.grouped).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("< 戻る") }
            Text("刷る", Modifier.weight(1f), textAlign = TextAlign.Center, color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(72.dp))
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            item {
                Text("送るもの", color = c.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    choices.forEach { l -> FilterChip(send == l, onClick = { send = l; filters = filters - l; off = emptySet() }, label = { Text("$l ${book.count(l).left}") }) }
                }
                val others = choices.filter { it != send }
                if (others.isNotEmpty()) {
                    Text("絞り込む（全部付いている人だけ）", color = c.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        others.forEach { l -> FilterChip(l in filters, onClick = { filters = if (l in filters) filters - l else filters + l; off = emptySet() }, label = { Text(l) }) }
                    }
                }
                Text("差出人（$title）", color = c.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                val from = listOf(sender.family, sender.given).filter { it.isNotBlank() }.joinToString(" ")
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(c.card).clickable { senderEdit = true }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (from.isBlank()) "まだ決めていません" else from + if (sender.joint.isNotEmpty()) "・" + sender.joint.joinToString("・") else "", color = c.label)
                        Text(if (!sender.show) "はがきには入れない" else (listOf(sender.postal.takeIf { it.isNotBlank() }?.let { "〒$it" }) + sender.address).filterNotNull().joinToString(" "),
                            color = c.sub, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Text("変える", color = c.blue)
                }
                if (Book.isNenga(send)) book.entries.count { send in it.labels && it.mourn && send !in it.sent }.takeIf { it > 0 }?.let {
                    Text("喪中の$it 人は外しています", color = c.sub, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
                Text("刷る人（${picked.size}人。まだ「送った」が付いていない人）", color = c.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                if (targets.isEmpty()) Hint(c, "刷る人がいません")
            }
            items(targets, key = { it.key }) { e ->
                val a = fixes[e.key]
                val on = e.key !in off
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(8.dp)).background(c.card)
                    .clickable { off = if (on) off + e.key else off - e.key }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(on, { off = if (on) off + e.key else off - e.key })
                    Column(Modifier.weight(1f)) {
                        Text(e.name, color = if (on) c.label else c.sub, fontSize = 15.sp)
                        val warn = a?.problems?.joinToString("・") ?: "連絡先が見つかりません"
                        if (warn.isNotEmpty()) Text("⚠ $warn", color = Color(0xFFFF9500), fontSize = 12.sp)
                    }
                }
            }
        }
        Button(onClick = { onSave(book.withSender(send, filters, sender)); store.sender = sender; preview = true }, enabled = printList.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text("見本を見る（${printList.size}枚）") }
    }
    if (senderEdit) SenderDialog(sender, title, c, onDismiss = { senderEdit = false }) { s -> senderEdit = false; senderOverride = s; onSave(book.withSender(send, filters, s)) }
}

/** 帳面に人を足す（連絡先・名刺から探して選ぶ）。付けるラベルを選び、届いた年賀状の相手なら「届いた」も付けられる */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AddPeopleSheet(book: Book, people: List<ContactsReader.Person>, cards: List<io.github.barista9409.meishi.data.Card>, sel: String?, c: Ios,
                           onDismiss: () -> Unit, onDone: (List<Book.Entry>, List<String>, Boolean) -> Unit) {
    var q by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(listOf<Book.Entry>()) }
    var labels by remember { mutableStateOf(listOfNotNull(sel)) }
    var got by remember { mutableStateOf(false) }
    val have = book.entries.map { it.key }.toSet()
    val all = remember(people, cards) {
        people.map { Book.Entry("c:${it.lookupKey}", it.name) to (it.search + " " + it.labels.joinToString(" ")) } +
            cards.map { Book.Entry("n:${it.uid}", it.name.ifBlank { it.company }) to "${it.name} ${it.company} ${it.tags}（名刺）" }
    }
    val nq = io.github.barista9409.meishi.data.Normalizer.forSearch(q)
    val shown = all.filter { (e, s) -> e.key !in have && e.name.isNotBlank() && (nq.isBlank() || s.contains(nq) || io.github.barista9409.meishi.data.Normalizer.forSearch(s).contains(nq)) }.take(200)
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.grouped) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f).padding(horizontal = 16.dp)) {
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text("名前・よみ・連絡先のラベルで探す") }, singleLine = true)
            if (book.allLabels.isNotEmpty()) {
                Text("付けるラベル", color = c.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    book.allLabels.forEach { l -> FilterChip(l in labels, onClick = { labels = if (l in labels) labels - l else labels + l }, label = { Text(l) }) }
                }
            }
            if (labels.any { it != Book.MOURN }) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(got, { got = it }); Text("相手から届いた（選んだラベルに「届いた」を付ける）", color = c.label, fontSize = 14.sp)
            }
            LazyColumn(Modifier.weight(1f)) {
                items(shown, key = { it.first.key }) { (e, _) ->
                    val on = picked.any { it.key == e.key }
                    Row(Modifier.fillMaxWidth().clickable { picked = if (on) picked.filter { it.key != e.key } else picked + e }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(on, { picked = if (on) picked.filter { it.key != e.key } else picked + e })
                        Text(e.name + if (e.key.startsWith("n:")) "（名刺）" else "", color = c.label, fontSize = 16.sp)
                    }
                }
            }
            Button(onClick = { onDone(picked, labels, got) }, enabled = picked.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) { Text("${picked.size}人を足す") }
        }
    }
}

/** 新しい年の帳面：年と、最初に入れる人（前の年から・連絡先や名刺のラベルから・空） */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun NewBookDialog(books: List<Book>, people: List<ContactsReader.Person>, cards: List<io.github.barista9409.meishi.data.Card>, c: Ios,
                          onDismiss: () -> Unit, onDone: (Book) -> Unit) {
    val today = remember { java.time.LocalDate.now() }
    var year by remember { mutableIntStateOf(Nenga.defaultYear(today.year, today.monthValue).let { y -> if (books.any { it.year == y }) y + 1 else y }) }
    // 中身：0 前の年から・2 ラベルから・3 空
    var from by remember { mutableIntStateOf(0) }
    var label by remember { mutableStateOf<String?>(null) }
    var labelSource by remember { mutableIntStateOf(0) }
    var giveLabel by remember { mutableStateOf(Book.NENGA) }
    var pickLabel by remember { mutableStateOf(false) }
    val prev = books.filter { it.year < year }.maxByOrNull { it.year }
    val labels = remember(labelSource, people, cards) {
        (if (labelSource == 0) people.flatMap { it.labels } else cards.flatMap { it.tagList }).groupingBy { it }.eachCount()
    }
    fun seed(): List<Book.Entry> = when (from) {
        0 -> prev?.let { Book.carryOver(it) }.orEmpty()
        2 -> {
            val ls = listOfNotNull(giveLabel.trim().takeIf { it.isNotEmpty() })
            if (labelSource == 0) people.filter { label in it.labels }.map { Book.Entry("c:${it.lookupKey}", it.name, ls) }
            else cards.filter { label in it.tagList }.map { Book.Entry("n:${it.uid}", it.name.ifBlank { it.company }, ls) }
        }
        else -> emptyList()
    }
    LaunchedEffect(prev?.id) { from = if (prev != null) 0 else 2 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新しい年の帳面") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (today.year - 1..today.year + 2).forEach { y -> FilterChip(year == y, onClick = { year = y }, label = { Text("${y}年" + if (books.any { it.year == y }) "（あり）" else "") }) }
                }
                Text("最初に入れる人", style = MaterialTheme.typography.labelLarge)
                @Composable fun Choice(i: Int, text: String, enabled: Boolean = true) {
                    Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { from = i }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(from == i, { from = i }, enabled = enabled); Text(text, color = if (enabled) c.label else c.sub, fontSize = 14.sp)
                    }
                }
                if (prev != null) {
                    Choice(0, "${prev.title}の帳面から（何か送った人・届いた人：${Book.carryOver(prev).size}人）")
                    if (from == 0) Text("家族・仕事・年賀状などのラベルはそのまま、喪中・寒中見舞いと送った・届いたは持ち越しません", Modifier.padding(start = 40.dp), color = c.sub, fontSize = 12.sp)
                }
                Choice(2, "連絡先・名刺のラベルから")
                if (from == 2) Column(Modifier.padding(start = 40.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(labelSource == 0, onClick = { labelSource = 0; label = null }, label = { Text("連絡先") })
                        FilterChip(labelSource == 1, onClick = { labelSource = 1; label = null }, label = { Text("名刺") })
                        AssistChip(onClick = { pickLabel = true }, label = { Text(label ?: "ラベルを選ぶ") })
                    }
                    OutlinedTextField(giveLabel, { giveLabel = it }, Modifier.fillMaxWidth(), label = { Text("帳面で付けるラベル") }, singleLine = true)
                }
                Choice(3, "空（あとで人を足す）")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val es = seed().distinctBy { it.key }
                val ls = (prev?.takeIf { from == 0 }?.allLabels?.filter { !Book.yearly(it) }.orEmpty() + es.flatMap { it.labels }).distinct()
                // 差出人は前の年のものを引き継ぐ
                onDone(Book(Book.idOf(year), year, ls, prev?.senders.orEmpty(), es))
            }, enabled = from != 2 || label != null) { Text("作る") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("やめる") } },
    )
    if (pickLabel) LabelPickSheet(labels, label, c, onDismiss = { pickLabel = false }, onEdit = {}, onNew = {}, noun = "入れる人のラベル", total = null,
        editable = false) { pickLabel = false; label = it }
}

/** 取り込みの確かめ：連絡先にある人は空の住所を埋め、ない人は選んだ人だけ作る。年ごとの記録はその年の帳面の「年賀状」へ */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ImportPane(items: List<NengaImport.Item>, books: List<Book>, c: Ios, onDismiss: () -> Unit,
                       onDone: (Set<Int>, io.github.barista9409.meishi.contacts.DeviceContacts.Acc?, String) -> Unit) {
    val ctx = LocalContext.current
    BackHandler(onBack = onDismiss)
    val accounts = remember { runCatching { io.github.barista9409.meishi.contacts.DeviceContacts(ctx).accounts().values.toList() }.getOrDefault(emptyList()) }
    var acc by remember { mutableStateOf(accounts.firstOrNull { it.type == io.github.barista9409.meishi.contacts.ContactsSync.GOOGLE } ?: accounts.firstOrNull()) }
    var create by remember { mutableStateOf(setOf<Int>()) }
    var label by remember { mutableStateOf("") }
    val found = items.withIndex().filter { it.value.person != null }
    val missing = items.withIndex().filter { it.value.person == null }
    val years = items.flatMap { it.row.years.keys }.distinct().sorted()
    Column(Modifier.fillMaxSize().background(c.grouped).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDismiss) { Text("やめる") }
            Text("年賀状リストの取り込み", Modifier.weight(1f), textAlign = TextAlign.Center, color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { onDone(create, acc, label.trim()) }) { Text("取り込む", fontWeight = FontWeight.Bold) }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            item {
                Text("${items.size}人を読みました。" + if (years.isEmpty()) "年の列がないので、帳面には入れず住所だけ埋めます"
                    else "${years.joinToString("・")}年の帳面に入れ、「年賀状」のラベルに送った・届いたを付けます。喪中の人には「喪中」を付けます", color = c.sub, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
                if (years.isNotEmpty()) {
                    OutlinedTextField(label, { label = it }, Modifier.fillMaxWidth(), label = { Text("いっしょに付けるラベル（家族・仕事 など。なくてもよい）") }, singleLine = true)
                    val names = (books.flatMap { it.allLabels }.filter { it != Book.NENGA && !Book.yearly(it) } + listOf("家族", "仕事")).distinct()
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { names.forEach { n -> AssistChip(onClick = { label = n }, label = { Text(n) }) } }
                }
                Text("連絡先にある人（${found.size}人）", color = c.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
                Text("郵便番号・住所が空なら埋めます。連名は宛名印刷に覚えます。住所が違うときは書きかえません", color = c.sub, fontSize = 12.sp)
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
                Text("チェックした人だけ、新しく連絡先に作って帳面に入れます", color = c.sub, fontSize = 12.sp)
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

/** 差出人（はがきの左下）。送るラベルの組み合わせごとに覚える */
@Composable
private fun SenderDialog(s: Sender, title: String, c: Ios, onDismiss: () -> Unit, onDone: (Sender) -> Unit) {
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
                Text("「$title」で刷るはがきの差出人。次からもこの組み合わせではこれを使います", color = c.sub, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("はがきの左下に差出人を入れる", Modifier.weight(1f))
                    Switch(show, { show = it })
                }
                Text("裏面に差出人を書くときはオフに", fontSize = 12.sp, color = c.sub)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(family, { family = it }, Modifier.weight(1f), label = { Text("姓（屋号なども）") }, singleLine = true)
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
                onDone(Sender(show, postal.trim(), listOf(l1.trim(), l2.trim()).filter { it.isNotEmpty() }, family.trim(), given.trim(), Atena.parseJoint(joint)))
            }) { Text("決める") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("やめる") } },
    )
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
private fun AtenaEditor(a: Atena, f: Atena.Fix?, store: PrintStore, sender: Sender, c: Ios, sourceName: String, onDismiss: () -> Unit,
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
            if (f != null && f != Atena.Fix()) TextButton(onClick = onReset, modifier = Modifier.padding(horizontal = 8.dp)) { Text("宛名印刷だけの直しを消して、もとに戻す", color = Color(0xFFFF3B30)) }
        }
    }
}

@Composable
private fun Section(title: String, c: Ios, content: @Composable ColumnScope.() -> Unit) {
    Text(title, Modifier.padding(start = 32.dp, top = 16.dp, bottom = 4.dp), color = c.sub, fontSize = 13.sp)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(10.dp)).background(c.card).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
}



/** 見本（1枚ずつめくる）・ずれの直し・印刷・PDF */
@Composable
private fun PreviewPane(list: List<Atena>, store: PrintStore, sender: Sender, title: String, c: Ios, markText: String, onMarkSent: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)
    var ox by remember { mutableFloatStateOf(store.offsetX) }
    var oy by remember { mutableFloatStateOf(store.offsetY) }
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
        TextButton(onClick = { onMarkSent(); marked = true; Toast.makeText(ctx, "${list.size}人に「送った」を付けました", Toast.LENGTH_SHORT).show() },
            enabled = !marked, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp)) {
            Text(if (marked) "「送った」を付けました" else markText)
        }
    }
}

@Composable
private fun Nudge(t: String, c: Ios, onClick: () -> Unit) {
    Text(t, Modifier.padding(horizontal = 2.dp).size(36.dp).clip(CircleShape).background(c.card).clickable(onClick = onClick).wrapContentSize(),
        color = c.blue, fontSize = 17.sp)
}
