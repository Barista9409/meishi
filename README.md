# 名刺と連絡先（meishi）

個人用の Android アプリ。名刺を撮るだけで文字を読み取って登録し、名刺の画像と一緒に端末の中に保存する。端末の連絡先も、アカウントを切り替えて見たり探したりできる。
クラウドの名刺管理サービス（Wantedly People）の代わりとして作った（旧名「名刺管理」。リポジトリ名とパッケージ名は meishi のまま）。

方針は「画面は切り分け、データはつなぐ」：普段の電話・SMS・連絡先の細かい編集は端末の標準アプリに任せ、このアプリは名刺と、人を探して1タップで連絡すること、データを GitHub・Google ドライブにつないで AI（Claude・ChatGPT）が整理できることに集中する。整理は AI の上で行い、アプリに整理の画面は作らない。

## できること
- **撮影して登録**：カメラで名刺を撮ると、枠を見つけて切り抜き・傾きを直し、文字を読み取って項目（氏名・よみ・会社・部署・役職・郵便番号・住所・電話・携帯・FAX・メール・URL）に分ける。続けて何枚でも撮れる（1枚＝1人）。写真からも登録できる
- **確認・修正**：読み取った名刺は「要確認」になる。編集画面で、読み取った文字をタップして好きな項目に入れられる。同じ人の名刺がすでにあれば知らせる
- **裏面**：裏面の画像も保存でき、裏面の文字も検索の対象になる
- **検索**：名前・よみ・会社・部署・役職・電話（ハイフンなしでも）・メール・住所・メモ・タグ・名刺に書かれた文字すべてから探せる。ひらがな／カタカナ、全角／半角、大文字／小文字の違いは区別しない。空白で区切ると「すべて含む」で絞り込む
- **並び替え・絞り込み**：交換日（新しい順・古い順）、名前順（五十音の見出し）、会社名順、更新順。タグ・お気に入り・要確認・会社で絞り込み。「会社」タブで会社ごとの一覧
- **下のタブ**：「名刺」と「連絡先」
- **詳細画面**：電話・SMS・メール・地図・ブラウザを開く（電話は電話アプリに番号を入れて渡すだけ）、長押しでコピー、Google の連絡先に入れる（下の「データの扱い」）、入れてあれば「連絡先を見る」
- **連絡先タブ**（`ui/ContactsScreen.kt`・`contacts/ContactsReader.kt`）：見た目と配色は iPhone の連絡先に寄せた（白い一覧・灰色の角丸のまとまり・青のリンク・右の五十音の索引）。端末の全アカウントの連絡先を、上の丸いボタンで「すべて／アカウントごと／端末」に切り替えて見る。名前・よみ・所属先・電話（ハイフンなしでも）・メールで探す。アカウントは色の点で見分ける。名刺から入れた人は「名刺」で名刺へ移れる。詳細の メッセージ・発信・メール は端末のアプリに渡す。編集は右上の「編集」で端末の連絡先アプリを開く
- **最近の変更**（`ui/ChangesScreen.kt`・`data/ChangeLog.kt`）：GitHub（AI など）から受け取って端末に入れた名刺と連絡先の変更を30日のあいだ残し、1件ずつ戻せる。一度に10件以上の連絡先が消されたときは端末から消さずに通知し、ここで「消す」か「残す」を選ぶ
- **取り込み**：Wantedly People などから書き出した CSV（UTF-8 / Shift_JIS を自動判定。列は見出しから推測し、画面で直せる）、CSV と名刺画像をまとめた zip、vCard（.vcf）
- **Wantedly People からの移行**：設定の「Wantedly People から取り込む」でアプリの中に Wantedly（Web 版）を開いてログインし、「全員分を取り込む」で全員の情報（名前・ふりがな・会社・部署・役職・電話・メール・住所・メモ・交換日）と名刺の画像を取り込む（`importer/Wantedly.kt`、`assets/wantedly_probe.js`）。CSV（有料）は不要。同じ人の別の名刺（転職・異動の前後など）は、前の名刺を残したまま別の名刺として登録する。画面写真から名刺画像をつける方法も残してある（`importer/Screenshot.kt`）
- **Wantedly People のデータ削除**（本人の求めで足した）：設定の「Wantedly People のデータを削除」でログインし、「残っている人を数える」→「まず1人だけ消して確かめる」→「残りを削除」。このアプリに取り込み済みの人だけを、Wantedly の Web 版と同じ削除（`DELETE /api/friend_relations`）でつながりから消し、最後に数え直して結果を出す
- **書き出し**：画像つきバックアップ（zip）と CSV。機種変更のときはバックアップを新しい端末で復元する
- **アプリ内更新**：1日ごとに新しい版を確認して通知。アプリの中でダウンロード → SHA-256・パッケージ名・署名を確かめてインストール
- **セキュリティ**：起動時のロック（指紋・顔・画面ロック）、スクリーンショット禁止（どちらも設定で入／切）

## 入れ方・人に教える
- ダウンロード（いつも最新）：https://github.com/Barista9409/meishi/releases/latest/download/meishi.apk
- リンクを開いてダウンロード →「開く」→「この提供元のアプリを許可」をオン →「インストール」。Android 用。新しい版はアプリが知らせる
- アプリの設定 →「このアプリを人に教える」で、このリンクと説明を表示・コピー・共有できる（名刺のデータは送らない。`Guide.kt`・`ui/GuideScreen.kt`）

## AI と使う（Claude・ChatGPT）
GitHub で同期しておくと、AI に同期先のリポジトリを読み書きしてもらえる（名刺の写真から登録・読み取りの直し・整理など）。手引きはアプリの設定 →「AI と使う（Claude・ChatGPT）」。
- 準備：非公開リポジトリを作り、そのリポジトリだけの Fine-grained token（Contents の Read and write）を作って、設定の「GitHub で同期」に入れる
- AI 向けの仕様書の正本は [`docs/ai/spec.md`](docs/ai/spec.md)。アプリに同梱し（`app/build.gradle.kts` の assets）、同期のたびに同期先へ `仕様.md` として上書きで配る。`meishi.json` に仕様の版（schemaVersion）を書く（`sync/Spec.kt`）
- 同期先の `CLAUDE.md`・`AGENTS.md` は入口。上の「アプリが書く部分」だけをアプリが書き換え（`仕様.md` を読むように書く）、下の「本人のメモ」は残す。データの形や同期の決まりを変えたら、spec.md の「仕様の版」を上げ、「版の記録」に AI への影響を1行書く
- Claude：Claude Code で GitHub をつなぎ、リポジトリを選んで頼む（`CLAUDE.md` を読む）。main に push してもらう
- ChatGPT：Codex で GitHub をつなぎ、リポジトリを選んで頼む（`AGENTS.md` を読む）。プルリクエストで出たら Merge するとアプリに届く（アプリは main だけを見る）
- ふつうのチャットの GitHub 連携は読むだけ。AI に頼むと名刺の情報がそのサービスに送られる。鍵はチャットに貼らない

## データの扱い
- 名刺のデータ（Room の DB）と画像は、アプリ専用の領域（`filesDir/cards/`）だけに置く。ほかのアプリからは見えない
- Google のクラウドバックアップ・機種変更時の自動転送の対象から外している（`allowBackup=false`、`data_extraction_rules.xml`）
- 文字認識は ML Kit の日本語モデルをアプリに同梱して端末内で行う（通信しない）。撮影画面（Document Scanner）は Google Play 開発者サービスの機能で、画像の処理は端末内
- 通信するのは、アップデートの確認（`update.json`）と APK のダウンロードだけ（取り込みで「画像の URL からダウンロードする」を選んだときと、移行のために「Wantedly People から取り込む」「Wantedly People のデータを削除」の画面で Wantedly を開いたときを除く。取り込みは受け取るだけ。削除の画面では、本人のログインで Wantedly に削除の指示（相手の ID）だけを送る。名刺のデータを外へ送らない）
- GitHub で同期（本人の求めで足した）：設定の「GitHub で同期」で、非公開リポジトリの名前と、そのリポジトリだけに使える鍵（Fine-grained token、Contents の読み書き）を入れると、名刺を `cards/<uid>.json`（1枚1ファイル）と `images/<ファイル名>` で同期する（`sync/`）。名刺を変えると数秒あとに送り、アプリを開いたとき（画面に戻ったときも）と15分ごとに受け取る。受け取る名刺は8件ずつ同時に取りに行き、設定の画面に進み具合を出す。両方で変わっていたら更新日時（`updatedAt`）の新しいほう。片方で消したらもう片方も消す。鍵は `sync.xml` に置き、Android の標準バックアップに入れない。Claude がリポジトリで名刺を足したり直したりすると、次の同期で端末に入る。画像は長辺 1600px・画質 85 の JPEG で保存し、受け取った画像が大きすぎれば縮めて GitHub の画像も置き換える
- Google の連絡先（本人の求めで足した）：名刺の詳細の「Google の連絡先に入れる」をオンにした名刺だけ、設定で選んだ Google アカウント（名刺ごとに別のアカウントも選べる。`contactsAccount`）の連絡先に入れる（最初は全部オフ。`contacts/`）。名刺 → 連絡先の一方通行で、名刺を直すと連絡先も直り、オフにするか名刺を消すと連絡先から消える。入れるのは名前・所属先・部署・役職・電話・メール・住所・URL だけ（メモ・タグ・画像は入れない）。どの連絡先がどの名刺かは、連絡先のメモの最後の行 `[meishi:uid]` で見分ける。連絡先アプリで消されたら、その名刺はオフに戻す
- 全アカウントの連絡先の同期（本人の求めで足した）：「GitHub で同期」の「全アカウントの連絡先も同期する」（最初からオン。連絡先の許可があるときだけ）で、端末の書き込める連絡先を `contacts/<アカウント>/<id>.json`（アカウントごとのフォルダ、1件1ファイル）で名刺と同じコミットに入れる（`contacts/ContactsRepoSync.kt`・`DeviceContacts.kt`・`ContactData.kt`・`ContactsPlan.kt`）。id は Google などの ID（なければ端末の番号）。前回から変わったほうに合わせ、両方なら更新日時の新しいほう。GitHub でフォルダを変えると別のアカウントへ移す。GitHub で直された連絡先は端末に入れ、変える前を「最近の変更」に残す。名刺から入れた連絡先は名刺が正本なので GitHub で直されても戻す。初めての同期は端末に合わせる。読むだけのアカウントと、通話・メッセージのアプリ（Google Meet・WhatsApp・LINE など）が自動で作る連絡先、SIM は入れない。写真・着信音は扱わず、通話の記録と SMS は読まない
- バックアップ（本人の求めで足した）：Android の標準バックアップは名刺の文字の情報と設定だけ（画像は 25MB の上限を超えるので入れない。機種変更の転送では画像も移る。Wantedly のログインの記録は入れない）。設定の「バックアップ（Google ドライブなど）」で選んだ場所へ、1日1回上書きで保存する（`backup/BackupWorker.kt`）。保存するのは、パソコンのブラウザでも見られる名刺一覧（`名刺一覧.html`。検索・会社ごとの一覧・画像の拡大ができる1つの HTML。`backup/ListHtml.kt` が `assets/viewer.html` から作る）と、復元用の画像つき zip。名刺一覧は、名刺が変わるとすぐ書き直す（同期で受け取ったときは受け取り終えてから1回）（`BackupWorker.requestListSoon`）。ドライブには「名刺」フォルダに名刺一覧、その中の「データ」フォルダに zip を置くよう案内する。zip と名刺一覧には、全アカウントの連絡先も入れる（設定でオフにできる。zip には GitHub と同じ形の JSON と、アカウントごとの vCard `連絡先/<アカウント>.vcf`。名刺一覧には「連絡先」タブ）。その zip を「バックアップから復元」で読むと、足りない名刺と画像が戻る（連絡先は戻さない。vCard を連絡先アプリで読み込める）
- このリポジトリは公開。名刺のデータ・個人情報はコード・テスト・コミットに入れない（テストは「見本 太郎」などのダミー）

## 構成
| 場所 | 中身 |
|---|---|
| `app/src/main/java/.../data` | 名刺のデータ（Room）、画像の保存、検索用の文字のそろえ方 |
| `app/src/main/java/.../ocr` | 文字認識（ML Kit）と、読み取った文字を項目に分ける `CardParser` |
| `app/src/main/java/.../importer` | CSV・vCard の取り込み、列の推測、画面写真からの名刺画像の切り出し |
| `app/src/main/java/.../backup` | バックアップ（zip）・名刺一覧（HTML）と CSV の書き出し・復元 |
| `app/src/main/java/.../update` | アプリ内更新（確認・ダウンロード・検証・インストール、1日ごとの確認） |
| `app/src/main/java/.../ui` | 画面（一覧・詳細・編集・設定・取り込み） |

- パッケージ名：`io.github.barista9409.meishi`（デバッグ版は `.debug` 付き）
- minSdk 26 / targetSdk 35。Kotlin・Jetpack Compose・Material 3

## ビルド
```
./gradlew testDebugUnitTest      # 単体テスト
./gradlew assembleDebug          # デバッグ版
./gradlew assembleRelease        # リリース版（署名には signing.properties か環境変数が必要）
```
手元で署名するときは、リポジトリ直下に `signing.properties`（git には入れない）を置く：
```
storeFile=/path/to/meishi-release.jks
storePassword=...
keyAlias=meishi
keyPassword=...
```

## リリース（アプリ内更新の配布）
1. GitHub Actions の **Release** を手動実行する（Run workflow）。入力は `version`（例 `0.2.0`、空なら `VERSION` ファイル）と `notes`（変更点）
2. 単体テスト → 署名付き APK → 署名鍵の指紋を確認 → Release `v<版>` を作る
   - 置かれるファイル：`meishi-<版>.apk`、`meishi-<版>.apk.sha256`、`meishi.apk`（いつも同じ名前）、`update.json`
3. アプリは `https://github.com/Barista9409/meishi/releases/latest/download/update.json` を見て、新しい版を知らせる
- versionCode は「主×10000＋副×100＋修正」（副・修正は 99 まで）。前回より大きくないと止まる
- 必要な Secrets：`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_PASSWORD`（鍵の別名 `meishi` はワークフローに固定で書いてある）。Release の作成は `GITHUB_TOKEN` で行う（個人用トークンは不要）

## ライブラリ
| 名前 | 用途 | ライセンス |
|---|---|---|
| AndroidX（Compose、Material3、Room、WorkManager、Navigation、Biometric、ExifInterface） | アプリの部品 | Apache-2.0 |
| Kotlin、kotlinx.coroutines | 言語・非同期処理 | Apache-2.0 |
| Coil | 画像の表示 | Apache-2.0 |
| ML Kit Text Recognition v2（日本語、同梱モデル） | 文字認識 | ML Kit 利用規約 |
| ML Kit Document Scanner（Google Play 開発者サービス） | 名刺の撮影・切り抜き | ML Kit 利用規約 |
| JUnit 4、org.json | 単体テスト | EPL-1.0 / パブリックドメイン |
