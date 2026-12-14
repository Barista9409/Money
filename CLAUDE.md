# 作業ルール
- 日本語で書く（コメント・画面の文言・コミット）
- このリポジトリは公開。お金のデータ・口座番号・鍵・実在の人名をコード・テスト・コミットに入れない（見本は「見本銀行」など）
- データは Money-data（非公開）を読むだけ。書き込み・口座との連携は足さない
- 署名鍵・Secrets・リリース手順・パッケージ名が変わったら、非公開の Keywords リポジトリの `apps/money/README.md`（値は SECRETS.md と secrets/money/）も同じ日に直す
- 変更したら `./gradlew testDebugUnitTest assembleDebug` が通ることを確かめる（作業環境で通せないときは push して Build の結果を見る）
