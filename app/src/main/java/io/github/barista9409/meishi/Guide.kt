package io.github.barista9409.meishi

/**
 * アプリの中で見せる説明（人に教えるときの文と、AI と使うときの手引き）と、
 * 同期先のリポジトリに置く AI 向けの決まり（CLAUDE.md・AGENTS.md）。
 * 実在の人や会社の情報は書かない
 */
object Guide {
    /** いつも最新の版を指すダウンロードのリンク */
    const val APK_URL = "https://github.com/Barista9409/meishi/releases/latest/download/meishi.apk"
    const val PAGE_URL = "https://github.com/Barista9409/meishi#readme"

    val SHARE_TEXT = """
        名刺管理アプリ（Android）
        名刺を撮るだけで文字を読み取って登録できます。データと画像は端末の中だけに保存します。Wantedly People からの移行、GitHub の非公開リポジトリとの同期（Claude・ChatGPT に名刺の登録や整理を頼める）にも対応しています。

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
            3. このアプリの設定 →「GitHub で同期」に、リポジトリ（持ち主/名前）と鍵を入れて「保存して同期」
            4. アプリが名刺（cards/）と画像（images/）を送り、AI 向けの決まり（CLAUDE.md と AGENTS.md）も置きます
            鍵はアプリにだけ入れてください。AI のチャットには貼らないでください。
        """.trimIndent()),
        Part("Claude で使う", """
            ・Claude の「Claude Code」（claude.ai/code や Claude アプリのコードの画面）で、GitHub をつないでリポジトリを選び、頼みたいことを書きます。写真もそのまま送れます
            ・Claude はリポジトリの CLAUDE.md を読んで、名刺の形や決まりに従います
            ・直したら main に送ってもらいます（「main に push して」と頼む）
            ・ふつうのチャットで GitHub をつなぐだけだと、読むことしかできません
        """.trimIndent()),
        Part("ChatGPT で使う", """
            ・ChatGPT の「Codex」で GitHub をつないでリポジトリを選び、頼みたいことを書きます
            ・Codex はリポジトリの AGENTS.md を読んで、名刺の形や決まりに従います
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
            ・消すのは頼んだときだけにするよう、決まりに書いてあります
        """.trimIndent()),
    )

    /** 同期先に置く、AI 向けの決まり。リポジトリにまだないときだけアプリが置く（人や AI が書き換えたものは上書きしない） */
    val REPO_RULES = """
        # 名刺管理アプリのデータ（非公開）
        名刺管理アプリ（Android。https://github.com/Barista9409/meishi ）が同期するデータ。**実在の人の個人情報**なので、このリポジトリの外へ中身を出さない。リポジトリを公開にしない。
        （Claude は CLAUDE.md、ChatGPT の Codex は AGENTS.md を読む。中身は同じ）

        ## 形
        - `cards/<uid>.json`：名刺1枚＝1ファイル（UTF-8、字下げ2）。ファイル名の uid と中の uid は同じ
        - `images/<ファイル名>.jpg`：名刺の画像（JPEG。長辺 1600px まで・画質 85 くらい。1枚 150KB 前後）。名刺の `frontImage`（表）/ `backImage`（裏）にファイル名を書く
        - 項目：uid, name（氏名。姓と名の間は半角空白）, nameKana（よみ。ひらがな）, company, companyKana, department, title, postalCode, address, phone, mobile, fax, email, url, other（項目に入らない情報）, memo, tags（改行区切り）, metAt（名刺交換日）, frontImage, backImage, ocrText（読み取った全文。検索用）, needsReview（要確認）, favorite, inContacts（Google の連絡先に入れる。true のときだけ書く。本人に頼まれたときだけ変える）, createdAt, updatedAt
        - 日時はすべてエポックミリ秒。電話番号は数字だけ

        ## アプリとの同期
        - アプリは main だけを見る。名刺を変えると数秒後に送り、開いたとき・画面に戻ったとき・15分ごとに受け取る
        - 名刺ごとに、前回の同期から変わったほうに合わせる。両方で変わっていたら **updatedAt の新しいほう**
        - ファイルを消すと、アプリからも消える（アプリで直していたら残る）
        - どの名刺にも使われていない `images/` の画像は、アプリが消す

        ## 直す・足すときの決まり
        - 名刺を直したら **updatedAt を今の時刻にする**（しないとアプリに入らないことがある）
        - 名刺を足すときは、uid を新しく作り（例：`claude-` や `chatgpt-` のあとに UUID）、画像を `images/` に置いて、createdAt・updatedAt を今の時刻にする
        - 直して確かめ終えた名刺は needsReview を false にする
        - 1つの用事ごとにコミットし、main に送る。送れなかったら取り込み直して（pull --rebase）からやり直す
        - 消すのは本人が求めたときだけ。重複をまとめるときは、残すほうに情報を寄せてから消す
        - 鍵（トークン）やパスワードをリポジトリに書かない
    """.trimIndent() + "\n"
}
