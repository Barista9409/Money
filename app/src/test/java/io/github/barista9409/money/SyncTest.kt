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
        assertEquals(listOf("楽天証券", "持株会", "野村確定拠出年金"), Plans.byPlace(l).map { it.first })
        assertEquals(listOf("太郎" to 99250L, "花子" to 10000L, "一郎" to 5000L), Plans.byOwner(l))
        // グループで絞る：グループの口座の名前に名義が入っているもの
        assertEquals(listOf("一郎"), Plans.forGroup(l, "子ども", setOf("見本証券 一郎")).map { it.owner })
        assertEquals(3, Plans.forGroup(l, "太郎", setOf("見本銀行 太郎")).size)
    }

    @Test fun buysAndGuessesFromHoldings() {
        fun h(name: String, value: Long, cost: Long, inst: String, kind: String = "投資信託") =
            io.github.barista9409.money.data.Holding("x", kind, name, value, value - cost, inst)
        val hist = listOf(
            "2026-10-01" to listOf(h("見本インデックス(愛称)", 1000, 900, "見本証券 太郎"), h("見本DC", 500, 400, "", "年金")),
            "2026-10-26" to listOf(h("見本インデックス(愛称)", 1500, 900, "見本証券 太郎"), h("見本DC", 600, 400, "", "年金")),
            "2026-10-27" to listOf(h("見本インデックス", 52000, 50900, "見本証券 太郎"), h("見本DC", 20600, 20400, "", "年金")),
            "2026-11-27" to listOf(h("見本インデックス", 104000, 100900, "見本証券 太郎"), h("見本DC", 40000, 40400, "", "年金"),
                h("見本新ファンド", 30000, 30000, "見本証券 太郎"), h("見本バランス", 9000, 9000, "見本証券 花子")),
        )
        val b = Plans.buys(hist)
        assertEquals(listOf(50000L, 20000L, 50000L, 20000L, 30000L), b.map { it.amount })   // 花子の口座は前になかったので数えない
        assertEquals("見本インデックス", b[0].name)
        assertEquals("太郎", b[0].owner); assertEquals("確定拠出年金", b[1].place)
        val g = Plans.guesses(b)
        assertEquals(listOf("見本インデックス" to 50000L, "見本DC" to 20000L, "見本新ファンド" to 30000L), g.map { it.name to it.monthly })
        assertTrue(Plans.guesses(b, "2026-12-01").isEmpty())  // しばらく買っていないものは出さない
        assertEquals("見本全世界", Plans.baseName("見本全世界(オール)(愛称)"))
        assertEquals("見本金", Plans.baseName("見本金(為替なし)(見本金(為替なし))"))
        assertTrue(Plans.planned(listOf(Plans.Plan("確定拠出年金", "太郎", "見本DC", 1)), "", "見本DC"))
    }

    @Test fun dayPairSkipsWeekend() {
        fun p(d: String, t: Long) = io.github.barista9409.money.data.HistoryPoint(d, false, t, emptyMap())
        val d = MoneyData("x", listOf(p("2026-12-18", 100), p("2026-12-19", 150), p("2026-12-20", 151)), emptyMap(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals("2026-12-18" to "2026-12-20", d.dayPair!!.let { it.first.date to it.second.date })  // 日曜は金曜と比べる
    }
}
