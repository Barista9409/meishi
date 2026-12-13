package io.github.barista9409.meishi.contacts

/**
 * 選んだアカウント（GitHub のフォルダ）どうしで連絡先の中身をそろえる（通信しない部分だけ。単体テストで確かめる）
 *
 * - 組（pair）は「フォルダ → id」。同じ人をアカウントごとに1件ずつ持つ。id はアカウントごとに別（同じ id を2つのフォルダに置かない）
 * - 片方だけ変わったら、変わったほうをもう片方へ写す。両方なら更新日時の新しいほう
 * - 組のない連絡先は、ほかのフォルダに同じ名前の組のない人が1人だけいれば組にして、両方の項目を足し合わせる。いなければ写しを作る
 * - 組の片方が消えたら、もう片方も消す（端末から消すのは、同期の決まりどおり本人に確かめてから）
 * - 別のフォルダへ移しただけ（同じ id がほかのフォルダにある）なら消さずに組を解く。次の回に名前で組み直す
 */
object MirrorPlan {
    data class Ref(val folder: String, val id: String)

    data class Out(
        /** 書くもの（そのフォルダのその id のファイルを、この中身にする） */
        val writes: List<Pair<Ref, ContactData>>,
        /** 組の片方が消えたので消すもの */
        val deletes: List<Ref>,
        /** これからの組 */
        val pairs: List<Map<String, String>>,
        /** 中身がそろっていないので、次の回にまわしたものがある */
        val more: Boolean,
    )

    /** 中身を比べる印（id・名刺の uid・更新日時は比べない） */
    fun key(d: ContactData): String = d.copy(id = "", cardUid = null, updatedAt = 0).contentKey()

    /** 同じ人かを見る名前（空白と大文字小文字を除く） */
    fun nameKey(d: ContactData): String = d.displayName.replace(Regex("[\\s\u3000]"), "").lowercase()

    /**
     * @param folders そろえるフォルダ
     * @param pairs 前の回までの組
     * @param present フォルダごとの、今 GitHub にある id
     * @param data 中身（要るものだけ。ないものは次の回にまわす）
     * @param changed 前の回のあと変わったファイル（初めて見るものも入れる）
     * @param newId 写しに付ける id を作る
     */
    fun plan(
        folders: List<String>,
        pairs: List<Map<String, String>>,
        present: Map<String, Set<String>>,
        data: Map<Ref, ContactData>,
        changed: Set<Ref>,
        newId: () -> String,
    ): Out {
        val writes = mutableListOf<Pair<Ref, ContactData>>()
        val deletes = mutableListOf<Ref>()
        val out = mutableListOf<Map<String, String>>()
        val paired = mutableSetOf<Ref>()
        var more = false
        fun has(r: Ref) = r.id in present[r.folder].orEmpty()

        /** src に合わせる。足りないフォルダには写しを作る。返すのは組 */
        fun align(members: Map<String, String>, src: ContactData): Map<String, String> {
            val m = members.toMutableMap()
            for ((f, id) in members) {
                val cur = data[Ref(f, id)]!!
                if (key(cur) != key(src)) writes += Ref(f, id) to src.copy(id = id, cardUid = cur.cardUid)
            }
            for (f in folders) if (f !in m) {
                val id = newId()
                writes += Ref(f, id) to src.copy(id = id, cardUid = null)
                m[f] = id
            }
            return m
        }

        for (p in pairs) {
            val m = p.filterKeys { it in folders }
            if (m.isEmpty()) continue
            val refs = m.map { (f, id) -> Ref(f, id) }
            val gone = refs.filter { !has(it) }
            if (gone.isNotEmpty()) {
                // 移しただけなら組を解くだけ。消したのなら残りも消す
                val moved = gone.all { g -> folders.any { it != g.folder && g.id in present[it].orEmpty() } }
                if (!moved) deletes += refs.filter { has(it) }
                continue
            }
            paired += refs
            if (m.size == folders.size && refs.none { it in changed }) { out += m; continue }
            if (refs.any { it !in data }) { more = true; out += m; continue }
            val ch = refs.filter { it in changed }.ifEmpty { refs }
            val src = ch.map { data[it]!! }.maxBy { it.updatedAt }
            out += align(m, src)
        }

        // 組のない連絡先（中身が1つでも欠けていたら、名前で組めずに写しを重ねて作ってしまうので、次の回にまわす）
        val loose = folders.associateWith { f -> present[f].orEmpty().map { Ref(f, it) }.filter { it !in paired }.sortedBy { it.id } }
        if (loose.values.flatten().any { it !in data }) return Out(writes, deletes, out, true)
        val names = loose.mapValues { (_, list) -> list.mapNotNull { r -> data[r]?.let { nameKey(it) to r } }.groupBy({ it.first }, { it.second }) }
        val done = mutableSetOf<Ref>()
        for (f in folders) for (r in loose[f]!!) {
            if (r in done) continue
            val d = data[r]!!
            val n = nameKey(d)
            val members = mutableMapOf(f to r.id)
            if (names[f]!![n]?.size == 1) for (g in folders) {
                if (g == f) continue
                val c = names[g]!![n]?.filter { it !in done }
                if (c?.size == 1) members[g] = c[0].id
            }
            members.forEach { (g, id) -> done += Ref(g, id) }
            val merged = members.map { (g, id) -> data[Ref(g, id)]!! }.reduce { a, b -> merge(a, b) }
            out += align(members, merged)
        }
        return Out(writes, deletes, out, more)
    }

    /** 2件の項目を足し合わせる（名前などの1つしかない項目は新しいほう。空なら古いほう） */
    fun merge(a: ContactData, b: ContactData): ContactData {
        val n = if (b.updatedAt > a.updatedAt) b else a
        val o = if (n === a) b else a
        fun s(x: String, y: String) = x.ifBlank { y }
        fun digits(v: String) = v.filter { it.isDigit() || it == '+' }
        fun <T> u(x: List<T>, y: List<T>, k: (T) -> String) = (x + y).distinctBy(k)
        fun sp(v: String) = v.replace(Regex("[\\s\u3000]"), "").lowercase()
        val note = when {
            o.note.isBlank() || n.note.contains(o.note) -> n.note
            n.note.isBlank() || o.note.contains(n.note) -> o.note
            else -> n.note + "\n\n" + o.note
        }
        return n.copy(
            name = s(n.name, o.name), familyName = s(n.familyName, o.familyName), givenName = s(n.givenName, o.givenName),
            middleName = s(n.middleName, o.middleName), prefix = s(n.prefix, o.prefix), suffix = s(n.suffix, o.suffix),
            familyNameKana = s(n.familyNameKana, o.familyNameKana), givenNameKana = s(n.givenNameKana, o.givenNameKana),
            nickname = s(n.nickname, o.nickname),
            organizations = u(n.organizations, o.organizations) { sp(it.company + "|" + it.department + "|" + it.title) },
            phones = u(n.phones, o.phones) { digits(it.value) },
            emails = u(n.emails, o.emails) { it.value.trim().lowercase() },
            addresses = u(n.addresses, o.addresses) { sp(it.formatted.ifBlank { it.region + it.city + it.street }) },
            websites = u(n.websites, o.websites) { it.value.trim().trimEnd('/').lowercase() },
            events = u(n.events, o.events) { it.type + "|" + it.value },
            relations = u(n.relations, o.relations) { sp(it.value) },
            note = note,
            groups = (n.groups + o.groups).distinct(),
            starred = n.starred || o.starred,
            updatedAt = maxOf(a.updatedAt, b.updatedAt),
        )
    }
}
