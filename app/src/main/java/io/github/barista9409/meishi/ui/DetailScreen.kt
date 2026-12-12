package io.github.barista9409.meishi.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Fax
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin as OutlinedPushPin
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Switch
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Sms
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.barista9409.meishi.data.Card
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(vm: MainViewModel, id: Long, onBack: () -> Unit, onEdit: (Long) -> Unit, onTag: (String) -> Unit, onCompany: (String) -> Unit, onContact: (Long) -> Unit = {}) {
    val card by remember(id) { vm.repo.observe(id) }.collectAsState(initial = null)
    val c = card ?: return
    val ctx = LocalContext.current
    var showBack by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    var viewer by remember { mutableStateOf<File?>(null) }
    var menu by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val contactsGate = io.github.barista9409.meishi.contacts.rememberContactsGate { notice = it }
    var confirmDelete by remember { mutableStateOf(false) }
    val backScanner = rememberCardScanner(pageLimit = 1) { uris -> uris.firstOrNull()?.let { vm.setBackImage(c, it); showBack = true } }
    val frontScanner = rememberCardScanner(pageLimit = 1) { uris -> uris.firstOrNull()?.let { vm.replaceFrontImage(c, it); showBack = false } }

    Scaffold(topBar = {
        TopAppBar(
            title = {},
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "戻る") } },
            actions = {
                IconButton(onClick = { vm.toggleFavorite(c) }) {
                    if (c.favorite) Icon(Icons.Default.PushPin, "ピンを外す", tint = Color(0xFFF2B01E)) else Icon(Icons.Outlined.OutlinedPushPin, "ピン")
                }
                IconButton(onClick = { onEdit(c.id) }) { Icon(Icons.Default.Edit, "編集") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "その他") }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(if (c.backImage == null) "裏面を撮る" else "裏面を撮り直す") }, leadingIcon = { Icon(Icons.Default.AddAPhoto, null) },
                            onClick = { menu = false; backScanner.scan() })
                        DropdownMenuItem(text = { Text("表面を撮り直す") }, leadingIcon = { Icon(Icons.Default.AddAPhoto, null) },
                            onClick = { menu = false; frontScanner.scan() })
                        if (c.backImage != null) DropdownMenuItem(text = { Text("裏面の画像を消す") }, onClick = { menu = false; vm.removeBackImage(c); showBack = false })
                        DropdownMenuItem(text = { Text("削除") }, leadingIcon = { Icon(Icons.Default.Delete, null) },
                            onClick = { menu = false; confirmDelete = true })
                    }
                }
            },
        )
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
            // 見出し：名前と所属。右に名刺の小さな画像
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.displayName, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f, false))
                        IconButton(onClick = { onEdit(c.id) }) { Icon(Icons.Default.Edit, "編集", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
                    }
                    if (c.nameKana.isNotBlank()) Text(c.nameKana, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val sub = affiliation(c)
                    if (sub.isNotBlank()) {
                        Text(sub, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp).clickable(enabled = c.company.isNotBlank()) { onCompany(c.company) })
                    }
                }
                c.frontImage?.let { img ->
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.width(112.dp).aspectRatio(91f / 55f).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { viewer = vm.repo.images.file(img) }) {
                        CardImage(vm.repo.images.file(img), Modifier.fillMaxSize(), ContentScale.Crop)
                    }
                }
            }

            TabRow(selectedTabIndex = tab, modifier = Modifier.padding(top = 12.dp)) {
                Tab(tab == 0, onClick = { tab = 0 }, text = { Text("プロフィール") })
                Tab(tab == 1, onClick = { tab = 1 }, text = { Text("連絡先とメモ") })
            }

            if (c.needsReview) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.tertiaryContainer).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, null)
                    Spacer(Modifier.width(8.dp))
                    Text("読み取ったままです。内容を確認してください", Modifier.weight(1f))
                    TextButton(onClick = { onEdit(c.id) }) { Text("確認する") }
                }
            }

            if (tab == 0) {
                // 名刺の画像
                val imageName = if (showBack) c.backImage else c.frontImage
                Box(
                    Modifier.fillMaxWidth().padding(16.dp).aspectRatio(91f / 55f).clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(enabled = imageName != null) { imageName?.let { viewer = vm.repo.images.file(it) } },
                    contentAlignment = Alignment.Center,
                ) {
                    if (imageName != null) CardImage(vm.repo.images.file(imageName), Modifier.fillMaxSize())
                    else TextButton(onClick = { if (showBack) backScanner.scan() else frontScanner.scan() }) { Text("名刺を撮る") }
                    if (imageName != null) IconButton(onClick = { vm.rotate(c, showBack) }, modifier = Modifier.align(Alignment.BottomEnd)) {
                        Icon(Icons.Default.RotateRight, "画像を回す")
                    }
                }
                if (c.backImage != null) {
                    SingleChoiceSegmentedButtonRow(Modifier.align(Alignment.CenterHorizontally)) {
                        SegmentedButton(!showBack, onClick = { showBack = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("表") }
                        SegmentedButton(showBack, onClick = { showBack = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("裏") }
                    }
                }

                // 連絡先をまとめた枠
                val addr = listOf(c.postalCode.takeIf { it.isNotBlank() }?.let { "〒$it" }, c.address).filterNotNull().filter { it.isNotBlank() }.joinToString("\n")
                if (listOf(c.phone, c.mobile, c.fax, c.email, c.url, addr).any { it.isNotBlank() }) {
                    Column(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(vertical = 8.dp)) {
                        InfoRow(Icons.Default.Phone, "電話", c.phone) { open(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + tel(it)))) }
                        InfoRow(Icons.Default.PhoneAndroid, "携帯", c.mobile) { open(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + tel(it)))) }
                        InfoRow(Icons.Default.Sms, "SMS を送る", c.mobile) { open(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + tel(it)))) }
                        InfoRow(Icons.Default.Fax, "FAX", c.fax, null)
                        InfoRow(Icons.Default.Email, "メール", c.email) { open(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$it"))) }
                        InfoRow(Icons.Default.Language, "URL", c.url) {
                            val u = if (it.startsWith("http")) it else "https://$it"
                            open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(u)))
                        }
                        InfoRow(Icons.Default.LocationOn, "住所", addr) { open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(c.address)))) }
                    }
                }
            } else {
                if (c.tagList.isNotEmpty()) {
                    FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LabelStyle.sort(c.tagList).forEach { t -> AssistChip(onClick = { onTag(t) }, label = { Text(t) }) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                InfoRow(Icons.Default.CalendarMonth, "名刺交換日", formatDate(c.metAt), null)
                InfoRow(Icons.Default.Business, "所属先", listOf(c.company, c.companyKana).filter { it.isNotBlank() }.joinToString("\n")) { onCompany(c.company) }
                InfoRow(Icons.Default.Person, "部署・役職", listOf(c.department, c.title).filter { it.isNotBlank() }.joinToString("\n"), null)
                InfoRow(Icons.AutoMirrored.Filled.Notes, "メモ", c.memo.ifBlank { "（なし。右上の鉛筆から書けます）" }, null)
                InfoRow(Icons.Default.Badge, "その他", c.other, null)
                // 連絡先に入れてあれば、その連絡先へ
                val contactId by androidx.compose.runtime.produceState<Long?>(null, c.uid, c.inContacts) {
                    value = if (c.inContacts && io.github.barista9409.meishi.contacts.ContactsReader.canRead(ctx))
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { io.github.barista9409.meishi.contacts.ContactsReader(ctx).findByCard(c.uid) }.getOrNull() }
                    else null
                }
                contactId?.let { cid ->
                    TextButton(onClick = { onContact(cid) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Icon(Icons.Default.Contacts, null); Spacer(Modifier.width(8.dp)); Text("連絡先を見る")
                    }
                }
                // Google の連絡先に入れる（名刺ごと。最初はオフ）
                val defaultAccount = remember(c.inContacts) { io.github.barista9409.meishi.Settings(ctx).contactsAccount }
                val account = c.contactsAccount.ifEmpty { defaultAccount }
                var chooseAccount by remember { mutableStateOf(false) }
                Row(
                    Modifier.fillMaxWidth().clickable {
                        if (c.inContacts) vm.save(c.copy(inContacts = false)) else contactsGate { vm.save(c.copy(inContacts = true)) }
                    }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Contacts, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Google の連絡先に入れる", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (c.inContacts) "${account.ifEmpty { "Google" }} の連絡先に入れています。名刺を直すと連絡先も直ります。オフにすると連絡先から消します"
                            else "電話がかかってきたときに名前が出るようになります（名前・所属先・連絡先だけ。メモと画像は入れません）",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(c.inContacts, { on -> if (!on) vm.save(c.copy(inContacts = false)) else contactsGate { vm.save(c.copy(inContacts = true)) } })
                }
                if (c.inContacts) {
                    // 入れる先は名刺ごとに変えられる（選ばなければ設定のアカウント）
                    TextButton(onClick = { chooseAccount = true }, modifier = Modifier.padding(start = 48.dp)) {
                        Text("入れる先：${account.ifEmpty { "未設定" }}" + (if (c.contactsAccount.isEmpty()) "（設定のアカウント）" else "") + "　変える")
                    }
                }
                if (chooseAccount) {
                    val accounts = remember { io.github.barista9409.meishi.contacts.ContactsSync(ctx).accounts() }
                    AlertDialog(
                        onDismissRequest = { chooseAccount = false },
                        title = { Text("入れる先の Google アカウント") },
                        text = {
                            Column {
                                Text("この名刺だけの入れる先です。変えると、前のアカウントから消して入れ直します", style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(8.dp))
                                fun pick(v: String) { chooseAccount = false; if (v != c.contactsAccount) vm.save(c.copy(contactsAccount = v)) }
                                TextButton(onClick = { pick("") }) { Text((if (c.contactsAccount.isEmpty()) "● " else "") + "設定のアカウント（${defaultAccount.ifEmpty { "未設定" }}）") }
                                accounts.forEach { a -> TextButton(onClick = { pick(a) }) { Text((if (c.contactsAccount == a) "● " else "") + a) } }
                            }
                        },
                        confirmButton = { TextButton(onClick = { chooseAccount = false }) { Text("閉じる") } },
                    )
                }
                Text(
                    "登録 ${formatDate(c.createdAt)}　更新 ${formatDate(c.updatedAt)}",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    viewer?.let { ImageViewer(it) { viewer = null } }
    notice?.let { n -> AlertDialog(onDismissRequest = { notice = null }, text = { Text(n) }, confirmButton = { TextButton(onClick = { notice = null }) { Text("OK") } }) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("この名刺を削除しますか？") },
            text = { Text("${c.displayName} の名刺と画像を削除します。元に戻せません。") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete(c, onBack) }) { Text("削除") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("やめる") } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InfoRow(icon: ImageVector, label: String, value: String, onClick: ((String) -> Unit)?) {
    if (value.isBlank()) return
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(onClick = { onClick?.invoke(value.trim()) ?: copy(ctx, label, value) }, onLongClick = { copy(ctx, label, value) })
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, null, Modifier.size(22.dp).padding(top = 2.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge, color = if (onClick != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        }
    }
}

private fun tel(s: String) = s.filter { it.isDigit() || it == '+' }

private fun copy(ctx: Context, label: String, value: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, value))
    Toast.makeText(ctx, "${label}をコピーしました", Toast.LENGTH_SHORT).show()
}

private fun open(ctx: Context, intent: Intent) {
    try { ctx.startActivity(intent) } catch (e: ActivityNotFoundException) { Toast.makeText(ctx, "開けるアプリがありません", Toast.LENGTH_SHORT).show() }
}

/** 端末の連絡先アプリの登録画面を開く（このアプリは連絡先の権限を持たない） */
