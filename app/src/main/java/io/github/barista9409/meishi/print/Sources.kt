package io.github.barista9409.meishi.print

import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.Data
import io.github.barista9409.meishi.contacts.ContactsReader
import io.github.barista9409.meishi.data.Card

/** 連絡先・名刺から宛名を作る */
object Sources {
    /** 連絡先の住所1行 */
    data class Post(val contact: Long, val raw: Long, val id: Long, val home: Boolean, val zip: String, val address: String)

    fun posts(context: Context, where: String? = null): List<Post> = buildList {
        context.contentResolver.query(Data.CONTENT_URI,
            arrayOf(Data.CONTACT_ID, Data.RAW_CONTACT_ID, Data._ID, Data.DATA1, Data.DATA2, Data.DATA4, Data.DATA7, Data.DATA8, Data.DATA9),
            "${Data.MIMETYPE} = ?" + (where?.let { " AND $it" } ?: ""), arrayOf(StructuredPostal.CONTENT_ITEM_TYPE), "${Data._ID}")?.use { c ->
            fun s(i: Int) = c.getString(i)?.trim().orEmpty()
            while (c.moveToNext()) add(postOf(c.getLong(0), c.getLong(1), c.getLong(2), c.getInt(4), s(3), s(5), s(6), s(7), s(8)))
        }
    }

    private fun postOf(contact: Long, raw: Long, id: Long, type: Int, formatted: String, street: String, city: String, region: String, zip: String) = Post(
        contact, raw, id, type == StructuredPostal.TYPE_HOME, zip.ifEmpty { Regex("\\d{3}-?\\d{4}").find(formatted)?.value.orEmpty() },
        (region + city + street).trim().ifEmpty { formatted.lines().firstOrNull().orEmpty() })

    /** 連絡先ごとの、全部の名前（アカウントごとに違うことがある） */
    fun names(context: Context): Map<Long, Set<String>> {
        val out = mutableMapOf<Long, MutableSet<String>>()
        context.contentResolver.query(Data.CONTENT_URI, arrayOf(Data.CONTACT_ID, Data.DATA1, Data.DATA2, Data.DATA3), "${Data.MIMETYPE} = ?",
            arrayOf(StructuredName.CONTENT_ITEM_TYPE), null)?.use { c ->
            while (c.moveToNext()) out.getOrPut(c.getLong(0)) { mutableSetOf() } +=
                listOf(c.getString(1).orEmpty(), c.getString(3).orEmpty() + c.getString(2).orEmpty()).filter { it.isNotBlank() }
        }
        return out
    }

    fun fromContacts(context: Context, people: List<ContactsReader.Person>): List<Atena> {
        if (people.isEmpty()) return emptyList()
        val ids = people.joinToString(",") { it.id.toString() }
        val fam = mutableMapOf<Long, Pair<String, String>>()
        val org = mutableMapOf<Long, Pair<String, String>>()
        val post = mutableMapOf<Long, Pair<String, String>>()   // 郵便番号・住所（自宅を先に）
        val home = mutableSetOf<Long>()
        context.contentResolver.query(Data.CONTENT_URI,
            arrayOf(Data.CONTACT_ID, Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3, Data.DATA4, Data.DATA5, Data.DATA7, Data.DATA8, Data.DATA9),
            "${Data.CONTACT_ID} IN ($ids) AND ${Data.MIMETYPE} IN (?,?,?)",
            arrayOf(StructuredName.CONTENT_ITEM_TYPE, Organization.CONTENT_ITEM_TYPE, StructuredPostal.CONTENT_ITEM_TYPE), "${Data._ID}")?.use { c ->
            fun s(i: Int) = c.getString(i)?.trim().orEmpty()
            while (c.moveToNext()) {
                val id = c.getLong(0)
                when (c.getString(1)) {
                    // DATA2 名・DATA3 姓
                    // 名が分かれている行を先に使う（つながった連絡先で、片方だけ分かれていることがある）
                    StructuredName.CONTENT_ITEM_TYPE -> if (id !in fam || (fam[id]!!.second.isEmpty() && s(3).isNotEmpty())) fam[id] = s(4) to s(3)
                    // DATA1 会社・DATA5 部署
                    Organization.CONTENT_ITEM_TYPE -> if (id !in org) org[id] = s(2) to s(6)
                    // DATA1 まとめた住所・DATA2 種類・DATA4 番地・DATA7 市区町村・DATA8 都道府県・DATA9 郵便番号
                    StructuredPostal.CONTENT_ITEM_TYPE -> {
                        val isHome = c.getInt(3) == StructuredPostal.TYPE_HOME
                        if (id in post && (id in home || !isHome)) continue
                        post[id] = postOf(id, 0, 0, c.getInt(3), s(2), s(5), s(7), s(8), s(9)).let { it.zip to it.address }
                        if (isHome) home += id
                    }
                }
            }
        }
        // ほかの人の姓（姓と名が分かれている人から）。つながった名前を分けるのに使う
        val surnames = mutableSetOf<String>()
        context.contentResolver.query(Data.CONTENT_URI, arrayOf(Data.DATA2, Data.DATA3), "${Data.MIMETYPE} = ? AND ${Data.DATA2} <> '' AND ${Data.DATA3} <> ''",
            arrayOf(StructuredName.CONTENT_ITEM_TYPE), null)?.use { c -> while (c.moveToNext()) c.getString(1)?.trim()?.takeIf { it.isNotEmpty() && ' ' !in it }?.let { surnames += it } }
        return people.map { p ->
            var (family, given) = fam[p.id] ?: ("" to "")
            if (family.isEmpty() && given.isEmpty()) family = p.name
            // 姓に「姓 名」がまとめて入っているときは空白で分ける
            if (given.isEmpty()) {
                val byName = p.name.trim().split(Regex("[ \u3000]+"), limit = 2)
                val bySpace = family.trim().split(Regex("[ \u3000]+"), limit = 2)
                when {
                    bySpace.size == 2 -> { family = bySpace[0]; given = bySpace[1] }
                    // 表示名が「姓 名」で、姓の欄が表示名から空白を抜いたものなら、表示名で分ける
                    byName.size == 2 && family == byName[0] + byName[1] -> { family = byName[0]; given = byName[1] }
                    // 空白もないときは、ほかの人の姓で分ける（「見本」がいれば「見本太郎」→「見本」「太郎」）
                    else -> Atena.splitKnown(family, surnames)?.let { (f, g) -> family = f; given = g }
                }
            }
            val (company, dept) = org[p.id] ?: ("" to "")
            val (zip, addr) = post[p.id] ?: ("" to "")
            Atena("c:${p.lookupKey}", p.name, zip, Atena.splitAddress(addr),
                if (company == family) "" else company, dept, family, given, emptyList(), Atena.honorificFor(family, given),
                // 自宅の住所あてなら所属先は入れない（仕事の住所か、住所の種類が自宅でないときだけ入れる）
                showOrg = p.id !in home, contactId = p.id, labels = p.labels)
        }
    }

    fun fromCards(cards: List<Card>): List<Atena> = cards.map { c ->
        val parts = c.name.trim().split(Regex("[ 　]+"), limit = 2)
        val person = c.name.isNotBlank()
        val family = if (person) parts[0] else c.company
        val given = if (person) parts.getOrElse(1) { "" } else ""
        Atena("n:${c.uid}", c.name.ifBlank { c.company }, c.postalCode, Atena.splitAddress(c.address),
            if (person) c.company else "", if (person) c.department else "", family, given, emptyList(),
            if (person) "様" else "御中", labels = c.tagList)
    }
}
