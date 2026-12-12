package io.github.barista9409.meishi

/**
 * アプリの中で見せる説明（人に教えるときの文と、AI と使うときの手引き）と、
 * 同期先のリポジトリに置く AI 向けの仕様書は docs/ai/spec.md（sync/Spec.kt が配る）。
 * 実在の人や会社の情報は書かない
 */
object Guide {
    /** いつも最新の版を指すダウンロードのリンク */
    const val APK_URL = "https://github.com/Barista9409/meishi/releases/latest/download/meishi.apk"
    const val PAGE_URL = "https://github.com/Barista9409/meishi#readme"

    val SHARE_TEXT = """
        Contacts（名刺と連絡先の Android アプリ）
        名刺を撮るだけで文字を読み取って登録できます。端末の連絡先も、アカウントを切り替えて探せます。データと画像は端末の中だけに保存します。Wantedly People からの移行、GitHub の非公開リポジトリとの同期（Claude・ChatGPT に名刺の登録や整理を頼める）にも対応しています。

        ダウンロード：$APK_URL

        入れ方：リンクを開いてダウンロード →「開く」→「この提供元のアプリを許可」をオン →「インストール」。新しい版が出るとアプリが知らせます。

        説明：$PAGE_URL
    """.trimIndent()

    data class Part(val title: String, val body: String)

    val SHARE_HOW = """
        ・下の「共有する」で、LINE やメールなどにリンクと説明を送れます。名刺のデータは送りません
        ・Android 用です（iPhone では使えません）
        ・相手の端末では、はじめに「この提供元のアプリを許可」をオンにする必要があります
        ・入れたあとは、新しい版をアプリが知らせて、アプリの中で更新できます
    """.trimIndent()

    val AI_PARTS = listOf(
        Part("何ができるか", """
            名刺のデータを GitHub の非公開リポジトリと同期しておくと、AI（Claude・ChatGPT）にリポジトリを読み書きしてもらえます。AI が直した内容は、次の同期でアプリに入ります。
            ・名刺の写真を AI に送って登録してもらう
            ・読み取りの間違いを、名刺の画像と見比べて直してもらう
            ・会社名の書き方をそろえる、重複を探してまとめる
            ・「〇〇社の人は？」「去年会った人を一覧に」のように探す・まとめる
        """.trimIndent()),
        Part("準備（はじめに1回）", """
            1. GitHub に非公開（Private）のリポジトリを作る（例：meishi-data）
            2. GitHub の Settings → Developer settings → Personal access tokens → Fine-grained tokens で鍵を作る。リポジトリはそれだけを選び、Contents を Read and write にする
            3. このアプリの設定 →「GitHub と AI」に、リポジトリ（持ち主/名前）と鍵を入れて「保存して同期」
            4. アプリが名刺（cards/）と画像（images/）を送り、AI 向けの仕様書（仕様.md）と入口（CLAUDE.md と AGENTS.md）も置きます。仕様書はアプリを更新すると最新になります
            鍵はアプリにだけ入れてください。AI のチャットには貼らないでください。
        """.trimIndent()),
        Part("Claude で使う", """
            ・Claude の「Claude Code」（claude.ai/code や Claude アプリのコードの画面）で、GitHub をつないでリポジトリを選び、頼みたいことを書きます。写真もそのまま送れます
            ・Claude はリポジトリの CLAUDE.md から仕様.md を読んで、データの形や決まりに従います
            ・直したら main に送ってもらいます（「main に push して」と頼む）
            ・ふつうのチャットで GitHub をつなぐだけだと、読むことしかできません
        """.trimIndent()),
        Part("ChatGPT で使う", """
            ・ChatGPT の「Codex」で GitHub をつないでリポジトリを選び、頼みたいことを書きます
            ・Codex はリポジトリの AGENTS.md から仕様.md を読んで、データの形や決まりに従います
            ・Codex は直した内容をプルリクエストで出すことがあります。GitHub でそれを取り込む（Merge する）と、アプリに届きます（アプリは main だけを見ます）
            ・ふつうのチャットの GitHub 連携は、読むことしかできません
        """.trimIndent()),
        Part("頼み方の例", """
            ・「この名刺を登録して」（写真を添える）
            ・「要確認の名刺を、画像と見比べて直して」
            ・「会社名の書き方をそろえて。株式会社の前後の空白も」
            ・「同じ人が2枚ある名刺を探して。全く同じものは1枚にして」
            ・「〇〇大学の人を一覧にして」
            ・「名刺の一覧を、検索できる HTML にして」
        """.trimIndent()),
        Part("アプリに届くまで", """
            ・AI が main に送った内容は、アプリを開いたとき・画面に戻ったとき・15分ごとに受け取ります。急ぐときは設定の「今すぐ同期」
            ・アプリで変えた名刺は、数秒後に GitHub へ送ります
            ・同じ名刺を両方で変えたときは、あとから変えたほう（updatedAt が新しいほう）が残ります
            ・GitHub で名刺のファイルを消すと、アプリからも消えます
        """.trimIndent()),
        Part("気をつけること", """
            ・AI に頼むと、名刺の情報がそのサービス（Anthropic・OpenAI）に送られます。会話を学習に使わない設定になっているか確かめてください
            ・リポジトリは非公開のままにしてください。公開にすると誰でも見られます
            ・AI も間違えます。大きく直してもらったあとは、何枚か確かめてください。GitHub の履歴から前の状態に戻せます
            ・消すのは頼んだときだけにするよう、仕様書に書いてあります
            ・CLAUDE.md・AGENTS.md の下の「本人のメモ」に、AI に守ってほしいことを書けます（アプリは書き換えません）
        """.trimIndent()),
    )
}
