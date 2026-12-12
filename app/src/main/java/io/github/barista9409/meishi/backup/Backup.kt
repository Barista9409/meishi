package io.github.barista9409.meishi.backup

import android.content.Context
import android.net.Uri
import io.github.barista9409.meishi.data.Card
import io.github.barista9409.meishi.data.CardRepository
import io.github.barista9409.meishi.importer.Csv
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** 機種変更・控え用の書き出しと復元（クラウドには出さず、選んだ場所にファイルで保存する） */
class Backup(private val context: Context, private val repo: CardRepository) {

    data class RestoreResult(val added: Int, val skipped: Int)

    suspend fun exportZip(uri: Uri): Int {
        var n = 0
        context.contentResolver.openOutputStream(uri)?.use { os -> n = writeZip(os) } ?: error("保存先を開けませんでした")
        return n
    }

    /**
     * 決まった保存先（Google ドライブなど）のファイルを上書きする。
     * 書きかけで壊れないよう、いったん端末の中に作ってから写す
     */
    suspend fun exportZipReplacing(uri: Uri): Int {
        val tmp = java.io.File(context.cacheDir, "backup-tmp.zip")
        try {
            val n = tmp.outputStream().use { writeZip(it) }
            val os = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                ?: context.contentResolver.openOutputStream(uri, "w") ?: error("保存先を開けませんでした")
            os.use { out -> tmp.inputStream().use { it.copyTo(out) } }
            return n
        } finally { tmp.delete() }
    }

    private suspend fun writeZip(os: java.io.OutputStream): Int {
        val cards = repo.getAll()
        run {
            ZipOutputStream(os).use { zip ->
                val arr = JSONArray()
                cards.forEach { arr.put(toJson(it)) }
                zip.putNextEntry(ZipEntry("cards.json"))
                zip.write(JSONObject().put("format", "meishi-backup").put("version", 1).put("cards", arr).toString(1).toByteArray())
                zip.closeEntry()
                // 連絡先（全アカウント）：GitHub と同じ形の JSON と、アカウントごとの vCard
                if (io.github.barista9409.meishi.contacts.ContactsRepoSync.backupEnabled(context)) {
                    val people = runCatching { io.github.barista9409.meishi.contacts.ContactsRepoSync(context).snapshot() }.getOrDefault(emptyList())
                    people.groupBy { it.first.folder }.forEach { (folder, list) ->
                        list.forEach { (acc, d) ->
                            zip.putNextEntry(ZipEntry("contacts/$folder/${d.id}.json"))
                            zip.write(d.fileText(acc.name ?: io.github.barista9409.meishi.contacts.DeviceContacts.DEVICE).toByteArray())
                            zip.closeEntry()
                        }
                        zip.putNextEntry(ZipEntry("連絡先/$folder.vcf"))
                        list.forEach { zip.write(io.github.barista9409.meishi.contacts.ContactData.vCard(it.second).toByteArray()) }
                        zip.closeEntry()
                    }
                }
                cards.flatMap { listOfNotNull(it.frontImage, it.backImage) }.forEach { name ->
                    val f = repo.images.file(name)
                    if (f.exists()) {
                        zip.putNextEntry(ZipEntry("images/$name"))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
        }
        return cards.size
    }

    /**
     * バックアップ zip を読み込む。同じ名刺（uid が同じ）はとばす。
     * 画像は、端末にないものだけ置く（Android の標準バックアップで文字だけ戻ったときも、これで画像がそろう）
     */
    suspend fun restoreZip(uri: Uri): RestoreResult {
        var json: String? = null
        val imageMap = mutableMapOf<String, String>() // zip 内の名前 → 保存した名前
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    when {
                        e.name == "cards.json" -> json = zip.readBytes().toString(Charsets.UTF_8)
                        e.name.startsWith("images/") && !e.isDirectory -> {
                            // 画像はそのまま（再圧縮しない）
                            val name = e.name.substringAfterLast('/')
                            if (!name.contains("..")) {
                                val target = repo.images.file(name)
                                if (!target.exists()) target.outputStream().use { zip.copyTo(it) }
                                imageMap[name] = name
                            }
                        }
                    }
                }
            }
        } ?: error("ファイルを開けませんでした")
        val root = JSONObject(json ?: error("バックアップのファイルではありません（cards.json がない）"))
        val arr = root.getJSONArray("cards")
        var added = 0; var skipped = 0
        for (i in 0 until arr.length()) {
            val c = fromJson(arr.getJSONObject(i))
            if (repo.getByUid(c.uid) != null) { skipped++; continue }
            repo.add(c.copy(frontImage = c.frontImage?.let { imageMap[it] }, backImage = c.backImage?.let { imageMap[it] }))
            added++
        }
        return RestoreResult(added, skipped)
    }

    /** CSV（UTF-8、BOM 付き。Excel で開ける）。画像は含まない */
    suspend fun exportCsv(uri: Uri): Int {
        val cards = repo.getAll()
        val df = SimpleDateFormat("yyyy/MM/dd", Locale.JAPAN)
        context.contentResolver.openOutputStream(uri)?.use { os ->
            os.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            val w = os.bufferedWriter(Charsets.UTF_8)
            w.write(Csv.line(CSV_HEADERS)); w.write("\r\n")
            cards.forEach { c ->
                w.write(Csv.line(listOf(
                    c.name, c.nameKana, c.company, c.companyKana, c.department, c.title, c.postalCode, c.address,
                    c.phone, c.mobile, c.fax, c.email, c.url, c.tagList.joinToString(","), c.memo, c.other,
                    df.format(Date(c.metAt)), df.format(Date(c.createdAt)), c.frontImage.orEmpty(), c.backImage.orEmpty(),
                )))
                w.write("\r\n")
            }
            w.flush()
        } ?: error("保存先を開けませんでした")
        return cards.size
    }

    companion object {
        val CSV_HEADERS = listOf(
            "氏名", "氏名（よみ）", "所属先", "所属先（よみ）", "部署", "役職", "郵便番号", "住所",
            "電話", "携帯", "FAX", "メール", "URL", "ラベル", "メモ", "その他", "名刺交換日", "登録日", "名刺画像（表）", "名刺画像（裏）",
        )

        fun toJson(c: Card): JSONObject = JSONObject().apply {
            put("uid", c.uid); put("name", c.name); put("nameKana", c.nameKana); put("company", c.company)
            put("companyKana", c.companyKana); put("department", c.department); put("title", c.title)
            put("postalCode", c.postalCode); put("address", c.address); put("phone", c.phone); put("mobile", c.mobile)
            put("fax", c.fax); put("email", c.email); put("url", c.url); put("other", c.other); put("memo", c.memo)
            put("tags", c.tags); put("metAt", c.metAt); put("frontImage", c.frontImage ?: JSONObject.NULL)
            put("backImage", c.backImage ?: JSONObject.NULL); put("ocrText", c.ocrText); put("needsReview", c.needsReview)
            put("favorite", c.favorite); put("createdAt", c.createdAt); put("updatedAt", c.updatedAt)
            // オンのときだけ書く（オフの名刺の JSON は前と同じまま）
            if (c.inContacts) put("inContacts", true)
            if (c.contactsAccount.isNotEmpty()) put("contactsAccount", c.contactsAccount)
        }

        fun fromJson(o: JSONObject): Card = Card(
            uid = o.optString("uid").ifEmpty { java.util.UUID.randomUUID().toString() },
            name = o.optString("name"), nameKana = o.optString("nameKana"), company = o.optString("company"),
            companyKana = o.optString("companyKana"), department = o.optString("department"), title = o.optString("title"),
            postalCode = o.optString("postalCode"), address = o.optString("address"), phone = o.optString("phone"),
            mobile = o.optString("mobile"), fax = o.optString("fax"), email = o.optString("email"), url = o.optString("url"),
            other = o.optString("other"), memo = o.optString("memo"), tags = o.optString("tags"),
            metAt = o.optLong("metAt", System.currentTimeMillis()),
            frontImage = o.optString("frontImage").takeIf { !o.isNull("frontImage") && it.isNotEmpty() },
            backImage = o.optString("backImage").takeIf { !o.isNull("backImage") && it.isNotEmpty() },
            ocrText = o.optString("ocrText"), needsReview = o.optBoolean("needsReview"), favorite = o.optBoolean("favorite"), inContacts = o.optBoolean("inContacts"), contactsAccount = o.optString("contactsAccount"),
            createdAt = o.optLong("createdAt", System.currentTimeMillis()), updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
        )
    }
}
