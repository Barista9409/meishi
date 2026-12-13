package io.github.barista9409.meishi.contacts

/**
 * 連絡先1件ごとに、端末と GitHub のどちらに合わせるかを決める（通信しない部分だけ。単体テストで確かめる）
 *
 * - 前回の同期のあと片方だけ変わっていれば、変わったほうに合わせる。両方なら BOTH（更新日時の新しいほう）
 * - GitHub でフォルダを変えた（別のアカウントへ移した）のも「GitHub で変わった」に入る
 * - 端末で消したら GitHub も消す。GitHub で消したら端末も消す（端末で直していたら残す）
 * - 名刺から入れた連絡先は、名刺が正本なので端末に合わせる（GitHub で直しても戻す）
 * - この端末で初めて同期するときは端末に合わせる。端末にない GitHub のファイルは前の残りなので消す
 */
object ContactsPlan {
    enum class Action { NONE, PUSH, PULL, BOTH, CREATE_LOCAL, DELETE_LOCAL, DELETE_REMOTE, FORGET }

    /** 端末の今。sha はファイルにしたときの sha、key は中身（更新日時を除く） */
    data class Dev(val sha: String, val key: String, val folder: String, val readOnly: Boolean = false)
    data class Rem(val sha: String, val folder: String)
    /** 前回の同期のとき */
    data class Known(val raw: Long, val key: String, val sha: String, val folder: String)

    fun decide(dev: Dev?, rem: Rem?, known: Known?, firstRun: Boolean): Action {
        if (known == null) return when {
            dev != null && rem != null -> if (dev.sha == rem.sha && dev.folder == rem.folder) Action.NONE else Action.PUSH
            dev != null -> Action.PUSH
            rem != null -> if (firstRun) Action.DELETE_REMOTE else Action.CREATE_LOCAL
            else -> Action.FORGET
        }
        val devChanged = dev == null || dev.key != known.key
        val remChanged = rem == null || rem.sha != known.sha || rem.folder != known.folder
        return when {
            dev == null && rem == null -> Action.FORGET
            dev == null -> Action.DELETE_REMOTE
            rem == null -> if (devChanged || dev.readOnly) Action.PUSH else Action.DELETE_LOCAL
            !devChanged && !remChanged -> Action.NONE
            devChanged && !remChanged -> Action.PUSH
            dev.readOnly -> Action.PUSH
            !devChanged -> Action.PULL
            else -> Action.BOTH
        }
    }

    /**
     * 中身の要点（名前・よみ・所属先・電話の数字・メール・住所の字・ラベル・メモ）。
     * 種類の名前や改行など、書き方をそろえただけの違いは同じとみなす
     */
    fun gist(d: ContactData): String {
        fun t(v: String) = java.text.Normalizer.normalize(v, java.text.Normalizer.Form.NFKC).lowercase().filter { it.isLetterOrDigit() }
        return listOf(
            t(d.familyName), t(d.givenName), t(d.name), t(d.familyNameKana), t(d.givenNameKana),
            d.organizations.map { t(it.company + it.department + it.title) }.sorted().joinToString(","),
            d.phones.map { it.value.filter(Char::isDigit) }.sorted().joinToString(","),
            d.emails.map { it.value.trim().lowercase() }.sorted().joinToString(","),
            d.addresses.map { t(it.formatted.ifBlank { it.region + it.city + it.street }) }.sorted().joinToString(","),
            d.groups.sorted().joinToString(","), t(d.note),
        ).joinToString("\n")
    }

    /** 一度に消す数がこれ以上なら、本人に通知で確かめてから消す */
    const val CONFIRM_DELETES = 1
}
