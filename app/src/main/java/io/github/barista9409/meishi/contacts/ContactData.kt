package io.github.barista9409.meishi.contacts

import org.json.JSONArray
import org.json.JSONObject

/**
 * GitHub の contacts/<アカウント>/<id>.json に置く、連絡先1人分（アカウントごとの1件）。
 * Android の連絡先の項目を、人と AI が読み書きしやすい形にしたもの。写真・着信音などは入れない（端末の連絡先に残る）
 */
data class ContactData(
    val id: String,
    val name: String = "",
    val familyName: String = "",
    val givenName: String = "",
    val middleName: String = "",
    val prefix: String = "",
    val suffix: String = "",
    val familyNameKana: String = "",
    val givenNameKana: String = "",
    val nickname: String = "",
    val organizations: List<Org> = emptyList(),
    val phones: List<Typed> = emptyList(),
    val emails: List<Typed> = emptyList(),
    val addresses: List<Address> = emptyList(),
    val websites: List<Typed> = emptyList(),
    val events: List<Typed> = emptyList(),
    val relations: List<Typed> = emptyList(),
    val note: String = "",
    /** ラベル（Google のラベルなど、本人が作ったグループの名前） */
    val groups: List<String> = emptyList(),
    val starred: Boolean = false,
    /** 名刺から入れた連絡先なら、その名刺の uid（このファイルは読むだけ。直すのは名刺のほう） */
    val cardUid: String? = null,
    val updatedAt: Long = 0,
) {
    /** 種類つきの値。type は "mobile" などの名前、"custom" なら label が種類の名前 */
    data class Typed(val value: String, val type: String = "other", val label: String = "")
    data class Org(val company: String = "", val companyKana: String = "", val department: String = "", val title: String = "")
    data class Address(
        val formatted: String = "", val postalCode: String = "", val region: String = "", val city: String = "",
        val street: String = "", val country: String = "", val type: String = "other", val label: String = "",
    )

    /** 画面や記録に出す名前 */
    val displayName: String
        get() = name.ifBlank { listOf(familyName, givenName).filter { it.isNotBlank() }.joinToString(" ") }
            .ifBlank { organizations.firstOrNull()?.company.orEmpty() }
            .ifBlank { phones.firstOrNull()?.value ?: emails.firstOrNull()?.value ?: "（名前なし）" }

    fun toJson(account: String): JSONObject = JSONObject().apply {
        put("id", id)
        put("account", account)
        fun s(k: String, v: String) { if (v.isNotBlank()) put(k, v) }
        s("name", name); s("familyName", familyName); s("givenName", givenName); s("middleName", middleName)
        s("prefix", prefix); s("suffix", suffix); s("familyNameKana", familyNameKana); s("givenNameKana", givenNameKana)
        s("nickname", nickname)
        if (organizations.isNotEmpty()) put("organizations", JSONArray().apply {
            organizations.forEach { o -> put(JSONObject().apply {
                if (o.company.isNotBlank()) put("company", o.company); if (o.companyKana.isNotBlank()) put("companyKana", o.companyKana)
                if (o.department.isNotBlank()) put("department", o.department); if (o.title.isNotBlank()) put("title", o.title)
            }) }
        })
        fun typed(k: String, valueKey: String, list: List<Typed>) {
            if (list.isEmpty()) return
            put(k, JSONArray().apply {
                list.forEach { t -> put(JSONObject().put(valueKey, t.value).put("type", t.type).apply { if (t.label.isNotBlank()) put("label", t.label) }) }
            })
        }
        typed("phones", "number", phones)
        typed("emails", "address", emails)
        if (addresses.isNotEmpty()) put("addresses", JSONArray().apply {
            addresses.forEach { a -> put(JSONObject().apply {
                if (a.formatted.isNotBlank()) put("formatted", a.formatted); if (a.postalCode.isNotBlank()) put("postalCode", a.postalCode)
                if (a.region.isNotBlank()) put("region", a.region); if (a.city.isNotBlank()) put("city", a.city)
                if (a.street.isNotBlank()) put("street", a.street); if (a.country.isNotBlank()) put("country", a.country)
                put("type", a.type); if (a.label.isNotBlank()) put("label", a.label)
            }) }
        })
        typed("websites", "url", websites)
        typed("events", "date", events)
        typed("relations", "name", relations)
        s("note", note)
        if (groups.isNotEmpty()) put("groups", JSONArray(groups))
        if (starred) put("starred", true)
        cardUid?.let { put("cardUid", it) }
        put("updatedAt", updatedAt)
    }

    /** ファイルに書く文字列（字下げ2、最後に改行） */
    fun fileText(account: String): String = toJson(account).toString(2) + "\n"

    /** 中身が変わったかを見るための文字列（更新日時とアカウントは入れない） */
    fun contentKey(): String = toJson("").apply { remove("updatedAt"); remove("account") }.toString()

    companion object {
        fun fromJson(o: JSONObject, id: String = o.optString("id")): ContactData {
            fun s(k: String) = o.optString(k).takeIf { !o.isNull(k) }.orEmpty().trim()
            fun arr(k: String): List<JSONObject> = o.optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
            fun typed(k: String, valueKey: String) = arr(k).mapNotNull { t ->
                val v = t.optString(valueKey).trim()
                if (v.isEmpty()) null else Typed(v, t.optString("type").trim().ifEmpty { "other" }, t.optString("label").trim())
            }
            return ContactData(
                id = id,
                name = s("name"), familyName = s("familyName"), givenName = s("givenName"), middleName = s("middleName"),
                prefix = s("prefix"), suffix = s("suffix"), familyNameKana = s("familyNameKana"), givenNameKana = s("givenNameKana"),
                nickname = s("nickname"),
                organizations = arr("organizations").map { Org(it.optString("company").trim(), it.optString("companyKana").trim(), it.optString("department").trim(), it.optString("title").trim()) }
                    .filter { it.company.isNotEmpty() || it.department.isNotEmpty() || it.title.isNotEmpty() || it.companyKana.isNotEmpty() },
                phones = typed("phones", "number"),
                emails = typed("emails", "address"),
                addresses = arr("addresses").map {
                    Address(it.optString("formatted").trim(), it.optString("postalCode").trim(), it.optString("region").trim(), it.optString("city").trim(),
                        it.optString("street").trim(), it.optString("country").trim(), it.optString("type").trim().ifEmpty { "other" }, it.optString("label").trim())
                }.filter { it.formatted.isNotEmpty() || it.street.isNotEmpty() || it.city.isNotEmpty() || it.region.isNotEmpty() || it.postalCode.isNotEmpty() },
                websites = typed("websites", "url"),
                events = typed("events", "date"),
                relations = typed("relations", "name"),
                note = s("note"),
                groups = o.optJSONArray("groups")?.let { a -> (0 until a.length()).map { a.optString(it).trim() }.filter { it.isNotEmpty() }.distinct() }.orEmpty(),
                starred = o.optBoolean("starred"),
                cardUid = s("cardUid").ifEmpty { null },
                updatedAt = o.optLong("updatedAt", 0),
            )
        }

        /** Android の種類の番号 ↔ ファイルに書く名前 */
        val PHONE_TYPES = mapOf(1 to "home", 2 to "mobile", 3 to "work", 4 to "fax_work", 5 to "fax_home", 6 to "pager", 7 to "other", 12 to "main", 17 to "work_mobile")
        val EMAIL_TYPES = mapOf(1 to "home", 2 to "work", 3 to "other", 4 to "mobile")
        val ADDRESS_TYPES = mapOf(1 to "home", 2 to "work", 3 to "other")
        val WEBSITE_TYPES = mapOf(1 to "homepage", 2 to "blog", 3 to "profile", 4 to "home", 5 to "work", 6 to "ftp", 7 to "other")
        val EVENT_TYPES = mapOf(1 to "anniversary", 2 to "other", 3 to "birthday")
        val RELATION_TYPES = mapOf(
            1 to "assistant", 2 to "brother", 3 to "child", 4 to "domestic_partner", 5 to "father", 6 to "friend", 7 to "manager",
            8 to "mother", 9 to "parent", 10 to "partner", 11 to "referred_by", 12 to "relative", 13 to "sister", 14 to "spouse",
        )

        /** 番号 → 名前。0（自分で付けた種類）は "custom" */
        fun typeName(map: Map<Int, String>, type: Int): String = if (type == 0) "custom" else map[type] ?: "other"

        /**
         * 名前 → 番号と、自分で付けた種類の名前。知らない名前（「会社」など）は自分で付けた種類として入れる
         */
        fun typeNumber(map: Map<Int, String>, name: String, label: String): Pair<Int, String?> {
            if (name == "custom") return if (label.isNotBlank()) 0 to label else (map.entries.firstOrNull { it.value == "other" }?.key ?: 0) to null
            map.entries.firstOrNull { it.value == name }?.let { return it.key to null }
            return 0 to name
        }

        private val JA = mapOf(
            "mobile" to "携帯", "home" to "自宅", "work" to "勤務先", "work_mobile" to "勤務先の携帯", "fax_work" to "勤務先 FAX",
            "fax_home" to "自宅 FAX", "main" to "代表", "pager" to "ポケベル", "other" to "その他", "homepage" to "ホームページ",
            "blog" to "ブログ", "profile" to "プロフィール", "ftp" to "FTP", "birthday" to "誕生日", "anniversary" to "記念日",
            "assistant" to "アシスタント", "brother" to "兄弟", "child" to "子", "domestic_partner" to "パートナー", "father" to "父",
            "friend" to "友人", "manager" to "上司", "mother" to "母", "parent" to "親", "partner" to "パートナー",
            "referred_by" to "紹介者", "relative" to "親戚", "sister" to "姉妹", "spouse" to "配偶者",
        )

        /** 画面に出す種類の名前 */
        fun typeLabel(type: String, label: String): String = if (type == "custom") label.ifBlank { "その他" } else JA[type] ?: type

        /** vCard（3.0）にする。アカウントごとの .vcf にまとめて、ほかのアプリでも読めるように */
        fun vCard(d: ContactData): String {
            fun e(s: String) = s.replace("\\", "\\\\").replace("\n", "\\n").replace(",", "\\,").replace(";", "\\;")
            val b = StringBuilder("BEGIN:VCARD\r\nVERSION:3.0\r\n")
            fun line(s: String) { b.append(s).append("\r\n") }
            line("FN:" + e(d.displayName))
            line("N:" + listOf(d.familyName, d.givenName, d.middleName, d.prefix, d.suffix).joinToString(";") { e(it) })
            if (d.familyNameKana.isNotBlank()) line("X-PHONETIC-LAST-NAME:" + e(d.familyNameKana))
            if (d.givenNameKana.isNotBlank()) line("X-PHONETIC-FIRST-NAME:" + e(d.givenNameKana))
            if (d.nickname.isNotBlank()) line("NICKNAME:" + e(d.nickname))
            d.organizations.forEach { o ->
                line("ORG:" + listOf(o.company, o.department).joinToString(";") { e(it) })
                if (o.title.isNotBlank()) line("TITLE:" + e(o.title))
            }
            val tel = mapOf("mobile" to "CELL", "home" to "HOME", "work" to "WORK", "work_mobile" to "WORK,CELL", "fax_work" to "WORK,FAX", "fax_home" to "HOME,FAX", "main" to "PREF", "pager" to "PAGER")
            d.phones.forEach { line("TEL" + (tel[it.type]?.let { t -> ";TYPE=$t" } ?: "") + ":" + e(it.value)) }
            d.emails.forEach { line("EMAIL" + (when (it.type) { "home" -> ";TYPE=HOME"; "work" -> ";TYPE=WORK"; else -> "" }) + ":" + e(it.value)) }
            d.addresses.forEach { a ->
                val t = when (a.type) { "home" -> ";TYPE=HOME"; "work" -> ";TYPE=WORK"; else -> "" }
                val street = a.street.ifBlank { if (a.city.isBlank() && a.region.isBlank()) a.formatted else "" }
                line("ADR$t:;;" + listOf(street, a.city, a.region, a.postalCode, a.country).joinToString(";") { e(it) })
            }
            d.websites.forEach { line("URL:" + e(it.value)) }
            d.events.firstOrNull { it.type == "birthday" }?.let { line("BDAY:" + e(it.value)) }
            if (d.note.isNotBlank()) line("NOTE:" + e(d.note))
            if (d.groups.isNotEmpty()) line("CATEGORIES:" + d.groups.joinToString(",") { e(it) })
            line("END:VCARD")
            return b.toString()
        }

        /** ファイル名に使える形にする */
        fun safeName(s: String): String = s.replace(Regex("""[/\\:*?"<>|\u0000-\u001f]"""), "_").trim().ifEmpty { "_" }
    }
}
