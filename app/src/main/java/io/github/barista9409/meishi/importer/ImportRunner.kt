package io.github.barista9409.meishi.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import io.github.barista9409.meishi.data.Card
import io.github.barista9409.meishi.data.CardRepository
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * 他のサービス（Wantedly People など）から書き出したファイルの取り込み。
 * - CSV（文字コードは自動判定。列は見出しから推測し、画面で直せる）
 * - CSV と名刺画像をまとめた zip（CSV の画像の列にファイル名があれば結びつける）
 * - vCard（.vcf）
 */
class ImportRunner(private val context: Context, private val repo: CardRepository) {

    sealed interface Source {
        data class Table(val headers: List<String>, val rows: List<List<String>>, val zipImages: File?) : Source
        data class VCards(val entries: List<VCardEntry>) : Source
        data object Backup : Source
    }

    data class Options(val skipDuplicates: Boolean = true, val downloadImageUrls: Boolean = false)
    data class Result(val added: Int, val duplicates: Int, val images: Int, val imageFailures: Int, val emptyRows: Int)

    private val workDir get() = File(context.cacheDir, "import").apply { mkdirs() }

    fun displayName(uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()

    /** ファイルを読み、種類を判定する */
    fun load(uri: Uri): Source {
        workDir.deleteRecursively()
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("ファイルを開けませんでした")
        val isZip = bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        if (isZip) {
            val imgDir = File(workDir, "images").apply { mkdirs() }
            var table: ByteArray? = null
            var vcf: ByteArray? = null
            var backup = false
            ZipInputStream(bytes.inputStream()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory) continue
                    val n = e.name.substringAfterLast('/')
                    val lower = n.lowercase()
                    when {
                        e.name == "cards.json" -> backup = true
                        lower.endsWith(".csv") || lower.endsWith(".tsv") || lower.endsWith(".txt") -> if (table == null) table = zip.readBytes()
                        lower.endsWith(".vcf") -> if (vcf == null) vcf = zip.readBytes()
                        lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".heic") ->
                            if (!n.contains("..")) File(imgDir, n).outputStream().use { zip.copyTo(it) }
                    }
                }
            }
            if (backup) return Source.Backup
            table?.let { return toTable(Csv.parse(Csv.decode(it)), imgDir) }
            vcf?.let { return Source.VCards(VCard.parse(Csv.decode(it))) }
            error("zip の中に CSV / vCard が見つかりませんでした")
        }
        val text = Csv.decode(bytes)
        if (text.trimStart().startsWith("BEGIN:VCARD", ignoreCase = true)) return Source.VCards(VCard.parse(text))
        return toTable(Csv.parse(text), null)
    }

    private fun toTable(rows: List<List<String>>, images: File?): Source.Table {
        if (rows.isEmpty()) error("CSV が空です")
        return Source.Table(rows.first().map { it.trim() }, rows.drop(1), images)
    }

    suspend fun importTable(src: Source.Table, fields: List<Field>, opt: Options, progress: (Int, Int) -> Unit): Result {
        val existing = repo.getAll().toMutableList()
        var added = 0; var dup = 0; var imgs = 0; var imgFail = 0; var empty = 0
        src.rows.forEachIndexed { i, cells ->
            progress(i, src.rows.size)
            val row = CardImporter.build(src.headers, fields, cells)
            if (row == null) { empty++; return@forEachIndexed }
            if (opt.skipDuplicates && repo.findDuplicate(row.card, existing) != null) { dup++; return@forEachIndexed }
            var card = row.card
            fun image(ref: String?): String? {
                if (ref.isNullOrBlank()) return null
                val r = resolveImage(ref, src.zipImages, opt)
                if (r != null) imgs++ else imgFail++
                return r
            }
            card = card.copy(frontImage = image(row.frontRef), backImage = image(row.backRef))
            val id = repo.add(card)
            existing += card.copy(id = id)
            added++
        }
        progress(src.rows.size, src.rows.size)
        return Result(added, dup, imgs, imgFail, empty)
    }

    suspend fun importVCards(src: Source.VCards, opt: Options, progress: (Int, Int) -> Unit): Result {
        val existing = repo.getAll().toMutableList()
        var added = 0; var dup = 0
        src.entries.forEachIndexed { i, e ->
            progress(i, src.entries.size)
            val card = Card(
                name = e.name, nameKana = e.nameKana, company = e.company, department = e.department, title = e.title,
                postalCode = e.postalCode, address = e.address, phone = e.phone, mobile = e.mobile, fax = e.fax,
                email = e.email, url = e.url, memo = e.note, other = e.other,
            )
            if (opt.skipDuplicates && repo.findDuplicate(card, existing) != null) { dup++; return@forEachIndexed }
            existing += card.copy(id = repo.add(card))
            added++
        }
        return Result(added, dup, 0, 0, 0)
    }

    private fun resolveImage(ref: String, zipImages: File?, opt: Options): String? {
        val t = ref.trim()
        if (t.startsWith("http://", true) || t.startsWith("https://", true)) {
            if (!opt.downloadImageUrls) return null
            return runCatching {
                val conn = URL(t).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000; conn.readTimeout = 30000; conn.instanceFollowRedirects = true
                try {
                    if (conn.responseCode !in 200..299) null else conn.inputStream.use { repo.images.importFrom(it) }
                } finally { conn.disconnect() }
            }.getOrNull()
        }
        val dir = zipImages ?: return null
        val base = t.substringAfterLast('/').substringAfterLast('\\')
        val f = File(dir, base).takeIf { it.exists() }
            ?: dir.listFiles()?.firstOrNull { it.name.equals(base, true) || it.nameWithoutExtension.equals(base, true) }
            ?: return null
        return f.inputStream().use { repo.images.importFrom(it) }
    }

    fun cleanup() { workDir.deleteRecursively() }
}
