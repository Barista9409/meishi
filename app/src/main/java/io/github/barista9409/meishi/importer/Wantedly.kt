package io.github.barista9409.meishi.importer

import io.github.barista9409.meishi.data.Card
import io.github.barista9409.meishi.ocr.CardParser
import org.json.JSONArray
import org.json.JSONObject

/**
 * Wantedly People（Web 版）が返す1人分の詳細（JSON）を、このアプリの名刺にする。
 * 項目の対応は Web 版の通信を調べて決めた（m-api.wantedly.com/api/users/{id}）
 */
object Wantedly {
    data class Person(val card: Card, val imageUrl: String?)

    fun parse(json: String, now: Long = System.currentTimeMillis()): Person? {
        val j = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val id = j.optLong("id", 0L).takeIf { it > 0 } ?: return null
        val aux = j.optJSONObject("editable_aux_profile") ?: JSONObject()
        val other = mutableListOf<String>()

        // 名前：日本語の姓・名があれば「姓 名」。英語の名前は「その他」へ
        var name = str(j, "name")
        j.optJSONArray("user_names")?.objects()?.forEach { n ->
            val full = listOf(str(n, "last_name"), str(n, "first_name")).filter { it.isNotEmpty() }.joinToString(" ")
            when (str(n, "language")) {
                "ja" -> if (full.isNotEmpty()) name = full
                else -> {
                    val en = listOf(str(n, "first_name"), str(n, "last_name")).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { str(n, "name") }
                    if (en.isNotEmpty() && en != name) other += "英語の名前: $en"
                }
            }
        }

        val company = str(aux, "company").ifEmpty { str(j, "company") }
        val (dept, title) = CardParser.splitPosition(str(aux, "position").ifEmpty { str(j, "position") })

        // 電話：名刺の分と Wantedly のプロフィールの分をまとめる（同じ番号は1つに）
        var phone = ""; var mobile = ""; var fax = ""
        val seenPhones = mutableSetOf<String>()
        val phones = (aux.optJSONArray("detailed_phone_numbers")?.objects().orEmpty() +
            j.optJSONObject("unified_contact")?.optJSONArray("phone_numbers")?.objects().orEmpty())
            .map { str(it, "phone_number") to str(it, "label").lowercase() } +
            aux.optJSONArray("phone_numbers")?.strings().orEmpty().map { it to "" }
        for ((num, label) in phones) {
            val d = num.filter { it.isDigit() }
            if (d.isEmpty() || !seenPhones.add(d)) continue
            val kind = when {
                label.contains("fax") -> "fax"
                label.contains("mobile") || label.contains("cell") || label.contains("携帯") || label.contains("iphone") -> "mobile"
                label.isEmpty() && Regex("""^0[789]0""").containsMatchIn(d) -> "mobile"
                else -> "phone"
            }
            when {
                kind == "fax" && fax.isEmpty() -> fax = num
                kind == "mobile" && mobile.isEmpty() -> mobile = num
                kind == "phone" && phone.isEmpty() -> phone = num
                else -> other += "電話: $num"
            }
        }

        val emails = (aux.optJSONArray("detailed_emails")?.objects().orEmpty().map { str(it, "email") } +
            aux.optJSONArray("emails")?.strings().orEmpty() +
            j.optJSONObject("unified_contact")?.optJSONArray("emails")?.objects().orEmpty().map { str(it, "email") })
            .filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        emails.drop(1).forEach { other += "メール: $it" }

        val addresses = aux.optJSONArray("addresses")?.objects().orEmpty()
            .map { postal(str(it, "zipcode")) to listOf(str(it, "line_1"), str(it, "line_2")).filter { s -> s.isNotEmpty() }.joinToString(" ") }
            .filter { it.first.isNotEmpty() || it.second.isNotEmpty() }
            .distinct()
        addresses.drop(1).forEach { (z, a) -> other += "住所: " + listOf(z.takeIf { it.isNotEmpty() }?.let { "〒$it" }, a).filterNotNull().joinToString(" ") }

        str(j, "short_description").takeIf { it.isNotEmpty() }?.let { other += "Wantedly の紹介: $it" }

        val added = aux.optLong("card_added_at", 0L).takeIf { it > 0 }?.let { if (it < 100_000_000_000L) it * 1000 else it }
        val card = Card(
            uid = "wantedly-$id",
            name = name,
            nameKana = str(j, "user_name_sound"),
            company = company,
            companyKana = str(j, "company_name_sound"),
            department = dept,
            title = title,
            postalCode = addresses.firstOrNull()?.first.orEmpty(),
            address = addresses.firstOrNull()?.second.orEmpty(),
            phone = phone, mobile = mobile, fax = fax,
            email = emails.firstOrNull().orEmpty(),
            other = other.joinToString("\n"),
            memo = str(aux, "memo"),
            metAt = added ?: now,
            createdAt = added ?: now,
        )
        val image = str(aux, "card_image_url").takeIf { it.startsWith("http") }
        return Person(card, image)
    }

    /** 画像の URL を、表示に使われていた形（template）に合わせる。template がなければ元の URL に鍵をつける */
    fun imageUrls(url: String, token: String, template: String): List<String> {
        val out = mutableListOf<String>()
        val sep = if (url.contains('?')) "&" else "?"
        if (token.isNotEmpty()) out += "$url${sep}access_token=$token"
        val id = Regex("""/aux_profiles/(\d+)/""").find(url)?.groupValues?.get(1)
        if (id != null && template.isNotEmpty()) out += template.replace(Regex("""/aux_profiles/\d+/"""), "/aux_profiles/$id/")
        out += url
        return out.distinct()
    }

    private fun postal(z: String): String {
        val d = z.filter { it.isDigit() }
        return if (d.length == 7) "${d.take(3)}-${d.drop(3)}" else z.trim()
    }

    private fun str(o: JSONObject, k: String): String = if (o.isNull(k)) "" else o.optString(k, "").trim()
    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
    private fun JSONArray.strings(): List<String> = (0 until length()).mapNotNull { i -> if (isNull(i)) null else optString(i).trim().takeIf { it.isNotEmpty() } }
}
