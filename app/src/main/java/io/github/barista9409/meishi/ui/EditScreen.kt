package io.github.barista9409.meishi.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.barista9409.meishi.data.Card
import kotlinx.coroutines.launch
import java.io.File
import java.util.TimeZone

private enum class EditField(val label: String, val keyboard: KeyboardType = KeyboardType.Text, val multi: Boolean = false) {
    NAME("氏名"), NAME_KANA("氏名（よみ）"), COMPANY("所属先"), COMPANY_KANA("所属先（よみ）"), DEPARTMENT("部署"), TITLE("役職"),
    PHONE("電話", KeyboardType.Phone), MOBILE("携帯", KeyboardType.Phone), FAX("FAX", KeyboardType.Phone),
    EMAIL("メール", KeyboardType.Email), URL("URL", KeyboardType.Uri), POSTAL("郵便番号", KeyboardType.Number),
    ADDRESS("住所", multi = true), MEMO("メモ", multi = true), OTHER("その他", multi = true);

    fun get(c: Card): String = when (this) {
        NAME -> c.name; NAME_KANA -> c.nameKana; COMPANY -> c.company; COMPANY_KANA -> c.companyKana
        DEPARTMENT -> c.department; TITLE -> c.title; PHONE -> c.phone; MOBILE -> c.mobile; FAX -> c.fax
        EMAIL -> c.email; URL -> c.url; POSTAL -> c.postalCode; ADDRESS -> c.address; MEMO -> c.memo; OTHER -> c.other
    }

    fun set(c: Card, v: String): Card = when (this) {
        NAME -> c.copy(name = v); NAME_KANA -> c.copy(nameKana = v); COMPANY -> c.copy(company = v); COMPANY_KANA -> c.copy(companyKana = v)
        DEPARTMENT -> c.copy(department = v); TITLE -> c.copy(title = v); PHONE -> c.copy(phone = v); MOBILE -> c.copy(mobile = v)
        FAX -> c.copy(fax = v); EMAIL -> c.copy(email = v); URL -> c.copy(url = v); POSTAL -> c.copy(postalCode = v)
        ADDRESS -> c.copy(address = v); MEMO -> c.copy(memo = v); OTHER -> c.copy(other = v)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditScreen(vm: MainViewModel, id: Long, onDone: () -> Unit, onOpen: (Long) -> Unit) {
    var original by remember { mutableStateOf<Card?>(null) }
    var card by remember { mutableStateOf<Card?>(null) }
    LaunchedEffect(id) { vm.repo.get(id)?.let { original = it; card = it } }
    val c = card ?: return
    val scope = rememberCoroutineScope()
    val allTags by vm.tags.collectAsState()
    var ocrLines by remember { mutableStateOf<List<String>?>(null) }
    var duplicate by remember { mutableStateOf<Card?>(null) }
    var datePicker by remember { mutableStateOf(false) }
    var tagInput by remember { mutableStateOf("") }
    var viewer by remember { mutableStateOf<File?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    val changed = c != original

    LaunchedEffect(c.name, c.company, c.email) { duplicate = vm.duplicateOf(c) }

    fun save() {
        val tags = (c.tagList + Card.splitTags(tagInput))
        vm.save(c.copy(tags = Card.joinTags(tags), needsReview = false), onDone)
    }
    BackHandler(enabled = changed) { confirmLeave = true }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (original?.needsReview == true) "読み取り結果の確認" else "編集") },
            navigationIcon = { IconButton(onClick = { if (changed) confirmLeave = true else onDone() }) { Icon(Icons.Default.Close, "閉じる") } },
            actions = { TextButton(onClick = ::save) { Text("保存") } },
        )
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            c.frontImage?.let { name ->
                Box(Modifier.fillMaxWidth().aspectRatio(91f / 55f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { viewer = vm.repo.images.file(name) }) {
                    CardImage(vm.repo.images.file(name), Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(8.dp))
            }

            duplicate?.let { d ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, null)
                    Spacer(Modifier.width(8.dp))
                    Text("同じ人の名刺があります：${d.displayName}（${formatDate(d.metAt)}）", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { onOpen(d.id) }) { Text("見る") }
                }
                Spacer(Modifier.height(8.dp))
            }

            // 読み取った文字を項目に入れる
            if (c.frontImage != null) {
                var rereading by remember { mutableStateOf(false) }
                OutlinedButton(
                    onClick = { rereading = true; scope.launch { card = vm.reparse(c); rereading = false } },
                    enabled = !rereading, modifier = Modifier.fillMaxWidth(),
                ) { Text(if (rereading) "読み取り中…" else "画像から読み取り直す（メモ・ラベル・交換日はそのまま）") }
                if (ocrLines == null) {
                    OutlinedButton(onClick = { scope.launch { ocrLines = vm.ocrLines(c) } }, modifier = Modifier.fillMaxWidth()) {
                        Text("読み取った文字から選んで入れる")
                    }
                } else {
                    Text("読み取った文字（タップして入れる項目を選ぶ）", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(vertical = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ocrLines!!.forEach { line ->
                            var menu by remember(line) { mutableStateOf(false) }
                            Box {
                                AssistChip(onClick = { menu = true }, label = { Text(line, maxLines = 1) })
                                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                                    EditField.entries.forEach { f ->
                                        DropdownMenuItem(text = { Text(f.label) }, onClick = {
                                            menu = false
                                            val cur = f.get(c)
                                            card = f.set(c, if (f.multi && cur.isNotBlank()) "$cur\n$line" else line)
                                        })
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            EditField.entries.forEach { f ->
                if (f == EditField.MEMO) {
                    // 交換日とタグはメモの前に
                    OutlinedTextField(
                        value = formatDate(c.metAt), onValueChange = {}, readOnly = true, label = { Text("名刺交換日") },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        trailingIcon = { TextButton(onClick = { datePicker = true }) { Text("変更") } },
                    )
                    Text("ラベル", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        c.tagList.forEach { t ->
                            InputChip(true, onClick = { card = c.copy(tags = Card.joinTags(c.tagList - t)) }, label = { Text(t) },
                                trailingIcon = { Icon(Icons.Default.Close, "外す", Modifier.size(16.dp)) })
                        }
                        allTags.map { it.first }.filter { it !in c.tagList }.take(12).forEach { t ->
                            FilterChip(false, onClick = { card = c.copy(tags = Card.joinTags(c.tagList + t)) }, label = { Text("+ $t") })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(tagInput, { tagInput = it }, Modifier.weight(1f), label = { Text("新しいラベル") }, singleLine = true)
                        TextButton(onClick = {
                            card = c.copy(tags = Card.joinTags(c.tagList + Card.splitTags(tagInput))); tagInput = ""
                        }, enabled = tagInput.isNotBlank()) { Text("追加") }
                    }
                }
                OutlinedTextField(
                    value = f.get(c), onValueChange = { card = f.set(c, it) }, label = { Text(f.label) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    singleLine = !f.multi, minLines = if (f.multi) 2 else 1,
                    keyboardOptions = KeyboardOptions(keyboardType = f.keyboard),
                )
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = ::save, modifier = Modifier.fillMaxWidth()) { Text(if (original?.needsReview == true) "確認して保存" else "保存") }
            Spacer(Modifier.height(48.dp))
        }
    }

    if (datePicker) {
        // DatePicker は UTC の0時で扱う
        val offset = TimeZone.getDefault().getOffset(c.metAt)
        val state = rememberDatePickerState(initialSelectedDateMillis = c.metAt + offset)
        DatePickerDialog(
            onDismissRequest = { datePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { utc -> card = c.copy(metAt = utc - TimeZone.getDefault().getOffset(utc) + 12 * 3600_000L) }
                    datePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { datePicker = false }) { Text("やめる") } },
        ) { DatePicker(state) }
    }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("変更を保存しますか？") },
            confirmButton = { TextButton(onClick = { confirmLeave = false; save() }) { Text("保存") } },
            dismissButton = { TextButton(onClick = { confirmLeave = false; onDone() }) { Text("保存しない") } },
        )
    }
    viewer?.let { ImageViewer(it) { viewer = null } }
}
