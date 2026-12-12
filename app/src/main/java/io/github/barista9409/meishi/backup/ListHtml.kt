package io.github.barista9409.meishi.backup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import io.github.barista9409.meishi.data.Card
import io.github.barista9409.meishi.data.CardRepository
import io.github.barista9409.meishi.data.ImageStore
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.Writer

/**
 * 名刺一覧（1ファイルの HTML）を作る。パソコンのブラウザでも開ける。
 * 検索・並び替え・所属先ごとの一覧・名刺画像の拡大ができ、画像も中に入れる（個人情報そのもの）
 */
class ListHtml(private val context: Context, private val repo: CardRepository) {
    private val images = ImageStore(context)

    /** 決まった保存先のファイルを上書きする。書きかけで壊れないよう、いったん端末の中に作ってから写す */
    suspend fun exportReplacing(uri: Uri): Int {
        val tmp = File.createTempFile("list-", ".html", context.cacheDir)  // 書き直しが重なってもぶつからないよう毎回別の名前
        try {
            val n = tmp.bufferedWriter().use { write(it) }
            val os = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                ?: context.contentResolver.openOutputStream(uri, "w") ?: error("保存先を開けませんでした")
            os.use { out -> tmp.inputStream().use { it.copyTo(out) } }
            return n
        } finally { tmp.delete() }
    }

    private suspend fun write(w: Writer): Int {
        val template = context.assets.open("viewer.html").bufferedReader().use { it.readText() }
        val mark = "/*DATA*/[]"
        val at = template.indexOf(mark).takeIf { it >= 0 } ?: error("一覧のひな形が壊れています")
        val cards = repo.getAll()
        w.write(template, 0, at)
        w.write("[")
        cards.forEachIndexed { i, c ->
            if (i > 0) w.write(",")
            // JSONObject は "/" を "\/" にするので、"</script>" で切れない
            w.write(toJson(c).toString())
        }
        w.write("]")
        // 連絡先（全アカウント）。入れないときは空のまま
        val mark2 = "/*PEOPLE*/[]"
        val at2 = template.indexOf(mark2, at).takeIf { it >= 0 } ?: error("一覧のひな形が壊れています")
        w.write(template, at + mark.length, at2 - at - mark.length)
        w.write("[")
        if (io.github.barista9409.meishi.contacts.ContactsRepoSync.backupEnabled(context)) {
            runCatching { io.github.barista9409.meishi.contacts.ContactsRepoSync(context).snapshot() }.getOrDefault(emptyList())
                .forEachIndexed { i, (acc, d) -> if (i > 0) w.write(","); w.write(person(acc, d).toString()) }
        }
        w.write("]")
        w.write(template, at2 + mark2.length, template.length - at2 - mark2.length)
        return cards.size
    }

    private fun toJson(c: Card) = JSONObject().apply {
        put("uid", c.uid); put("name", c.name); put("nameKana", c.nameKana); put("company", c.company)
        put("companyKana", c.companyKana); put("department", c.department); put("title", c.title)
        put("postalCode", c.postalCode); put("address", c.address); put("phone", c.phone); put("mobile", c.mobile)
        put("fax", c.fax); put("email", c.email); put("url", c.url); put("other", c.other); put("memo", c.memo)
        put("tags", c.tags); put("metAt", c.metAt); put("favorite", c.favorite); put("needsReview", c.needsReview)
        put("thumb", c.frontImage?.let { thumb(it) }.orEmpty())
        put("front", c.frontImage?.let { picture(it) }.orEmpty())
        put("back", c.backImage?.let { picture(it) }.orEmpty())
    }

    /** 連絡先1件（一覧で見る分だけ。短い名前にして小さくする） */
    private fun person(acc: io.github.barista9409.meishi.contacts.DeviceContacts.Acc, d: io.github.barista9409.meishi.contacts.ContactData) = JSONObject().apply {
        val t = io.github.barista9409.meishi.contacts.ContactData.Companion::typeLabel
        fun pairs(l: List<io.github.barista9409.meishi.contacts.ContactData.Typed>) = org.json.JSONArray().apply { l.forEach { put(org.json.JSONArray().put(t(it.type, it.label)).put(it.value)) } }
        put("a", acc.name ?: io.github.barista9409.meishi.contacts.DeviceContacts.DEVICE)
        put("n", d.displayName)
        put("k", listOf(d.familyNameKana, d.givenNameKana).filter { it.isNotBlank() }.joinToString(" "))
        put("o", d.organizations.joinToString("\n") { listOf(it.company, it.department, it.title).filter { s -> s.isNotBlank() }.joinToString(" ") })
        put("p", pairs(d.phones)); put("e", pairs(d.emails))
        put("ad", org.json.JSONArray().apply { d.addresses.forEach { put(org.json.JSONArray().put(t(it.type, it.label)).put(it.formatted.ifBlank { listOf(it.postalCode, it.region, it.city, it.street).filter { s -> s.isNotBlank() }.joinToString(" ") })) } })
        put("w", org.json.JSONArray(d.websites.map { it.value }))
        put("ev", pairs(d.events))
        put("g", d.groups.joinToString("、"))
        put("m", d.note)
        if (d.starred) put("s", true)
        d.cardUid?.let { put("c", it) }
    }

    /** 拡大用：長い辺 900px・品質 50 */
    private fun picture(name: String): String? = decode(name, 900)?.let { bmp ->
        val scale = 900f / maxOf(bmp.width, bmp.height)
        val out = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        dataUri(out, 50).also { if (out !== bmp) out.recycle(); bmp.recycle() }
    }

    /** 一覧の丸い画像：名刺の中央を正方形に切り出して 96px */
    private fun thumb(name: String): String? = decode(name, 96)?.let { bmp ->
        val s = minOf(bmp.width, bmp.height)
        val sq = Bitmap.createBitmap(bmp, (bmp.width - s) / 2, (bmp.height - s) / 2, s, s)
        val out = Bitmap.createScaledBitmap(sq, 96, 96, true)
        dataUri(out, 60).also { out.recycle(); if (sq !== bmp) sq.recycle(); bmp.recycle() }
    }

    /** 向き（EXIF）を直して読む。side より大きければ間引いて読む */
    private fun decode(name: String, side: Int): Bitmap? = runCatching {
        val f = images.file(name)
        if (!f.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        if (bounds.outWidth <= 0) return null
        // thumb は短い辺で切り出すので、短い辺で間引く量を決める
        val base = if (side < 200) minOf(bounds.outWidth, bounds.outHeight) else maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (base / (sample * 2) >= side) sample *= 2
        var bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val rotation = runCatching { ExifInterface(f.path).rotationDegrees }.getOrDefault(0)
        if (rotation != 0) {
            val m = android.graphics.Matrix().apply { postRotate(rotation.toFloat()) }
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        bmp
    }.getOrNull()

    private fun dataUri(bmp: Bitmap, quality: Int): String {
        val b = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, b)
        return "data:image/jpeg;base64," + Base64.encodeToString(b.toByteArray(), Base64.NO_WRAP)
    }
}
