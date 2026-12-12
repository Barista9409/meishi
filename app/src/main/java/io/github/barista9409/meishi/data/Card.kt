package io.github.barista9409.meishi.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** 名刺1枚。画像は filesDir/cards/ のファイル名だけを持つ */
@Entity(tableName = "cards", indices = [Index("uid", unique = true), Index("metAt"), Index("company")])
data class Card(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 端末をまたいでも同じ名刺だと分かる ID（バックアップの復元で使う） */
    val uid: String = java.util.UUID.randomUUID().toString(),
    val name: String = "",
    val nameKana: String = "",
    val company: String = "",
    val companyKana: String = "",
    val department: String = "",
    val title: String = "",
    val postalCode: String = "",
    val address: String = "",
    val phone: String = "",
    val mobile: String = "",
    val fax: String = "",
    val email: String = "",
    val url: String = "",
    /** 項目に当てはまらなかった情報（2つ目の電話番号、取り込み元の未対応の列など） */
    val other: String = "",
    val memo: String = "",
    /** タグ。改行区切り */
    val tags: String = "",
    /** 名刺交換日（エポックミリ秒） */
    val metAt: Long = System.currentTimeMillis(),
    val frontImage: String? = null,
    val backImage: String? = null,
    /** 文字認識で読み取った全文（検索用） */
    val ocrText: String = "",
    /** 読み取ったまま、まだ本人が確認していない */
    val needsReview: Boolean = false,
    val favorite: Boolean = false,
    /** Google の連絡先に入れる（本人が名刺ごとにオンにする。最初は全部オフ） */
    @ColumnInfo(defaultValue = "0") val inContacts: Boolean = false,
    /** 連絡先に入れる先の Google アカウント。空なら設定で選んだアカウント */
    @ColumnInfo(defaultValue = "") val contactsAccount: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** 検索用に正規化した文字列（全角半角・ひらがなカタカナ・大文字小文字をそろえる） */
    val searchText: String = "",
) {
    val tagList: List<String> get() = splitTags(tags)

    fun withSearchText(): Card = copy(
        searchText = Normalizer.forSearch(
            listOf(
                name, nameKana, company, companyKana, department, title, postalCode, address,
                phone, mobile, fax, email, url, other, memo, tags, ocrText,
                // 電話番号はハイフンなしでも探せるように
                digitsOnly(phone), digitsOnly(mobile), digitsOnly(fax),
            ).joinToString("\n")
        )
    )

    /** 並び替え・見出しに使う読み */
    val sortName: String get() = nameKana.ifBlank { name }
    val sortCompany: String get() = companySortKey(company, companyKana)
    val displayName: String get() = name.ifBlank { "（名前なし）" }

    companion object {
        fun splitTags(s: String): List<String> =
            s.split('\n', ',', '、', '，').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        fun joinTags(list: List<String>): String = list.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")

        private fun digitsOnly(s: String) = s.filter { it.isDigit() }

        private val CORP = Regex("""株式会社|有限会社|合同会社|一般社団法人|公益社団法人|一般財団法人|公益財団法人|国立大学法人|\(株\)|（株）|㈱|\(有\)|㈲""")

        /**
         * 会社名の並び替えに使う読み。英字・数字で始まる会社名は会社名そのもので並べる
         * （読みが古いまま残っていても、会社名を直せば並びが変わるように）
         */
        fun companySortKey(company: String, kana: String): String {
            val head = CORP.replace(company, "").trim().firstOrNull()
            val latin = head != null && (head in 'A'..'Z' || head in 'a'..'z' || head in '0'..'9' || head in 'Ａ'..'Ｚ' || head in 'ａ'..'ｚ' || head in '０'..'９')
            return if (latin || kana.isBlank()) company else kana
        }
    }
}
