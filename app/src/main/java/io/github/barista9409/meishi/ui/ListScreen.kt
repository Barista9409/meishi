package io.github.barista9409.meishi.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import io.github.barista9409.meishi.data.Card
import io.github.barista9409.meishi.data.Normalizer
import io.github.barista9409.meishi.update.UpdateInfo
import java.util.Calendar

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListScreen(
    vm: MainViewModel,
    pendingUpdate: UpdateInfo?,
    onOpen: (Long) -> Unit,
    onEdit: (Long) -> Unit,
    onSettings: () -> Unit,
    onUpdate: () -> Unit,
) {
    val cards by vm.visible.collectAsState()
    val all by vm.all.collectAsState()
    val filter by vm.filter.collectAsState()
    val sort by vm.sort.collectAsState()
    val tags by vm.tags.collectAsState()
    val companies by vm.companies.collectAsState()
    val processing by vm.processing.collectAsState()
    val reviewCount by vm.reviewCount.collectAsState()
    val contactsCount by vm.contactsCount.collectAsState()
    var contactsNotice by remember { mutableStateOf<String?>(null) }
    var confirmUnlink by remember { mutableStateOf<Card?>(null) }
    val contactsGate = io.github.barista9409.meishi.contacts.rememberContactsGate { contactsNotice = it }
    fun toggleContacts(c: Card) {
        if (c.inContacts) confirmUnlink = c else contactsGate { vm.save(c.copy(inContacts = true)) }
    }
    contactsNotice?.let { n -> AlertDialog(onDismissRequest = { contactsNotice = null }, text = { Text(n) }, confirmButton = { TextButton(onClick = { contactsNotice = null }) { Text("OK") } }) }
    confirmUnlink?.let { c ->
        AlertDialog(
            onDismissRequest = { confirmUnlink = null },
            text = { Text("${c.displayName} を Google の連絡先からはずしますか？（名刺は残ります）") },
            confirmButton = { TextButton(onClick = { confirmUnlink = null; vm.save(c.copy(inContacts = false)) }) { Text("はずす") } },
            dismissButton = { TextButton(onClick = { confirmUnlink = null }) { Text("やめる") } },
        )
    }
    val message by vm.message.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var sortMenu by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    // 要確認がなくなったら、要確認だけの絞り込みを自動で外す（何もないように見えないように）
    LaunchedEffect(reviewCount) {
        if (reviewCount == 0 && filter.reviewOnly) vm.filter.value = filter.copy(reviewOnly = false)
    }

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.message.value = null }
    }

    val scanner = rememberCardScanner(pageLimit = 30) { uris ->
        vm.addFromImages(uris) { ids ->
            when {
                ids.size == 1 -> onEdit(ids.first())
                ids.size > 1 -> {
                    vm.filter.value = Filter(reviewOnly = true); tab = 0
                    vm.message.value = "${ids.size} 枚を登録しました。内容を確認してください"
                }
            }
        }
    }

    val c = ios()
    var sortSheet by remember { mutableStateOf(false) }
    var tagSheet by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = c.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallFloatingActionButton(onClick = scanner.pickFromGallery) { Icon(Icons.Default.Photo, "写真から登録") }
                ExtendedFloatingActionButton(
                    onClick = scanner.scan,
                    icon = { Icon(Icons.Default.CameraAlt, null) },
                    text = { Text("名刺を撮る") },
                )
            }
        },
    ) { pad ->
        // 連絡先の画面とそろえる：右上に設定、大きな見出し、灰色の検索、丸いボタンの絞り込み
        Column(Modifier.fillMaxSize().background(c.bg).padding(top = pad.calculateTopPadding())) {
            Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "設定", tint = c.blue) }
            }
            Text("名刺", Modifier.padding(horizontal = 16.dp), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = c.label)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(36.dp).clip(RoundedCornerShape(10.dp)).background(c.fill).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Search, null, Modifier.size(20.dp), tint = c.sub)
                Spacer(Modifier.width(6.dp))
                Box(Modifier.weight(1f)) {
                    if (filter.query.isEmpty()) Text("検索（名前・所属先・電話・メモなど）", color = c.sub, fontSize = 17.sp, maxLines = 1)
                    BasicTextField(filter.query, { vm.filter.value = filter.copy(query = it) }, singleLine = true,
                        textStyle = TextStyle(color = c.label, fontSize = 17.sp), cursorBrush = SolidColor(c.blue), modifier = Modifier.fillMaxWidth())
                }
                if (filter.query.isNotEmpty()) Icon(Icons.Default.Cancel, "消す", Modifier.size(18.dp).clickable { vm.filter.value = filter.copy(query = "") }, tint = c.sub)
            }
            // 並び▼・タグ▼・ピン（連絡先の「すべて▼・ラベル▼・ピン」と同じ並び）
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                DropPill(if (tab == 1) "所属先ごと" else sort.label, false, c, Modifier.weight(1f, fill = false)) { sortSheet = true }
                val t = filter.tag
                DropPill(t ?: if (filter.contactsOnly) "連絡先に入れた" else "タグ", t != null || filter.contactsOnly, c, Modifier.weight(1f, fill = false),
                    color = t?.let { labelColor(it) }) { tagSheet = true }
                if (reviewCount > 0 || filter.reviewOnly) Pill("要確認 $reviewCount", filter.reviewOnly, c) { vm.filter.value = filter.copy(reviewOnly = !filter.reviewOnly) }
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(if (filter.favoritesOnly) c.blue else c.fill)
                        .clickable { vm.filter.value = filter.copy(favoritesOnly = !filter.favoritesOnly) },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.PushPin, "ピンの名刺だけ", Modifier.size(20.dp), tint = if (filter.favoritesOnly) Color.White else c.label) }
            }
            // 所属先で絞り込んでいるとき
            filter.company?.let { co ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("「$co」${cards.size}人", Modifier.weight(1f), color = c.sub, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("絞り込みをやめる", Modifier.clip(RoundedCornerShape(8.dp)).clickable { vm.filter.value = filter.copy(company = null) }
                        .padding(horizontal = 8.dp, vertical = 4.dp), color = c.blue, fontSize = 15.sp)
                }
            }
            if (pendingUpdate != null) Text(
                "新しい版 ${pendingUpdate.versionName} があります。押すとアップデートします",
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(c.blue)
                    .clickable(onClick = onUpdate).padding(12.dp),
                color = Color.White, fontSize = 15.sp,
            )
            if (processing > 0) Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(c.fill).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = c.blue)
                Spacer(Modifier.width(12.dp))
                Text("名刺を読み取り中…（残り $processing 枚）", color = c.label, fontSize = 15.sp)
            }

            if (sortSheet) SortSheet(sort, tab == 1, companies.size, c, onDismiss = { sortSheet = false }) { s ->
                sortSheet = false
                if (s == null) tab = 1 else { tab = 0; vm.setSort(s) }
            }
            if (tagSheet) TagSheet(tags, filter, contactsCount, c, onDismiss = { tagSheet = false }) { f -> tagSheet = false; vm.filter.value = f; tab = 0 }

            when {
                all.isEmpty() && processing == 0 -> EmptyState(onScan = scanner.scan, onSettings = onSettings)
                tab == 0 -> CardList(cards, sort, filter, all.size, c, onClear = { vm.filter.value = Filter() }, onOpen, onContacts = ::toggleContacts)
                else -> CompanyList(companies, c) { name -> vm.filter.value = filter.copy(company = name); tab = 0 }
            }
        }
    }
}

/** 押すと下から一覧が出る丸いボタン（右に▼） */
@Composable
private fun DropPill(text: String, on: Boolean, c: Ios, modifier: Modifier = Modifier, color: Color? = null, onClick: () -> Unit) {
    val bg = if (on) color ?: c.blue else c.fill
    val fg = if (on) Color.White else c.label
    Row(
        modifier.clip(RoundedCornerShape(50)).background(bg).clickable(onClick = onClick).padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = fg, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Icon(Icons.Default.ArrowDropDown, null, Modifier.size(20.dp), tint = fg)
    }
}

/** 下から出る、白い角丸の縦の一覧 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(title: String, c: Ios, onDismiss: () -> Unit, rows: List<SheetRow>) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.grouped) {
        Text(title, Modifier.fillMaxWidth().padding(bottom = 8.dp), color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card)
            .verticalScroll(rememberScrollState())) {
            rows.forEachIndexed { i, r ->
                Row(Modifier.fillMaxWidth().clickable(onClick = r.onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    r.dot?.let { Box(Modifier.size(12.dp).clip(CircleShape).background(it)); Spacer(Modifier.width(12.dp)) }
                    Text(r.title, Modifier.weight(1f), color = c.label, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    r.count?.let { Text("$it", color = c.sub, fontSize = 15.sp) }
                    Box(Modifier.width(32.dp), contentAlignment = Alignment.CenterEnd) {
                        if (r.on) Icon(Icons.Default.Check, "選んでいる", Modifier.size(20.dp), tint = c.blue)
                    }
                }
                if (i < rows.lastIndex) Box(Modifier.fillMaxWidth().padding(start = if (r.dot != null) 40.dp else 16.dp).height(0.5.dp).background(c.line))
            }
        }
    }
}

private class SheetRow(val title: String, val on: Boolean, val count: Int? = null, val dot: Color? = null, val onClick: () -> Unit)

/** 並び順（と、所属先ごとにまとめた一覧）を選ぶ。null は「所属先ごと」 */
@Composable
private fun SortSheet(sort: SortOrder, byCompany: Boolean, companies: Int, c: Ios, onDismiss: () -> Unit, onPick: (SortOrder?) -> Unit) {
    Sheet("並び", c, onDismiss, SortOrder.entries.map { s -> SheetRow(s.label, !byCompany && s == sort) { onPick(s) } } +
        SheetRow("所属先ごと", byCompany, companies) { onPick(null) })
}

/** タグで絞り込む（色つき）。「連絡先に入れた名刺」もここで */
@Composable
private fun TagSheet(tags: List<Pair<String, Int>>, filter: Filter, contacts: Int, c: Ios, onDismiss: () -> Unit, onPick: (Filter) -> Unit) {
    val rows = mutableListOf(SheetRow("すべて", filter.tag == null && !filter.contactsOnly, dot = c.sub) { onPick(filter.copy(tag = null, contactsOnly = false)) })
    if (contacts > 0 || filter.contactsOnly) rows += SheetRow("連絡先に入れた名刺", filter.contactsOnly, contacts, c.blue) { onPick(filter.copy(tag = null, contactsOnly = true)) }
    tags.forEach { (t, n) -> rows += SheetRow(t, filter.tag == t, n, labelColor(t)) { onPick(filter.copy(tag = t, contactsOnly = false)) } }
    Sheet("タグ", c, onDismiss, rows)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CardList(cards: List<Card>, sort: SortOrder, filter: Filter, total: Int, c: Ios, onClear: () -> Unit, onOpen: (Long) -> Unit, onContacts: (Card) -> Unit) {
    if (cards.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (filter.active) "絞り込みに合う名刺はありません" else "名刺がありません", color = c.sub, fontSize = 17.sp)
            if (filter.active) {
                Text("（名刺は全部で $total 枚あります）", color = c.sub, fontSize = 15.sp)
                TextButton(onClick = onClear) { Text("絞り込みを外して全部を見る", color = c.blue) }
            }
        }
        return
    }
    val groups = remember(cards, sort) { cards.groupBy { headerOf(it, sort) }.toList() }
    LazyColumn(contentPadding = PaddingValues(bottom = 160.dp)) {
        groups.forEach { (header, list) ->
            if (header.isNotEmpty()) stickyHeader(key = "h_$header") {
                Text(header, Modifier.fillMaxWidth().background(c.bg).padding(start = 16.dp, top = 6.dp, bottom = 4.dp),
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.sub)
            }
            itemsIndexed(list, key = { _, it -> it.id }) { i, card -> CardRow(card, c, last = i == list.lastIndex, onOpen, onContacts) }
        }
        item(key = "count") {
            Text("${cards.size}枚の名刺", Modifier.fillMaxWidth().padding(vertical = 16.dp), color = c.sub, fontSize = 15.sp, textAlign = TextAlign.Center)
        }
    }
}

private fun dayLabel(t: Long): String = Calendar.getInstance().apply { timeInMillis = t }.let {
    "%d/%02d/%02d".format(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH))
}

private fun headerOf(c: Card, sort: SortOrder): String = when (sort) {
    SortOrder.ADDED -> dayLabel(c.metAt)
    SortOrder.NAME -> Normalizer.indexLabel(c.sortName)
    SortOrder.COMPANY -> c.company.ifBlank { "（所属先なし）" }
}

/** 1行：名前（太く）とタグの札、下に所属先。右にピンと、Google の連絡先に入れる・はずす */
@Composable
private fun CardRow(card: Card, c: Ios, last: Boolean, onOpen: (Long) -> Unit, onContacts: ((Card) -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().clickable { onOpen(card.id) }) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(card.displayName.ifBlank { "（名前なし）" }, Modifier.weight(1f, fill = false), color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (card.needsReview) LabelTag("要確認")
                    card.tagList.take(2).forEach { LabelTag(it) }
                    if (card.tagList.size > 2) Text("+${card.tagList.size - 2}", Modifier.padding(start = 4.dp), color = c.sub, fontSize = 12.sp)
                }
                val sub = affiliation(card)
                if (sub.isNotBlank()) Text(sub, color = c.sub, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (card.favorite) Icon(Icons.Default.PushPin, "ピン", Modifier.padding(start = 4.dp).size(14.dp), tint = c.sub)
            onContacts?.let { toggle ->
                IconButton(onClick = { toggle(card) }) {
                    if (card.inContacts) Icon(Icons.Default.Contacts, "連絡先からはずす", Modifier.size(20.dp), tint = c.blue)
                    else Icon(Icons.Outlined.PersonAdd, "連絡先に入れる", Modifier.size(20.dp), tint = c.sub)
                }
            } ?: Spacer(Modifier.width(12.dp))
        }
        if (!last) Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(0.5.dp).background(c.line))
    }
}

/** 「所属先, 部署 役職」の1行 */
fun affiliation(c: Card): String {
    val post = listOf(c.department, c.title).filter { it.isNotBlank() }.joinToString(" ")
    return listOf(c.company, post).filter { it.isNotBlank() }.joinToString(", ")
}

@Composable
private fun CompanyList(groups: List<CompanyGroup>, c: Ios, onPick: (String) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(bottom = 160.dp)) {
        itemsIndexed(groups, key = { _, g -> g.name }) { i, g ->
            Column(Modifier.fillMaxWidth().clickable { onPick(g.cards.first().company) }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(g.name, color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(g.cards.take(4).joinToString("、") { it.displayName } + if (g.cards.size > 4) " ほか" else "",
                            color = c.sub, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("${g.cards.size}人", color = c.sub, fontSize = 15.sp)
                }
                if (i < groups.lastIndex) Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(0.5.dp).background(c.line))
            }
        }
    }
}

@Composable
private fun EmptyState(onScan: () -> Unit, onSettings: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("名刺がまだありません", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        Text("「名刺を撮る」で撮影すると、文字を読み取って登録します。続けて何枚でも撮れます。", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        Text("Wantedly People などから書き出した CSV は、設定の「取り込み」から読み込めます。", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))
        Card(colors = CardDefaults.cardColors()) {
            Column(Modifier.padding(8.dp)) {
                TextButton(onClick = onScan) { Text("名刺を撮る") }
                TextButton(onClick = onSettings) { Text("CSV を取り込む（設定）") }
            }
        }
    }
}
