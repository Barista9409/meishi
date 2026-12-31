package io.github.barista9409.meishi.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.PaddingValues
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
import io.github.barista9409.meishi.print.BookLink
import io.github.barista9409.meishi.print.BookStore
import io.github.barista9409.meishi.print.ContactWrite
import io.github.barista9409.meishi.print.Nenga
import io.github.barista9409.meishi.print.NengaRow
import io.github.barista9409.meishi.print.TableFile
import io.github.barista9409.meishi.print.Postcard
import io.github.barista9409.meishi.print.PrintDoc
import io.github.barista9409.meishi.print.PrintStore
import io.github.barista9409.meishi.print.PrinterPreset
import io.github.barista9409.meishi.print.Sender
import io.github.barista9409.meishi.print.Sources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext



/**
 * 宛名印刷（下のタブ）。帳面＝宛先の一覧1冊（年賀状・DM など、年と名前ごとに何冊でも）。
 * 1人ごとの名前・住所は帳面の中に持つ（連絡先とは別。過去の帳面には、その年に送った住所が残る）。
 * 1人ごとに自由なラベルを付け、ラベルごとに「送った」「届いた」を付ける。刷るときは送るラベル・絞り込むラベル・外すラベルを選ぶ。
 * 帳面はファイル（.json）に書き出して家族に送れ、受け取ったファイルや年賀状リスト（Excel・CSV）は右上から読み込める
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

    // 前の版のラベル（年賀2026 など）を帳面に移す（一度だけ）。前の版の帳面の人に、連絡先から名前・住所を写す
    LaunchedEffect(people, books.sumOf { b -> b.entries.count { it.fill } }) {
        val ps = people ?: return@LaunchedEffect
        val n = withContext(Dispatchers.IO) { runCatching { migrateLabels(ctx, ps, bookStore) + fillOld(ctx, ps, cards, bookStore, store) }.getOrDefault(0) }
        if (n > 0) books = bookStore.all()
    }

    val open = books.firstOrNull { it.id == openId }
    if (open != null) {
        BookScreen(open, books, people, vm, store, c, onSave = ::save, onReload = { reload++ },
            onDelete = { bookStore.delete(open.id); books = bookStore.all(); openId = null }) { openId = null }
        return
    }

    var creating by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf<List<NengaRow>?>(null) }
    var received by remember { mutableStateOf<Book?>(null) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                    // 書き出した帳面（.json）か、年賀状リスト（.xlsx・.csv）か
                    val head = bytes.take(64).toByteArray().toString(Charsets.UTF_8).trimStart('﻿', ' ', '\n', '\r', '\t')
                    if (head.startsWith("{")) Book.fromJson(org.json.JSONObject(bytes.toString(Charsets.UTF_8).trimStart('﻿')))
                    else NengaRow.parse(TableFile.read(bytes))
                }.getOrNull()
            }
            when {
                r is Book -> received = r
                r is List<*> && r.isNotEmpty() -> @Suppress("UNCHECKED_CAST") run { importing = r as List<NengaRow> }
                else -> Toast.makeText(ctx, "読めませんでした。書き出した帳面（.json）か、1行目に「姓」「郵便番号」「住所」などの見出しがある .xlsx・.csv を選んでください", Toast.LENGTH_LONG).show()
            }
        }
    }
    importing?.let { rows ->
        ImportPane(rows, books, c, onDismiss = { importing = null }) { name, mourn, extra, fallback ->
            importing = null
            // 年ごとの帳面へ（同じ年・同じ名前の帳面があれば、名前で同じ人を探して足す）
            var n = 0
            for ((y, es) in Book.fromRows(rows, fallback, mourn, extra)) {
                val have = bookStore.all().firstOrNull { it.year == y && it.name == name }
                bookStore.save((have ?: Book(year = y, name = name)).mergeEntries(es)); n++
            }
            books = bookStore.all()
            Toast.makeText(ctx, "${rows.size}人を${n}冊の帳面に入れました。連絡先との違いは、帳面の右上の「連絡先と比べる」で見られます", Toast.LENGTH_LONG).show()
        }
        return
    }

    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding()) {
        // 見出しは連絡先・名刺のタブと同じ位置（上に 8dp あけて左 16dp）
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth()) {
            Text("宛名印刷", Modifier.padding(horizontal = 16.dp), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = c.label)
            IconButton(onClick = { pickFile.launch(arrayOf("application/json", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "text/csv",
                "text/comma-separated-values", "application/octet-stream", "*/*")) },
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)) {
                Icon(Icons.Default.UploadFile, "帳面のファイル・年賀状リスト（Excel・CSV）を読み込む", tint = c.blue)
            }
        }
        val today = remember { java.time.LocalDate.now() }
        Text(Nenga.season(today.monthValue, today.dayOfMonth), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = c.sub, fontSize = 13.sp)
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            if (books.isEmpty()) item {
                Hint(c, "帳面はまだありません。\n「＋ 新しい帳面」で、年と名前（年賀状・DM など）を決めて作ります。\n家族から受け取った帳面のファイルや、前に使っていた年賀状リスト（Excel）は右上から読み込めます")
            }
            books.groupBy { it.year }.forEach { (y, list) ->
                item(key = "y$y") { Text("${y}年", Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp), color = c.sub, fontSize = 13.sp) }
                items(list, key = { it.id }) { b ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(10.dp)).background(c.card).clickable { openId = b.id }
                        .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(b.name.ifBlank { "名前なし" } + "（${b.entries.size}人）", color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            val ls = b.allLabels.filter { l -> b.entries.any { l in it.labels } }.joinToString("・") { l ->
                                val n = b.count(l); "$l ${n.all}" + if (n.sent > 0) "（送った ${n.sent}）" else ""
                            }
                            val all = b.count()
                            Text("送った ${all.sent}・届いた ${all.got}", color = c.sub, fontSize = 13.sp)
                            if (ls.isNotEmpty()) Text(ls, color = c.sub, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Text("›", color = c.sub, fontSize = 24.sp)
                    }
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
        Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text("＋ 新しい帳面") }
    }
    if (creating) NewBookDialog(books, people.orEmpty(), cards, c, onDismiss = { creating = false }) { b, seed ->
        creating = false
        scope.launch {
            val es = withContext(Dispatchers.IO) { runCatching { seed() }.getOrDefault(emptyList()) }
            val nb = b.add(es)
            save(nb); openId = nb.id
        }
    }
    received?.let { b ->
        val have = books.firstOrNull { it.id == b.id }
        AlertDialog(onDismissRequest = { received = null }, title = { Text("「${b.title}」（${b.entries.size}人）を読み込みますか？") },
            text = { Text(if (have != null) "同じ帳面がもうあります（${have.entries.size}人）。置き換えるか、別の帳面として足すかを選んでください" else "帳面として足します") },
            confirmButton = {
                Row {
                    if (have != null) TextButton(onClick = { save(b.copy(updatedAt = System.currentTimeMillis())); received = null; openId = b.id }) { Text("置き換える") }
                    TextButton(onClick = {
                        val nb = if (have != null) b.copy(id = Book.newId(16), updatedAt = System.currentTimeMillis()) else b.copy(updatedAt = System.currentTimeMillis())
                        save(nb); received = null; openId = nb.id
                    }) { Text(if (have != null) "別の帳面として足す" else "読み込む") }
                }
            },
            dismissButton = { TextButton(onClick = { received = null }) { Text("やめる") } })
    }
}

/** 前の版のラベル（年賀2026・年賀2026着・喪中2026）を、その年の「年賀状」の帳面に移し、ラベルは消す。移した年の数 */
private fun migrateLabels(ctx: android.content.Context, people: List<ContactsReader.Person>, bookStore: BookStore): Int {
    val prefs = ctx.getSharedPreferences("print", android.content.Context.MODE_PRIVATE)
    if (prefs.getBoolean("labels_to_books", false)) return 0
    val re = Regex("^(年賀|喪中)(\\d{4})(着)?$")
    val hits = people.flatMap { p -> p.labels.mapNotNull { l -> re.find(l)?.let { m -> Triple(p, l, m) } } }
    var n = 0
    for ((y, list) in hits.groupBy { it.third.groupValues[2].toInt() }) {
        val es = list.groupBy { it.first }.map { (p, ls) ->
            val kinds = ls.map { it.third.groupValues[1] + it.third.groupValues[3] }
            val (f, g) = Book.Entry.splitName(p.name)
            Book.Entry(link = "c:${p.lookupKey}", family = f, given = g, labels = listOfNotNull("喪中".takeIf { "喪中" in kinds }),
                sent = if ("年賀" in kinds) setOf(Book.BOOK) else emptySet(), got = if ("年賀着" in kinds) setOf(Book.BOOK) else emptySet(), fill = true)
        }
        val b = bookStore.all().firstOrNull { it.year == y && it.name == "年賀状" } ?: Book(year = y, name = "年賀状")
        bookStore.save(b.mergeEntries(es)); n++
    }
    val labels = io.github.barista9409.meishi.contacts.Labels(ctx)
    hits.map { it.second }.distinct().forEach { runCatching { labels.delete(it) } }
    prefs.edit().putBoolean("labels_to_books", true).apply()
    return n
}

/** 前の版の帳面の人（名前とつながりだけ）に、連絡先・名刺から名前・住所を写す（宛名印刷だけの直しも入れて）。直した帳面の数 */
private fun fillOld(ctx: android.content.Context, people: List<ContactsReader.Person>, cards: List<io.github.barista9409.meishi.data.Card>,
                    bookStore: BookStore, store: PrintStore): Int {
    val old = bookStore.all().filter { b -> b.entries.any { it.fill } }
    if (old.isEmpty()) return 0
    val byLookup = people.associateBy { "c:${it.lookupKey}" }
    val byName = people.groupBy { Nenga.key(it.name) }
    val want = old.flatMap { b -> b.entries.filter { it.fill } }
    val ps = want.mapNotNull { e -> byLookup[e.link] ?: byName[Nenga.key(e.family + e.given)]?.singleOrNull() }.distinct()
    val atenas = Sources.fromContacts(ctx, ps).associateBy { it.contactId }
    val cardAtenas = Sources.fromCards(cards).associateBy { it.key }
    for (b in old) bookStore.save(b.copy(entries = b.entries.map { e ->
        if (!e.fill) return@map e
        val a = if (e.link.startsWith("n:")) cardAtenas[e.link]
            else (byLookup[e.link] ?: byName[Nenga.key(e.family + e.given)]?.singleOrNull())?.let { atenas[it.id] }
        if (a == null) e.copy(fill = false) else e.with(a.with(store.fix(a.key))).copy(link = a.key)
    }, updatedAt = System.currentTimeMillis()))
    return old.size
}

/** 帳面1冊：ラベルで絞る・ラベルと送った・届いたを付ける・刷る・書き出す・連絡先と比べる */
@OptIn(ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun BookScreen(book: Book, books: List<Book>, people: List<ContactsReader.Person>?, vm: MainViewModel, store: PrintStore, c: Ios,
                       onSave: (Book) -> Unit, onReload: () -> Unit, onDelete: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)
    val cards by vm.all.collectAsState()
    val labels = book.allLabels
    var sel by rememberSaveable { mutableStateOf<String?>(null) }
    if (sel != null && sel !in labels) sel = null
    var filter by rememberSaveable { mutableStateOf(Book.Filter.ALL) }
    var editing by remember { mutableStateOf<Book.Entry?>(null) }
    var menu by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Book.Entry?>(null) }
    var printing by remember { mutableStateOf(false) }
    var linking by remember { mutableStateOf(false) }
    var newLabelFor by remember { mutableStateOf<Collection<String>?>(null) }
    var arranging by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val fileName = "宛名帳_${book.year}年" + (if (book.name.isNotBlank()) "_${book.name}" else "") + ".json"
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(BookStore.json(book).toByteArray()) } }.isSuccess }
            Toast.makeText(ctx, if (ok) "書き出しました（${book.entries.size}人）" else "書き出せませんでした", Toast.LENGTH_SHORT).show()
        }
    }

    if (printing) { PrintSetup(book, store, c, sel, onSave = onSave) { printing = false }; return }
    if (linking) { LinkPane(book, people.orEmpty(), c, onSave = { onSave(it); onReload() }) { linking = false }; return }
    editing?.let { e ->
        val linked = e.link.isNotEmpty()
        AtenaEditor(e.atena(), null, store, book.senders.values.firstOrNull() ?: store.sender, c,
            if (e.link.startsWith("c:")) "連絡先" else if (e.link.startsWith("n:")) "名刺" else null, onDismiss = { editing = null }, onReset = {}) { edited, toSource ->
            editing = null
            val ne = e.with(edited)
            onSave(if (book.entries.any { it.id == e.id }) book.update(e.id) { ne } else book.add(listOf(ne)))
            if (!toSource || !linked) return@AtenaEditor
            // 連絡先・名刺も直す（連絡先なら Google の連絡先にも入る）
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        if (e.link.startsWith("c:")) {
                            val p = people.orEmpty().firstOrNull { "c:${it.lookupKey}" == e.link }
                            val a = p?.let { Sources.fromContacts(ctx, listOf(it)).firstOrNull() }
                            a != null && ContactWrite.apply(ctx, a, a.copy(family = edited.family, given = edited.given, company = edited.company,
                                department = edited.department, postal = edited.postal, address = edited.address))
                        } else cards.firstOrNull { "n:${it.uid}" == e.link }?.let { card ->
                            vm.save(card.copy(name = listOf(edited.family, edited.given).filter { it.isNotBlank() }.joinToString(" "), company = edited.company,
                                department = edited.department, postalCode = edited.postal, address = edited.address.joinToString(" "))); true
                        } ?: false
                    }.getOrDefault(false)
                }
                if (ok) { io.github.barista9409.meishi.sync.SyncWorker.requestSoon(ctx); onReload() }
                else Toast.makeText(ctx, "連絡先は直せませんでした（見つからないか、読むだけのアカウントかもしれません）。帳面には保存しました", Toast.LENGTH_LONG).show()
            }
        }
        return
    }

    // ラベルを選んだとき、ふつうは帳面そのもの（年賀状）の印で絞る。「別に送る」にしたラベル（寒中見舞い など）はそのラベルの印で
    val markOf = sel?.takeIf { store.sendAsLabel(book.id, it) } ?: Book.BOOK
    fun keep(f: Book.Filter, e: Book.Entry) = (sel == null || sel in e.labels) && f.keep(markOf, e)
    val list = book.entries.filter { e -> keep(filter, e) }
    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.ArrowBackIos, null, Modifier.size(20.dp), tint = c.blue)
                Text("帳面", color = c.blue, fontSize = 17.sp)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { linking = true }, enabled = people != null) { Text("連絡先と比べる") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "そのほか", tint = c.blue) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("帳面の名前と年") }, onClick = { menu = false; settings = true })
                    DropdownMenuItem(text = { Text("表示中の${list.size}人にラベルを付ける") }, enabled = list.isNotEmpty(), onClick = { menu = false; newLabelFor = list.map { it.id } })
                    DropdownMenuItem(text = { Text("ラベルの名前を変える・消す") }, enabled = labels.isNotEmpty(), onClick = { menu = false; arranging = true })
                    DropdownMenuItem(text = { Text("ファイルに書き出す") }, onClick = { menu = false; export.launch(fileName) })
                    DropdownMenuItem(text = { Text("ファイルを送る（家族と分け合う）") }, onClick = { menu = false; shareBook(ctx, book, fileName) })
                    DropdownMenuItem(text = { Text("この帳面を消す", color = Color(0xFFFF3B30)) }, onClick = { menu = false; confirmDelete = true })
                }
            }
        }
        Text(book.title, Modifier.padding(horizontal = 16.dp).clickable { settings = true }, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = c.label)
        // ラベルで絞る
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("全員 ${book.entries.size}", sel == null, c) { sel = null; filter = Book.Filter.ALL }
            labels.forEach { l -> Pill("$l ${book.entries.count { l in it.labels }}", sel == l, c) { sel = l; filter = Book.Filter.ALL } }
            Pill("＋ ラベル", false, c) { newLabelFor = emptyList() }
        }
        markOf.let { l ->
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Book.Filter.entries.forEach { f ->
                    val n = book.entries.count { keep(f, it) }
                    if (f == Book.Filter.ALL || n > 0 || filter == f) Pill((if (f == Book.Filter.ALL) "" else "${book.sendName(l)}：") + "${f.title} $n", filter == f, c) { filter = f }
                }
            }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            if (book.entries.isEmpty()) item { Hint(c, "まだ誰もいません。下の「＋ 人を足す」から足します") }
            items(list, key = { it.id }) { e ->
                val a = e.atena()
                Column(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(10.dp)).background(c.card)
                    .combinedClickable(onClick = { editing = e }, onLongClick = { removing = e })
                    .padding(horizontal = 12.dp, vertical = 10.dp)) {
                    val names = (listOf(e.name) + e.joint).joinToString("・") + " " + e.honorific
                    Text(names, color = c.label, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val addr = (listOf(e.postal.takeIf { it.isNotBlank() }?.let { "〒$it" }) + e.address).filterNotNull().joinToString(" ")
                    if (addr.isNotBlank()) Text(addr, color = c.sub, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (a.problems.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, null, Modifier.size(14.dp), tint = Color(0xFFFF9500))
                        Text(" " + a.problems.joinToString("・"), color = Color(0xFFFF9500), fontSize = 13.sp)
                    }
                    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val sent = Book.BOOK in e.sent; val got = Book.BOOK in e.got; val skip = Book.BOOK in e.skip
                        Mark("送った", sent, c.blue, c) { onSave(book.mark(listOf(e.id), Book.BOOK, sent = !sent)) }
                        Mark("届いた", got, Color(0xFF34C759), c) { onSave(book.mark(listOf(e.id), Book.BOOK, got = !got)) }
                        Mark("送らない", skip, Color(0xFF8E8E93), c) { onSave(book.mark(listOf(e.id), Book.BOOK, skip = !skip)) }
                        e.labels.forEach { l -> EntryLabel(book, e, l, c, onSave) }
                        AddLabelChip(book, e, c, onNew = { newLabelFor = listOf(e.id) }) { l -> onSave(book.setLabel(listOf(e.id), l, true)) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { adding = true }, modifier = Modifier.weight(1f)) { Text("＋ 人を足す") }
            Button(onClick = { printing = true }, enabled = book.entries.isNotEmpty(), modifier = Modifier.weight(1.4f)) {
                Text(if (sel == null) "${book.sendName(Book.BOOK)}を刷る" else "${sel}の人を刷る", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (adding) AddPeopleSheet(book, people.orEmpty(), cards, sel, c, onDismiss = { adding = false },
        onNew = { adding = false; editing = Book.Entry(labels = listOfNotNull(sel)) }) { picked, ls, got ->
        adding = false
        scope.launch {
            // 連絡先・名刺から、名前・住所を写して足す
            val es = withContext(Dispatchers.IO) {
                runCatching {
                    val ps = people.orEmpty().filter { p -> picked.any { it == "c:${p.lookupKey}" } }
                    val a = Sources.fromContacts(ctx, ps).associateBy { it.key } + Sources.fromCards(cards.filter { cd -> "n:${cd.uid}" in picked }).associateBy { it.key }
                    picked.mapNotNull { k -> a[k]?.let { Book.Entry.of(it.with(store.fix(it.key))) } }
                }.getOrDefault(emptyList())
            }.map { e -> e.copy(labels = ls, got = if (got) setOf(Book.BOOK) else emptySet()) }
            onSave(book.add(es))
        }
    }
    removing?.let { e ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("「${e.name}」をこの帳面から外しますか？") },
            text = { Text("連絡先は消えません。この帳面の名前・住所・ラベルと送った・届いたは消えます") },
            confirmButton = { TextButton(onClick = { onSave(book.remove(listOf(e.id))); removing = null }) { Text("外す", color = Color(0xFFFF3B30)) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("やめる") } })
    }
    newLabelFor?.let { ids ->
        val allLabels = books.flatMap { it.allLabels }.distinct()
        LabelNameDialog(if (ids.isEmpty()) "新しいラベル" else "${ids.size}人にラベルを付ける", "", allLabels, c, onDismiss = { newLabelFor = null }, onDelete = null) { name ->
            newLabelFor = null
            onSave(if (ids.isEmpty()) book.copy(labels = (book.labels + name).distinct(), updatedAt = System.currentTimeMillis()) else book.setLabel(ids, name, true))
            if (ids.isEmpty()) sel = name
        }
    }
    if (arranging) LabelsDialog(book, c, onDismiss = { arranging = false }) { b -> onSave(b) }
    if (settings) BookNameDialog(book.name, book.year, books.map { it.name }.filter { it.isNotBlank() }.distinct(), "帳面の名前と年", c, onDismiss = { settings = false }) { n, y ->
        settings = false; onSave(book.copy(name = n, year = y, updatedAt = System.currentTimeMillis()))
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("「${book.title}」を消しますか？") },
        text = { Text("この帳面の人の名前・住所・ラベルと送った・届いたも消えます。連絡先は消えません。残したいときは先にファイルに書き出してください") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("消す", color = Color(0xFFFF3B30)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("やめる") } })
}

/** 帳面をファイルにして、ほかのアプリ（LINE・メール・ドライブなど）へ送る。送り先は本人が選ぶ */
private fun shareBook(ctx: android.content.Context, book: Book, fileName: String) {
    runCatching {
        val dir = java.io.File(ctx.cacheDir, "share").apply { mkdirs() }
        val f = java.io.File(dir, fileName.replace(Regex("[/\\\\]"), "_"))
        f.writeText(BookStore.json(book))
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/json")
            .putExtra(android.content.Intent.EXTRA_STREAM, uri).putExtra(android.content.Intent.EXTRA_SUBJECT, book.title)
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(android.content.Intent.createChooser(send, "帳面のファイルを送る"))
    }.onFailure { Toast.makeText(ctx, "送れませんでした", Toast.LENGTH_SHORT).show() }
}

/**
 * 連絡先と比べる：「連絡先にない人」と「名前・郵便番号・住所が違う人」を分けて出す。
 * ない人は選んで連絡先に足す。違う人は、帳面と連絡先のどちらにそろえるかを1人ずつ選ぶ
 * （まとめて反映するボタンは、押し間違えると全員が書き換わるので置かない）
 */
@Composable
private fun LinkPane(book: Book, people: List<ContactsReader.Person>, c: Ios, onSave: (Book) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)
    val link = remember { BookLink(ctx) }
    var groups by remember { mutableStateOf<BookLink.Groups?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var cur by remember { mutableStateOf(book) }
    LaunchedEffect(version) {
        groups = withContext(Dispatchers.IO) { runCatching { link.compare(cur, ContactsReader(ctx).all()) }.getOrNull() }
        // 見つかった人はつないでおく
        val g = groups ?: return@LaunchedEffect
        val found = (g.differ + g.same).filter { it.entry.link != it.contact!!.key }
        if (found.isNotEmpty() || g.unlink.isNotEmpty()) {
            cur = found.fold(cur) { b, it -> b.update(it.entry.id) { e -> e.copy(link = it.contact!!.key) } }
            // 同じ家の別の人などにつながっていた人は、つながりを外す（その人の連絡先を書き換えないように）
            cur = g.unlink.fold(cur) { b, id -> b.update(id) { e -> e.copy(link = "") } }
            onSave(cur)
        }
    }
    val accounts = remember { runCatching { io.github.barista9409.meishi.contacts.DeviceContacts(ctx).accounts().values.toList() }.getOrDefault(emptyList()) }
    var acc by remember { mutableStateOf(accounts.firstOrNull { it.type == io.github.barista9409.meishi.contacts.ContactsSync.GOOGLE } ?: accounts.firstOrNull()) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    fun run(msg: String, failed: String = "できませんでした", work: () -> Book?) {
        if (busy) return
        busy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { work() }.getOrNull() }
            busy = false
            if (r != null) { cur = r; onSave(r) }
            io.github.barista9409.meishi.sync.SyncWorker.requestSoon(ctx)
            Toast.makeText(ctx, if (r != null) msg else failed, Toast.LENGTH_SHORT).show()
            picked = emptySet(); version++
        }
    }
    fun settle(item: BookLink.Item, fromBook: Boolean) = run(
        "「${item.entry.name}」を${if (fromBook) "帳面" else "連絡先"}の内容にそろえました", "「${item.entry.name}」の連絡先は書き換えられませんでした（読むだけの連絡先です）") {
        link.apply(item, fromBook)?.let { e -> cur.update(e.id) { e } }
    }
    Column(Modifier.fillMaxSize().background(c.grouped).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("< 戻る") }
            Text("連絡先と比べる", Modifier.weight(1f), textAlign = TextAlign.Center, color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(72.dp))
        }
        val g = groups
        if (g == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@Column }
        // 反映している間も一覧は出したまま（いまの位置を保つ）。上に細い進み具合だけ出す
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth()) else Spacer(Modifier.height(4.dp))
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), state = listState) {
            item {
                Text("同じ ${g.same.size}人・違う ${g.differ.size}人・連絡先にない ${g.missing.size}人" + (if (g.cards > 0) "（名刺の人 ${g.cards}人は比べていません）" else "") +
                    (if (g.twice.isNotEmpty()) "\n帳面に同じ名前が2回ある人は、1人目だけ比べています（${g.twice.joinToString("・") { it.name }}）" else ""),
                    color = c.sub, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
                Text("名前・郵便番号・住所が違う人（${g.differ.size}人）", color = c.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                Text("正しいほうの「こちらを反映」を押すと、もう片方がそれに直ります（空の項目は、もう片方の内容で埋めます）", color = c.sub, fontSize = 12.sp)
            }
            items(g.differ, key = { "d" + it.entry.id }) { it ->
                val e = it.entry; val a = it.contact!!
                Column(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(10.dp)).background(c.card).padding(12.dp)) {
                    Text(e.name + if (it.diffs.contains("名前")) "　（連絡先：${a.family} ${a.given}）" else "", color = c.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("違う：" + it.diffs.joinToString("・"), color = Color(0xFFFF9500), fontSize = 12.sp)
                    // 帳面・連絡先それぞれの右に「こちらを反映」（押したほうにそろえる）
                    @Composable fun side(name: String, color: Color, postal: String, address: List<String>, onPick: () -> Unit) {
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(8.dp)).padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(name, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("〒${postal.ifBlank { "なし" }}", color = c.label, fontSize = 13.sp)
                                Text(address.joinToString(" ").ifBlank { "住所なし" }, color = c.label, fontSize = 13.sp)
                            }
                            Button(onClick = onPick, Modifier.padding(start = 8.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) { Text("こちらを\n反映", fontSize = 12.sp, textAlign = TextAlign.Center, lineHeight = 14.sp) }
                        }
                    }
                    side("帳面", c.blue, e.postal, e.address) { settle(it, true) }
                    side("連絡先", Color(0xFF34C759), a.postal, a.address) { settle(it, false) }
                }
            }
            item {
                Text("連絡先にない人（${g.missing.size}人）", color = c.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp))
                Text("チェックした人を連絡先に足します（名前・所属先・郵便番号・住所）", color = c.sub, fontSize = 12.sp)
                if (g.missing.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { picked = g.missing.map { it.entry.id }.toSet() }) { Text("全部選ぶ") }
                    TextButton(onClick = { picked = emptySet() }) { Text("全部外す") }
                }
                if (picked.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("入れる先", color = c.label, fontSize = 13.sp)
                        accounts.forEach { a -> FilterChip(acc == a, onClick = { acc = a }, label = { Text(a.label) }) }
                    }
                    Button(onClick = {
                        val chosen = g.missing.filter { it.entry.id in picked }
                        val target = acc ?: return@Button
                        run("${chosen.size}人を連絡先に足しました") {
                            chosen.fold(cur) { b, it -> val l = link.addToContacts(it.entry, target); if (l == null) b else b.update(it.entry.id) { e -> e.copy(link = l) } }
                        }
                    }, enabled = acc != null, modifier = Modifier.fillMaxWidth()) { Text("${picked.size}人を連絡先に足す") }
                }
            }
            items(g.missing, key = { "m" + it.entry.id }) { it ->
                val e = it.entry; val on = e.id in picked
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(8.dp)).background(c.card)
                    .clickable { picked = if (on) picked - e.id else picked + e.id }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(on, { picked = if (on) picked - e.id else picked + e.id })
                    Column(Modifier.weight(1f)) {
                        Text(e.name, color = c.label, fontSize = 15.sp)
                        Text((listOf(e.postal.takeIf { s -> s.isNotEmpty() }?.let { s -> "〒$s" }) + e.address).filterNotNull().joinToString(" "), color = c.sub, fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

/**
 * 刷る：前の画面で選んだもの（帳面そのもの＝全員か、ラベル）の人を並べ、送った・届いたを見せる。
 * まだ送っていない人（「送らない」の印がある人を除く）に最初からチェック。チェックを外すと「送らない」の印になり、帳面に残る。
 * 差出人は登録した中から選ぶ。見本へ進み、刷り終わったらチェックした人に「送った」を付ける
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PrintSetup(book: Book, store: PrintStore, c: Ios, initial: String?, onSave: (Book) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    // ラベルを選んで来たとき：ふつうは帳面そのもの（年賀状）をそのラベルの人に送る（送った・送らないは年賀状に付く）。
    // 寒中見舞いのように別に送るものなら「別に送る」に切り替える（帳面とラベルごとに覚える）
    val group = initial?.takeIf { it in book.allLabels }
    var asLabel by remember(book.id, group) { mutableStateOf(group != null && store.sendAsLabel(book.id, group)) }
    val send = if (asLabel && group != null) group else Book.BOOK
    val filters = if (!asLabel && group != null) setOf(group) else emptySet()
    var senderEdit by remember { mutableStateOf<Sender?>(null) }   // 直す差出人
    var senderNew by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(store.senders) }
    fun putSaved(list: List<Sender>) { val l = list.distinct().filter { it != Sender() }; store.senders = l; saved = l }
    var preview by remember { mutableStateOf(false) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Book.Entry?>(null) }
    // 送った人をもう一度刷るとき（この画面のあいだだけ）
    var again by remember(book.id, send) { mutableStateOf(setOf<String>()) }
    val sender = book.senderFor(send, filters) ?: book.senders.entries.firstOrNull { it.key.startsWith(send.ifEmpty { "*" }) }?.value ?: store.sender
    val people = book.entries.filter { (send == Book.BOOK || send in it.labels) && filters.all { f -> f in it.labels } }
    fun checked(e: Book.Entry) = if (send in e.sent) e.id in again else send !in e.skip
    val picked = people.filter(::checked)
    val printList = picked.map { it.atena() }
    val title = "${book.year}年 ${book.sendName(send)}" + if (filters.isNotEmpty()) "（${filters.joinToString("・")}の人）" else ""

    editing?.let { e ->
        // 見本から宛名を直す（帳面に保存）
        AtenaEditor(e.atena(), null, store, sender, c, null, onDismiss = { editing = null }, onReset = {}) { edited, _ ->
            editing = null; onSave(book.update(e.id) { it.with(edited) })
        }
        return
    }
    if (preview && printList.isNotEmpty()) {
        PreviewPane(printList, store, sender, title, c, "刷り終わったら：この${printList.size}人の「${book.sendName(send)}」に「送った」を付ける",
            onMarkSent = {
                onSave(book.withSender(send, filters, sender).mark(picked.map { it.id }, send, sent = true))
                again = emptySet()
            }, page0 = page,
            onEdit = { a, i -> page = i; editing = book.entries.firstOrNull { "b:${it.id}" == a.key } }) { preview = false }
        return
    }
    Column(Modifier.fillMaxSize().background(c.grouped).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("< 戻る") }
            Text("$title を刷る", Modifier.weight(1f), textAlign = TextAlign.Center, color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(72.dp))
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            item {
                if (group != null) {
                    Text("送るもの", color = c.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(!asLabel, onClick = { asLabel = false; store.setSendAsLabel(book.id, group, false) },
                            label = { Text("${book.sendName(Book.BOOK)}（${group}の人）") })
                        FilterChip(asLabel, onClick = { asLabel = true; store.setSendAsLabel(book.id, group, true) },
                            label = { Text("「$group」として別に送る") })
                    }
                    Text(if (asLabel) "寒中見舞いなど、${book.sendName(Book.BOOK)}とは別に送るとき。送った・送らないは「$group」に付きます"
                        else "送った・送らないは「${book.sendName(Book.BOOK)}」に付きます（ほかの画面と同じ印）", color = c.sub, fontSize = 12.sp)
                }
                // 差出人：登録した差出人から選ぶ
                val options = (saved + book.senders.values + sender).distinct().filter { it != Sender() }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("差出人", color = c.sub, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { senderEdit = sender }) { Text("直す", fontSize = 13.sp) }
                    TextButton(onClick = { senderNew = true }) { Text("＋ 足す", fontSize = 13.sp) }
                }
                if (options.isEmpty()) Hint(c, "差出人がまだありません。「＋ 足す」で登録します")
                else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    options.forEach { o -> FilterChip(o == sender, onClick = { onSave(book.withSender(send, filters, o)) }, label = { Text(senderLabel(o, options)) }) }
                }
                if (sender != Sender()) Text(if (!sender.show) "はがきには入れない" else (listOf(sender.postal.takeIf { it.isNotBlank() }?.let { "〒$it" }) + sender.address).filterNotNull().joinToString(" "),
                    color = c.sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("刷る人 ${picked.size} / ${people.size}人", color = c.sub, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onSave(book.mark(people.filter { send !in it.sent }.map { it.id }, send, skip = false)); again = emptySet() }) { Text("送っていない人を全部チェック", fontSize = 13.sp) }
                }
                Text("チェックを外すと「送らない」の印が付き、次に開いても外れたままです（喪中・送付停止 など）", color = c.sub, fontSize = 12.sp)
                if (people.isEmpty()) Hint(c, "この帳面に人がいません")
            }
            items(people, key = { it.id }) { e ->
                val on = checked(e)
                val sent = send in e.sent; val got = send in e.got
                fun toggle() { if (sent) again = if (on) again - e.id else again + e.id else onSave(book.mark(listOf(e.id), send, skip = on)) }
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(8.dp)).background(c.card)
                    .clickable { toggle() }.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(on, { toggle() })
                    Column(Modifier.weight(1f)) {
                        Text(e.name + if (send in e.skip) "（送らない）" else "", color = if (on) c.label else c.sub, fontSize = 15.sp)
                        val warn = e.atena().problems.joinToString("・")
                        if (warn.isNotEmpty()) Text("⚠ $warn", color = Color(0xFFFF9500), fontSize = 12.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Mark("送った", sent, c.blue, c) { onSave(book.mark(listOf(e.id), send, sent = !sent)) }
                        Mark("届いた", got, Color(0xFF34C759), c) { onSave(book.mark(listOf(e.id), send, got = !got)) }
                    }
                }
            }
        }
        Button(onClick = { onSave(book.withSender(send, filters, sender)); store.sender = sender; if (sender !in saved && sender != Sender()) putSaved(saved + sender); preview = true },
            enabled = printList.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text("見本を見る（${printList.size}枚）") }
    }
    senderEdit?.let { old ->
        SenderDialog(old, "「$title」で刷るはがきの差出人。登録した差出人も直ります", c, onDismiss = { senderEdit = null },
            onRemove = if (old in saved) ({ senderEdit = null; putSaved(saved - old) }) else null) { s ->
            senderEdit = null
            putSaved(if (old in saved) saved.map { if (it == old) s else it } else saved + s)
            onSave(book.withSender(send, filters, s))
        }
    }
    if (senderNew) SenderDialog(Sender(), "新しい差出人を登録して、「$title」で使います。刷るときに選んで切り替えられます", c, onDismiss = { senderNew = false }) { s ->
        senderNew = false; putSaved(saved + s); onSave(book.withSender(send, filters, s))
    }
}

/** 帳面に人を足す：連絡先・名刺から探して選ぶ（名前・住所を帳面に写す）か、新しく書く。付けるラベルを選び、「届いた」も付けられる */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AddPeopleSheet(book: Book, people: List<ContactsReader.Person>, cards: List<io.github.barista9409.meishi.data.Card>, sel: String?, c: Ios,
                           onDismiss: () -> Unit, onNew: () -> Unit, onDone: (List<String>, List<String>, Boolean) -> Unit) {
    var q by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(listOf<String>()) }
    var labels by remember { mutableStateOf(listOfNotNull(sel)) }
    var got by remember { mutableStateOf(false) }
    val have = book.entries.map { it.link }.toSet()
    val all = remember(people, cards) {
        people.map { Triple("c:${it.lookupKey}", it.name, it.search + " " + it.labels.joinToString(" ")) } +
            cards.map { Triple("n:${it.uid}", it.name.ifBlank { it.company }, "${it.name} ${it.company} ${it.tags}（名刺）") }
    }
    val nq = io.github.barista9409.meishi.data.Normalizer.forSearch(q)
    val shown = all.filter { (k, n, s) -> k !in have && n.isNotBlank() && (nq.isBlank() || s.contains(nq) || io.github.barista9409.meishi.data.Normalizer.forSearch(s).contains(nq)) }.take(200)
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.grouped) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f).padding(horizontal = 16.dp)) {
            TextButton(onClick = onNew) { Text("＋ 連絡先にない人を新しく書く") }
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text("連絡先・名刺を名前・よみ・ラベルで探す") }, singleLine = true)
            if (book.allLabels.isNotEmpty()) {
                Text("付けるラベル", color = c.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    book.allLabels.forEach { l -> FilterChip(l in labels, onClick = { labels = if (l in labels) labels - l else labels + l }, label = { Text(l) }) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(got, { got = it }); Text("相手から届いた（「届いた」を付ける）", color = c.label, fontSize = 14.sp)
            }
            LazyColumn(Modifier.weight(1f)) {
                items(shown, key = { it.first }) { (k, n, _) ->
                    val on = k in picked
                    Row(Modifier.fillMaxWidth().clickable { picked = if (on) picked - k else picked + k }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(on, { picked = if (on) picked - k else picked + k })
                        Text(n + if (k.startsWith("n:")) "（名刺）" else "", color = c.label, fontSize = 16.sp)
                    }
                }
            }
            Button(onClick = { onDone(picked, labels, got) }, enabled = picked.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) { Text("${picked.size}人を足す") }
        }
    }
}

/** 年を選ぶドラム（今年の次の年まで） */
@Composable
private fun YearWheel(year: Int, c: Ios, onChange: (Int) -> Unit) {
    val now = remember { java.time.LocalDate.now().year }
    val years = remember { ((now - 40)..(now + 1)).toList() }
    val itemH = 40.dp
    val start = years.indexOf(year.coerceIn(years.first(), years.last()))
    val state = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = start)
    val fling = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(lazyListState = state)
    val half = with(androidx.compose.ui.platform.LocalDensity.current) { itemH.toPx() / 2 }
    val center by remember { derivedStateOf { (state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > half) 1 else 0).coerceIn(0, years.lastIndex) } }
    LaunchedEffect(center) { onChange(years[center]) }
    Box(Modifier.fillMaxWidth().height(itemH * 5)) {
        Box(Modifier.align(Alignment.Center).fillMaxWidth().height(itemH).clip(RoundedCornerShape(8.dp)).background(c.line.copy(alpha = 0.35f)))
        LazyColumn(Modifier.fillMaxSize(), state = state, flingBehavior = fling, contentPadding = PaddingValues(vertical = itemH * 2),
            horizontalAlignment = Alignment.CenterHorizontally) {
            items(years.size) { i ->
                Box(Modifier.height(itemH).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("${years[i]}年", color = if (i == center) c.label else c.sub, fontSize = if (i == center) 22.sp else 17.sp,
                        fontWeight = if (i == center) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}

/** 帳面の名前と年 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun BookNameDialog(name0: String, year0: Int, names: List<String>, title: String, c: Ios, onDismiss: () -> Unit, onDone: (String, Int) -> Unit) {
    var name by remember { mutableStateOf(name0) }
    var year by remember { mutableIntStateOf(year0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                YearWheel(year, c) { year = it }
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("帳面の名前（年賀状・DM など）") }, singleLine = true)
                if (names.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { names.forEach { n -> AssistChip(onClick = { name = n }, label = { Text(n) }) } }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(name.trim(), year) }) { Text("決める") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("やめる") } },
    )
}

/**
 * 新しい帳面：年（ドラム）・名前と、最初に入れる人（ほかの帳面から写す・連絡先や名刺のラベルから・空）。
 * 返す seed は人を作る仕事（連絡先を読むので IO で呼ぶ）
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun NewBookDialog(books: List<Book>, people: List<ContactsReader.Person>, cards: List<io.github.barista9409.meishi.data.Card>, c: Ios,
                          onDismiss: () -> Unit, onDone: (Book, () -> List<Book.Entry>) -> Unit) {
    val ctx = LocalContext.current
    val today = remember { java.time.LocalDate.now() }
    var year by remember { mutableIntStateOf(Nenga.defaultYear(today.year, today.monthValue)) }
    var name by remember { mutableStateOf(books.firstOrNull()?.name.orEmpty()) }
    // 中身：0 ほかの帳面から・2 ラベルから・3 空
    var from by remember { mutableIntStateOf(if (books.isNotEmpty()) 0 else 2) }
    var srcId by remember { mutableStateOf(books.firstOrNull()?.id) }
    val src = books.firstOrNull { it.id == srcId }
    var keep by remember(srcId) { mutableStateOf(src?.allLabels.orEmpty().toSet()) }
    var only by remember(srcId) { mutableStateOf(setOf<String>()) }
    var label by remember { mutableStateOf<String?>(null) }
    var labelSource by remember { mutableIntStateOf(0) }
    var giveLabel by remember { mutableStateOf("") }
    var pickLabel by remember { mutableStateOf(false) }
    val labels = remember(labelSource, people, cards) {
        (if (labelSource == 0) people.flatMap { it.labels } else cards.flatMap { it.tagList }).groupingBy { it }.eachCount()
    }
    val names = books.map { it.name }.filter { it.isNotBlank() }.distinct()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新しい帳面") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                YearWheel(year, c) { year = it }
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("帳面の名前（年賀状・DM など）") }, singleLine = true)
                if (names.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { names.forEach { n -> AssistChip(onClick = { name = n }, label = { Text(n) }) } }
                Text("最初に入れる人", style = MaterialTheme.typography.labelLarge)
                @Composable fun Choice(i: Int, text: String) {
                    Row(Modifier.fillMaxWidth().clickable { from = i }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(from == i, { from = i }); Text(text, color = c.label, fontSize = 14.sp)
                    }
                }
                if (books.isNotEmpty()) {
                    Choice(0, "ほかの帳面から写す（名前・住所ごと。送った・届いたは写さない）")
                    if (from == 0) Column(Modifier.padding(start = 40.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            books.take(12).forEach { b -> FilterChip(srcId == b.id, onClick = { srcId = b.id }, label = { Text("${b.title}（${b.entries.size}人）") }) }
                        }
                        if (src != null && src.allLabels.isNotEmpty()) {
                            Text("持ってくるラベル", color = c.sub, fontSize = 12.sp)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                src.allLabels.forEach { l -> FilterChip(l in keep, onClick = { keep = if (l in keep) keep - l else keep + l }, label = { Text(l) }) }
                            }
                            Text("この人だけ写す（どれかが付いている人。選ばなければ全員）", color = c.sub, fontSize = 12.sp)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                src.allLabels.forEach { l -> FilterChip(l in only, onClick = { only = if (l in only) only - l else only + l }, label = { Text(l) }) }
                            }
                            Text("${src.carryTo(keep, only).size}人を写します", color = c.sub, fontSize = 12.sp)
                        }
                    }
                }
                Choice(2, "連絡先・名刺のラベルから")
                if (from == 2) Column(Modifier.padding(start = 40.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(labelSource == 0, onClick = { labelSource = 0; label = null }, label = { Text("連絡先") })
                        FilterChip(labelSource == 1, onClick = { labelSource = 1; label = null }, label = { Text("名刺") })
                        AssistChip(onClick = { pickLabel = true }, label = { Text(label ?: "ラベルを選ぶ") })
                    }
                    OutlinedTextField(giveLabel, { giveLabel = it }, Modifier.fillMaxWidth(), label = { Text("帳面で付けるラベル（なくてもよい）") }, singleLine = true)
                }
                Choice(3, "空（あとで人を足す）")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val b = Book(year = year, name = name.trim(), senders = if (from == 0) src?.senders.orEmpty() else emptyMap(),
                    labels = if (from == 0) src?.allLabels.orEmpty().filter { it in keep } else listOfNotNull(giveLabel.trim().takeIf { it.isNotEmpty() }))
                val s = src; val k = keep; val o = only; val l = label; val ls = labelSource; val give = listOfNotNull(giveLabel.trim().takeIf { it.isNotEmpty() })
                onDone(b) {
                    when (from) {
                        0 -> s?.carryTo(k, o).orEmpty()
                        2 -> if (ls == 0) Sources.fromContacts(ctx, people.filter { l in it.labels }).map { Book.Entry.of(it).copy(labels = give) }
                             else Sources.fromCards(cards.filter { l in it.tagList }).map { Book.Entry.of(it).copy(labels = give) }
                        else -> emptyList()
                    }
                }
            }, enabled = (from != 2 || label != null) && (from != 0 || src != null)) { Text("作る") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("やめる") } },
    )
    if (pickLabel) LabelPickSheet(labels, label, c, onDismiss = { pickLabel = false }, onEdit = {}, onNew = {}, noun = "入れる人のラベル", total = null,
        editable = false) { pickLabel = false; label = it }
}

/**
 * 年賀状リスト（Excel・CSV）の読み込み。全員を帳面に入れる（連絡先は変えない。違いはあとで「連絡先と比べる」で）。
 * 年の列ごとに帳面を分け、送った・届いたは選んだラベルに、喪中は選んだラベルに付ける
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ImportPane(rows: List<NengaRow>, books: List<Book>, c: Ios, onDismiss: () -> Unit,
                       onDone: (name: String, mourn: String, extra: List<String>, fallbackYear: Int) -> Unit) {
    BackHandler(onBack = onDismiss)
    val today = remember { java.time.LocalDate.now() }
    var name by remember { mutableStateOf("年賀状") }
    var mourn by remember { mutableStateOf("喪中") }
    var extra by remember { mutableStateOf("") }
    var fallback by remember { mutableIntStateOf(Nenga.defaultYear(today.year, today.monthValue)) }
    val extras = extra.split(Regex("[、,]")).map { it.trim() }.filter { it.isNotEmpty() }
    val plan = remember(rows, fallback) { Book.fromRows(rows, fallback, "y", emptyList()).mapValues { it.value.size } }
    val hasYears = rows.any { it.years.isNotEmpty() }
    val known = books.flatMap { it.allLabels }.distinct()
    Column(Modifier.fillMaxSize().background(c.grouped).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDismiss) { Text("やめる") }
            Text("リストの読み込み", Modifier.weight(1f), textAlign = TextAlign.Center, color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { onDone(name.trim(), mourn.trim(), extras, fallback) }) { Text("読み込む", fontWeight = FontWeight.Bold) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${rows.size}人を読みました。全員を帳面に入れます（名前・住所・連名・会社も）。連絡先は変えません",
                color = c.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            Text("入れる帳面：" + plan.entries.joinToString("、") { (y, n) -> "${y}年（${n}人）" } +
                if (hasYears) "。年の列ごとに分け、どの年にも印のない人はいちばん新しい年に入れます" else "", color = c.label, fontSize = 14.sp)
            if (!hasYears) YearWheel(fallback, c) { fallback = it }
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("帳面の名前（同じ年・同じ名前の帳面があれば、そこに足す）") }, singleLine = true)
            Text("リストで送った・届いた人には、帳面の「送った」「届いた」を付けます", color = c.sub, fontSize = 12.sp)
            OutlinedTextField(mourn, { mourn = it }, Modifier.fillMaxWidth(), label = { Text("リストで「喪中」の人に付けるラベル") }, singleLine = true)
            OutlinedTextField(extra, { extra = it }, Modifier.fillMaxWidth(), label = { Text("ほかに付けるラベル（家族・仕事 など。「、」で区切る）") }, singleLine = true)
            if (known.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                known.forEach { n -> AssistChip(onClick = { extra = (extras + n).distinct().joinToString("、") }, label = { Text(n) }) }
            }
            Text("ラベルはどれも空にできます", color = c.sub, fontSize = 12.sp)
            rows.take(300).forEach { r ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(c.card).padding(10.dp)) {
                    Text((listOf(r.name) + r.joint).joinToString("・"), color = c.label, fontSize = 15.sp)
                    Text((listOf(r.postal.takeIf { s -> s.isNotEmpty() }?.let { s -> "〒$s" }, r.address, r.building)).filterNotNull().filter { it.isNotEmpty() }.joinToString(" "),
                        color = c.sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (r.years.isNotEmpty()) Text(r.years.entries.sortedBy { it.key }.joinToString("・") { (y, m) ->
                        "$y：" + listOfNotNull("送った".takeIf { m.sent }, "届いた".takeIf { m.got }, "喪中".takeIf { m.mourn }).joinToString("・")
                    }, color = c.sub, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** 1人に付いたラベル。押すと送った・届いたを付けたり、ラベルを外したりできる */
@Composable
private fun EntryLabel(book: Book, e: Book.Entry, l: String, c: Ios, onSave: (Book) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val sent = l in e.sent; val got = l in e.got; val skip = l in e.skip
    val color = when { sent -> c.blue; got -> Color(0xFF34C759); skip -> Color(0xFF8E8E93); else -> Color.Transparent }
    Box {
        Text(l + listOfNotNull("送✓".takeIf { sent }, "届✓".takeIf { got }, "送らない".takeIf { skip }).joinToString(" ", prefix = " ").trimEnd(),
            Modifier.clip(RoundedCornerShape(6.dp)).background(color).then(if (color == Color.Transparent) Modifier.border(1.dp, c.line, RoundedCornerShape(6.dp)) else Modifier)
                .clickable { open = true }.padding(horizontal = 8.dp, vertical = 3.dp),
            color = if (color == Color.Transparent) c.label else Color.White, fontSize = 13.sp)
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(text = { Text((if (sent) "✓ " else "　") + "送った") }, onClick = { open = false; onSave(book.mark(listOf(e.id), l, sent = !sent)) })
            DropdownMenuItem(text = { Text((if (got) "✓ " else "　") + "届いた") }, onClick = { open = false; onSave(book.mark(listOf(e.id), l, got = !got)) })
            DropdownMenuItem(text = { Text((if (skip) "✓ " else "　") + "送らない（刷るときに外す）") }, onClick = { open = false; onSave(book.mark(listOf(e.id), l, skip = !skip)) })
            DropdownMenuItem(text = { Text("「$l」を外す", color = Color(0xFFFF3B30)) }, onClick = { open = false; onSave(book.setLabel(listOf(e.id), l, false)) })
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
    val common = have.ifEmpty { listOf("家族", "仕事", "喪中", "寒中見舞い") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("ラベル") }, singleLine = true)
                if (initial.isEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { common.forEach { l -> AssistChip(onClick = { name = l }, label = { Text(l) }) } }
                if (onDelete != null) TextButton(onClick = onDelete) { Text("このラベルを消す", color = Color(0xFFFF3B30)) }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(name.trim()) }, enabled = name.isNotBlank()) { Text("決める") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("やめる") } },
    )
}

/** この帳面のラベルの一覧：名前を変える・消す */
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


/** 差出人の選び先の名前（同じ名前がほかにあれば住所の頭を足す） */
private fun senderLabel(s: Sender, all: List<Sender>): String {
    fun name(x: Sender) = (listOf(x.family + x.given) + x.joint).filter { it.isNotBlank() }.joinToString("・").ifBlank { "（名前なし）" }
    val n = name(s) + if (!s.show) "（入れない）" else ""
    return if (all.count { name(it) == name(s) } > 1) n + " " + (s.address.firstOrNull() ?: s.postal).take(8) else n
}

/** 差出人（はがきの左下）。送るラベルの組み合わせごとに覚え、登録した差出人から選んで切り替える */
@Composable
private fun SenderDialog(s: Sender, note: String, c: Ios, onDismiss: () -> Unit, onRemove: (() -> Unit)? = null, onDone: (Sender) -> Unit) {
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
                Text(note, color = c.sub, fontSize = 12.sp)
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
                if (onRemove != null) TextButton(onClick = onRemove) { Text("登録から外す", color = Color(0xFFFF3B30)) }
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
private fun AtenaEditor(a: Atena, f: Atena.Fix?, store: PrintStore, sender: Sender, c: Ios, sourceName: String?, onDismiss: () -> Unit,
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
    val font = remember { Postcard.usable(ctx, store.font) }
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
            if (sourceChanged && sourceName != null) Section("直す先", c) {
                listOf(false to "宛名印刷だけ（$sourceName はそのまま）", true to "$sourceName も直す").forEach { (v, t) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { toSource = v; store.toSource = v }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(toSource == v, { toSource = v; store.toSource = v }); Text(t, color = c.label)
                    }
                }
                Text(if (toSource) "名前・所属先・住所を$sourceName に書きます。敬称・連名は宛名印刷だけに残ります"
                     else "宛名印刷だけの直しは$sourceName の画面の「宛名印刷」にも出ます", color = c.sub, fontSize = 12.sp)
            }
            Text("この帳面に保存します（連絡先とは別に持ちます）", Modifier.padding(16.dp), color = c.sub, fontSize = 12.sp)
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




/**
 * 見本：1枚ずつめくるか、一覧（小さな見本を並べる）で確かめる。押すとその人の宛名（名前・敬称・連名・住所など）を直せる。
 * 下で文字の形（フォント）・ずれの直しを選び、印刷か PDF
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PreviewPane(list: List<Atena>, store: PrintStore, sender: Sender, title: String, c: Ios, markText: String, onMarkSent: () -> Unit,
                        page0: Int = 0, onEdit: ((Atena, Int) -> Unit)? = null, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)
    var ox by remember { mutableFloatStateOf(store.offsetX) }
    var oy by remember { mutableFloatStateOf(store.offsetY) }
    var zoom by remember { mutableStateOf(store.zoomPercent) }
    var printerChosen by remember { mutableStateOf(store.printerChosen) }
    var fine by rememberSaveable { mutableStateOf(false) }
    var printerDialog by remember { mutableStateOf(false) }
    val askPrinter = PrinterPreset.shouldAsk(printerChosen, zoom, ox, oy)
    fun choose(pr: PrinterPreset) {
        zoom = pr.zoomPercent; ox = pr.offsetX; oy = pr.offsetY; printerChosen = true
        store.zoomPercent = zoom; store.offsetX = ox; store.offsetY = oy; store.printerChosen = true
    }
    var font by remember { mutableStateOf(Postcard.usable(ctx, store.font)) }
    fun printNow() = PrintDoc.print(ctx, list, sender, ox, oy, "宛名_$title", font, zoom / 100f)
    // プリンターを選ばないまま刷ろうとしたら、先に聞く（選んだらそのまま印刷の画面へ）
    if (printerDialog) AlertDialog(
        onDismissRequest = { printerDialog = false },
        title = { Text("どのプリンターで刷りますか？") },
        text = {
            Column {
                Text("プリンターによって縮んで刷られるので、それに合わせて直します。次からは聞きません")
                PrinterPreset.ALL.forEach { pr -> TextButton(onClick = { printerDialog = false; choose(pr); printNow() }, modifier = Modifier.fillMaxWidth()) { Text(pr.name) } }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { printerDialog = false }) { Text("やめる") } },
    )
    var fonts by remember { mutableStateOf(Postcard.fonts(ctx)) }
    var grid by rememberSaveable { mutableStateOf(false) }
    // フォントを足す（本人が持っている .ttf / .otf / .ttc。アプリの中に写す）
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
            if (id == null) Toast.makeText(ctx, "フォントを読めませんでした（.ttf・.otf・.ttc を選んでください）", Toast.LENGTH_LONG).show()
            else { fonts = Postcard.fonts(ctx); font = id; store.font = id }
        }
    }
    val pager = rememberPagerState(initialPage = page0.coerceIn(0, (list.size - 1).coerceAtLeast(0))) { list.size }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { PrintDoc.write(ctx, list, sender, ox, oy, it, font, zoom / 100f) } }.isSuccess }
            Toast.makeText(ctx, if (ok) "PDF を保存しました（${list.size}枚）" else "PDF を保存できませんでした", Toast.LENGTH_SHORT).show()
        }
    }
    Column(Modifier.fillMaxSize().background(c.grouped).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("< 戻る") }
            Text(if (grid) "見本の一覧（${list.size}枚）" else "見本 ${pager.currentPage + 1} / ${list.size}", Modifier.weight(1f), textAlign = TextAlign.Center,
                color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { grid = !grid }) { Text(if (grid) "1枚ずつ" else "一覧") }
        }
        if (grid) {
            // 一覧：押すと、その1枚を大きく出す
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Fixed(3), Modifier.weight(1f).padding(horizontal = 8.dp)) {
                items(list.size) { i ->
                    val a = list[i]
                    var bmp by remember(a, ox, oy, font) { mutableStateOf<android.graphics.Bitmap?>(null) }
                    LaunchedEffect(a, ox, oy, font) { bmp = withContext(Dispatchers.Default) { Postcard.preview(ctx, a, sender, 260, ox, oy, font) } }
                    Column(Modifier.padding(4.dp).clip(RoundedCornerShape(6.dp)).clickable { grid = false; scope.launch { pager.scrollToPage(i) } }.padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().aspectRatio(Postcard.W / Postcard.H).background(Color.White).border(0.5.dp, c.line)) {
                            bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }
                        }
                        Text("${i + 1}. " + a.label, color = if (a.problems.isEmpty()) c.label else Color(0xFFFF9500), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else {
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
                val a = list[i]
                var bmp by remember(a, ox, oy, font) { mutableStateOf<android.graphics.Bitmap?>(null) }
                LaunchedEffect(a, ox, oy, font) { bmp = withContext(Dispatchers.Default) { Postcard.preview(ctx, a, sender, 800, ox, oy, font) } }
                Box(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                    bmp?.let { Image(it.asImageBitmap(), "はがきの見本", Modifier.fillMaxHeight().aspectRatio(Postcard.W / Postcard.H).border(0.5.dp, c.line)
                        .clickable(enabled = onEdit != null) { onEdit?.invoke(a, i) }) }
                }
            }
            // この1枚の人と、宛名を直すボタン
            list.getOrNull(pager.currentPage)?.let { a ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.label + " " + a.honorific, color = c.label, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (a.problems.isNotEmpty()) Text("⚠ " + a.problems.joinToString("・"), color = Color(0xFFFF9500), fontSize = 12.sp)
                    }
                    if (onEdit != null) OutlinedButton(onClick = { onEdit(a, pager.currentPage) }) { Text("この宛名を直す") }
                }
            }
        }
        // 文字の形（フォント）：名前をそのフォントで見せる
        Text("文字の形（フォント）", Modifier.padding(start = 16.dp, top = 8.dp), color = c.sub, fontSize = 13.sp)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            fonts.forEach { (id, name) ->
                val family = remember(id) { runCatching { androidx.compose.ui.text.font.FontFamily(Postcard.typeface(ctx, id)) }.getOrNull() }
                FilterChip(font == id, onClick = { font = id; store.font = id }, label = {
                    Column {
                        Text("見本 太郎 様", fontFamily = family, fontSize = 17.sp, maxLines = 1)
                        Text(name, fontSize = 11.sp, color = c.sub, maxLines = 1)
                    }
                })
            }
            AssistChip(onClick = { addFont.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-otf", "application/vnd.ms-opentype", "application/octet-stream")) },
                label = { Text("＋ 足す") })
        }
        Text(if (onEdit != null) "名前・敬称・連名・住所を直すときは、見本を押すか「この宛名を直す」。赤い枠は見本だけで印刷されません"
             else "赤い枠は見本だけで、印刷されません", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = c.sub, fontSize = 12.sp)
        // プリンターを選ぶと、大きさとずれの直しがまとめて入る（値は覚えておく）
        Text("プリンター", Modifier.padding(start = 16.dp, top = 4.dp), color = c.sub, fontSize = 13.sp)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrinterPreset.ALL.forEach { pr -> FilterChip(!askPrinter && pr.matches(zoom, ox, oy), onClick = { choose(pr) }, label = { Text(pr.name, maxLines = 1) }) }
        }
        Row(Modifier.fillMaxWidth().clickable { fine = !fine }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(when {
                askPrinter -> "⚠ プリンターを選んでください"
                PrinterPreset.ALL.any { it.matches(zoom, ox, oy) } -> "このプリンターに合わせて刷ります"
                else -> "細かく直した値で刷ります（$zoom%%・%+.1f, %+.1f mm）".format(ox, oy)
            }, Modifier.weight(1f), color = if (askPrinter) Color(0xFFFF9500) else c.sub, fontSize = 12.sp)
            Text(if (fine) "細かく直す ▲" else "細かく直す ▼", color = c.blue, fontSize = 13.sp)
        }
        if (fine) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("位置", color = c.label, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Nudge("←", c) { ox -= 0.5f; store.offsetX = ox }
                Nudge("→", c) { ox += 0.5f; store.offsetX = ox }
                Nudge("↑", c) { oy -= 0.5f; store.offsetY = oy }
                Nudge("↓", c) { oy += 0.5f; store.offsetY = oy }
                Text("%+.1f, %+.1f mm".format(ox, oy), color = c.sub, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("大きさ（見本は変わりません）", color = c.label, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Nudge("−", c) { zoom = (zoom - 1).coerceAtLeast(90); store.zoomPercent = zoom }
                Nudge("＋", c) { zoom = (zoom + 1).coerceAtMost(120); store.zoomPercent = zoom }
                Text("$zoom%", color = c.sub, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { save.launch("宛名_$title.pdf") }, modifier = Modifier.weight(1f)) { Text("PDF で保存") }
            Button(onClick = { if (askPrinter) printerDialog = true else printNow() }, modifier = Modifier.weight(1f)) { Text("印刷する") }
        }
        // 刷り終わったら、この人たちに「送った」の記録を付ける
        var marked by remember { mutableStateOf(false) }
        TextButton(onClick = { onMarkSent(); marked = true; Toast.makeText(ctx, "${list.size}人に「送った」を付けました", Toast.LENGTH_SHORT).show() },
            enabled = !marked, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(if (marked) "「送った」を付けました" else markText)
        }
    }
}

@Composable
private fun Nudge(t: String, c: Ios, onClick: () -> Unit) {
    Text(t, Modifier.padding(horizontal = 2.dp).size(36.dp).clip(CircleShape).background(c.card).clickable(onClick = onClick).wrapContentSize(),
        color = c.blue, fontSize = 17.sp)
}

/** 送った・届いたの小さな印（付いていれば色つき。押すと切り替え） */
@Composable
private fun Mark(text: String, on: Boolean, color: Color, c: Ios, onClick: () -> Unit) {
    Text((if (on) "✓ " else "") + text, Modifier.clip(RoundedCornerShape(6.dp)).background(if (on) color else Color.Transparent)
        .then(if (on) Modifier else Modifier.border(1.dp, c.line, RoundedCornerShape(6.dp))).clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 3.dp), color = if (on) Color.White else c.sub, fontSize = 13.sp)
}
