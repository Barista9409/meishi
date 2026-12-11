package io.github.barista9409.meishi

import io.github.barista9409.meishi.ocr.CardParser
import io.github.barista9409.meishi.ocr.OcrLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardParserTest {
    private fun lines(vararg p: Pair<String, Int>) = p.map { OcrLine(it.first, it.second) }

    @Test fun typicalJapaneseCard() {
        val r = CardParser.parse(lines(
            "株式会社サンプル商事" to 30,
            "営業本部 第一営業部" to 20,
            "課長" to 20,
            "見本 太郎" to 60,
            "みほん たろう" to 15,
            "〒100-0001 東京都千代田区千代田1-1-1" to 15,
            "見本ビル5F" to 15,
            "TEL 03-1234-5678 FAX 03-1234-5679" to 15,
            "携帯 090-1111-2222" to 15,
            "E-mail: taro.mihon@example.co.jp" to 15,
            "https://www.example.co.jp" to 15,
        ))
        assertEquals("見本 太郎", r.name)
        assertEquals("みほん たろう", r.nameKana)
        assertEquals("株式会社サンプル商事", r.company)
        assertEquals("営業本部 第一営業部", r.department)
        assertEquals("課長", r.title)
        assertEquals("100-0001", r.postalCode)
        assertEquals("東京都千代田区千代田1-1-1 見本ビル5F", r.address)
        assertEquals("03-1234-5678", r.phone)
        assertEquals("03-1234-5679", r.fax)
        assertEquals("090-1111-2222", r.mobile)
        assertEquals("taro.mihon@example.co.jp", r.email)
        assertEquals("https://www.example.co.jp", r.url)
    }

    @Test fun fullWidthAndTitleOnSameLine() {
        val r = CardParser.parse(lines(
            "見本工業株式会社" to 25,
            "代表取締役社長　見本　花子" to 40,
            "Ｔ：０６－１１１１－２２２２" to 12,
            "Ｍａｉｌ　ｈａｎａｋｏ＠ｅｘａｍｐｌｅ．ｃｏｍ" to 12,
            "大阪府大阪市北区梅田1丁目2番3号" to 12,
        ))
        assertEquals("見本 花子", r.name)
        assertEquals("代表取締役社長", r.title)
        assertEquals("見本工業株式会社", r.company)
        assertEquals("06-1111-2222", r.phone)
        assertEquals("hanako@example.com", r.email)
        assertEquals("大阪府大阪市北区梅田1丁目2番3号", r.address)
    }

    @Test fun englishCard() {
        val r = CardParser.parse(lines(
            "Example Corporation" to 25,
            "Taro Example" to 40,
            "Senior Manager, Sales Department" to 15,
            "Mobile +81-90-1234-5678" to 12,
            "taro@example.com" to 12,
        ))
        assertEquals("Taro Example", r.name)
        assertEquals("Example Corporation", r.company)
        assertTrue(r.title, r.title.startsWith("Senior Manager"))
        assertEquals("+81-90-1234-5678", r.mobile)
        assertEquals("taro@example.com", r.email)
    }

    @Test fun mobileWithoutLabel() {
        val r = CardParser.parse(lines("見本 次郎" to 40, "080-2222-3333" to 10, "03-3333-4444" to 10))
        assertEquals("080-2222-3333", r.mobile)
        assertEquals("03-3333-4444", r.phone)
    }

    @Test fun surnameEndingWithBuIsNotDepartment() {
        val r = CardParser.parse(lines("阿部 一郎" to 40, "総務部" to 15))
        assertEquals("阿部 一郎", r.name)
        assertEquals("総務部", r.department)
    }

    @Test fun extrasGoToOther() {
        val r = CardParser.parse(lines(
            "見本 三郎" to 40,
            "a@example.com" to 10,
            "b@example.com" to 10,
            "TEL 03-1111-1111" to 10,
            "TEL 03-2222-2222" to 10,
        ))
        assertEquals("a@example.com", r.email)
        assertTrue(r.other.contains("メール: b@example.com"))
        assertTrue(r.other.contains("電話: 03-2222-2222"))
    }

    /** 姓と名の間が広く、文字認識で別々の行になった名刺。部署と役職が「〇〇課長 兼」のようにくっついている */
    @Test fun nameSplitInTwoAndConcurrentPosts() {
        val r = CardParser.parse(listOf(
            OcrLine("見本", 60, 100, 380),
            OcrLine("玲子", 60, 102, 530),
            OcrLine("博士(工学)", 18, 165, 380),
            OcrLine("開発統括部", 18, 210, 380),
            OcrLine("DX推進課長 兼", 18, 235, 380),
            OcrLine("開発戦略課技術戦略担当課長", 18, 260, 380),
            OcrLine("SAMPロ株式会社", 25, 350, 380),
            OcrLine("石県見本市見本町153番地 〒100-0001", 18, 390, 380),
            OcrLine("TEL(03)1234-5678", 18, 415, 380),
            OcrLine("E-mail: reiko@example.com", 18, 440, 380),
            OcrLine("www.example.co.jp", 18, 465, 380),
        ))
        assertEquals("見本 玲子", r.name)
        assertEquals("開発統括部 DX推進課 兼 開発戦略課技術戦略担当", r.department)
        assertEquals("課長", r.title)
        assertEquals("SAMPO株式会社", r.company)
        assertEquals("100-0001", r.postalCode)
        assertEquals("石川県見本市見本町153番地", r.address)
        assertEquals("03-1234-5678", r.phone)
        assertEquals("博士(工学)", r.other)
    }

    @Test fun gluedDepartmentAndTitle() {
        val r = CardParser.parse(lines("見本 一郎" to 40, "営業本部長" to 15))
        assertEquals("営業本部", r.department)
        assertEquals("本部長", r.title)
        val r2 = CardParser.parse(lines("見本 一郎" to 40, "第二営業部 部長" to 15))
        assertEquals("第二営業部", r2.department)
        assertEquals("部長", r2.title)
    }

    @Test fun cityStartingLikePrefectureIsKept() {
        val r = CardParser.parse(lines("見本 一郎" to 40, "大府市見本町1-2-3" to 15))
        assertEquals("大府市見本町1-2-3", r.address)
    }

    /** ロゴと名前が1行に読まれ、ふりがなが姓と名で分かれ、電話番号に空白が入った名刺 */
    @Test fun logoOnNameLineAndSplitFurigana() {
        val r = CardParser.parse(listOf(
            OcrLine("みほん", 12, 270, 375, 60),
            OcrLine("ひろゆき", 12, 270, 505, 80),
            OcrLine("SaMPLE 見本寛之", 45, 290, 80, 520),
            OcrLine("imagine. change.", 18, 345, 80, 200),
            OcrLine("リーダー", 18, 390, 365, 80),
            OcrLine("デジタルサービス営業本部", 18, 420, 365, 250),
            OcrLine("見本支社 見本営業部 見本LA製造グループ", 18, 450, 365, 400),
            OcrLine("サンプルジャパン株式会社 見本支社", 20, 490, 365, 320),
            OcrLine("〒100-0001 東京都千代田区見本1丁目13-22 見本ビル", 16, 520, 365, 450),
            OcrLine("Tel: 03-1234-56 78 / Tel: 080-1111-2222", 16, 545, 365, 360),
            OcrLine("Fax: 03-1234-5679", 16, 570, 365, 170),
            OcrLine("taro_mihon@jp.sample.com", 16, 595, 365, 260),
            OcrLine("https://www.sample.cojp/", 16, 650, 365, 230),
            OcrLine("森林認証紙", 12, 680, 95, 80),
            OcrLine("※弊社よりメール等でお役立ち情報をご提供させて頂く場合がございます。", 10, 682, 310, 520),
        ))
        assertEquals("見本 寛之", r.name)
        assertEquals("みほん ひろゆき", r.nameKana)
        assertEquals("サンプルジャパン株式会社", r.company)
        assertEquals("デジタルサービス営業本部 見本支社 見本営業部 見本LA製造グループ", r.department)
        assertEquals("リーダー", r.title)
        assertEquals("03-1234-5678", r.phone)
        assertEquals("080-1111-2222", r.mobile)
        assertEquals("03-1234-5679", r.fax)
        assertEquals("https://www.sample.co.jp/", r.url)
        assertEquals("東京都千代田区見本1丁目13-22 見本ビル", r.address)
        assertTrue(r.other, !r.other.contains("SaMPLE"))
        assertTrue(r.other.contains("森林認証紙"))
    }

    /** 1文字ずつ離して印刷された名前。文字のすき間がいちばん広いところで姓と名に分ける */
    @Test fun letterSpacedNameSplitByGap() {
        val r = CardParser.parse(listOf(
            OcrLine("見 本 一 郎", 40, 100, 100, 300, listOf(0.3f, 0.9f, 0.3f)),
            OcrLine("株式会社サンプル", 20, 200, 100, 200),
        ))
        assertEquals("見本 一郎", r.name)
    }

    @Test fun companyWithBranchInFront() {
        val r = CardParser.parse(lines("見本 一郎" to 40, "株式会社サンプル 大阪支店" to 20, "営業部" to 15))
        assertEquals("株式会社サンプル", r.company)
        assertEquals("大阪支店 営業部", r.department)
    }

    @Test fun largestCenteredTextIsName() {
        val r = CardParser.parse(listOf(
            OcrLine("株式会社サンプル", 24, 40, 40, 300),
            OcrLine("営業部 部長", 18, 120, 40, 160),
            OcrLine("佐藤花子", 48, 250, 300, 200),
            OcrLine("森林認証紙を使用しています", 10, 560, 40, 200),
        ))
        assertEquals("佐藤 花子", r.name)
        assertEquals("部長", r.title)
    }

    @Test fun twoCharacterNameSplitByKana() {
        val r = CardParser.parse(listOf(
            OcrLine("もり まこと", 14, 200, 300, 120),
            OcrLine("森誠", 44, 220, 300, 100),
            OcrLine("株式会社サンプル", 20, 40, 40, 200),
        ))
        assertEquals("森 誠", r.name)
    }

    /** 縦書きの名刺：行が縦に長いので、文字の大きさは行の幅で比べる */
    @Test fun verticalCard() {
        val r = CardParser.parse(listOf(
            OcrLine("国立大学法人", 190, 150, 760, 30),
            OcrLine("見本工業大学", 220, 150, 715, 30),
            OcrLine("助教", 55, 40, 500, 28),
            OcrLine("見本一郎", 400, 60, 380, 75),
            OcrLine("ひとづくり ものづくり 未来づくり", 420, 40, 190, 25),
            OcrLine("活きた教育 活きた研究", 280, 160, 95, 25),
        ))
        assertEquals("見本 一郎", r.name)
        assertEquals("助教", r.title)
    }

    /** 縦書きの氏名が「見」「本一」「郎」のように切れ切れに返ってきても、1つにつなげる */
    @Test fun verticalNameInPieces() {
        val r = CardParser.parse(listOf(
            OcrLine("国立大学法人", 190, 150, 760, 30),
            OcrLine("見本工業大学", 220, 150, 715, 30),
            OcrLine("助教", 55, 40, 500, 28),
            OcrLine("見", 75, 60, 382, 72),
            OcrLine("本一", 180, 165, 380, 75),
            OcrLine("郎", 74, 375, 381, 73),
            OcrLine("ひとづくり ものづくり 未来づくり", 420, 40, 190, 25),
            OcrLine("活きた教育 活きた研究", 280, 160, 95, 25),
        ))
        assertEquals("見本 一郎", r.name)
        assertEquals("助教", r.title)
        assertEquals("国立大学法人 見本工業大学", r.company)
    }

    /** 横書きの名刺の行は、上下に並んでいてもつなげない */
    @Test fun horizontalLinesAreNotMerged() {
        val r = CardParser.parse(lines("見本 太郎" to 40, "株式会社サンプル" to 20, "営業部" to 15))
        assertEquals("見本 太郎", r.name)
        assertEquals("営業部", r.department)
    }

    /** 字間の広い大きな氏名が1字ずつ別々に返ってきても、いちばん大きな字として氏名にする */
    @Test fun bigLetterSpacedNameInSingleChars() {
        val r = CardParser.parse(listOf(
            OcrLine("見本省", 20, 60, 160, 110),
            OcrLine("見本庁", 26, 90, 160, 90),
            OcrLine("審査第四部 映像システム", 20, 140, 160, 290),
            OcrLine("主任上席審査官", 20, 170, 160, 170),
            OcrLine("見", 44, 220, 155, 44),
            OcrLine("本", 44, 221, 225, 44),
            OcrLine("一", 44, 220, 320, 44),
            OcrLine("郎", 44, 220, 390, 44),
            OcrLine("〒100-0000", 18, 330, 160, 130),
            OcrLine("東京都見本区見本町3-4-3", 18, 355, 160, 330),
            OcrLine("TEL: 03-0000-0000 FAX: 03-0000-0001", 16, 385, 160, 450),
            OcrLine("E-mail: taro@example.com", 16, 410, 160, 300),
        ))
        assertEquals("見本 一郎", r.name)
        assertEquals("見本省 見本庁", r.company)
        assertEquals("審査第四部 映像システム", r.department)
        assertEquals("主任上席審査官", r.title)
    }
}
