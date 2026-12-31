package io.github.barista9409.money

import io.github.barista9409.money.data.Categories
import io.github.barista9409.money.data.Csv
import io.github.barista9409.money.data.Plans
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Transfers
import io.github.barista9409.money.sync.MfParse
import io.github.barista9409.money.sync.MfSync
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/** マネーフォワードからの同期と、振替の判定（見本のデータで確かめる） */
class SyncTest {
    private val historyHtml = """
        <table><tr><th>日付</th><th>合計</th><th>預金・現金・暗号資産</th><th>株式（現物）</th><th>投資信託</th><th>年金</th><th>ポイント</th></tr>
        <tr><td>2026/12/15</td><td>1,000円</td><td>500円</td><td>100円</td><td>200円</td><td>150円</td><td>50円</td></tr>
        <tr><td>2026/12/14</td><td>990円</td><td>500円</td><td>90円</td><td>200円</td><td>150円</td><td>50円</td></tr></table>
    """.trimIndent()

    private val portfolioHtml = """
        <section><h1 class="heading-normal">預金・現金・暗号資産</h1>
        <table><tr><th>種類・名称</th><th>残高</th><th>保有金融機関</th></tr>
        <tr><td>普通預金</td><td>500円</td><td>見本銀行</td></tr></table></section>
        <section><h1>投資信託</h1>
        <table><tr><th>銘柄名</th><th>保有数</th><th>評価額</th><th>前日比</th><th>評価損益</th><th>評価損益率</th><th>保有金融機関</th></tr>
        <tr><td>見本ファンド</td><td>1,000</td><td>200円</td><td>1円</td><td>-20円</td><td>-9%</td><td>見本証券</td></tr></table></section>
    """.trimIndent()

    @Test fun errorTextIsReadable() {
        assertTrue(MfSync.errorText(java.net.UnknownHostException("Unable to resolve host")).startsWith("ネットにつながりませんでした"))
        assertEquals("画面が読めません", MfSync.errorText(IllegalStateException("画面が読めません")))
    }

    @Test fun parsesHistoryAndPortfolio() {
        val days = MfParse.history(Jsoup.parse(historyHtml))
        assertEquals(listOf("2026-12-14", "2026-12-15"), days.map { it.date })
        assertEquals(1000L, days.last().total)
        assertEquals(500L, days.last().parts["預金・現金"])
        assertEquals(0L, days.last().parts["暗号資産"])
        val h = MfParse.portfolio(Jsoup.parse(portfolioHtml))
        assertEquals(listOf("預金・現金", "投資信託"), h.map { it.kind })
        assertEquals(1L, h[1].dayChange)
        assertNull(h[0].dayChange)
        assertEquals(200L, h[1].value); assertEquals(-20L, h[1].profit); assertEquals("見本証券", h[1].institution)
    }

    @Test fun portfolioByBlockIdAndAccountLinks() {
        // 見出しが h タグでなくても、区切りの id や表の class で種類が分かる
        val html = """
            <div class="heading-radius-box">保有資産</div>
            <section id="portfolio_det_eq"><div class="heading">株</div>
            <table class="table table-bordered table-eq"><thead><tr><th>銘柄コード</th><th>銘柄名</th><th>評価額</th><th>評価損益</th><th>保有金融機関</th></tr></thead>
            <tbody><tr><td>0000</td><td>見本工業</td><td>1,000円</td><td>100円</td><td>見本証券</td></tr></tbody></table></section>
            <section id="portfolio_det_pns"><table class="table"><tr><th>名称</th><th>現在価値</th><th>評価損益</th></tr>
            <tr><td>見本DC</td><td>300円</td><td>-5円</td></tr></table>
            <h2>年金</h2></section>
            <section id="portfolio_det_po"><table class="table table-po"><tr><th>名称</th><th>現在の価値</th><th>保有金融機関</th></tr>
            <tr><td>見本ポイント</td><td>9円</td><td>見本カード</td></tr></table></section>
        """.trimIndent()
        val h = MfParse.portfolio(Jsoup.parse(html))
        // ポイントの表の前に「年金」の見出しがあっても、区切りの id でポイントと分かる
        assertEquals(listOf("株式(現物)", "年金", "ポイント"), h.map { it.kind })
        val acc = MfParse.accountBalances(Jsoup.parse("""
            <table id="account-table"><tr><th>金融機関</th><th>残高</th><th>最終取得日時</th></tr>
            <tr><td><a href="/accounts/show/x">見本銀行 太郎</a> <a href="#">編集</a></td><td>1,234円</td><td>12/19 10:00</td></tr></table>
        """.trimIndent()))
        assertEquals(mapOf("見本銀行 太郎" to 1234L), acc)
        assertEquals(1234L, MfSync.balanceOf(acc, "見本銀行　太郎"))
        assertEquals(1234L, MfSync.balanceOf(mapOf("見本銀行 太郎(本人)" to 1234L), "見本銀行 太郎"))
    }

    @Test fun findsAggregationButton() {
        val doc = Jsoup.parse("""<meta name="csrf-token" content="tok"><form action="/aggregation_queue" method="post"><input type="submit" value="一括更新"></form>""", "https://example.jp/accounts")
        assertEquals("https://example.jp/aggregation_queue", MfParse.aggregationUrl(doc))
        assertEquals("tok", MfParse.csrfToken(doc))
        assertNull(MfParse.aggregationUrl(Jsoup.parse("<p>なし</p>")))
    }

    @Test fun mergeReplacesFetchedMonthsAndAddsMonthEnd() {
        val current = mapOf(
            "transactions/2026.csv" to MfParse.TX_HEADER + "\n" +
                "1,2026/12/01,古い明細,-100,見本銀行,食費,食料品,,0,old1\n" +
                "1,2026/11/30,前の月,-50,見本銀行,食費,食料品,,0,keep1\n",
            "asset_history.csv" to "\uFEFF日付,区分,合計,預金・現金,株式(現物),投資信託,暗号資産,年金,ポイント\n" +
                "2026-10,月末,900,500,100,100,0,150,50\n2026-11-30,日次,950,500,100,150,0,150,50\n",
            "accounts.csv" to "金融機関,種別,残高,登録日\n見本銀行,銀行,1,2020/01/01\n",
        )
        val f = MfSync.Fetched(
            months = mapOf(YearMonth.of(2026, 12) to listOf(listOf("1", "2026/12/02", "新しい明細", "-200", "見本銀行", "食費", "食料品", "", "0", "new1"))),
            days = MfParse.history(Jsoup.parse(historyHtml)),
            holdings = emptyList(), liabilities = emptyList(), balances = mapOf("見本銀行" to 500L),
        )
        val out = MfSync.merge({ current[it] }, f)
        val tx = MoneyData.parseTransactions(out.getValue("transactions/2026.csv")).map { it.id }
        assertEquals(listOf("new1", "keep1"), tx)
        val hist = MoneyData.parseHistory(out.getValue("asset_history.csv"))
        assertTrue(hist.any { it.monthEnd && it.date == "2026-11" && it.total == 950L })
        assertEquals("2026-12-15", hist.last().date)
        assertEquals("500", Csv.records(out.getValue("accounts.csv")).single()["残高"])
        // マネーフォワードで新しく登録した口座は足す
        val out2 = MfSync.merge({ current[it] }, f.copy(balances = mapOf("見本銀行" to 500L, "見本証券 太郎" to 9L)), java.time.LocalDate.of(2026, 12, 20))
        val rows = Csv.records(out2.getValue("accounts.csv"))
        assertEquals(listOf("見本銀行", "見本証券 太郎"), rows.map { it["金融機関"] })
        assertEquals(listOf("証券", "9", "2026/12/20"), listOf(rows[1]["種別"], rows[1]["残高"], rows[1]["登録日"]))
        // 今の口座がほとんど見つからないときは、読み違いとみなして足さない
        val out3 = MfSync.merge({ current[it] }, f.copy(balances = mapOf("合計らしき行" to 1L)))
        assertFalse(out3.containsKey("accounts.csv"))  // 変わらないので書かない
        assertFalse(out.containsKey("holdings.csv"))
        assertEquals(listOf(YearMonth.of(2026, 11), YearMonth.of(2026, 12)), MfSync.monthsToFetch(YearMonth.of(2026, 12), YearMonth.of(2026, 12)))
    }

    @Test fun fillsAccountBalancesFromHoldings() {
        val current = mapOf("accounts.csv" to "金融機関,種別,残高,登録日\r\n見本銀行 太郎,銀行,1,2020/01/01\r\n見本銀行 花子,銀行,2,2020/01/01\r\n" +
            "見本持株,証券,3,2020/01/01\r\n見本カード,カード,,2020/01/01\r\n見本年金,年金,4,2020/01/01\r\n")
        fun h(name: String, value: Long, inst: String) = MfParse.Holding("預金・現金", name, value, null, inst)
        val f = MfSync.Fetched(
            months = emptyMap(), days = MfParse.history(Jsoup.parse(historyHtml)),
            holdings = listOf(h("普通", 100L, "見本銀行 太郎"), h("定期", 50L, "見本銀行 太郎"), h("普通", 20L, "見本銀行 花子"),
                h("見本株", 30L, "見本持株(メールアドレスでログイン)"), h("ポイント", 7L, "見本カード"), h("見本投信", 9L, "")),
            liabilities = emptyList(), balances = emptyMap(),
        )
        fun balances(x: MfSync.Fetched) = Csv.records(MfSync.merge({ current[it] }, x).getValue("accounts.csv")).map { it["残高"] }
        // 口座の画面が読めなくても保有資産の合計を入れる。カードと、保有資産に名前のない口座は変えない。口座は増やさない
        assertEquals(listOf("150", "20", "30", "", "4"), balances(f))
        // 口座の画面で読めた口座は、そちらを使う
        assertEquals(listOf("999", "20", "30", "", "4"), balances(f.copy(balances = mapOf("見本銀行 太郎" to 999L))))
    }

    @Test fun describesTableHeadsWithoutValues() {
        val doc = Jsoup.parse("""<table><tr><th>金融機関</th><th>資産</th></tr><tr><td>見本銀行 太郎</td><td>1,234円</td></tr></table>
            <table><tr><th>見本銀行 花子</th><td>5,678円</td></tr></table>""")
        assertEquals("金融機関・資産（1行） / 見出しなし（1行）", MfParse.tableHeads(doc))
        assertEquals("表なし", MfParse.tableHeads(Jsoup.parse("<p>なし</p>")))
    }

    @Test fun classifiesTransfers() {
        val text = MfParse.TX_HEADER + "\n" + listOf(
            "1,2026/11/01,振込 ミホン タロウ,100000,見本銀行B 太郎,未分類,未分類,,0,p1",
            "1,2026/11/02,見本銀行B 普通預金 振込,-100000,見本銀行A 太郎,未分類,未分類,,0,p2",
            "1,2026/11/05,見本スーパー,-5000,見本カード 太郎,食費,食料品,,0,c1",
            "1,2026/11/27,ラクテンカ-ドサ-ビス,-20000,見本銀行A 太郎,現金・カード,カード引き落とし,,0,c2",
            "1,2026/11/10,振込 タニン ハナコ,-30000,見本銀行A 太郎,未分類,未分類,,0,o1",
            "1,2026/11/12,振込 タニン ハナコ,30000,見本銀行B 太郎,未分類,未分類,,0,o2",
            "1,2026/11/15,楽天証券 入金,-50000,見本銀行A 太郎,未分類,未分類,,0,s1",
            "1,2026/11/20,見本ストア,-3000,PayPayカード,食費,食料品,,0,y1",
            "1,2026/11/27,PAYPAYカ-ド,-3000,見本銀行A 太郎,現金・カード,カード引き落とし,,0,y2",
            "1,2026/08/27,PAYPAYカ-ド,-4000,見本銀行A 太郎,現金・カード,カード引き落とし,,0,y3",
        ).joinToString("\n")
        val tx = MoneyData.parseTransactions(text).map { if (it.id == "c1") it.copy(account = "楽天カード 太郎") else it }
        val out = Transfers.classify(tx, Transfers.familyPattern("# 家族\nミホン タロウ")).associateBy { it.id }
        assertTrue(out.getValue("p1").transfer); assertTrue(out.getValue("p2").transfer)
        assertTrue(out.getValue("c2").transfer)          // 登録済みカードの引き落とし
        assertFalse(out.getValue("c1").transfer)         // カードでの買い物は支出のまま
        assertFalse(out.getValue("o1").transfer)         // 他人への振込は支出のまま
        assertTrue(out.getValue("s1").transfer)          // 証券口座へ
        assertTrue(out.getValue("y2").transfer)          // CSV を読み込んだ PayPayカードの引き落とし
        assertFalse(out.getValue("y3").transfer)         // カード側の明細がない月は、引き落としを支出として数える
        assertTrue(Transfers.familyPattern("ミホン タロウ")!!.containsMatchIn("振込 ミホンタロウ"))
    }

    @Test fun mailCardFillsGapWithDebit() {
        val text = MfParse.TX_HEADER + "\n" + listOf(
            "1,2026/10/05,見本ストア,-3000,PayPayカード 太郎,未分類,未分類,Visa 10:00,0,mail:m1",
            "1,2026/10/20,見本カフェ,-1000,PayPayカード 太郎,未分類,未分類,Visa 9:00,0,mail:m2",
            "1,2026/11/27,PAYPAYカ-ド,-10000,見本銀行A 太郎,現金・カード,電子マネー,,0,d1",
            "1,2026/11/03,見本ストア,-6000,PayPayカード 太郎,未分類,未分類,Visa 18:00,0,mail:m3",
            "1,2026/12/28,ペイペイカ-ド,-5000,見本銀行A 太郎,未分類,未分類,,0,d2",
            "1,2026/12/02,見本ストア,-2000,PayPayカード 太郎,未分類,未分類,Visa 8:00,0,mail:m4",
            "1,2027/01/27,PAYPAYカ-ド,-4000,見本銀行A 太郎,未分類,未分類,,0,d3",
        ).joinToString("\n")
        val out = Transfers.classify(MoneyData.parseTransactions(text), null)
        val by = out.associateBy { it.id }
        assertTrue(by.getValue("d1").transfer); assertTrue(by.getValue("d2").transfer)
        // 10月：引き落とし 10000 − 速報 4000 = 6000 を 10月末に足す
        val oct = by.getValue("mail:gap:PayPayカード 太郎:2026-10")
        assertEquals(-6000L, oct.amount); assertEquals("2026/10/31", oct.date); assertTrue(oct.inTotals)
        // 11月：速報 6000 が引き落とし 5000 より多いので足さず、−1000 を12月に持ち越す（12月：4000 − 2000 − 1000 = 1000）
        assertNull(by["mail:gap:PayPayカード 太郎:2026-11"])
        assertEquals(-1000L, by.getValue("mail:gap:PayPayカード 太郎:2026-12").amount)
        // 支出の合計は、銀行の引き落としの合計と同じ
        assertEquals(19000L, out.filter { it.inTotals }.sumOf { -it.amount })
    }

    @Test fun mailCardsSplitDebitsByBill() {
        val text = MfParse.TX_HEADER + "\n" + listOf(
            "1,2026/08/10,見本ストア,-1000,見本カード A 太郎,未分類,未分類,,0,mail:a0",
            "1,2026/09/10,見本ストア,-1000,見本カード A 太郎,未分類,未分類,,0,mail:a1",
            "1,2026/09/12,見本カフェ,-500,見本カード B 太郎,未分類,未分類,,0,mail:b1",
            "1,2026/09/28,PAYPAYカ-ド,-3000,見本銀行A 太郎,未分類,未分類,,0,d0",
            "1,2026/10/27,PAYPAYカ-ド,-4000,見本銀行A 太郎,未分類,未分類,,0,d1",
            "1,2026/10/27,PAYPAYカ-ド,-700,見本銀行A 太郎,未分類,未分類,,0,d2",
        ).joinToString("\n").replace("見本カード", "PayPayカード")
        val bills = Transfers.parseBills("口座,支払日,請求額,ID\nPayPayカード A 太郎,2026/10/27,4000,mail:x\nPayPayカード B 太郎,2026/10/27,700,mail:y")
        val by = Transfers.classify(MoneyData.parseTransactions(text), null, bills).associateBy { it.id }
        // 請求額で見分ける：A は 4000 − 1000 = 3000、B は 700 − 500 = 200
        assertEquals(-3000L, by.getValue("mail:gap:PayPayカード A 太郎:2026-09").amount)
        assertEquals(-200L, by.getValue("mail:gap:PayPayカード B 太郎:2026-09").amount)
        // 請求額のない引き落とし（8月分）は、前から使っている A の分
        assertEquals(-2000L, by.getValue("mail:gap:PayPayカード A 太郎:2026-08").amount)
        assertNull(by["mail:gap:PayPayカード B 太郎:2026-08"])
    }

    @Test fun mailCardDebt() {
        val text = MfParse.TX_HEADER + "\n" + listOf(
            "1,2026/10/10,見本ストア,-1000,見本カード A 太郎,未分類,未分類,,0,mail:a0",
            "1,2026/11/10,見本ストア,-2000,見本カード A 太郎,未分類,未分類,,0,mail:a1",
            "1,2026/12/10,見本ストア,-300,見本カード A 太郎,未分類,未分類,,0,mail:a2",
            "0,2026/12/11,計算対象外,-900,見本カード A 太郎,未分類,未分類,,0,mail:a3",
            "1,2026/11/12,見本カフェ,-500,見本カード B 太郎,未分類,未分類,,0,mail:b1",
            "1,2026/12/12,見本カフェ,-70,見本カード B 太郎,未分類,未分類,,0,mail:b2",
            "1,2026/12/13,見本カフェ,-40,見本カード C 太郎,未分類,未分類,,0,c1",
        ).joinToString("\n")
        val tx = MoneyData.parseTransactions(text)
        val bills = Transfers.parseBills("口座,支払日,請求額,ID\n見本カード A 太郎,2026/11/27,1000,mail:x\n見本カード A 太郎,2026/12/28,2100,mail:y")
        fun debts(l: List<io.github.barista9409.money.data.Tx>, day: String) = Transfers.mailDebts(l, bills, java.time.LocalDate.parse(day)).associate { it.institution to it.balance }
        // A：11月分の請求 2100（引き落とし前）＋12月の利用 300。B：請求のお知らせがまだなので、先月からの利用の合計。C はメールのカードではない
        assertEquals(mapOf("見本カード A 太郎" to 2400L, "見本カード B 太郎" to 570L), debts(tx, "2026-12-27"))
        // 銀行の明細に引き落としが出たら、請求の分は消える
        val paid = tx + MoneyData.parseTransactions(MfParse.TX_HEADER + "\n1,2026/12/28,見本引き落とし,-2100,見本銀行A 太郎,未分類,未分類,,0,d1")
        assertEquals(300L, debts(paid, "2026-12-28")["見本カード A 太郎"])
        // 銀行の明細がなくても、支払日から10日より多くたてば支払い済みとみなす
        assertEquals(300L, debts(tx, "2027-01-08")["見本カード A 太郎"])
    }

    @Test fun fixesCategories() {
        val text = MfParse.TX_HEADER + "\n" + listOf(
            "1,2026/11/01,購入 見本シヨクドウ,-500,見本カード,現金・カード,電子マネー,,0,a1",
            "1,2026/11/02,VISAデビット MIHONMART,-800,見本銀行,現金・カード,カード引き落とし,,0,a2",
            "1,2026/11/03,MIHONMART,-900,見本カード,食費,食料品,,0,a3",
            "1,2026/11/04,見本ネット,-300,見本カード,通信費,情報サービス,,0,a4",
            "1,2026/11/05,ATM 見本,5000,見本銀行,未分類,未分類,,0,a5",
        ).joinToString("\n")
        val rules = Categories.parseRules("""
            パターン,入出金,大項目,中項目,対象
            # 説明の行,,,,
            シヨクドウ,出金,食費,外食,すべて
            ATM,,現金・カード,ATM引き出し,
            見本ネット,出金,日用品,日用品,
        """.trimIndent())
        val out = Categories.apply(MoneyData.parseTransactions(text), rules).associateBy { it.id }
        assertEquals("外食", out.getValue("a1").mid)                 // 決まりで直す
        assertEquals("食料品", out.getValue("a2").mid)               // 同じお店のほかの明細にそろえる
        assertEquals("情報サービス", out.getValue("a4").mid)          // 分類済みは「すべて」のときだけ直す
        assertEquals("現金・カード", out.getValue("a5").big)          // 現金の預け入れは収入にしない
        assertFalse(out.getValue("a5").isIncome)
        assertEquals(Categories.merchant("VISAデビット A MIHONMART"), Categories.merchant("MIHONMART"))
    }

    @Test fun monthlyPlans() {
        val text = Plans.HEADER + "\n" +
            "楽天証券,太郎,見本インデックス・ファンド,50000,楽天カード,\n" +
            "野村確定拠出年金,太郎,見本外国株式DC,19250,給与天引き,\n" +
            "持株会,太郎,見本株式会社,30000,給与天引き,奨励金あり\n" +
            "楽天証券,花子,\"見本ファンド,A\",10000,銀行から,\n" +
            "楽天証券,一郎,見本バランス,5000,証券口座から,\n" +
            "楽天証券,太郎,額のない行,,,\n"
        val l = Plans.parse(text)
        assertEquals(5, l.size)
        assertEquals("見本ファンド,A", l[3].name)
        assertEquals(l, Plans.parse(Plans.write(l)))
        assertEquals(listOf("楽天証券", "持株会", "確定拠出年金"), Plans.byPlace(l).map { it.first })
        assertEquals(listOf("太郎" to 99250L, "花子" to 10000L, "一郎" to 5000L), Plans.byOwner(l))
        // グループで絞る：グループの口座の名前に名義が入っているもの
        assertEquals(listOf("一郎"), Plans.forGroup(l, "子ども", setOf("見本証券 一郎")).map { it.owner })
        assertEquals(3, Plans.forGroup(l, "太郎", setOf("見本銀行 太郎")).size)
    }

    @Test fun plansGroupInThree() {
        val l = listOf(Plans.Plan("見本証券", "太郎", "見本A", 1), Plans.Plan("確定拠出年金", "太郎", "見本DC", 3),
            Plans.Plan("楽天証券", "花子", "見本B", 2), Plans.Plan("持株会", "太郎", "見本株", 4), Plans.Plan("楽天証券のiDeCo", "花子", "見本DC2", 5))
        assertEquals(listOf("楽天証券", "持株会", "確定拠出年金", "見本証券"), Plans.byPlace(l).map { it.first })
        assertEquals(listOf("見本DC2", "見本DC"), Plans.byPlace(l)[2].second.map { it.name })
    }

    @Test fun dayPairSkipsWeekend() {
        fun p(d: String, t: Long) = io.github.barista9409.money.data.HistoryPoint(d, false, t, emptyMap())
        val d = MoneyData("x", listOf(p("2026-12-18", 100), p("2026-12-19", 150), p("2026-12-20", 151)), emptyMap(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals("2026-12-18" to "2026-12-20", d.dayPair!!.let { it.first.date to it.second.date })  // 日曜は金曜と比べる
    }
}
