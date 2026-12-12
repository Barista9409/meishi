package io.github.barista9409.meishi.importer

/** CSV の列を名刺のどの項目に入れるか */
enum class Field(val label: String) {
    NAME("氏名"), LAST_NAME("姓"), FIRST_NAME("名"),
    NAME_KANA("氏名（よみ）"), LAST_NAME_KANA("姓（よみ）"), FIRST_NAME_KANA("名（よみ）"),
    COMPANY("所属先"), COMPANY_KANA("所属先（よみ）"), DEPARTMENT("部署"), TITLE("役職"),
    POSTAL("郵便番号"), ADDRESS("住所"), ADDRESS_PART("住所（つなげる）"),
    PHONE("電話"), MOBILE("携帯"), FAX("FAX"), EMAIL("メール"), URL("URL"),
    MEMO("メモ"), TAGS("ラベル"), MET_AT("名刺交換日"), CREATED_AT("登録日"),
    FRONT_IMAGE("名刺画像（表）"), BACK_IMAGE("名刺画像（裏）"),
    OTHER("その他に入れる"), SKIP("取り込まない"),
}

object ColumnMapper {
    // 先に書いたものほど優先（「会社名（よみ）」を「会社名」より先に判定する）
    private val rules: List<Pair<Field, List<String>>> = listOf(
        Field.LAST_NAME_KANA to listOf("姓よみ", "姓ふりがな", "姓フリガナ", "せい", "姓カナ", "lastnamekana", "familynamekana", "phoneticlastname"),
        Field.FIRST_NAME_KANA to listOf("名よみ", "名ふりがな", "名フリガナ", "めい", "名カナ", "firstnamekana", "givennamekana", "phoneticfirstname"),
        Field.COMPANY_KANA to listOf("所属先よみ", "所属先ふりがな", "所属先フリガナ", "所属先カナ", "会社名よみ", "会社名ふりがな", "会社名フリガナ", "会社名カナ", "会社よみ", "企業名よみ", "企業名フリガナ", "companykana", "phoneticcompany"),
        Field.NAME_KANA to listOf("氏名よみ", "名前よみ", "氏名ふりがな", "氏名フリガナ", "ふりがな", "フリガナ", "よみがな", "ヨミガナ", "よみ", "カナ", "かな", "namekana", "kana", "yomi", "reading"),
        Field.FRONT_IMAGE to listOf("名刺画像表", "表面画像", "画像表", "表面", "名刺画像", "画像url", "画像", "image", "imageurl", "frontimage", "front"),
        Field.BACK_IMAGE to listOf("名刺画像裏", "裏面画像", "画像裏", "裏面", "backimage", "back"),
        Field.LAST_NAME to listOf("姓", "苗字", "名字", "lastname", "familyname", "surname"),
        Field.FIRST_NAME to listOf("名", "firstname", "givenname"),
        Field.NAME to listOf("氏名", "名前", "姓名", "フルネーム", "お名前", "name", "fullname", "displayname"),
        Field.COMPANY to listOf("所属先", "会社名", "会社", "企業名", "企業", "組織名", "組織", "法人名", "所属会社", "company", "companyname", "organization", "org"),
        Field.DEPARTMENT to listOf("部署名", "部署", "所属部署", "所属", "部門", "department", "dept", "division"),
        Field.TITLE to listOf("役職名", "役職", "肩書き", "肩書", "職位", "title", "jobtitle", "position"),
        Field.POSTAL to listOf("郵便番号", "〒", "zip", "zipcode", "postalcode", "postcode"),
        Field.ADDRESS to listOf("住所", "所在地", "会社住所", "address", "住所1"),
        Field.ADDRESS_PART to listOf("都道府県", "市区町村", "番地", "住所2", "建物名", "ビル名", "建物", "prefecture", "city", "street", "building", "address2"),
        Field.MOBILE to listOf("携帯電話番号", "携帯電話", "携帯番号", "携帯", "mobile", "mobilephone", "cellphone", "cell"),
        Field.FAX to listOf("fax番号", "fax", "ファックス", "ファクス"),
        Field.PHONE to listOf("電話番号", "会社電話番号", "会社電話", "代表電話", "直通電話", "電話", "tel", "phone", "telephone", "phonenumber", "直通", "代表"),
        Field.EMAIL to listOf("メールアドレス", "eメール", "メール", "email", "e-mail", "mail", "mailaddress"),
        Field.URL to listOf("url", "ウェブサイト", "webサイト", "ホームページ", "website", "web", "homepage", "hp"),
        Field.MEMO to listOf("メモ", "備考", "ノート", "コメント", "memo", "note", "notes", "comment"),
        Field.TAGS to listOf("ラベル", "タグ", "グループ", "tags", "tag", "group", "label", "labels"),
        Field.MET_AT to listOf("名刺交換日", "交換日", "名刺交換日時", "出会った日", "会った日", "交換日時", "metat", "exchangedate", "metdate"),
        Field.CREATED_AT to listOf("登録日", "登録日時", "作成日", "作成日時", "取り込み日", "createdat", "created", "registereddate"),
    )

    fun key(header: String): String =
        java.text.Normalizer.normalize(header, java.text.Normalizer.Form.NFKC).lowercase()
            .replace(Regex("""[\s()（）\[\]［］【】「」_・:：/／]"""), "")
            .replace("読み", "よみ").replace("ヨミ", "よみ")

    /** 見出しから項目を推測する。同じ項目が2回目以降に出たら「その他」へ（情報を落とさない） */
    fun guess(headers: List<String>): List<Field> {
        val taken = mutableSetOf<Field>()
        return headers.map { h ->
            val k = key(h).trimEnd { it.isDigit() }.ifEmpty { key(h) }
            val f = rules.firstOrNull { (_, words) -> words.any { it == k } }?.first
                ?: rules.firstOrNull { (_, words) -> words.any { it.length >= 3 && k.contains(it) } }?.first
                ?: if (k.isEmpty()) Field.SKIP else Field.OTHER
            when {
                f == Field.ADDRESS_PART || f == Field.OTHER || f == Field.SKIP || f == Field.TAGS || f == Field.MEMO -> f
                f in taken -> Field.OTHER
                else -> { taken += f; f }
            }
        }
    }
}
