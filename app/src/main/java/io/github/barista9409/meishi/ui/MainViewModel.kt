package io.github.barista9409.meishi.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.barista9409.meishi.Settings
import io.github.barista9409.meishi.data.Card
import io.github.barista9409.meishi.data.CardRepository
import io.github.barista9409.meishi.data.Normalizer
import io.github.barista9409.meishi.ocr.CardParser
import io.github.barista9409.meishi.ocr.OcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SortOrder(val key: String, val label: String) {
    ADDED("added", "追加した順"),
    NAME("name", "名前順"),
    COMPANY("company", "所属先順");

    companion object {
        /** 前の版の並び順（交換日・更新順など）は「追加した順」にする */
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: ADDED
    }
}

data class Filter(
    val query: String = "",
    val tag: String? = null,
    val company: String? = null,
    val reviewOnly: Boolean = false,
    val favoritesOnly: Boolean = false,
    val contactsOnly: Boolean = false,
) {
    val active get() = query.isNotBlank() || tag != null || company != null || reviewOnly || favoritesOnly || contactsOnly
}

data class CompanyGroup(val name: String, val sortKey: String, val cards: List<Card>)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val repo = CardRepository(app)
    val settings = Settings(app)
    private val ocr = OcrEngine(app)

    val all: StateFlow<List<Card>> = repo.observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val filter = MutableStateFlow(Filter())
    val sort = MutableStateFlow(SortOrder.of(settings.sortOrder))

    /** 撮影した名刺の読み取り中の枚数 */
    val processing = MutableStateFlow(0)
    val message = MutableStateFlow<String?>(null)

    val visible: StateFlow<List<Card>> = combine(all, filter, sort) { cards, f, s -> apply(cards, f, s) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val tags: StateFlow<List<Pair<String, Int>>> = all.map { cards ->
        cards.flatMap { it.tagList }.groupingBy { it }.eachCount().toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val companies: StateFlow<List<CompanyGroup>> = combine(all, filter) { cards, f ->
        apply(cards, f.copy(company = null), SortOrder.ADDED)
            .groupBy { Normalizer.forSearch(it.company).ifEmpty { "" } }
            .map { (_, list) ->
                val name = list.first().company.ifBlank { "（所属先なし）" }
                CompanyGroup(name, Card.companySortKey(list.first().company, list.firstOrNull { it.companyKana.isNotBlank() }?.companyKana ?: ""), list)
            }
            .sortedWith(compareBy<CompanyGroup> { it.name == "（所属先なし）" }.thenBy { Normalizer.forSearch(stripCorp(it.sortKey)) })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val reviewCount: StateFlow<Int> = all.map { l -> l.count { it.needsReview } }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val contactsCount: StateFlow<Int> = all.map { l -> l.count { it.inContacts } }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    fun setSort(s: SortOrder) { sort.value = s; settings.sortOrder = s.key }

    private fun apply(cards: List<Card>, f: Filter, s: SortOrder): List<Card> {
        val terms = Normalizer.queryTerms(f.query)
        val companyKey = f.company?.let { Normalizer.forSearch(it) }
        val list = cards.filter { c ->
            (terms.isEmpty() || terms.all { c.searchText.contains(it) }) &&
                (f.tag == null || f.tag in c.tagList) &&
                (companyKey == null || Normalizer.forSearch(c.company) == companyKey) &&
                (!f.reviewOnly || c.needsReview) &&
                (!f.favoritesOnly || c.favorite) &&
                (!f.contactsOnly || c.inContacts)
        }
        return when (s) {
            // 「追加した順」は Wantedly と同じく名刺交換日（取り込んだ名刺は Wantedly に追加した日）の新しい順
            SortOrder.ADDED -> list.sortedWith(compareByDescending<Card> { it.metAt }.thenByDescending { it.createdAt }.thenByDescending { it.id })
            SortOrder.NAME -> list.sortedWith(compareBy<Card> { Normalizer.forSearch(it.sortName).isEmpty() }.thenBy { Normalizer.forSearch(it.sortName) })
            // 所属先のない名刺は最後
            SortOrder.COMPANY -> list.sortedWith(compareBy<Card> { it.company.isBlank() }
                .thenBy { Normalizer.forSearch(stripCorp(it.sortCompany)) }.thenBy { Normalizer.forSearch(it.sortName) })
        }
    }

    /** 撮影・選んだ画像を名刺として登録する（1枚＝1人）。登録した ID を返す */
    fun addFromImages(uris: List<Uri>, onDone: (List<Long>) -> Unit) {
        if (uris.isEmpty()) return
        processing.value += uris.size
        viewModelScope.launch {
            val ids = mutableListOf<Long>()
            for (uri in uris) {
                try {
                    val id = withContext(Dispatchers.IO) {
                        val name = repo.images.importFrom(uri) ?: return@withContext null
                        val result = runCatching { ocr.recognize(repo.images.file(name)) }.getOrNull()
                        val p = CardParser.parse(result?.lines.orEmpty())
                        repo.add(Card(
                            name = p.name, nameKana = p.nameKana, company = p.company, department = p.department,
                            title = p.title, postalCode = p.postalCode, address = p.address, phone = p.phone,
                            mobile = p.mobile, fax = p.fax, email = p.email, url = p.url, other = p.other,
                            frontImage = name, ocrText = result?.fullText.orEmpty(), needsReview = true,
                        ))
                    }
                    if (id != null) ids += id else message.value = "画像を読み込めませんでした"
                } finally {
                    processing.value -= 1
                }
            }
            onDone(ids)
        }
    }

    /** 裏面の画像を足す（裏面の文字も検索できるようにする） */
    fun setBackImage(card: Card, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val name = repo.images.importFrom(uri) ?: return@launch
            val text = runCatching { ocr.recognize(repo.images.file(name)).fullText }.getOrDefault("")
            repo.images.delete(card.backImage)
            repo.save(card.copy(backImage = name, ocrText = listOf(card.ocrText.substringBefore(BACK_MARK), text).filter { it.isNotBlank() }.joinToString(BACK_MARK)))
        }
    }

    fun replaceFrontImage(card: Card, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val name = repo.images.importFrom(uri) ?: return@launch
            repo.images.delete(card.frontImage)
            repo.save(card.copy(frontImage = name))
        }
    }

    fun rotate(card: Card, back: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val old = (if (back) card.backImage else card.frontImage) ?: return@launch
            val new = repo.images.rotateFile(old, 90) ?: return@launch
            repo.save(if (back) card.copy(backImage = new) else card.copy(frontImage = new))
        }
    }

    fun removeBackImage(card: Card) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.images.delete(card.backImage)
            repo.save(card.copy(backImage = null, ocrText = card.ocrText.substringBefore(BACK_MARK)))
        }
    }

    /** 表面の文字をもう一度読み取る（読み取った文字の一覧を返す） */
    suspend fun ocrLines(card: Card): List<String> = withContext(Dispatchers.IO) {
        val f = card.frontImage?.let { repo.images.file(it) }
        val front = if (f != null && f.exists()) runCatching { ocr.recognize(f).lines.map { CardParser.normalize(it.text) } }.getOrDefault(emptyList()) else emptyList()
        val b = card.backImage?.let { repo.images.file(it) }
        val back = if (b != null && b.exists()) runCatching { ocr.recognize(b).lines.map { CardParser.normalize(it.text) } }.getOrDefault(emptyList()) else emptyList()
        (front + back).filter { it.isNotBlank() }
    }

    /** 表面の画像をもう一度読み取り、項目を入れ直したものを返す（メモ・タグ・交換日はそのまま） */
    suspend fun reparse(card: Card): Card = withContext(Dispatchers.IO) {
        val f = card.frontImage?.let { repo.images.file(it) }
        if (f == null || !f.exists()) return@withContext card
        val result = runCatching { ocr.recognize(f) }.getOrNull() ?: return@withContext card
        val p = CardParser.parse(result.lines)
        card.copy(
            name = p.name, nameKana = p.nameKana.ifBlank { card.nameKana }, company = p.company, department = p.department,
            title = p.title, postalCode = p.postalCode, address = p.address, phone = p.phone, mobile = p.mobile,
            fax = p.fax, email = p.email, url = p.url, other = p.other,
            ocrText = listOf(result.fullText, card.ocrText.substringAfter(BACK_MARK, "")).filter { it.isNotBlank() }.joinToString(BACK_MARK),
        )
    }

    data class ShotResult(val attached: Int, val alreadyHad: Int, val noCard: Int, val unmatched: Int)

    /**
     * ほかの名刺アプリで名刺を大きく表示した画面の写真から、名刺の画像だけを切り出して、登録ずみの名刺につける。
     * どの人かは画面の文字（名前・メール・電話）で決める。replace が false なら、画像がすでにある名刺はそのまま
     */
    suspend fun attachScreenshots(uris: List<Uri>, replace: Boolean, onProgress: (Int, Int) -> Unit): ShotResult = withContext(Dispatchers.IO) {
        var attached = 0; var had = 0; var noCard = 0; var unmatched = 0
        val cards = repo.getAll().toMutableList()
        uris.forEachIndexed { i, uri ->
            onProgress(i, uris.size)
            val bmp = runCatching {
                getApplication<Application>().contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }
            }.getOrNull()
            if (bmp == null) { noCard++; return@forEachIndexed }
            val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
            val box = io.github.barista9409.meishi.importer.Screenshot.findCard(px, bmp.width, bmp.height)
            if (box == null) { noCard++; return@forEachIndexed }
            val text = runCatching { ocr.recognize(bmp).fullText }.getOrDefault("")
            val card = io.github.barista9409.meishi.importer.Screenshot.match(text, cards)
            if (card == null) { unmatched++; return@forEachIndexed }
            if (card.frontImage != null && !replace) { had++; return@forEachIndexed }
            val crop = android.graphics.Bitmap.createBitmap(bmp, box.left, box.top, box.width, box.height)
            val name = repo.images.save(crop)
            val cardText = runCatching { ocr.recognize(crop).fullText }.getOrDefault("")
            repo.images.delete(card.frontImage)
            val updated = card.copy(frontImage = name, ocrText = card.ocrText.ifBlank { cardText })
            repo.save(updated)
            cards[cards.indexOfFirst { it.id == card.id }] = updated
            attached++
        }
        onProgress(uris.size, uris.size)
        ShotResult(attached, had, noCard, unmatched)
    }

    enum class WantedlyOutcome { ADDED, MERGED, SEPARATE, FAILED }

    /**
     * Wantedly People の1人分（詳細の JSON）を名刺にする。名刺の画像もダウンロードする。
     * 同じ人がすでにいれば（前に取り込んだ・CSV・撮影）、空いている項目と画像だけを足す
     */
    suspend fun importWantedly(json: String, token: String, template: String): Pair<WantedlyOutcome, Boolean> = withContext(Dispatchers.IO) {
        val p = io.github.barista9409.meishi.importer.Wantedly.parse(json) ?: return@withContext WantedlyOutcome.FAILED to false
        val sameCard = repo.getByUid(p.card.uid)
        val dup = if (sameCard == null) repo.findDuplicate(p.card) else null
        // 同じ人でも Wantedly の別の名刺（転職・異動の前後など）は、前の名刺を残したまま別に登録する
        val separate = dup != null && dup.uid.startsWith("wantedly-")
        val existing = sameCard ?: dup?.takeUnless { separate }
        val needImage = existing?.frontImage == null && p.imageUrl != null
        val image = if (needImage) downloadImage(p.imageUrl!!, token, template) else null
        if (existing == null) {
            repo.add(p.card.copy(frontImage = image))
            (if (separate) WantedlyOutcome.SEPARATE else WantedlyOutcome.ADDED) to (image != null)
        } else {
            val e = existing; val w = p.card
            fun pick(a: String, b: String) = a.ifBlank { b }
            repo.save(e.copy(
                uid = if (e.uid.startsWith("wantedly-")) e.uid else w.uid,
                name = pick(e.name, w.name), nameKana = pick(e.nameKana, w.nameKana), company = pick(e.company, w.company),
                companyKana = pick(e.companyKana, w.companyKana), department = pick(e.department, w.department), title = pick(e.title, w.title),
                postalCode = pick(e.postalCode, w.postalCode), address = pick(e.address, w.address), phone = pick(e.phone, w.phone),
                mobile = pick(e.mobile, w.mobile), fax = pick(e.fax, w.fax), email = pick(e.email, w.email),
                memo = if (w.memo.isNotBlank() && !e.memo.contains(w.memo)) listOf(e.memo, w.memo).filter { it.isNotBlank() }.joinToString("\n") else e.memo,
                other = if (w.other.isNotBlank() && !e.other.contains(w.other)) listOf(e.other, w.other).filter { it.isNotBlank() }.joinToString("\n") else e.other,
                frontImage = e.frontImage ?: image,
            ))
            WantedlyOutcome.MERGED to (image != null)
        }
    }

    private fun downloadImage(url: String, token: String, template: String): String? {
        for (u in io.github.barista9409.meishi.importer.Wantedly.imageUrls(url, token, template)) {
            val name = runCatching {
                val c = java.net.URL(u).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 20_000; c.readTimeout = 30_000
                if (token.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $token")
                try {
                    if (c.responseCode != 200 || c.contentType?.startsWith("image") != true) null
                    else c.inputStream.use { repo.images.importFrom(it) }
                } finally { c.disconnect() }
            }.getOrNull()
            if (name != null) return name
        }
        return null
    }

    fun save(card: Card, onDone: () -> Unit = {}) {
        viewModelScope.launch { repo.save(card); onDone() }
    }

    fun toggleFavorite(card: Card) = save(card.copy(favorite = !card.favorite))

    /** 選んだ名刺のタグをまとめて変える（タグ → 付ける名刺・外す名刺） */
    fun setTags(changes: Map<String, Pair<Set<Long>, Set<Long>>>) = viewModelScope.launch {
        val ids = changes.values.flatMap { it.first + it.second }.toSet()
        all.value.filter { it.id in ids }.forEach { card ->
            var list = card.tagList
            changes.forEach { (t, ch) -> if (card.id in ch.first && t !in list) list = list + t; if (card.id in ch.second) list = list - t }
            if (list != card.tagList) repo.save(card.copy(tags = Card.joinTags(list)))
        }
    }

    /** タグの名前を変える（new が null なら、全部の名刺から外す） */
    fun renameTag(old: String, new: String?) = viewModelScope.launch {
        all.value.filter { old in it.tagList }.forEach { card ->
            val list = card.tagList.map { if (it == old) new else it }.filterNotNull()
            repo.save(card.copy(tags = Card.joinTags(list)))
        }
        if (filter.value.tag == old) filter.value = filter.value.copy(tag = new)
    }

    fun setFavorite(ids: Set<Long>, on: Boolean) = viewModelScope.launch {
        all.value.filter { it.id in ids && it.favorite != on }.forEach { repo.save(it.copy(favorite = on)) }
    }

    /**
     * 選んだ名刺を消す。消す前の中身を「最近の変更」に残し、画像は消さずに残すので、30日は戻せる
     */
    fun deleteMany(ids: Set<Long>, onDone: (Int) -> Unit) = viewModelScope.launch {
        val cards = all.value.filter { it.id in ids }
        io.github.barista9409.meishi.data.ChangeLog(getApplication()).add(cards.map {
            io.github.barista9409.meishi.data.ChangeLog.entry(io.github.barista9409.meishi.data.ChangeLog.Kind.CARD, it.uid, it.displayName,
                io.github.barista9409.meishi.data.ChangeLog.DELETED_HERE, io.github.barista9409.meishi.backup.Backup.toJson(it).toString())
        })
        cards.forEach { repo.deleteKeepImages(it) }
        onDone(cards.size)
    }

    fun delete(card: Card, onDone: () -> Unit = {}) {
        viewModelScope.launch { repo.delete(card); onDone() }
    }

    suspend fun duplicateOf(card: Card): Card? = repo.findDuplicate(card, all.value)

    companion object {
        const val BACK_MARK = "\n--- 裏面 ---\n"
        /** 会社名の並び替えでは「株式会社」などを除く */
        fun stripCorp(s: String): String =
            s.replace(Regex("""株式会社|有限会社|合同会社|一般社団法人|公益社団法人|一般財団法人|公益財団法人|\(株\)|（株）|㈱|\(有\)|㈲"""), "").trim()
    }
}
