package io.github.barista9409.meishi.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Badge
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.automirrored.filled.ArrowBackIos
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import coil.compose.AsyncImage
import io.github.barista9409.meishi.contacts.ContactsReader
import io.github.barista9409.meishi.contacts.ContactsReader.Account
import io.github.barista9409.meishi.contacts.ContactsReader.Person
import io.github.barista9409.meishi.data.Normalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** iPhone の連絡先に近い色（明るいとき・暗いとき） */
internal class Ios(dark: Boolean) {
    val bg = if (dark) Color.Black else Color.White
    val grouped = if (dark) Color.Black else Color(0xFFF2F2F7)
    val card = if (dark) Color(0xFF1C1C1E) else Color.White
    val label = if (dark) Color.White else Color.Black
    val sub = if (dark) Color(0x99EBEBF5) else Color(0x993C3C43)
    val line = if (dark) Color(0xFF38383A) else Color(0xFFC6C6C8)
    val fill = if (dark) Color(0x3D767680) else Color(0x1F767680)
    val blue = if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)
    val avatarTop = if (dark) Color(0xFF7D828C) else Color(0xFFA5ABB6)
    val avatarBottom = if (dark) Color(0xFF5E636B) else Color(0xFF858A94)
}

@Composable
internal fun ios(): Ios {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return remember(dark) { Ios(dark) }
}

/** アカウントごとの小さな点の色（並んだ順に使う。端末だけの連絡先は灰色） */
private val ACCOUNT_COLORS = listOf(Color(0xFF007AFF), Color(0xFFFF9500), Color(0xFFAF52DE), Color(0xFF34C759), Color(0xFFFF2D55), Color(0xFF5AC8FA))
private val DEVICE_COLOR = Color(0xFF8E8E93)

private fun colorOf(a: Account?, all: List<Account>): Color =
    if (a == null || a.isDevice) DEVICE_COLOR else ACCOUNT_COLORS[all.filter { !it.isDevice }.indexOf(a).coerceAtLeast(0) % ACCOUNT_COLORS.size]

/** 端末の連絡先を読み、変わったら読み直す */
@Composable
private fun rememberContacts(): Pair<List<Person>?, () -> Unit> {
    val ctx = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    var people by remember { mutableStateOf<List<Person>?>(null) }
    LaunchedEffect(version) {
        people = if (ContactsReader.canRead(ctx)) withContext(Dispatchers.IO) { runCatching { ContactsReader(ctx).all() }.getOrDefault(emptyList()) } else null
    }
    DisposableEffect(Unit) {
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(selfChange: Boolean) { version++ } }
        runCatching { ctx.contentResolver.registerContentObserver(ContactsContract.AUTHORITY_URI, true, obs) }
        onDispose { ctx.contentResolver.unregisterContentObserver(obs) }
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { version++; onPauseOrDispose { } }
    return people to { version++ }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContactsScreen(onOpen: (Long) -> Unit, onOpenCard: (String) -> Unit, onSettings: () -> Unit, updateVersion: String? = null) {
    val c = ios()
    val (people, reload) = rememberContacts()
    val ctx = LocalContext.current
    // 読むだけでなく書く許可も一緒に聞く（GitHub との同期で、AI が直した連絡先を端末に入れるため）
    var canWrite by remember { mutableStateOf(io.github.barista9409.meishi.contacts.ContactsSync.hasPermission(ctx)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        canWrite = io.github.barista9409.meishi.contacts.ContactsSync.hasPermission(ctx)
        reload()
        if (canWrite) io.github.barista9409.meishi.sync.SyncWorker.runNow(ctx)
    }
    // 今の Google のラベルを、メモのハッシュタグ（このアプリのラベル）へ写す（一度だけ）
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { runCatching { if (canWrite) io.github.barista9409.meishi.contacts.Labels(ctx).migrate() } }; reload() }
    var visibleIds by remember { mutableStateOf(setOf<Long>()) }
    val syncWanted = remember { io.github.barista9409.meishi.sync.SyncSettings(ctx).let { it.configured && it.syncContacts } }
    var query by rememberSaveable { mutableStateOf("") }
    var accountKey by rememberSaveable { mutableStateOf<String?>(null) }
    var starredOnly by rememberSaveable { mutableStateOf(false) }
    // 並び方：名前順（五十音の見出し）か、ラベル順（ラベルの見出し、その中は名前順）。覚えておく
    val sortPrefs = remember { ctx.getSharedPreferences("contacts_list", android.content.Context.MODE_PRIVATE) }
    var byLabel by remember { mutableStateOf(sortPrefs.getBoolean("by_label", false)) }
    LaunchedEffect(byLabel) { sortPrefs.edit().putBoolean("by_label", byLabel).apply() }
    var labelFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var labelApply by remember { mutableStateOf(false) }      // 選んだ人のラベル（下から出る一覧）
    var labelRename by remember { mutableStateOf<String?>(null) }
    var labelNew by remember { mutableStateOf(false) }
    // ラベルの「人を選ぶ」状態：そのラベルの人にチェックが付いた一覧で、押して入れる・外し、「完了」でまとめて反映
    var members by rememberSaveable { mutableStateOf<String?>(null) }
    var membersBefore by remember { mutableStateOf(setOf<Long>()) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // 長押しで選ぶ（選んでいる間は、押すと選ぶ・はずす）
    var selected by remember { mutableStateOf(setOf<Long>()) }
    val selecting = selected.isNotEmpty() || members != null
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deleteAfterPermission by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = selecting) { selected = emptySet(); members = null }
    fun applyLabels(changes: Map<String, Pair<Set<Long>, Set<Long>>>) {   // ラベル → (付ける人, 外す人)
        if (changes.values.all { it.first.isEmpty() && it.second.isEmpty() }) return
        if (!canWrite) { permission.launch(io.github.barista9409.meishi.contacts.ContactsSync.PERMISSIONS); return }
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val l = io.github.barista9409.meishi.contacts.Labels(ctx)
                    changes.forEach { (t, ch) -> l.set(ch.first, t, true); l.set(ch.second, t, false) }
                }.isSuccess
            }
            reload()
            if (!ok) Toast.makeText(ctx, "ラベルを変えられませんでした", Toast.LENGTH_SHORT).show()
            io.github.barista9409.meishi.sync.SyncWorker.requestSoon(ctx)
        }
    }
    val deletePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        canWrite = io.github.barista9409.meishi.contacts.ContactsSync.hasPermission(ctx)
        if (canWrite && deleteAfterPermission) confirmDelete = true
        deleteAfterPermission = false
    }

    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding()) {
        // 上：設定と大きな見出し（選んでいる間は「キャンセル」「N人を選択」「すべて選択」）
        if (selecting) Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (members != null) {
                val m = members!!
                Text("キャンセル", Modifier.clip(RoundedCornerShape(8.dp)).clickable { selected = emptySet(); members = null }.padding(horizontal = 12.dp, vertical = 6.dp), color = c.blue, fontSize = 17.sp)
                Text("「$m」${selected.size}人", Modifier.weight(1f), color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("完了", Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                    val before = membersBefore; val now = selected
                    if (before.isEmpty() && now.isEmpty()) Toast.makeText(ctx, "人を選ばなかったので、ラベル「$m」は作りませんでした", Toast.LENGTH_SHORT).show()
                    applyLabels(mapOf(m to ((now - before) to (before - now))))
                    selected = emptySet(); members = null
                    if (now.isNotEmpty()) labelFilter = m
                }.padding(horizontal = 12.dp, vertical = 6.dp), color = c.blue, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            } else if (selecting) {
                Text("キャンセル", Modifier.clip(RoundedCornerShape(8.dp)).clickable { selected = emptySet() }.padding(horizontal = 12.dp, vertical = 6.dp), color = c.blue, fontSize = 17.sp)
                Text("${selected.size}人を選択", Modifier.weight(1f), color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Text("すべて選択", Modifier.clip(RoundedCornerShape(8.dp)).clickable { selected = visibleIds }.padding(horizontal = 12.dp, vertical = 6.dp), color = c.blue, fontSize = 17.sp)
            }
        } else Spacer(Modifier.height(8.dp))
        // 新しい版があれば知らせる（押すと設定のアップデートへ）
        if (updateVersion != null && !selecting) Text(
            "新しい版 $updateVersion があります。押すとアップデートします",
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(c.blue)
                .clickable(onClick = onSettings).padding(12.dp),
            color = Color.White, fontSize = 15.sp,
        )
        if (confirmDelete) AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("${selected.size}人の連絡先を削除しますか？") },
            text = { Text("端末と Google アカウントの連絡先から消えます（GitHub で同期していれば、そちらからも消えます）。30日のあいだは、設定の「最近の変更」から戻せます") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false; deleting = true
                    val ids = selected
                    scope.launch {
                        val n = withContext(Dispatchers.IO) { runCatching { io.github.barista9409.meishi.contacts.ContactsRepoSync(ctx).deleteContacts(ids) }.getOrDefault(0) }
                        deleting = false; selected = emptySet(); reload()
                        Toast.makeText(ctx, "${n}人の連絡先を削除しました（「最近の変更」から戻せます）", Toast.LENGTH_LONG).show()
                        io.github.barista9409.meishi.sync.SyncWorker.requestSoon(ctx)
                        io.github.barista9409.meishi.contacts.ContactsWorker.requestSoon(ctx)
                    }
                }) { Text("削除", color = Color(0xFFFF3B30)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("やめる") } },
        )
        Text("連絡先", Modifier.padding(horizontal = 16.dp), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = c.label)
        if (people == null) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("端末の連絡先を、アカウントを切り替えて見たり、所属先やメールで探したりできます。", color = c.label, fontSize = 17.sp)
                Spacer(Modifier.height(8.dp))
                Text("見るために、連絡先の許可が要ります。", color = c.sub, fontSize = 15.sp)
                Spacer(Modifier.height(16.dp))
                Text("連絡先の許可をもらう", Modifier.clip(RoundedCornerShape(12.dp)).background(c.blue)
                    .clickable { permission.launch(io.github.barista9409.meishi.contacts.ContactsSync.PERMISSIONS) }.padding(horizontal = 20.dp, vertical = 12.dp),
                    color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            return@Column
        }
        if (syncWanted && !canWrite) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(c.fill)
                    .clickable { permission.launch(io.github.barista9409.meishi.contacts.ContactsSync.PERMISSIONS) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("連絡先を GitHub と同期するには、連絡先の変更の許可が要ります", Modifier.weight(1f), color = c.label, fontSize = 15.sp)
                Spacer(Modifier.width(8.dp))
                Text("許可する", color = c.blue, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        val accounts = remember(people) {
            people.flatMap { it.accounts }.distinct().sortedWith(compareBy<Account> { it.isDevice }.thenBy { it.label })
        }
        val terms = Normalizer.queryTerms(query)
        val shown = remember(people, query, accountKey, starredOnly, labelFilter, members) {
            val all = members != null
            people.filter { p ->
                (accountKey == null || p.accounts.any { it.key == accountKey }) &&
                    (all || labelFilter == null || labelFilter in p.labels) &&
                    (all || !starredOnly || p.starred) &&
                    (terms.isEmpty() || terms.all { p.search.contains(it) })
            }
        }
        // 検索（灰色の角丸）
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(36.dp).clip(RoundedCornerShape(10.dp)).background(c.fill).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Search, null, Modifier.size(20.dp), tint = c.sub)
            Spacer(Modifier.width(6.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("検索（名前・所属先・電話・メール）", color = c.sub, fontSize = 17.sp, maxLines = 1)
                BasicTextField(query, { query = it }, singleLine = true, textStyle = TextStyle(color = c.label, fontSize = 17.sp),
                    cursorBrush = SolidColor(c.blue), modifier = Modifier.fillMaxWidth())
            }
            if (query.isNotEmpty()) Icon(Icons.Default.Cancel, "消す", Modifier.size(18.dp).clickable { query = "" }, tint = c.sub)
        }
        // 絞り込みの行（横に流せる）：アカウント・ピン・ラベル（押すと絞り込み、長押しで名前を変える）・「＋ ラベル」
        var chooser by remember { mutableStateOf(false) }
        val current = accounts.firstOrNull { it.key == accountKey }
        val allLabels = remember(people) { people.flatMap { it.labels }.groupingBy { it }.eachCount().toSortedMap() }
        // 絞り込み中のラベルがなくなったら（消した・名前を変えたなど）絞り込みをやめる
        LaunchedEffect(allLabels) { if (labelFilter != null && labelFilter !in allLabels && members == null) labelFilter = null }
        var labelPick by remember { mutableStateOf(false) }
        var sortPick by remember { mutableStateOf(false) }
        if (members == null) Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            // 並び（名前順／ラベル順）
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(if (byLabel) c.blue else c.fill)
                    .clickable { sortPick = true }.padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val fg = if (byLabel) Color.White else c.label
                Text(if (byLabel) "ラベル順" else "名前順", color = fg, fontSize = 15.sp, maxLines = 1)
                Icon(Icons.Default.ArrowDropDown, "並び方を選ぶ", Modifier.size(20.dp), tint = fg)
            }
            // ラベル（押すと下から縦の一覧。選んでいるラベルはその色に）
            val lc = labelFilter?.let { labelColor(it) }
            Row(
                Modifier.widthIn(max = 140.dp).clip(RoundedCornerShape(50)).background(lc ?: c.fill)
                    .clickable { labelPick = true }.padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val fg = if (lc != null) Color.White else c.label
                Text(labelFilter ?: "ラベル", color = fg, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(Icons.Default.ArrowDropDown, "ラベルを選ぶ", Modifier.size(20.dp), tint = fg)
            }
            // ピン（図形だけ）：押すとピンの人だけ
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(if (starredOnly) c.blue else c.fill).clickable { starredOnly = !starredOnly },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.PushPin, if (starredOnly) "ピンの人だけ（押すと戻す）" else "ピンの人だけ", Modifier.size(20.dp), tint = if (starredOnly) Color.White else c.label) }
            Spacer(Modifier.weight(1f))
            // アカウント（右端。押すと下から縦の一覧）
            Row(
                Modifier.widthIn(max = 140.dp).clip(RoundedCornerShape(50)).background(if (current != null) c.blue else c.fill)
                    .clickable { chooser = true }.padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val fg = if (current != null) Color.White else c.label
                current?.let { Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White)); Spacer(Modifier.width(6.dp)) }
                Text(current?.label ?: "すべて", color = fg, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(Icons.Default.ArrowDropDown, "アカウントを選ぶ", Modifier.size(20.dp), tint = fg)
            }
        }
        if (sortPick) SortPickSheet(byLabel, c, onDismiss = { sortPick = false }) { byLabel = it; sortPick = false }
        if (labelPick) LabelPickSheet(allLabels, labelFilter, c, total = people.size, onDismiss = { labelPick = false },
            onEdit = { labelPick = false; labelRename = it }, onNew = { labelPick = false; labelNew = true }) { labelFilter = it; labelPick = false }
        // ラベルで絞り込んでいるときは、その人たちを選び直す・名前を変える
        val lf = labelFilter
        if (lf != null && members == null && !selecting) Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("「$lf」${shown.size}人", Modifier.weight(1f), color = c.sub, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("人を選ぶ", Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                val ids = people.filter { lf in it.labels }.map { it.id }.toSet()
                membersBefore = ids; selected = ids; members = lf
            }.padding(horizontal = 8.dp, vertical = 4.dp), color = c.blue, fontSize = 15.sp)
            Text("名前・削除", Modifier.clip(RoundedCornerShape(8.dp)).clickable { labelRename = lf }.padding(horizontal = 8.dp, vertical = 4.dp), color = c.blue, fontSize = 15.sp)
        }
        if (members != null) Text("押して入れる・外す。終わったら右上の「完了」", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = c.sub, fontSize = 15.sp)
        if (labelNew) NewLabelDialog(onDismiss = { labelNew = false }) { name ->
            labelNew = false
            val ids = people.filter { name in it.labels }.map { it.id }.toSet()
            membersBefore = ids; selected = ids; members = name
        }
        labelRename?.let { old ->
            LabelRenameDialog(old, allLabels[old] ?: 0, onDismiss = { labelRename = null }) { new ->
                labelRename = null
                if (!canWrite) { permission.launch(io.github.barista9409.meishi.contacts.ContactsSync.PERMISSIONS); return@LabelRenameDialog }
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching { io.github.barista9409.meishi.contacts.Labels(ctx).let { l -> if (new == null) l.delete(old) else l.rename(old, new) } }.isSuccess.also { if (it) LabelStyle.rename(old, new) }
                    }
                    if (labelFilter == old) labelFilter = new
                    reload()
                    Toast.makeText(ctx, when { !ok -> "変えられませんでした"; new == null -> "ラベル「$old」を消しました"; else -> "「$old」を「$new」にしました" }, Toast.LENGTH_SHORT).show()
                    io.github.barista9409.meishi.sync.SyncWorker.requestSoon(ctx)
                }
            }
        }
        if (labelApply) LabelApplySheet(allLabels.keys.toList(), people.filter { it.id in selected }.associate { it.id to it.labels }, c,
            onDismiss = { labelApply = false }) { changes -> labelApply = false; applyLabels(changes); selected = emptySet() }
        if (chooser) AccountSheet(people, accounts, accountKey, c, onDismiss = { chooser = false }) { accountKey = it; chooser = false }

        if (shown.isEmpty()) {
            Text(if (people.isEmpty()) "連絡先がありません" else "見つかりませんでした", Modifier.fillMaxWidth().padding(32.dp), color = c.sub, fontSize = 17.sp, textAlign = TextAlign.Center)
            return@Column
        }
        LaunchedEffect(shown) { visibleIds = shown.map { it.id }.toSet(); if (members == null) selected = selected.intersect(visibleIds) }
        // ピンした人は、いちばん上の「ピン」にも出す（絞り込み・検索をしていないとき）
        // ラベル順：ラベルの並び（本人が決めた順）ごとに見出しを付け、その中は名前順。2つ以上ラベルがある人は、いちばん前のラベルに出す
        val anyCard = remember(shown) { shown.any { it.cardUid != null } }
        val groups = remember(shown, starredOnly, query, byLabel, LabelStyle.order.toList()) {
            val pinned = if (starredOnly || query.isNotBlank()) emptyList() else shown.filter { it.starred }
            (if (pinned.isEmpty()) emptyList() else listOf(PINNED to pinned)) +
                if (byLabel) {
                    val first = shown.groupBy { LabelStyle.sort(it.labels).firstOrNull() ?: NO_LABEL }
                    (LabelStyle.sort(first.keys - NO_LABEL) + listOfNotNull(NO_LABEL.takeIf { it in first })).map { it to first.getValue(it) }
                } else shown.groupBy { Normalizer.indexLabel(it.sortKey) }.toList()
        }
        // 見出しの位置（右の索引で飛ぶ先）
        val headerIndex = remember(groups) {
            var i = 0
            groups.map { (h, list) -> (h to i).also { i += 1 + list.size } }
        }
        // いちばん上でさらに引き下げると同期（くるくるを出す）
        // GitHub で消された・端末から消えた連絡先の確かめ待ち（通知を見逃しても、一覧のいちばん上で選べる）
        var pendingDel by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
        var vanishedDel by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
        var heldEdits by remember { mutableStateOf<List<io.github.barista9409.meishi.contacts.ContactsRepoSync.Held>>(emptyList()) }
        var askVersion by remember { mutableIntStateOf(0) }
        LaunchedEffect(people, askVersion) {
            withContext(Dispatchers.IO) {
                runCatching { io.github.barista9409.meishi.contacts.ContactsRepoSync(ctx).let { pendingDel = it.pending(); vanishedDel = it.vanishedPending(); heldEdits = it.editsPending() } }
            }
        }
        SyncPullBox(Modifier.fillMaxSize(), onReload = { reload(); askVersion++ }) {
            LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 96.dp)) {
                if (pendingDel.isNotEmpty() && members == null) item(key = "ask_pending") {
                    Confirm(c, "GitHub で ${pendingDel.size} 件消されました", "端末からも消してよいか選んでください（消しても「設定」の「最近の変更」から戻せます）", pendingDel.map { it.second },
                        "残す", {
                            io.github.barista9409.meishi.contacts.ContactsRepoSync(ctx).rejectPending(); pendingDel = emptyList()
                            io.github.barista9409.meishi.sync.SyncWorker.runNow(ctx)
                            Toast.makeText(ctx, "残します。GitHub にも戻します", Toast.LENGTH_SHORT).show()
                        },
                        "端末からも消す", {
                            io.github.barista9409.meishi.contacts.ContactsRepoSync(ctx).approvePending(); pendingDel = emptyList()
                            io.github.barista9409.meishi.sync.SyncWorker.runNow(ctx)
                            Toast.makeText(ctx, "消しています。「最近の変更」から戻せます", Toast.LENGTH_SHORT).show()
                        })
                }
                if (heldEdits.isNotEmpty() && members == null) item(key = "ask_edits") {
                    Confirm(c, "端末で ${heldEdits.size} 件の連絡先がまとめて変わりました",
                        "GitHub（AI が整理した中身）にはまだ送っていません。心当たりがなければ「GitHub の中身に戻す」を選んでください", heldEdits.map { it.name },
                        "GitHub の中身に戻す", {
                            io.github.barista9409.meishi.contacts.ContactsRepoSync(ctx).restoreEdits(); heldEdits = emptyList()
                            io.github.barista9409.meishi.sync.SyncWorker.runNow(ctx)
                            Toast.makeText(ctx, "次の同期で GitHub の中身に戻します。「最近の変更」から戻せます", Toast.LENGTH_SHORT).show()
                        },
                        "GitHub に送る", {
                            io.github.barista9409.meishi.contacts.ContactsRepoSync(ctx).approveEdits(); heldEdits = emptyList()
                            io.github.barista9409.meishi.sync.SyncWorker.runNow(ctx)
                            Toast.makeText(ctx, "次の同期で GitHub に送ります", Toast.LENGTH_SHORT).show()
                        })
                }
                if (vanishedDel.isNotEmpty() && members == null) item(key = "ask_vanished") {
                    Confirm(c, "端末から ${vanishedDel.size} 件消えました", "GitHub には残してあります", vanishedDel.map { it.second },
                        "端末に戻す", {
                            io.github.barista9409.meishi.contacts.ContactsRepoSync(ctx).restoreVanished(); vanishedDel = emptyList()
                            io.github.barista9409.meishi.sync.SyncWorker.runNow(ctx)
                            Toast.makeText(ctx, "次の同期で端末に戻します", Toast.LENGTH_SHORT).show()
                        },
                        "GitHub からも消す", {
                            io.github.barista9409.meishi.contacts.ContactsRepoSync(ctx).approveVanished(); vanishedDel = emptyList()
                            io.github.barista9409.meishi.sync.SyncWorker.runNow(ctx)
                            Toast.makeText(ctx, "次の同期で GitHub からも消します", Toast.LENGTH_SHORT).show()
                        })
                }
                groups.forEach { (header, list) ->
                    stickyHeader(key = "h_$header") {
                        Text(header, Modifier.fillMaxWidth().background(c.bg).padding(start = 16.dp, top = 6.dp, bottom = 4.dp),
                            fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.sub)
                    }
                    itemsIndexed(list, key = { _, p -> if (header == PINNED) "pin_${p.id}" else p.id }) { i, p ->
                        PersonRow(
                            p, accounts, c, last = i == list.lastIndex, indexShown = groups.size > 3 && !selecting && !byLabel,
                            selecting = selecting, checked = p.id in selected,
                            onClick = { if (selecting) selected = if (p.id in selected) selected - p.id else selected + p.id else onOpen(p.id) },
                            onLongClick = { if (members == null) selected = selected + p.id },
                            onCard = p.cardUid?.let { u -> { onOpenCard(u) } }, hasCards = anyCard,
                        )
                    }
                }
                item(key = "count") {
                    Text("${shown.size}件の連絡先", Modifier.fillMaxWidth().padding(vertical = 16.dp), color = c.sub, fontSize = 15.sp, textAlign = TextAlign.Center)
                }
            }
            // 右の索引（押すとその見出しへ）
            if (groups.size > 3 && !selecting && !byLabel) Column(
                Modifier.align(Alignment.CenterEnd).width(INDEX_WIDTH).padding(bottom = 96.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                headerIndex.forEach { (h, at) ->
                    // 「漢字など」は索引では短く「他」
                    Text(if (h == PINNED) "📌" else if (h.length > 1 && h != "#") "他" else h,
                        Modifier.fillMaxWidth().clickable { scope.launch { listState.scrollToItem(at) } }.padding(vertical = 2.dp),
                        color = c.blue, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                }
            }
            // 選んでいる間は下に「ピン」と「削除」
            if (selecting && members == null) Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(c.grouped).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${selected.size}人", color = c.sub, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text("ラベル", Modifier.padding(end = 8.dp).clip(RoundedCornerShape(10.dp)).background(c.blue)
                    .clickable(enabled = !deleting) {
                        if (canWrite) labelApply = true else permission.launch(io.github.barista9409.meishi.contacts.ContactsSync.PERMISSIONS)
                    }.padding(horizontal = 14.dp, vertical = 10.dp), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                // 選んだ人が全員ピン済みなら「外す」、そうでなければ「ピン」
                val allPinned = people.filter { it.id in selected }.let { l -> l.isNotEmpty() && l.all { it.starred } }
                Row(Modifier.padding(end = 8.dp).clip(RoundedCornerShape(10.dp)).background(c.blue)
                    .clickable(enabled = !deleting) {
                        if (!canWrite) { permission.launch(io.github.barista9409.meishi.contacts.ContactsSync.PERMISSIONS); return@clickable }
                        val ids = selected
                        scope.launch {
                            val n = withContext(Dispatchers.IO) { runCatching { pin(ctx, ids, !allPinned) }.getOrDefault(0) }
                            selected = emptySet(); reload()
                            Toast.makeText(ctx, if (allPinned) "${n}人のピンを外しました" else "${n}人にピンを付けました", Toast.LENGTH_SHORT).show()
                            io.github.barista9409.meishi.sync.SyncWorker.requestSoon(ctx)
                        }
                    }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.PushPin, null, Modifier.size(18.dp), tint = Color.White)
                    Text(if (allPinned) "外す" else "ピン", Modifier.padding(start = 2.dp), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(if (deleting) "削除しています…" else "削除", Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFFFF3B30))
                    .clickable(enabled = !deleting) {
                        if (canWrite) confirmDelete = true
                        else { deleteAfterPermission = true; deletePermission.launch(io.github.barista9409.meishi.contacts.ContactsSync.PERMISSIONS) }
                    }.padding(horizontal = 14.dp, vertical = 10.dp), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private val INDEX_WIDTH = 24.dp
private const val PINNED = "ピン"
private const val NO_LABEL = "ラベルなし"

/** 並び方を選ぶ（名前順・ラベル順） */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortPickSheet(byLabel: Boolean, c: Ios, onDismiss: () -> Unit, onPick: (Boolean) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.grouped) {
        Text("並び方", Modifier.fillMaxWidth().padding(bottom = 8.dp), color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card)) {
            listOf(false to ("名前順" to "五十音の見出しで並べる"), true to ("ラベル順" to "ラベルの並び順に見出しを付け、その中は名前順。ラベルが2つ以上ある人は前のラベルに")).forEachIndexed { i, (v, t) ->
                Row(Modifier.fillMaxWidth().clickable { onPick(v) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.first, color = c.label, fontSize = 17.sp)
                        Text(t.second, color = c.sub, fontSize = 13.sp)
                    }
                    if (v == byLabel) Icon(Icons.Default.Check, "選んでいる", Modifier.size(20.dp), tint = c.blue)
                }
                if (i == 0) Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(0.5.dp).background(c.line))
            }
        }
    }
}

/** 連絡先のピン（Android の「スター付き」）をまとめて付ける・外す。変えた人数を返す */
private fun pin(ctx: android.content.Context, ids: Collection<Long>, on: Boolean): Int {
    val v = android.content.ContentValues().apply { put(android.provider.ContactsContract.Contacts.STARRED, if (on) 1 else 0) }
    return ids.sumOf { id ->
        ctx.contentResolver.update(android.content.ContentUris.withAppendedId(android.provider.ContactsContract.Contacts.CONTENT_URI, id), v, null, null).coerceAtMost(1)
    }
}

/** 表示するアカウントを選ぶ（下から出る一覧。名前は省略せずに全部出す） */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountSheet(people: List<Person>, accounts: List<Account>, selected: String?, c: Ios, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.grouped) {
        Text("表示するアカウント", Modifier.fillMaxWidth().padding(bottom = 8.dp), color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card)
            .verticalScroll(rememberScrollState())) {
            @Composable
            fun option(key: String?, title: String, kind: String?, n: Int, dot: Color?, last: Boolean) {
                Row(Modifier.fillMaxWidth().clickable { onPick(key) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (dot != null) { Box(Modifier.size(10.dp).clip(CircleShape).background(dot)); Spacer(Modifier.width(12.dp)) }
                    Column(Modifier.weight(1f)) {
                        Text(title, color = c.label, fontSize = 17.sp)
                        kind?.let { Text(it, color = c.sub, fontSize = 13.sp) }
                    }
                    Text("$n", color = c.sub, fontSize = 15.sp)
                    Box(Modifier.width(32.dp), contentAlignment = Alignment.CenterEnd) {
                        if (selected == key) Icon(Icons.Default.Check, "選んでいる", Modifier.size(20.dp), tint = c.blue)
                    }
                }
                if (!last) Box(Modifier.fillMaxWidth().padding(start = if (dot != null) 38.dp else 16.dp).height(0.5.dp).background(c.line))
            }
            option(null, "すべての連絡先", null, people.size, null, accounts.isEmpty())
            accounts.forEachIndexed { i, a ->
                option(a.key, a.label, a.kind, people.count { p -> p.accounts.any { it.key == a.key } }, colorOf(a, accounts), i == accounts.lastIndex)
            }
        }
    }
}


/** ラベルの名前を変える・消す（null を返すと消す）。消すときはもう一度確かめる */
@Composable
internal fun LabelRenameDialog(old: String, count: Int, onDismiss: () -> Unit, noun: String = "ラベル", thing: String = "連絡先", onDone: (String?) -> Unit) {
    var name by remember { mutableStateOf(old) }
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("$noun「$old」を消しますか？") },
        text = { Text("${count}件からこの${noun}が外れます。${thing}そのものは消えません") },
        confirmButton = { TextButton(onClick = { onDone(null) }) { Text("消す", color = Color(0xFFFF3B30)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("やめる") } },
    ) else AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${noun}を編集") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("名前") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(16.dp))
                Text("この${noun}を消す", Modifier.clip(RoundedCornerShape(8.dp)).clickable { confirmDelete = true }.padding(vertical = 8.dp),
                    color = Color(0xFFFF3B30), fontSize = 16.sp)
            }
        },
        confirmButton = { TextButton(onClick = { onDone(name.trim()) }, enabled = name.isNotBlank() && name.trim() != old) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("やめる") } },
    )
}


/** ラベルの色（名前から決まるので、いつも同じ色） */
internal val LABEL_COLORS = listOf(
    Color(0xFFFF3B30), Color(0xFFFF9500), Color(0xFFFFCC00), Color(0xFF34C759), Color(0xFF00C7BE), Color(0xFF30B0C7),
    Color(0xFF32ADE6), Color(0xFF007AFF), Color(0xFF5856D6), Color(0xFFAF52DE), Color(0xFFFF2D55), Color(0xFFA2845E),
)
internal fun labelColor(name: String): Color = LabelStyle.colors[name]?.let { Color(it.toInt()) } ?: LABEL_COLORS[Math.floorMod(name.hashCode(), LABEL_COLORS.size)]

/** 色付きの小さな札 */
/** 一覧の行のラベルの列。入りきらなければ折り返す */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun LabelCell(labels: List<String>, modifier: Modifier) {
    androidx.compose.foundation.layout.FlowRow(modifier.padding(start = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LabelStyle.sort(labels).forEach { LabelTag(it) }
    }
}

/** 一覧の行で名前の列が使う幅の割合。残りがラベルの列 */
internal const val NAME_SHARE = 0.55f

@Composable
internal fun LabelTag(name: String, big: Boolean = false) {
    val col = labelColor(name)
    Text(name, Modifier.padding(start = 6.dp).widthIn(max = if (big) 200.dp else 140.dp).clip(RoundedCornerShape(6.dp)).background(col.copy(alpha = 0.18f))
        .padding(horizontal = 6.dp, vertical = 1.dp), color = col, fontSize = if (big) 15.sp else 12.sp, fontWeight = FontWeight.SemiBold,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** 絞り込むラベルを選ぶ（下から出る縦の一覧）。鉛筆で名前を変える・消す、いちばん下で新しく作る */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun LabelPickSheet(labels: Map<String, Int>, selected: String?, c: Ios, onDismiss: () -> Unit, onEdit: (String) -> Unit, onNew: () -> Unit, noun: String = "ラベル", total: Int? = null, editable: Boolean = true, onPick: (String?) -> Unit) {
    var arranging by remember { mutableStateOf(false) }
    var coloring by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.grouped) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 8.dp)) {
            Text(noun, Modifier.align(Alignment.Center), color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            // 並べ替え・色を変える（押すと切り替え）
            if (editable && labels.isNotEmpty()) Text(if (arranging) "完了" else "並べ替え・色", Modifier.align(Alignment.CenterEnd).clip(RoundedCornerShape(8.dp))
                .clickable { arranging = !arranging }.padding(horizontal = 8.dp, vertical = 4.dp), color = c.blue, fontSize = 15.sp,
                fontWeight = if (arranging) FontWeight.SemiBold else FontWeight.Normal)
        }
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp).fillMaxWidth().verticalScroll(rememberScrollState())) {
            if (arranging) LabelArrangeList(LabelStyle.sort(labels.keys), c) { coloring = it }
            else Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card)) {
                val rows = (if (editable) listOf<String?>(null) else emptyList()) + LabelStyle.sort(labels.keys)
                rows.forEachIndexed { i, key ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(key) }.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp).heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(key?.let { labelColor(it) } ?: c.sub))
                        Spacer(Modifier.width(12.dp))
                        Text(key ?: "すべて", Modifier.weight(1f), color = c.label, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        (if (key != null) labels[key] else total)?.let { Text("$it", color = c.sub, fontSize = 15.sp) }
                        Box(Modifier.width(28.dp), contentAlignment = Alignment.CenterEnd) {
                            if (selected == key) Icon(Icons.Default.Check, "選んでいる", Modifier.size(20.dp), tint = c.blue)
                        }
                        if (key != null && editable) Icon(Icons.Default.Edit, "「$key」の名前を変える・消す", Modifier.size(40.dp).clip(CircleShape).clickable { onEdit(key) }.padding(10.dp), tint = c.blue)
                        else Spacer(Modifier.width(40.dp))
                    }
                    if (i < rows.lastIndex) Box(Modifier.fillMaxWidth().padding(start = 40.dp).height(0.5.dp).background(c.line))
                }
            }
            if (arranging) Text("右の三本線を長押しして上下に動かすと順番を、丸を押すと色を変えられます。一覧の行でも、この順に左から並びます", Modifier.padding(top = 8.dp, start = 4.dp), color = c.sub, fontSize = 13.sp)
            else if (editable) {
                Spacer(Modifier.height(16.dp))
                Text("＋ 新しい$noun", Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card).clickable(onClick = onNew).padding(16.dp),
                    color = c.blue, fontSize = 17.sp)
            }
        }
    }
    coloring?.let { name ->
        AlertDialog(
            onDismissRequest = { coloring = null },
            title = { Text("「$name」の色") },
            text = {
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LABEL_COLORS.forEach { col ->
                        Box(Modifier.size(40.dp).clip(CircleShape).background(col).clickable { LabelStyle.setColor(name, col.toArgb().toLong()); coloring = null },
                            contentAlignment = Alignment.Center) {
                            if (labelColor(name) == col) Icon(Icons.Default.Check, "選んでいる", Modifier.size(20.dp), tint = Color.White)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { LabelStyle.setColor(name, null); coloring = null }) { Text("元の色に戻す") } },
            dismissButton = { TextButton(onClick = { coloring = null }) { Text("やめる") } },
        )
    }
}

/** 並べ替え（右の三本線を長押しして上下に動かす）と色（丸を押す） */
@Composable
private fun LabelArrangeList(start: List<String>, c: Ios, onColor: (String) -> Unit) {
    val items = remember(start) { androidx.compose.runtime.mutableStateListOf<String>().apply { addAll(start) } }
    val rowH = 52.dp
    val rowPx = with(androidx.compose.ui.platform.LocalDensity.current) { rowH.toPx() }
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableStateOf(0f) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card)) {
        items.forEachIndexed { i, key -> androidx.compose.runtime.key(key) {
            val lifted = dragging == key
            Box(Modifier.zIndex(if (lifted) 1f else 0f).graphicsLayer { translationY = if (lifted) offset else 0f }) {
                Row(Modifier.fillMaxWidth().height(rowH).background(if (lifted) c.fill else c.card).padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(28.dp).clip(CircleShape).background(labelColor(key)).clickable { onColor(key) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Edit, "「$key」の色を変える", Modifier.size(14.dp), tint = Color.White)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(key, Modifier.weight(1f), color = c.label, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Default.DragHandle, "長押しして上下に動かす", tint = c.sub, modifier = Modifier.size(48.dp).padding(12.dp)
                        .pointerInput(key) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { dragging = key; offset = 0f },
                                onDragEnd = { dragging = null; offset = 0f; LabelStyle.setOrder(items.toList()) },
                                onDragCancel = { dragging = null; offset = 0f; LabelStyle.setOrder(items.toList()) },
                            ) { change, amount ->
                                change.consume()
                                offset += amount.y
                                val at = items.indexOf(key)
                                if (offset > rowPx / 2 && at < items.lastIndex) { items.removeAt(at); items.add(at + 1, key); offset -= rowPx }
                                else if (offset < -rowPx / 2 && at > 0) { items.removeAt(at); items.add(at - 1, key); offset += rowPx }
                            }
                        })
                }
            }
            if (i < items.lastIndex) Box(Modifier.fillMaxWidth().padding(start = 56.dp).height(0.5.dp).background(c.line))
        } }
    }
}

/** 新しいラベルの名前を聞く（そのあと人を選ぶ） */
@Composable
internal fun NewLabelDialog(onDismiss: () -> Unit, noun: String = "ラベル", who: String = "人", onOk: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新しい$noun") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("名前（例：家族・仕事）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text("次の画面で、入れる${who}を選びます")
            }
        },
        confirmButton = { TextButton(onClick = { onOk(name.trim()) }, enabled = name.isNotBlank()) { Text("人を選ぶ") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("やめる") } },
    )
}

/**
 * 選んだ人（1人でも）のラベル。押すたびに「全員に付ける ⇄ 全員から外す」が切り替わり（一部の人だけのものは「−」）、
 * 「完了」でまとめて反映。新しいラベルもここで作れる
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LabelApplySheet(labels: List<String>, people: Map<Long, List<String>>, c: Ios, onDismiss: () -> Unit, noun: String = "ラベル", unit: String = "人", onDone: (Map<String, Pair<Set<Long>, Set<Long>>>) -> Unit) {
    // ラベル → true（全員）/ false（だれも）/ null（一部の人。まだ触っていない）
    val start = remember(labels, people) {
        labels.associateWith { l -> people.values.count { l in it }.let { n -> if (n == people.size) true else if (n == 0) false else null } }
    }
    var state by remember(start) { mutableStateOf(start) }
    var newName by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.grouped) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("やめる", Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onDismiss).padding(horizontal = 12.dp, vertical = 6.dp), color = c.blue, fontSize = 17.sp)
            Text(if (people.size == 1) noun else "${people.size}$unit の$noun".replace(" ", ""), Modifier.weight(1f), color = c.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text("完了", Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                val ids = people.keys
                onDone(state.mapNotNull { (l, v) ->
                    when (v) {
                        true -> l to (ids.filter { l !in people.getValue(it) }.toSet() to emptySet<Long>())
                        false -> l to (emptySet<Long>() to ids.filter { l in people.getValue(it) }.toSet())
                        null -> null
                    }
                }.toMap())
            }.padding(horizontal = 12.dp, vertical = 6.dp), color = c.blue, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.padding(16.dp).padding(bottom = 24.dp).fillMaxWidth().verticalScroll(rememberScrollState())) {
            if (state.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card)) {
                val keys = LabelStyle.sort(state.keys)
                keys.forEachIndexed { i, l ->
                    val v = state[l]
                    Row(Modifier.fillMaxWidth().clickable { state = state + (l to (v != true)) }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(24.dp).clip(CircleShape).background(if (v != false) labelColor(l) else Color.Transparent)
                            .then(if (v == false) Modifier.border(1.5.dp, c.sub, CircleShape) else Modifier), contentAlignment = Alignment.Center) {
                            if (v == true) Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = Color.White)
                            if (v == null) Box(Modifier.width(10.dp).height(2.dp).background(Color.White))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(l, Modifier.weight(1f), color = c.label, fontSize = 17.sp)
                        if (v == null) Text("${people.values.count { l in it }}${unit}だけ", color = c.sub, fontSize = 13.sp)
                    }
                    if (i < keys.lastIndex) Box(Modifier.fillMaxWidth().padding(start = 52.dp).height(0.5.dp).background(c.line))
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card).padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
                    if (newName.isEmpty()) Text("新しい$noun", color = c.sub, fontSize = 17.sp)
                    BasicTextField(newName, { newName = it }, singleLine = true, textStyle = TextStyle(color = c.label, fontSize = 17.sp),
                        cursorBrush = SolidColor(c.blue), modifier = Modifier.fillMaxWidth())
                }
                Text("追加", Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = newName.isNotBlank()) {
                    state = state + (newName.trim() to true); newName = ""
                }.padding(horizontal = 12.dp, vertical = 8.dp), color = if (newName.isNotBlank()) c.blue else c.sub, fontSize = 17.sp)
            }
            Text("押すと「付ける ⇄ 外す」が切り替わります。「完了」で反映します", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = c.sub, fontSize = 13.sp)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Pill(text: String, on: Boolean, c: Ios, dot: Color? = null, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(if (on) c.blue else c.fill).combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dot?.let { Box(Modifier.size(8.dp).clip(CircleShape).background(if (on) Color.White else it)); Spacer(Modifier.width(6.dp)) }
        Text(text, color = if (on) Color.White else c.label, fontSize = 15.sp, maxLines = 1)
    }
}

/** 丸い顔：写真がなければ灰色のグラデーションに頭の文字 */
@Composable
private fun Avatar(p: Person, c: Ios, size: Int) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(c.avatarTop, c.avatarBottom))),
        contentAlignment = Alignment.Center,
    ) {
        Text(p.name.take(1).ifEmpty { "?" }, color = Color.White, fontWeight = FontWeight.Medium, fontSize = (size * 0.42f).sp)
        p.photo?.let { AsyncImage(Uri.parse(it), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** 一覧の1行：名前（姓を太く）だけ。右にアカウントの点と、名刺があれば「名刺」 */
@Composable
private fun PersonRow(
    p: Person, accounts: List<Account>, c: Ios, last: Boolean, indexShown: Boolean,
    selecting: Boolean, checked: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, onCard: (() -> Unit)?, hasCards: Boolean = false,
) {
    Column(Modifier.fillMaxWidth().background(if (checked) c.fill else Color.Transparent).combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        // 右の索引と重ならないよう、索引の幅だけ空ける
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = if (indexShown) INDEX_WIDTH + 4.dp else 16.dp).heightIn(min = 44.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            // 選んでいる間は左に丸（選んだら青いチェック）
            if (selecting) {
                Box(
                    Modifier.size(22.dp).clip(CircleShape).background(if (checked) c.blue else Color.Transparent)
                        .then(if (checked) Modifier else Modifier.border(1.5.dp, c.sub, CircleShape)),
                    contentAlignment = Alignment.Center,
                ) { if (checked) Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = Color.White) }
                Spacer(Modifier.width(12.dp))
            }
            val name = p.name.ifEmpty { p.company.ifEmpty { p.phone.ifEmpty { "（名前なし）" } } }
            val parts = name.split(Regex("[ 　]"), limit = 2)
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(parts[0]) }
                        if (parts.size > 1) append(" " + parts[1])
                    },
                    Modifier.weight(if (p.labels.isEmpty()) 1f else NAME_SHARE), color = c.label, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                // 表のように、名前の列とラベルの列に分ける。長い名前・たくさんのラベルは折り返す
                if (p.labels.isNotEmpty()) LabelCell(p.labels.toList(), Modifier.weight(1f - NAME_SHARE))
            }
            // 右端（ピン・アカウントの点・名刺）はいつも同じ幅にする（ラベルの列がずれないように）
            Row(Modifier.width(if (hasCards) 64.dp else 28.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (p.starred) Icon(Icons.Default.PushPin, "ピン", Modifier.size(14.dp), tint = c.sub)
                if (accounts.size > 1) p.accounts.take(2).forEach { a -> Box(Modifier.padding(start = 3.dp).size(6.dp).clip(CircleShape).background(colorOf(a, accounts))) }
                if (onCard != null && !selecting) Text("名刺", Modifier.padding(start = 4.dp).clip(RoundedCornerShape(6.dp)).clickable(onClick = onCard).padding(horizontal = 4.dp, vertical = 2.dp),
                    color = c.blue, fontSize = 15.sp)
            }
        }
        if (!last) Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(0.5.dp).background(c.line))
    }
}

/** 連絡先の詳細。電話・SMS・メールは端末のアプリに渡す。細かい編集は端末の連絡先アプリで */
@Composable
fun ContactDetailScreen(id: Long, onBack: () -> Unit, onOpenCard: (String) -> Unit) {
    val ctx = LocalContext.current
    val c = ios()
    var version by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<ContactsReader.Detail?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    var labelSheet by remember { mutableStateOf(false) }
    var allLabels by remember { mutableStateOf(listOf<String>()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(version) { allLabels = withContext(Dispatchers.IO) { runCatching { io.github.barista9409.meishi.contacts.Labels(ctx).names() }.getOrDefault(emptyList()) } }
    // 編集で連絡先がつながり直すと ID が変わるので、そのときは lookup キーで探し直す
    var currentId by remember(id) { mutableStateOf(id) }
    LaunchedEffect(id, version) {
        detail = withContext(Dispatchers.IO) {
            runCatching {
                val r = ContactsReader(ctx)
                r.detail(currentId) ?: detail?.person?.let { old ->
                    ContactsContract.Contacts.lookupContact(ctx.contentResolver, ContactsReader.viewUri(old))
                        ?.let { android.content.ContentUris.parseId(it) }?.let { nid -> currentId = nid; r.detail(nid) }
                }
            }.getOrNull()
        }
        loaded = true
    }
    // 端末の連絡先が変わったとき（Data の変更も拾うよう全体を見る）と、編集から戻ったときに読み直す
    DisposableEffect(Unit) {
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(selfChange: Boolean) { version++ } }
        runCatching { ctx.contentResolver.registerContentObserver(ContactsContract.AUTHORITY_URI, true, obs) }
        onDispose { ctx.contentResolver.unregisterContentObserver(obs) }
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { version++; onPauseOrDispose { } }
    val d = detail
    Column(Modifier.fillMaxSize().background(c.grouped).statusBarsPadding().navigationBarsPadding()) {
        // 上：「< 連絡先」と「編集」（編集は端末の連絡先アプリで）
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.ArrowBackIos, null, Modifier.size(20.dp), tint = c.blue)
                Text("連絡先", color = c.blue, fontSize = 17.sp)
            }
            Spacer(Modifier.weight(1f))
            if (d != null) Text("編集", Modifier.clip(RoundedCornerShape(8.dp)).clickable { launch(ctx, Intent(Intent.ACTION_EDIT, ContactsReader.viewUri(d.person)).putExtra("finishActivityOnSaveCompleted", true)) }
                .padding(horizontal = 16.dp, vertical = 6.dp), color = c.blue, fontSize = 17.sp)
        }
        if (d == null) {
            if (loaded) Text("この連絡先は見つかりませんでした（消されたかもしれません）", Modifier.padding(24.dp), color = c.sub)
            return@Column
        }
        val p = d.person
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(p, c, 96)
                Spacer(Modifier.height(10.dp))
                Text(p.name.ifEmpty { "（名前なし）" }, color = c.label, fontSize = 28.sp, fontWeight = FontWeight.Normal, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp))
                if (d.nameKana.isNotBlank()) Text(d.nameKana, color = c.sub, fontSize = 15.sp)
                val org = listOf(p.company, d.department, d.title).filter { it.isNotBlank() }.joinToString("・")
                if (org.isNotBlank()) Text(org, color = c.sub, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 16.dp))
            }
            // 連絡のボタン（白い角丸に青いアイコン）
            val numbers = d.phones.map { it.value }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action(Icons.Default.Sms, "メッセージ", numbers.isNotEmpty(), c) { if (numbers.size == 1) sms(ctx, numbers[0]) else pick = "SMS" to numbers }
                Action(Icons.Default.Call, "発信", numbers.isNotEmpty(), c) { if (numbers.size == 1) dial(ctx, numbers[0]) else pick = "通話" to numbers }
                Action(Icons.Default.Email, "メール", d.emails.isNotEmpty(), c) {
                    if (d.emails.size == 1) mail(ctx, d.emails[0].value) else pick = "メール" to d.emails.map { it.value }
                }
                Action(Icons.Default.Badge, "名刺", p.cardUid != null, c) { p.cardUid?.let(onOpenCard) }
            }
            Spacer(Modifier.height(16.dp))
            if (d.phones.isNotEmpty()) Group(c) {
                d.phones.forEachIndexed { i, ph -> Field(ph.label, ph.value, c, blue = true, onClick = { dial(ctx, ph.value) }); if (i < d.phones.lastIndex) Divider(c) }
            }
            if (d.emails.isNotEmpty()) Group(c) {
                d.emails.forEachIndexed { i, e -> Field(e.label, e.value, c, blue = true, onClick = { mail(ctx, e.value) }); if (i < d.emails.lastIndex) Divider(c) }
            }
            if (d.addresses.isNotEmpty()) Group(c) {
                d.addresses.forEachIndexed { i, a ->
                    Field(a.label, a.value, c, blue = true, onClick = { launch(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(a.value)))) })
                    if (i < d.addresses.lastIndex) Divider(c)
                }
            }
            if (d.websites.isNotEmpty()) Group(c) {
                d.websites.forEachIndexed { i, w ->
                    Field("ホームページ", w, c, blue = true, onClick = { launch(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(if (w.startsWith("http")) w else "https://$w"))) })
                    if (i < d.websites.lastIndex) Divider(c)
                }
            }
            if (d.events.isNotEmpty()) Group(c) { d.events.forEachIndexed { i, e -> Field(e.label, e.value, c); if (i < d.events.lastIndex) Divider(c) } }
            if (d.note.isNotBlank()) Group(c) { Field("メモ", d.note, c) }
            // ラベル：押すと付け外しの一覧
            Group(c) {
                Row(Modifier.fillMaxWidth().clickable { labelSheet = true }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("ラベル", color = c.label, fontSize = 13.sp)
                        if (p.labels.isEmpty()) Text("なし", color = c.sub, fontSize = 17.sp)
                        else androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LabelStyle.sort(p.labels).forEach { Box(Modifier.offset(x = (-6).dp)) { LabelTag(it, big = true) } }
                        }
                    }
                    Text("編集", color = c.blue, fontSize = 17.sp)
                }
            }
            // 年賀状などの記録（宛名印刷の帳面から）
            val bookRecords = remember(p.lookupKey, version) { runCatching { io.github.barista9409.meishi.print.BookStore(ctx).of("c:${p.lookupKey}") }.getOrDefault(emptyList()) }
            if (bookRecords.isNotEmpty()) Group(c) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text("宛名印刷の帳面", color = c.label, fontSize = 13.sp)
                    bookRecords.forEach { (b, e) ->
                        // 例：2027年：年賀状（送った・届いた）・家族・喪中
                        val labels = e.labels.map { l ->
                            val m = listOfNotNull("送った".takeIf { l in e.sent }, "届いた".takeIf { l in e.got }, "送らない".takeIf { l in e.skip })
                            if (m.isEmpty()) l else "$l（${m.joinToString("・")}）"
                        }
                        val own = listOfNotNull("送った".takeIf { "" in e.sent }, "届いた".takeIf { "" in e.got }, "送らない".takeIf { "" in e.skip })
                        Text(b.title + (if (own.isNotEmpty()) "（${own.joinToString("・")}）" else "") + if (labels.isNotEmpty()) "：" + labels.joinToString("・") else "",
                            color = c.label, fontSize = 16.sp)
                        if (e.address.isNotEmpty()) Text("帳面の住所：" + (listOfNotNull(e.postal.takeIf { it.isNotBlank() }?.let { "〒$it" }) + e.address).joinToString(" "), color = c.sub, fontSize = 13.sp)
                    }
                }
            }
            // 宛名印刷だけの直し（連絡先には書いていないもの）
            val printKey = "c:${p.lookupKey}"
            val printFix = remember(printKey, version) { io.github.barista9409.meishi.print.PrintStore(ctx).fix(printKey) }
            if (printFix != null) Group(c) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text("宛名印刷だけの直し", color = c.label, fontSize = 13.sp)
                    printFix.describe().forEach { Text(it, color = c.label, fontSize = 17.sp) }
                }
                Divider(c)
                Link("宛名印刷だけの直しを消す", c) { io.github.barista9409.meishi.print.PrintStore(ctx).setFix(printKey, null); version++ }
            }
            Group(c) {
                if (p.cardUid != null) { Link("名刺を見る", c) { onOpenCard(p.cardUid) }; Divider(c) }
                Link("連絡先アプリで開く", c) { launch(ctx, Intent(Intent.ACTION_VIEW, ContactsReader.viewUri(p))) }
            }
            Text(p.accounts.joinToString("・") { it.label } + " の連絡先", Modifier.padding(horizontal = 32.dp, vertical = 4.dp), color = c.sub, fontSize = 13.sp)
        }
    }
    val dl = detail
    if (labelSheet && dl != null) LabelApplySheet(allLabels, mapOf(currentId to dl.person.labels), c, onDismiss = { labelSheet = false }) { changes ->
        labelSheet = false
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching { val l = io.github.barista9409.meishi.contacts.Labels(ctx); changes.forEach { (t, ch) -> l.set(ch.first, t, true); l.set(ch.second, t, false) } }
            }
            version++
            io.github.barista9409.meishi.sync.SyncWorker.requestSoon(ctx)
        }
    }
    pick?.let { (what, list) ->
        AlertDialog(
            onDismissRequest = { pick = null },
            title = { Text(when (what) { "通話" -> "どの番号に電話する？"; "SMS" -> "どの番号にメッセージを送る？"; else -> "どのアドレスにメールする？" }) },
            text = {
                Column { list.forEach { v ->
                    Text(v, Modifier.fillMaxWidth().clickable {
                        pick = null
                        when (what) { "通話" -> dial(ctx, v); "SMS" -> sms(ctx, v); else -> mail(ctx, v) }
                    }.padding(vertical = 12.dp), style = MaterialTheme.typography.titleMedium, color = c.blue)
                } }
            },
            confirmButton = { TextButton(onClick = { pick = null }) { Text("やめる") } },
        )
    }
}

@Composable
private fun RowScope.Action(icon: ImageVector, label: String, enabled: Boolean, c: Ios, onClick: () -> Unit) {
    val tint = if (enabled) c.blue else c.sub.copy(alpha = 0.35f)
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(c.card).clickable(enabled = enabled, onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, Modifier.size(24.dp), tint = tint)
        Spacer(Modifier.height(2.dp))
        Text(label, color = tint, fontSize = 12.sp, maxLines = 1)
    }
}

/** 白い角丸のまとまり */
@Composable
private fun Group(c: Ios, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card)) { content() }
}

@Composable
private fun Divider(c: Ios) { Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(0.5.dp).background(c.line)) }

/** 1項目：上に小さな種類、下に値（電話・メールなどは青） */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Field(label: String, value: String, c: Ios, blue: Boolean = false, onClick: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxWidth().combinedClickable(onClick = { onClick?.invoke() ?: copyText(ctx, label, value) }, onLongClick = { copyText(ctx, label, value) })
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(label, color = c.label, fontSize = 13.sp)
        Text(value, color = if (blue) c.blue else c.label, fontSize = 17.sp)
    }
}

@Composable
private fun Link(text: String, c: Ios, onClick: () -> Unit) {
    Text(text, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), color = c.blue, fontSize = 17.sp)
}

private fun launch(ctx: Context, intent: Intent) {
    try { ctx.startActivity(intent) } catch (e: ActivityNotFoundException) { Toast.makeText(ctx, "開けるアプリがありません", Toast.LENGTH_SHORT).show() }
}

private fun digits(s: String) = s.filter { it.isDigit() || it == '+' }

/** 電話アプリを、番号を入れた状態で開く（発信は電話アプリで押す。許可は要らない） */
fun dial(ctx: Context, number: String) = launch(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + digits(number))))

/** 端末のメッセージアプリを、その番号との会話で開く */
fun sms(ctx: Context, number: String) = launch(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + digits(number))))

fun mail(ctx: Context, address: String) = launch(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + address.trim())))

private fun copyText(ctx: Context, label: String, value: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, value))
    Toast.makeText(ctx, "${label}をコピーしました", Toast.LENGTH_SHORT).show()
}
