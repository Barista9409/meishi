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

    Scaffold(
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
        Column(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
            // 検索欄
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    value = filter.query,
                    onValueChange = { vm.filter.value = filter.copy(query = it) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("名刺を探す") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (filter.query.isNotEmpty()) IconButton(onClick = { vm.filter.value = filter.copy(query = "") }) { Icon(Icons.Default.Clear, "消す") }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                )
                Box {
                    IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "並び替え") }
                    DropdownMenu(sortMenu, onDismissRequest = { sortMenu = false }) {
                        SortOrder.entries.forEach { s ->
                            DropdownMenuItem(
                                text = { Text((if (s == sort) "✓ " else "　") + s.label) },
                                onClick = { vm.setSort(s); sortMenu = false },
                            )
                        }
                    }
                }
                IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "設定") }
            }

            // 絞り込み
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (filter.company != null) {
                    FilterChip(true, onClick = { vm.filter.value = filter.copy(company = null) }, label = { Text(filter.company!!) },
                        leadingIcon = { Icon(Icons.Default.Business, null, Modifier.size(18.dp)) }, trailingIcon = { Icon(Icons.Default.Clear, null, Modifier.size(18.dp)) })
                }
                if (reviewCount > 0 || filter.reviewOnly) {
                    FilterChip(filter.reviewOnly, onClick = { vm.filter.value = filter.copy(reviewOnly = !filter.reviewOnly) }, label = { Text("要確認 $reviewCount") })
                }
                FilterChip(filter.favoritesOnly, onClick = { vm.filter.value = filter.copy(favoritesOnly = !filter.favoritesOnly) },
                    label = { Text("ピン") }, leadingIcon = { Icon(Icons.Default.PushPin, null, Modifier.size(18.dp)) })
                if (contactsCount > 0 || filter.contactsOnly) {
                    FilterChip(filter.contactsOnly, onClick = { vm.filter.value = filter.copy(contactsOnly = !filter.contactsOnly) },
                        label = { Text("連絡先 $contactsCount") }, leadingIcon = { Icon(Icons.Default.Contacts, null, Modifier.size(18.dp)) })
                }
                tags.forEach { (t, n) ->
                    FilterChip(filter.tag == t, onClick = { vm.filter.value = filter.copy(tag = if (filter.tag == t) null else t) }, label = { Text("$t $n") })
                }
            }

            TabRow(selectedTabIndex = tab) {
                Tab(tab == 0, onClick = { tab = 0 }, text = { Text("名刺 ${cards.size}") })
                Tab(tab == 1, onClick = { tab = 1 }, text = { Text("所属先 ${companies.size}") })
            }
            // 今の並び順（押すと選べる）
            if (tab == 0) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${cards.size} 人", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TextButton(onClick = { sortMenu = true }) {
                        Icon(Icons.AutoMirrored.Filled.Sort, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(sort.label)
                    }
                }
            }

            if (pendingUpdate != null) {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.fillMaxWidth().clickable(onClick = onUpdate)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.SystemUpdate, null)
                        Spacer(Modifier.width(8.dp))
                        Text("新しい版 ${pendingUpdate.versionName} があります。タップしてアップデート", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (processing > 0) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("名刺を読み取り中…（残り $processing 枚）")
                    }
                }
            }

            when {
                all.isEmpty() && processing == 0 -> EmptyState(onScan = scanner.scan, onSettings = onSettings)
                tab == 0 -> CardList(cards, sort, filter, all.size, onClear = { vm.filter.value = Filter() }, onOpen, onContacts = ::toggleContacts)
                else -> CompanyList(companies) { name -> vm.filter.value = filter.copy(company = name); tab = 0 }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CardList(cards: List<Card>, sort: SortOrder, filter: Filter, total: Int, onClear: () -> Unit, onOpen: (Long) -> Unit, onContacts: (Card) -> Unit) {
    if (cards.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (filter.active) "絞り込みに合う名刺はありません" else "名刺がありません", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (filter.active) {
                Text("（名刺は全部で $total 枚あります）", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onClear) { Text("絞り込みを外して全部を見る") }
            }
        }
        return
    }
    val groups = remember(cards, sort) { cards.groupBy { headerOf(it, sort) } }
    LazyColumn(contentPadding = PaddingValues(bottom = 160.dp)) {
        groups.forEach { (header, list) ->
            if (header.isNotEmpty()) {
                stickyHeader(key = "h_$header") {
                    Text(
                        header,
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(list, key = { it.id }) { CardRow(it, onOpen, onContacts) }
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

@Composable
fun CardRow(card: Card, onOpen: (Long) -> Unit, onContacts: ((Card) -> Unit)? = null) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Row(
        Modifier.fillMaxWidth().clickable { onOpen(card.id) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 名刺の画像を丸く切り抜いて見せる
        Box(Modifier.size(60.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            val img = card.frontImage
            if (img != null) CardImage(java.io.File(ctx.filesDir, "cards/$img"), Modifier.fillMaxSize(), ContentScale.Crop)
            else Text(card.displayName.take(1), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(card.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                if (card.favorite) Icon(Icons.Default.PushPin, "ピン", Modifier.size(18.dp).padding(start = 2.dp), tint = Color(0xFFF2B01E))
                if (card.needsReview) { Spacer(Modifier.width(6.dp)); Badge(containerColor = MaterialTheme.colorScheme.tertiary) { Text("要確認") } }
            }
            val sub = affiliation(card)
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // 右端：Google の連絡先に入れる・はずす（入れている人は色つき）
        onContacts?.let { toggle ->
            IconButton(onClick = { toggle(card) }) {
                if (card.inContacts) Icon(Icons.Default.Contacts, "連絡先からはずす", tint = MaterialTheme.colorScheme.primary)
                else Icon(Icons.Outlined.PersonAdd, "連絡先に入れる", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
            }
        }
    }
}

/** 「所属先, 部署 役職」の1行 */
fun affiliation(c: Card): String {
    val post = listOf(c.department, c.title).filter { it.isNotBlank() }.joinToString(" ")
    return listOf(c.company, post).filter { it.isNotBlank() }.joinToString(", ")
}

@Composable
private fun CompanyList(groups: List<CompanyGroup>, onPick: (String) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(bottom = 160.dp)) {
        items(groups, key = { it.name }) { g ->
            Row(
                Modifier.fillMaxWidth().clickable { onPick(g.cards.first().company) }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Business, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(g.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(g.cards.take(4).joinToString("、") { it.displayName } + if (g.cards.size > 4) " ほか" else "",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("${g.cards.size}人", style = MaterialTheme.typography.labelLarge)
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
