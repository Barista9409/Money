# Money

家計と資産を確認する Android アプリ（個人用）。マネーフォワード ME のような画面で、資産推移・資産構成・家計簿・予算・グループ別の資産を見られます。

- **口座とは連携しません。** データは非公開リポジトリ（既定は `Barista9409/Money-data`）の CSV を読むだけです
- 読むための鍵（GitHub の Fine-grained token、対象は Money-data だけ・Contents は Read-only）は、アプリの設定で入れます。端末の中に暗号化して保存し、このリポジトリやほかの場所には置きません
- 読み込んだデータは端末の中（アプリ専用の領域）だけに置き、Google のバックアップや機種変更の転送の対象外です
- このリポジトリは公開です。お金のデータや鍵はコード・テスト・コミットに入れません（テストの見本は「見本銀行」など）

## できること
| タブ | 内容 |
|---|---|
| 概要 | 総資産・負債・純資産、前月末・1年前との差、資産推移（種類別の積み上げ）、資産構成、月別の収入と支出 |
| 家計簿 | 月ごとの支出の内訳、大項目ごとの支出の推移、年別の収支、入出金の明細の検索（年・大項目・口座で絞り込み、口座ごとの月別の入出金） |
| 予算 | 大項目ごとの予算と実績（直近13か月） |
| グループ | グループごとの資産と1年の増減、資産推移、含まれる口座 |
| 資産 | 保有資産（評価損益つき）、登録口座、負債 |
| 設定 | 読み込み元と鍵、アップデート、スクリーンショットの禁止 |

## 読み込むデータ（Money-data）
`moneyforward/<取得日>/` のうち、いちばん新しい日付のフォルダを使います。

| ファイル | 中身 |
|---|---|
| `asset_history.csv` | 日付,区分（月末/日次）,合計,預金・現金,株式(現物),投資信託,暗号資産,年金,ポイント |
| `transactions/*.csv` | マネーフォワードの入出金 CSV と同じ列（計算対象,日付,内容,金額（円）,保有金融機関,大項目,中項目,メモ,振替,ID） |
| `holdings.csv` | ID,種類,名称,評価額,評価損益,保有金融機関 |
| `accounts.csv` | 金融機関,種別,残高,登録日 |
| `liabilities.csv` | ID,種類,名称,金融機関,残高 |
| `budgets.csv` | 大項目,区分,予算 |
| `groups/asset_history_<グループ>.csv`、`groups/group_members.csv` | グループ別の資産推移と、グループに含まれる口座 |

変わっていないファイルは受け取り直しません（Git の sha で判断）。開いたとき前回から6時間以上たっていれば自動で受け取り、上の更新ボタンでいつでも受け取れます。

## アプリ内アップデート
GitHub Actions の **Release**（`release.yml`）を手動で実行すると、署名付き APK と `update.json` を Releases に置きます。アプリは `releases/latest/download/update.json` を1日1回（と起動時）確認し、新しければダウンロード → SHA-256・パッケージ名・署名を確かめて入れます。

- 版番号は `VERSION`（または実行時の入力）。versionCode は `主×10000＋副×100＋修正`
- 必要な Secrets：`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_PASSWORD`（値は非公開の Keywords リポジトリに控えがあります）
- 署名鍵の SHA-256 指紋が `19:E1:DE:CB:…:8F:20` と違うと、Release は止まります
- 常に最新の APK：https://github.com/Barista9409/Money/releases/latest/download/money.apk

## ビルド
```
./gradlew testDebugUnitTest assembleDebug
```
push すると **Build**（`build.yml`）が同じことを確かめます。
