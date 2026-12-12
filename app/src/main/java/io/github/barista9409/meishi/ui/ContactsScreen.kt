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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.barista9409.meishi.contacts.ContactsReader
import io.github.barista9409.meishi.contacts.ContactsReader.Account
import io.github.barista9409.meishi.contacts.ContactsReader.Person
import io.github.barista9409.meishi.data.Normalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** アカウントごとの色（並んだ順に使う。端末だけの連絡先は灰色） */
private val ACCOUNT_COLORS = listOf(Color(0xFF2E7BB8), Color(0xFFE8590C), Color(0xFF7B4FB8), Color(0xFF1F8A5B), Color(0xFFC2185B), Color(0xFF8D6E00))
private val DEVICE_COLOR = Color(0xFF7A8B9C)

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
        runCatching { ctx.contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, obs) }
        onDispose { ctx.contentResolver.unregisterContentObserver(obs) }
    }
    return people to { version++ }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(onOpen: (Long) -> Unit, onOpenCard: (String) -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val (people, reload) = rememberContacts()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { reload() }
    var query by rememberSaveable { mutableStateOf("") }
    var accountKey by rememberSaveable { mutableStateOf<String?>(null) }
    var starredOnly by rememberSaveable { mutableStateOf(false) }

    Scaffold(topBar = {
        TopAppBar(title = { Text("連絡先") }, actions = { IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "設定") } })
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (people == null) {
                Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("端末の連絡先を、アカウントを切り替えて見たり、所属先やメールで探したりできます。", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(8.dp))
                    Text("見るために、連絡先の許可が要ります。このアプリは連絡先を外へ送りません。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { permission.launch(android.Manifest.permission.READ_CONTACTS) }) { Text("連絡先の許可をもらう") }
                }
                return@Column
            }
            val accounts = remember(people) {
                people.flatMap { it.accounts }.distinct().sortedWith(compareBy<Account> { it.isDevice }.thenBy { it.label })
            }
            val terms = Normalizer.queryTerms(query)
            val shown = remember(people, query, accountKey, starredOnly) {
                people.filter { p ->
                    (accountKey == null || p.accounts.any { it.key == accountKey }) &&
                        (!starredOnly || p.starred) &&
                        (terms.isEmpty() || terms.all { p.search.contains(it) })
                }
            }
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                placeholder = { Text("名前・所属先・電話・メールで探す") }, singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Clear, "消す") } },
                shape = MaterialTheme.shapes.extraLarge,
            )
            // アカウントの切り替え
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(accountKey == null, onClick = { accountKey = null }, label = { Text("すべて ${people.size}") })
                accounts.forEach { a ->
                    val n = people.count { p -> p.accounts.any { it.key == a.key } }
                    FilterChip(accountKey == a.key, onClick = { accountKey = if (accountKey == a.key) null else a.key }, label = { Text("${a.label} $n") },
                        leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(colorOf(a, accounts))) })
                }
                FilterChip(starredOnly, onClick = { starredOnly = !starredOnly }, label = { Text("お気に入り") },
                    leadingIcon = { Icon(Icons.Default.Star, null, Modifier.size(18.dp)) })
            }
            if (shown.isEmpty()) {
                Text(if (people.isEmpty()) "連絡先がありません" else "見つかりませんでした", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            val groups = remember(shown) { shown.groupBy { Normalizer.indexLabel(it.sortKey) } }
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                groups.forEach { (header, list) ->
                    item(key = "h_$header") {
                        Text(header, Modifier.fillMaxWidth().padding(start = 16.dp, top = 14.dp, bottom = 2.dp),
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(list, key = { it.id }) { p -> PersonRow(p, accounts, { onOpen(p.id) }, p.cardUid?.let { u -> { onOpenCard(u) } }) }
                }
            }
        }
    }
}

@Composable
private fun Avatar(p: Person, accounts: List<Account>, size: Int) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(colorOf(p.accounts.firstOrNull { !it.isDevice } ?: p.accounts.firstOrNull(), accounts)), contentAlignment = Alignment.Center) {
        Text(p.name.take(1).ifEmpty { "?" }, color = Color.White, fontWeight = FontWeight.Bold, style = if (size > 50) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium)
        p.photo?.let { AsyncImage(Uri.parse(it), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
private fun PersonRow(p: Person, accounts: List<Account>, onClick: () -> Unit, onCard: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(p, accounts, 44)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.name.ifEmpty { "（名前なし）" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                if (p.starred) Icon(Icons.Default.Star, "お気に入り", Modifier.size(16.dp).padding(start = 2.dp), tint = Color(0xFFF2B01E))
                // どのアカウントに入っているか（色の点）
                p.accounts.forEach { a -> Box(Modifier.padding(start = 4.dp).size(7.dp).clip(CircleShape).background(colorOf(a, accounts))) }
            }
            val sub = p.company.ifBlank { p.phone.ifBlank { p.email } }
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onCard != null) IconButton(onClick = onCard) { Icon(Icons.Default.Badge, "名刺を見る", tint = MaterialTheme.colorScheme.primary) }
    }
}

/** 連絡先の詳細。電話・SMS・メールは端末のアプリに渡す。細かい編集は端末の連絡先アプリで */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ContactDetailScreen(id: Long, onBack: () -> Unit, onOpenCard: (String) -> Unit) {
    val ctx = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<ContactsReader.Detail?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    LaunchedEffect(id, version) {
        detail = withContext(Dispatchers.IO) { runCatching { ContactsReader(ctx).detail(id) }.getOrNull() }
        loaded = true
    }
    DisposableEffect(Unit) {
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(selfChange: Boolean) { version++ } }
        runCatching { ctx.contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, obs) }
        onDispose { ctx.contentResolver.unregisterContentObserver(obs) }
    }
    val d = detail
    Scaffold(topBar = {
        TopAppBar(
            title = { },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "戻る") } },
            actions = {
                if (d != null) TextButton(onClick = { launch(ctx, Intent(Intent.ACTION_VIEW, ContactsReader.viewUri(d.person))) }) {
                    Text("連絡先アプリで開く"); Spacer(Modifier.width(4.dp)); Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp))
                }
            },
        )
    }) { pad ->
        if (d == null) {
            if (loaded) Text("この連絡先は見つかりませんでした（消されたかもしれません）", Modifier.padding(pad).padding(24.dp))
            return@Scaffold
        }
        val p = d.person
        val accounts = p.accounts
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(p, accounts, 88)
                Spacer(Modifier.height(10.dp))
                Text(p.name.ifEmpty { "（名前なし）" }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                if (d.nameKana.isNotBlank()) Text(d.nameKana, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val org = listOf(p.company, d.department, d.title).filter { it.isNotBlank() }.joinToString("・")
                if (org.isNotBlank()) Text(org, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(accounts.joinToString("・") { it.label } + " の連絡先", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            // 連絡のボタン（端末のアプリに渡す）
            val numbers = d.phones.map { it.value }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Action(Icons.Default.Call, "通話", numbers.isNotEmpty()) { if (numbers.size == 1) dial(ctx, numbers[0]) else pick = "通話" to numbers }
                Action(Icons.Default.Sms, "SMS", numbers.isNotEmpty()) { if (numbers.size == 1) sms(ctx, numbers[0]) else pick = "SMS" to numbers }
                Action(Icons.Default.Email, "メール", d.emails.isNotEmpty()) {
                    if (d.emails.size == 1) mail(ctx, d.emails[0].value) else pick = "メール" to d.emails.map { it.value }
                }
                if (p.cardUid != null) Action(Icons.Default.Badge, "名刺", true) { onOpenCard(p.cardUid) }
            }
            Spacer(Modifier.height(8.dp))
            d.phones.forEach { ItemRow(Icons.Default.Call, it.label, it.value, { dial(ctx, it.value) }, trailing = Icons.Default.Sms to { sms(ctx, it.value) }) }
            d.emails.forEach { ItemRow(Icons.Default.Email, it.label, it.value, { mail(ctx, it.value) }) }
            d.addresses.forEach { a -> ItemRow(Icons.Default.LocationOn, a.label, a.value, { launch(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(a.value)))) }) }
            d.websites.forEach { w -> ItemRow(Icons.Default.Language, "ウェブサイト", w, { launch(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(if (w.startsWith("http")) w else "https://$w"))) }) }
            d.events.forEach { ItemRow(Icons.Default.Cake, it.label, it.value, null) }
            if (d.note.isNotBlank()) ItemRow(Icons.AutoMirrored.Filled.Notes, "メモ", d.note, null)
            Text(
                "写真・着信音・ラベルなどの細かい編集は、右上の「連絡先アプリで開く」から行えます。",
                Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
        }
    }
    pick?.let { (what, list) ->
        AlertDialog(
            onDismissRequest = { pick = null },
            title = { Text(when (what) { "通話" -> "どの番号に電話する？"; "SMS" -> "どの番号に SMS を送る？"; else -> "どのアドレスにメールする？" }) },
            text = {
                Column { list.forEach { v ->
                    Text(v, Modifier.fillMaxWidth().clickable {
                        pick = null
                        when (what) { "通話" -> dial(ctx, v); "SMS" -> sms(ctx, v); else -> mail(ctx, v) }
                    }.padding(vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
                } }
            },
            confirmButton = { TextButton(onClick = { pick = null }) { Text("やめる") } },
        )
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalIconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(56.dp)) { Icon(icon, label) }
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemRow(icon: ImageVector, label: String, value: String, onClick: (() -> Unit)?, trailing: Pair<ImageVector, () -> Unit>? = null) {
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = { onClick?.invoke() ?: copyText(ctx, label, value) }, onLongClick = { copyText(ctx, label, value) })
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(value, style = MaterialTheme.typography.bodyLarge)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.let { (ic, act) -> IconButton(onClick = act) { Icon(ic, "SMS", tint = MaterialTheme.colorScheme.primary) } }
    }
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
