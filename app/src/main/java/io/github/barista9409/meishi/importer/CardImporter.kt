package io.github.barista9409.meishi.importer

import io.github.barista9409.meishi.data.Card
import java.text.SimpleDateFormat
import java.util.Locale

/** CSV の1行と列の対応から名刺を作る（画像はあとで別に処理する） */
object CardImporter {
    data class Row(val card: Card, val frontRef: String?, val backRef: String?)

    fun build(headers: List<String>, fields: List<Field>, cells: List<String>): Row? {
        var name = ""; var last = ""; var first = ""
        var kana = ""; var lastKana = ""; var firstKana = ""
        var c = Card()
        val addressParts = mutableListOf<String>()
        val other = mutableListOf<String>()
        val memo = mutableListOf<String>()
        val tags = mutableListOf<String>()
        var front: String? = null; var back: String? = null
        var metAt: Long? = null; var createdAt: Long? = null

        fields.forEachIndexed { i, f ->
            val v = cells.getOrElse(i) { "" }.trim()
            if (v.isEmpty()) return@forEachIndexed
            when (f) {
                Field.NAME -> name = v
                Field.LAST_NAME -> last = v
                Field.FIRST_NAME -> first = v
                Field.NAME_KANA -> kana = v
                Field.LAST_NAME_KANA -> lastKana = v
                Field.FIRST_NAME_KANA -> firstKana = v
                Field.COMPANY -> c = c.copy(company = v)
                Field.COMPANY_KANA -> c = c.copy(companyKana = v)
                Field.DEPARTMENT -> c = c.copy(department = v)
                Field.TITLE -> c = c.copy(title = v)
                Field.POSTAL -> c = c.copy(postalCode = v.removePrefix("〒").trim())
                Field.ADDRESS -> addressParts += v
                Field.ADDRESS_PART -> addressParts += v
                Field.PHONE -> c = c.copy(phone = v)
                Field.MOBILE -> c = c.copy(mobile = v)
                Field.FAX -> c = c.copy(fax = v)
                Field.EMAIL -> c = c.copy(email = v)
                Field.URL -> c = c.copy(url = v)
                Field.MEMO -> memo += v
                Field.TAGS -> tags += Card.splitTags(v.replace(';', ','))
                Field.MET_AT -> metAt = parseDate(v)
                Field.CREATED_AT -> createdAt = parseDate(v)
                Field.FRONT_IMAGE -> front = v
                Field.BACK_IMAGE -> back = v
                Field.OTHER -> other += "${headers.getOrElse(i) { "" }}: $v"
                Field.SKIP -> {}
            }
        }
        if (name.isEmpty()) name = listOf(last, first).filter { it.isNotEmpty() }.joinToString(" ")
        if (kana.isEmpty()) kana = listOf(lastKana, firstKana).filter { it.isNotEmpty() }.joinToString(" ")
        // 住所：都道府県・市区町村などを分けて持っている場合はつなげる
        val address = addressParts.joinToString("")
        val card = c.copy(
            name = name, nameKana = kana, address = address,
            memo = memo.joinToString("\n"), tags = Card.joinTags(tags), other = other.joinToString("\n"),
            metAt = metAt ?: createdAt ?: System.currentTimeMillis(),
            createdAt = createdAt ?: System.currentTimeMillis(),
        )
        if (card.name.isEmpty() && card.company.isEmpty() && card.email.isEmpty() && card.phone.isEmpty() && card.mobile.isEmpty()) return null
        return Row(card, front, back)
    }

    private val patterns = listOf(
        "yyyy/MM/dd HH:mm:ss", "yyyy/MM/dd HH:mm", "yyyy/MM/dd", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd", "yyyy年M月d日 H:mm", "yyyy年M月d日", "yyyy.MM.dd", "yyyyMMdd",
    )

    fun parseDate(s: String): Long? {
        val t = java.text.Normalizer.normalize(s.trim(), java.text.Normalizer.Form.NFKC)
        for (p in patterns) {
            val f = SimpleDateFormat(p, Locale.JAPAN).apply { isLenient = false }
            val pos = java.text.ParsePosition(0)
            val d = f.parse(t, pos)
            if (d != null && pos.index == t.length) return d.time
        }
        return null
    }
}
