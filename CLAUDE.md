# 作業ルール
- 日本語で書く（コメント・画面の文言・ドキュメント）
- このリポジトリは**公開**。名刺のデータ・実在の人名・会社名・メールアドレス・電話番号をコード・テスト・画像・コミットに入れない（見本は「見本 太郎」「株式会社サンプル」「example.com」などのダミー）
- 署名鍵・パスワードはリポジトリに入れない（`signing.properties` と `*.jks` は .gitignore 済み）。値の控えは非公開の Keywords リポジトリにある
- 名刺のデータを外に送る機能（クラウド同期・共有・解析など）は足さない。通信はアプリ内更新だけ
- 変更したら `./gradlew testDebugUnitTest assembleDebug` を通す。読み取りの規則（`CardParser`）を変えたら `CardParserTest` に例を足す
- リリースは README の「リリース」の手順（Actions の Release を手動実行）
