package io.github.barista9409.money

import io.github.barista9409.money.data.AccountView
import io.github.barista9409.money.data.Account
import io.github.barista9409.money.data.Balance
import io.github.barista9409.money.data.Budget
import io.github.barista9409.money.data.Business
import io.github.barista9409.money.data.Categories
import io.github.barista9409.money.data.Holding
import io.github.barista9409.money.data.HistoryPoint
import io.github.barista9409.money.data.Insights
import io.github.barista9409.money.data.Items
import io.github.barista9409.money.data.Liability
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.MonthFlow
import io.github.barista9409.money.data.Tx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** 家計と資産の見立て（見本のデータで確かめる） */
class InsightsTest {
    private val today = LocalDate.of(2026, 12, 10)
    private var n = 0
    private fun tx(date: String, content: String, amount: Long, big: String = "食費", mid: String = "食料品", account: String = "見本銀行",
                   transfer: Boolean = false, note: String = "") =
        Tx(date, content, amount, account, big, mid, "", transfer, true, "t${n++}", note)

    private fun hp(date: String, total: Long, cash: Long, fund: Long = 0, stock: Long = 0) =
        HistoryPoint(date, date.length == 7, total, mapOf("預金・現金" to cash, "株式(現物)" to stock, "投資信託" to fund))

    private fun data(
        tx: List<Tx>, history: List<HistoryPoint> = emptyList(), holdings: List<Holding> = emptyList(),
        liabilities: List<Liability> = emptyList(), budgets: List<Budget> = emptyList(), accounts: List<Account> = emptyList(),
    ) = MoneyData("2026-12-10", history, emptyMap(), emptyList(), tx.sortedByDescending { it.date }, holdings, accounts, liabilities, budgets)

    /** 2025-12〜2026-11 の毎月：給与30万・食費10万・見本動画（サブスク）1,000円 */
    private fun year(): List<Tx> = (0 until 12).flatMap { i ->
        val ym = YearMonth.of(2025, 12).plusMonths(i.toLong())
        val d = "%04d/%02d".format(ym.year, ym.monthValue)
        listOf(
            tx("$d/25", "給与", 300_000, "収入", "給与"),
            tx("$d/05", "見本スーパー", -100_000),
            tx("$d/15", "ミホンドウガ 0$i", -1_000, "通信費", "情報サービス", account = "見本カード"),
        )
    }

    @Test fun emergencyAndSavingsRate() {
        val d = data(year(), history = listOf(hp("2026-12-09", 1_000_000, 650_000)))
        val e = Insights.emergency(d, today)!!
        assertEquals(101_000L, e.monthlyLiving)
        assertEquals(650_000.0 / 101_000, e.months, 1e-9)
        val r = Insights.savingsRate(Insights.completeFlows(d, today, 12))!!
        assertEquals(199_000.0 / 300_000, r, 1e-9)
        // 今月（途中）の明細は平均に入れない
        val more = data(year() + tx("2026/12/01", "見本スーパー", -900_000), history = d.history)
        assertEquals(101_000L, Insights.emergency(more, today)!!.monthlyLiving)
    }

    @Test fun recurringFindsSubscriptions() {
        val r = Insights.recurring(data(year()), today)
        val sub = r.single { it.big == "通信費" }
        assertEquals(1_000L, sub.monthly)
        assertEquals(12_000L, sub.yearly)
        assertEquals(12, sub.months)
        // 「ミホンドウガ 03」のような番号の違いは同じ支払いとみなす
        assertEquals(Insights.payKey("ミホンドウガ 01"), Insights.payKey("ミホンドウガ 11"))
    }

    @Test fun loanPayoff() {
        val pays = (1..6).map { tx("2026/%02d/27".format(it + 4), "ご返済 ジユウタクローン", -100_000, "住宅", "ローン返済") }
        val d = data(pays, liabilities = listOf(Liability("1", "住宅ローン", "見本ローン", "見本銀行", 1_250_000)))
        val l = Insights.loan(d, today)!!
        assertEquals(100_000L, l.monthly)
        assertEquals(13, l.monthsLeft)
        assertEquals(YearMonth.of(2028, 1), l.payoff)
        assertEquals(600_000L, l.paidTotal)
        assertNull(Insights.loan(data(pays), today))
    }

    @Test fun allocationAgainstTargets() {
        val d = data(emptyList(), history = listOf(hp("2026-12-09", 1_000, 700, fund = 300)))
        val rows = Insights.allocation(d, mapOf("預金・現金" to 40, "投資信託" to 60)).associateBy { it.kind }
        assertEquals(0.7, rows.getValue("預金・現金").share, 1e-9)
        assertEquals(-300L, rows.getValue("預金・現金").move)
        assertEquals(300L, rows.getValue("投資信託").move)
        assertNull(Insights.allocation(d, emptyMap()).first().target)
    }

    @Test fun attributionSplitsContributionAndGain() {
        val history = listOf(hp("2026-10", 1_000, 500, fund = 500), hp("2026-11", 1_300, 400, fund = 900))
        val t = listOf(
            tx("2026/11/02", "ミホンシヨウケン", -100, "未分類", "未分類", transfer = true, note = "口座間の移動（見本銀行→見本証券）"),
            tx("2026/11/02", "入金", 100, "未分類", "未分類", account = "見本証券", transfer = true, note = "口座間の移動（見本銀行→見本証券）"),
            tx("2026/11/20", "楽天証券 投信積立", -50, "未分類", "未分類", account = "見本カード"),
        )
        val d = data(t, history = history, accounts = listOf(Account("見本証券", "証券", 900, "")))
        val a = Insights.attribution(d).single()
        assertEquals("2026-11", a.month)
        assertEquals(400L, a.change)
        assertEquals(150L, a.contribution)
        assertEquals(250L, a.gain)
    }

    @Test fun profitRateAndConcentration() {
        assertEquals(0.25, Insights.profitRate(Holding("1", "投資信託", "見本ファンド", 125, 25, "見本証券 太郎"))!!, 1e-9)
        assertNull(Insights.profitRate(Holding("2", "預金・現金", "普通預金", 100, null, "見本銀行")))
        val d = data(emptyList(), history = listOf(hp("2026-12-09", 1_000, 300, stock = 700)), holdings = listOf(
            Holding("1", "株式(現物)", "見本工業", 200, 50, "見本証券 太郎"),
            Holding("2", "株式(現物)", "見本工業", 100, 10, "見本証券 花子"),
            Holding("3", "株式(現物)", "見本食品", 50, 0, "見本証券 花子"),
        ))
        val w = Insights.concentration(d)
        assertEquals(listOf("見本工業"), w.filter { it.what == "個別株" }.map { it.label })
        assertTrue(w.none { it.what == "金融機関" })  // 350/1000 は50%以下
        assertEquals("見本証券", Insights.company("見本証券 花子"))
    }

    @Test fun accountClasses() {
        val d = data(emptyList(), holdings = listOf(
            Holding("1", "年金", "見本DCファンド", 300, 30, "確定拠出年金"),
            Holding("2", "株式(現物)", "見本工業", 200, 50, "見本持株会"),
            Holding("3", "投資信託", "見本ファンド", 100, -10, "見本証券 太郎"),
            Holding("4", "預金・現金", "普通預金", 999, null, "見本銀行"),
        ))
        val c = Insights.accountClasses(d)
        assertEquals(listOf("確定拠出年金", "持株会", "見本証券 太郎"), c.map { it.label })
        assertEquals(-10L, c.last().profit)
    }

    @Test fun projectionAndBudgetView() {
        assertEquals(listOf(1_000L, 2_200L), Insights.project(1_000, 100, 0.0, 1))
        val p = Insights.project(1_000_000, 0, 0.05, 2)
        assertEquals(1_102_500.0, p[2].toDouble(), 2.0)
        val d = data(listOf(tx("2026/12/03", "見本スーパー", -30_000), tx("2026/12/05", "見本家賃", -80_000, "住宅", "家賃")),
            budgets = listOf(Budget("食費", "変動費", 52_000), Budget("住宅", "固定費", 80_000)))
        val v = Insights.budgetView(d, today)!!
        // 固定費は別にして、残りに入れない
        assertEquals(listOf("食費"), v.within.map { it.big }); assertEquals(listOf("住宅" to 80_000L), v.fixed.map { it.big to it.actual }); assertTrue(v.over.isEmpty()); assertTrue(v.unplanned.isEmpty())
        assertEquals(22_000L, v.left)
        // 予算を超えた項目は超えた額の多い順。予算が0円の項目と予算のない項目は合計に入れない
        val w = Insights.budgetView(d.copy(budgets = listOf(Budget("食費", "変動費", 10_000), Budget("住宅", "固定費", 0))), today)!!
        assertEquals(listOf("食費"), w.over.map { it.big }); assertEquals(listOf("住宅" to 80_000L), w.unplanned.map { it.big to it.actual })
        assertEquals(-20_000L, w.left)
        assertNull(Insights.budgetView(data(emptyList()), today))
    }

    @Test fun expenseByKind() {
        val d = data(listOf(tx("2026/12/03", "見本スーパー", -300), tx("2026/12/05", "見本家賃", -800, "住宅", "家賃"), tx("2026/12/06", "見本チャージ", -50, "現金・カード", "電子マネー")),
            budgets = listOf(Budget("食費", "変動費", 100), Budget("住宅", "固定費", 100)))
        assertEquals(listOf("変動費" to listOf("食費" to 300L), "固定費" to listOf("住宅" to 800L), "その他" to listOf("現金・カード" to 50L)),
            Insights.expenseByKind(d, "2026-12"))
    }

    @Test fun donutLabelsDoNotOverlap() {
        val y = io.github.barista9409.money.ui.labelCenters(listOf(5f, 8f, 50f, 98f, 99f), 10f, 100f)
        assertEquals(listOf(5f, 15f, 50f, 85f, 95f), y)
    }

    @Test fun highlights() {
        val t = year() + tx("2026/11/08", "見本レストラン", -20_000, "食費", "外食")
        val d = data(t, history = listOf(hp("2026-10", 1_000_000, 1_000_000), hp("2026-11", 1_100_000, 1_100_000), hp("2026-12-09", 1_210_000, 1_210_000)))
        val h = Insights.highlights(d, today)
        assertTrue(h.any { it.text == "11月の食費は前の月より +20,000円" && it.good == false })
        assertTrue(h.any { it.text.startsWith("資産は前月末から +110,000円（+10.0%）") && it.good == true })
        assertTrue(h.any { it.text.startsWith("11月の貯蓄率は") })
    }

    @Test fun manualCorrections() {
        val a = tx("2026/11/01", "見本銀行へ", -5_000, "未分類", "未分類")
        val b = tx("2026/11/02", "自動で振替になった", -7_000, "未分類", "未分類", transfer = true, note = "口座間の移動")
        var text = MoneyData.addManualCorrection(null, a, true)
        text = MoneyData.addManualCorrection(text, b, false)
        text = MoneyData.addManualCorrection(text, a, true)  // 同じ明細は1行だけ
        assertEquals(3, text.trim().lines().size)
        val fixed = MoneyData.applyCorrections(listOf(a, b), text).associateBy { it.id }
        assertTrue(fixed.getValue(a.id).transfer)
        assertEquals("手で振替にした", fixed.getValue(a.id).note)
        assertFalse(fixed.getValue(b.id).transfer)
        assertNotNull(fixed.getValue(b.id).note)
    }

    @Test fun expenseMixByBudgetKind() {
        val t = year() + tx("2026/11/20", "見本ATM", -30_000, "現金・カード", "ATM引き出し")
        val d = data(t, budgets = listOf(Budget("食費", "変動費", 100_000), Budget("通信費", "固定費", 2_000)))
        val m = Insights.expenseMix(d, today).associateBy { it.month }
        val nov = m.getValue("2026-11")
        assertEquals(1_000L, nov.fixed)
        assertEquals(100_000L, nov.variable)
        assertEquals(30_000L, nov.other)
        assertEquals((300_000 - 131_000) / 300_000.0, nov.savingsRate!!, 1e-9)
        assertEquals(12, m.size)
    }

    @Test fun securitiesAndMoves() {
        val history = listOf(
            hp("2026-10", 1_950, 1_000, fund = 950),
            hp("2026-11", 2_000, 1_000, fund = 1_000),
            hp("2026-12-01", 2_050, 1_000, fund = 1_050),
            hp("2026-12-08", 2_080, 1_000, fund = 1_080),
            hp("2026-12-09", 2_100, 1_000, fund = 1_100),
        )
        val now = listOf(Holding("1", "投資信託", "見本ファンド", 1_100, 100, "見本証券 太郎", 10))
        val snaps = listOf(
            "2026-11-01" to listOf(Holding("1", "投資信託", "見本ファンド", 600, 40, "見本証券 太郎")),
            "2026-12-08" to listOf(Holding("1", "投資信託", "見本ファンド", 1_080, 90, "見本証券 太郎")),
            "2026-12-09" to now,
        )
        val d = data(emptyList(), history = history, holdings = now).copy(holdingHistory = snaps)
        val s = Insights.securities(d)!!
        assertEquals(1_100L, s.value); assertEquals(1_000L, s.cost); assertEquals(0.1, s.rate!!, 1e-9); assertEquals(10L, s.dayChange)
        val c = s.changes.toMap()
        assertEquals(20L, c["前日"]); assertEquals(50L, c["1週間"]); assertEquals(150L, c["1か月"])  // 1か月前（11/9）以前でいちばん近いのは10月末
        val m = Insights.holdingMoves(d).single()
        assertEquals("2026-12-08", m.prevDate); assertEquals(10L, m.prevMove)
        assertEquals("2026-11-01", m.monthDate); assertEquals(60L, m.monthMove)  // 買い増しの分（評価額 +500）は入らない
        // 今月より前は月末の点でつなぎ、長い期間では日ごとの点を1週間おきに間引く（12/01・12/09 が残る）
        assertEquals(listOf("2026-10", "2026-11", "2026-12-01", "2026-12-09"), Insights.securitiesTrend(d, 90).map { it.first })
        assertEquals(listOf("2026-11", "2026-12-01", "2026-12-08", "2026-12-09"), Insights.securitiesTrend(d, 30).map { it.first })
    }

    @Test fun holdingSnapshotsAndDayChange() {
        val all = mapOf("moneyforward/2026-12-14/holdings.csv" to "a", "moneyforward/2026-12-15/holdings.csv" to "b", "moneyforward/2026-12-15/accounts.csv" to "c")
        assertEquals(mapOf("history/holdings/2026-12-14.csv" to "a", "history/holdings/2026-12-15.csv" to "b"),
            io.github.barista9409.money.data.DataSource.holdingSnapshots(all))
        val h = MoneyData.parseHoldings("ID,種類,名称,評価額,評価損益,保有金融機関,前日比\n1,投資信託,見本,100,10,見本証券,-3\n2,投資信託,見本2,50,,見本証券,\n")
        assertEquals(-3L, h[0].dayChange); assertNull(h[1].dayChange)
    }

    @Test fun securityGroupsAndRisk() {
        assertEquals(Insights.Style.INDEX, Insights.style("投資信託", "見本・全世界株式インデックス・ファンド"))
        assertEquals(Insights.Style.BALANCE, Insights.style("投資信託", "見本 バランス(8資産均等型)"))
        assertEquals(Insights.Style.BOND, Insights.style("年金", "見本DC新興国債・現地インデF"))
        assertEquals(Insights.Style.EMERGING, Insights.style("年金", "見本インデックスエマ株DC"))
        assertEquals(Insights.Style.GOLD, Insights.style("株式(現物)", "見本純金上場信託"))
        assertEquals(Insights.Style.STOCK, Insights.style("株式(現物)", "見本工業"))
        assertEquals(Insights.Style.ACTIVE, Insights.style("投資信託", "見本厳選投資ファンド"))
        assertEquals(Insights.Style.LEVERAGE, Insights.style("投資信託", "見本ブル3倍"))
        assertEquals(Insights.Style.CRYPTO, Insights.style("暗号資産", "ビットコイン"))

        val holdings = listOf(
            Holding("1", "投資信託", "見本 全世界株式インデックス", 300, 100, "見本証券 太郎"),
            Holding("2", "投資信託", "見本 全世界株式インデックス", 200, 50, "見本証券 花子"),
            Holding("3", "株式(現物)", "見本工業", 150, 50, "見本持株会"),
            Holding("4", "預金・現金", "普通預金", 350, null, "見本銀行"),
        )
        val d = data(emptyList(), history = listOf(hp("2026-12-09", 1_000, 350, fund = 500, stock = 150)), holdings = holdings)
        val g = Insights.securityGroups(d)
        assertEquals(2, g.size)
        val fund = g[0]
        assertEquals(500L, fund.value); assertEquals(150L, fund.profit); assertEquals(2, fund.items.size)
        assertEquals(150.0 / 350, fund.rate!!, 1e-9)
        assertEquals(0, fund.risk.level)
        val stock = g[1]
        assertEquals(0.15, stock.share, 1e-9)
        assertEquals(2, stock.risk.level)  // 個別株1社で資産の10%超
        assertTrue(stock.risk.reasons.any { it.contains("持株会") })
        assertEquals(1, Insights.risk(Insights.Style.STOCK, 0.06, 0.0).level)
        assertEquals(0, Insights.risk(Insights.Style.STOCK, 0.02, 0.1).level)
        assertEquals(1, Insights.risk(Insights.Style.ACTIVE, 0.05, 0.1).level)
        assertEquals(2, Insights.risk(Insights.Style.LEVERAGE, 0.01, 0.1).level)
        assertEquals(2, Insights.risk(Insights.Style.CRYPTO, 0.06, 0.1).level)
        assertEquals(1, Insights.risk(Insights.Style.GOLD, 0.2, 0.1).level)
    }

    @Test fun groupsFilterAllTabs() {
        val G = io.github.barista9409.money.data.Groups
        val members = listOf(
            io.github.barista9409.money.data.Member("見本G", "見本銀行 太郎", "普通"),
            io.github.barista9409.money.data.Member("見本G", "確定拠出年金（太郎）", ""),
            io.github.barista9409.money.data.Member("見本G", "見本持株WEB(説明) 見本証券 太郎", ""),
        )
        val accounts = listOf(Account("見本銀行 太郎", "銀行", 100, ""), Account("見本銀行 花子", "銀行", 200, ""),
            Account("確定拠出年金(太郎)", "年金", 50, ""), Account("見本持株WEB", "証券", 30, ""))
        val holdings = listOf(
            Holding("1", "預金・現金", "普通", 100, null, "見本銀行 太郎"),
            Holding("2", "預金・現金", "普通", 200, null, "見本銀行 花子"),
            Holding("3", "年金", "見本DCファンド", 50, 5, "確定拠出年金"),
        )
        val tx = listOf(tx("2026/11/05", "見本スーパー", -10, account = "見本銀行 太郎"), tx("2026/11/06", "見本スーパー", -20, account = "見本銀行 花子"))
        val d = MoneyData("2026-12-10", listOf(hp("2026-12-09", 350, 300)), mapOf("見本G" to listOf(hp("2026-10", 120, 100))), members,
            tx, holdings, accounts, emptyList(), emptyList(),
            holdingHistory = listOf("2026-11-30" to holdings, "2026-12-09" to holdings))
        val gs = G.of(d)
        assertEquals(listOf("見本銀行 太郎", "確定拠出年金(太郎)", "見本持株WEB"), gs["見本G"])
        val v = G.apply(d, "見本G", gs.getValue("見本G").toSet())
        assertEquals("見本G", v.group)
        assertEquals(listOf("見本銀行 太郎"), v.transactions.map { it.account })
        assertEquals(setOf("1", "3"), v.holdings.map { it.id }.toSet())
        assertEquals(50L, v.holdings.single { it.id == "3" }.value)  // 年金の口座は太郎の分だけなので、全部入る
        // マネーフォワードの推移（10月末）＋同期した日の保有資産（11月末・12/9）
        assertEquals(listOf("2026-10", "2026-11-30", "2026-11", "2026-12-09"), v.history.map { it.date })
        assertEquals(150L, v.latest!!.total)
        // 口座を変えたら、マネーフォワードの推移は使わない
        assertEquals(listOf("2026-11-30", "2026-11", "2026-12-09"), G.apply(d, "見本G", setOf("見本銀行 太郎")).history.map { it.date })
        // 持ち主の付かない「確定拠出年金」は、口座の残高の比で分ける
        val two = d.copy(accounts = accounts + Account("確定拠出年金(花子)", "年金", 150, ""))
        val h3 = G.holdingsOf(two, setOf("確定拠出年金(太郎)")).single()
        assertEquals(13L, h3.value); assertEquals(1L, h3.profit)
        // 書いて読むと同じ
        val text = G.write(mapOf("A" to listOf("見本銀行 太郎", "見本銀行 花子"), "B" to listOf("見本持株WEB")))
        assertEquals(mapOf("A" to listOf("見本銀行 太郎", "見本銀行 花子"), "B" to listOf("見本持株WEB")), G.parse(text))
        assertNull(Insights.budgetView(v, today))
    }

    @Test fun manualLoans() {
        val text = MoneyData.writeManualLiabilities(listOf(Liability("m", "ローン", "見本ローン", "見本銀行 太郎", 1_200_000, manual = true, asOf = "2026-12-01", payee = "ミホンヘンサイ")))
        val manual = MoneyData.parseManualLiabilities(text)
        assertEquals(1_200_000L, manual.single().balance); assertTrue(manual.single().manual); assertEquals("ミホンヘンサイ", manual.single().payee)
        val pays = (1..11).flatMap { m ->
            val mm = "%02d".format(m)
            listOf(tx("2026/$mm/10", "ミホンヘンサイ", -100_000, "住宅", "住宅", account = "見本銀行 太郎"),
                tx("2026/$mm/27", "ご返済 見本", -50_000, "住宅", "ローン返済"))
        }
        val d = data(pays, liabilities = listOf(Liability("1", "住宅ローン", "見本住宅ローン", "見本銀行", 600_000)) + manual)
        val each = Insights.loans(d, today)
        assertEquals(listOf(50_000L, 100_000L), each.map { it.monthly })
        assertEquals(listOf(12, 12), each.map { it.monthsLeft })
        val all = Insights.loan(d, today)!!
        assertEquals(1_800_000L, all.balance); assertEquals(150_000L, all.monthly)
        assertEquals(1_800_000L, d.totalDebt)
    }

    @Test fun accountBalanceFromTransactions() {
        val tx = listOf(tx("2026/12/01", "見本給与", 300_000), tx("2026/12/03", "見本スーパー", -5_000), tx("2026/12/06", "見本後払い", -1_000))
        val now = listOf(Holding("1", "預金・現金", "普通預金", 1_000_000, null, "見本銀行"))
        val a = Account("見本銀行", "銀行", 900_000, "")
        val d = data(tx, holdings = now, accounts = listOf(a)).copy(holdingHistory = listOf("2026-12-05" to now))
        val s = AccountView.balanceSeries(d, a).toMap()
        // 12/05 の残高から戻す。12/06 の明細は取得日より後なので入っていない
        assertEquals(1_000_000L, s["2026-12-05"]); assertEquals(1_000_000L, s["2026-12-03"]); assertEquals(1_005_000L, s["2026-12-02"])
        assertEquals(1_005_000L, s["2026-12-01"]); assertEquals(705_000L, s["2026-11-30"]); assertEquals(null, s["2026-12-06"])
        assertEquals(listOf(0L, 6_000L), AccountView.monthly(tx, false, 2).map { it.second })
    }

    @Test fun pensionHoldingsByBalance() {
        // 年金の銘柄には金融機関がない。口座一覧の残高と合う組み合わせで、どの口座のものかを決める
        fun p(name: String, v: Long) = Holding("1", "年金", name, v, 0, "")
        val accs = listOf(Account("見本年金(太郎)", "年金", 300, ""), Account("見本年金(花子)", "年金", 95, ""))
        val then = listOf(p("見本DC国内", 100), p("見本DC外国", 200), p("見本DC金", 60), p("見本DC新興国", 40), p("手数料", -5))
        val now = listOf(p("見本DC国内", 110), p("見本DC外国", 220), p("見本DC金", 70), p("見本DC新興国", 50))
        val d = data(emptyList(), holdings = now, accounts = accs).copy(holdingHistory = listOf("2026-12-01" to then, "2026-12-05" to now))
        assertEquals(listOf("見本DC国内", "見本DC外国"), AccountView.holdingsOf(d, "見本年金(太郎)").map { it.name })
        assertEquals(120L, AccountView.balance(d, accs[1]))
        assertEquals(listOf("2026-12-01" to 300L, "2026-12-05" to 330L), AccountView.series(d, "見本年金(太郎)"))
    }

    @Test fun removedAccountsAndPensionTotal() {
        val now = listOf(Holding("1", "預金・現金", "普通預金", 100, null, "見本銀行"))
        val accs = listOf(Account("見本銀行", "銀行", 100, ""), Account("消した銀行", "銀行", 0, ""), Account("明細だけ銀行", "銀行", 5, ""))
        val tx = listOf(tx("2026/12/01", "見本", -1, account = "明細だけ銀行"), tx("2026/08/01", "見本", -1, account = "消した銀行"))
        val d = data(tx, holdings = now, accounts = accs).copy(holdingHistory = listOf("2026-12-05" to now))
        assertEquals(listOf("見本銀行", "明細だけ銀行"), d.accountGroups.flatMap { it.second }.map { it.name })
        val h = listOf(HistoryPoint("2026-10", true, 0, mapOf("年金" to 10)), HistoryPoint("2026-11", true, 0, mapOf("年金" to 20)),
            HistoryPoint("2026-12", true, 0, mapOf("年金" to 99)), HistoryPoint("2026-12-01", false, 0, mapOf("年金" to 21)))
        assertEquals(listOf("2026-10-31" to 10L, "2026-11-30" to 20L, "2026-12-01" to 21L), AccountView.pensionTotal(data(emptyList(), history = h)))
    }

    @Test fun businessIsSeparatedFromHousehold() {
        val src = listOf(
            tx("2026/12/01", "見本文具", -1_000, "日用品", "日用品"),
            tx("2026/12/02", "見本商店", -5_000, "日用品", "日用品"),
            tx("2026/12/03", "見本振込", -700, "その他", "事業経費"),
            tx("2026/12/04", "見本電車", -300, "その他", "事業経費"),
            tx("2026/12/05", "見本スーパー", -2_000),
        )
        val csv = "ID,事業費,科目\n${src[0].id},1000,消耗品費\n${src[1].id},4000,材料費\n${src[2].id},0,事業主貸\n"
        val t = Business.apply(src, csv)
        // 1つの明細に両方が入っているときは分ける。合計は変わらない
        assertEquals(6, t.size)
        assertEquals(src.sumOf { it.amount }, t.sumOf { it.amount })
        assertEquals(t.size, t.map { it.id }.distinct().size)
        assertTrue(t.any { it.id != src[1].id && Business.originalId(it.id) == src[1].id && it.big == "日用品" && it.amount == -1_000L })
        val d = data(t, budgets = listOf(Budget("日用品", "変動費", 3_000)))
        assertEquals(listOf("材料費" to 4_000L, "消耗品費" to 1_000L, "その他" to 300L), d.midBreakdown("2026-12", Business.BIG))
        // 家計費の内訳と予算には事業費を入れない
        assertEquals(3_700L, Insights.expenseByKind(d, "2026-12").sumOf { (_, l) -> l.sumOf { it.second } })
        val b = Insights.budgetView(d, today)!!
        assertEquals(1_000L, b.used)
        assertFalse(b.unplanned.any { it.big == Business.BIG })
        // ファイルがなければ、マネーフォワードの「事業経費」だけを事業費にする
        assertEquals(1_000L, -Business.apply(src, null).filter { it.big == Business.BIG }.sumOf { it.amount })
    }

    @Test fun businessIncomeIsSeparated() {
        val src = listOf(
            tx("2024/12/01", "見本画廊", 50_000, "収入", "事業・副業"),
            tx("2024/12/02", "見本振込", -700, "その他", "事業経費"),
            tx("2026/12/01", "見本画廊", 90_000, "未分類", "未分類"),
            tx("2026/12/02", "見本市役所", 12_000, "収入", "事業・副業"),
            tx("2026/12/03", "見本商店", -5_000, "日用品", "日用品"),
            tx("2026/12/04", "給与", 300_000, "収入", "給与"),
        )
        val csv = "ID,事業費,科目,日付\n${src[2].id},90000,売上高,2026/12/01\n${src[3].id},0,事業主借,2026/12/02\n${src[4].id},5000,消耗品費,2026/12/03\n"
        val d = data(Business.apply(src, csv))
        assertEquals(MonthFlow("2026-12", 90_000, 5_000), d.business.monthFlow("2026-12"))
        assertEquals(MonthFlow("2026-12", 312_000, 0), d.house.monthFlow("2026-12"))
        // 会計ソフトの控えより前は、収入も支出も分けない
        assertEquals(listOf("2026-12"), d.business.months)
        assertEquals(MonthFlow("2024-12", 50_000, 700), d.house.monthFlow("2024-12"))
    }

    @Test fun itemNamesAndCategories() {
        val src = listOf(
            tx("2026/12/01", "見本通販", -1_000, "教養・教育", "書籍"),
            tx("2026/12/02", "見本通販", -2_000, "教養・教育", "書籍"),
            tx("2026/12/03", "見本通販", -3_000, "教養・教育", "書籍"),
        )
        val csv = "ID,大項目,中項目,品名\n${src[0].id},日用品,日用品,\"見本シャンプー, 詰め替え\"\n${src[1].id},,,見本の本\n"
        val t = Items.apply(src, csv)
        assertEquals(listOf("日用品", "教養・教育", "教養・教育"), t.map { it.big })
        assertEquals(listOf("見本シャンプー, 詰め替え", "見本の本", ""), t.map { it.item })
        assertEquals(src, Items.apply(src, null))
        // 品名でも探せる
        assertEquals(1, data(t).search("しゃんぷー", null, null, null).size)
    }

    @Test fun balanceOfSpendingAndSaving() {
        val t = listOf(
            tx("2026/11/25", "給与", 300_000, "収入", "給与"),
            tx("2026/11/10", "見本スーパー", -150_000),
            tx("2026/11/11", "見本材料店", -20_000, Business.BIG, "材料費"),
            tx("2026/11/20", "見本画廊", 80_000, Business.INCOME, "売上高"),
            // 毎月1日の積立が前の月末に落ちた分は、次の月に数える
            tx("2026/10/31", "ミホンシヨウケン (投信積立代金)", -50_000, transfer = true),
            tx("2026/11/30", "ミホンシヨウケン (投信積立代金)", -70_000, transfer = true),
            tx("2026/11/16", "見本証券投信積立", -30_000, account = "見本カード", transfer = true),
            tx("2026/11/26", "キキンレンゴウカイ(カクテイキヨシユツネンキン)", -12_000, transfer = true),
            // 買付は、証券口座から戻ったお金を引いた分だけ
            tx("2026/11/12", "ミホンシヨウケン (国内株式買付代金)", -100_000, transfer = true),
            tx("2026/11/12", "ミホンシヨウケン (自動スイ-プ)", 90_000, transfer = true),
            // 証券口座の側の記録と、ふつうの振替は数えない
            tx("2026/11/16", "投信積立", -30_000, account = "見本証券", transfer = true),
            tx("2026/11/16", "口座間の振込", -40_000, transfer = true),
        )
        val b = Balance.of(data(t), "2026-11")
        // 事業の分は家計に入れない
        assertEquals(listOf(300_000L, 150_000L, 102_000L), listOf(b.income, b.living, b.saving))
        assertEquals(252_000L, b.out)
        assertEquals(48_000L, b.left)
    }

    @Test fun furusatoIsSeparated() {
        val src = listOf(tx("2026/11/20", "見本市フルサトノウゼイ", -30_000, "税・社会保障", "その他税・社会保障"), tx("2026/11/21", "MIHONSHIFURUSATO", -10_000, "現金・カード", "カード引き落とし"))
        val gifts = Categories.apply(src, Categories.parseRules("パターン,入出金,大項目,中項目,対象\nフルサト|FURUSATO,,ふるさと納税,ふるさと納税,すべて\n"))
        val d = data(year() + gifts, budgets = listOf(Budget("食費", "変動費", 100_000)))
        val b = Balance.of(d, "2026-11"); val plain = Balance.of(data(year()), "2026-11")
        // 生活費には入れず、残りからは引く
        assertEquals(plain.living, b.living); assertEquals(40_000L, b.furusato); assertEquals(plain.left - 40_000, b.left)
        assertFalse(Insights.expenseByKind(d, "2026-11").any { (_, l) -> l.any { it.first == Balance.FURUSATO } })
        assertFalse(Insights.budgetView(d, LocalDate.of(2026, 11, 28))!!.unplanned.any { it.big == Balance.FURUSATO })
        val mix = Insights.expenseMix(d, LocalDate.of(2026, 12, 10)).last()
        assertEquals(40_000L, mix.furusato); assertEquals(d.monthFlow("2026-11").expense, mix.expense)
        // 黄金比では目安のない行にし、足すと100%のまま
        val g = Balance.golden(d, LocalDate.of(2026, 12, 10))!!
        assertNull(g.rows.first { it.name == Balance.FURUSATO }.percent)
        assertEquals(g.income, g.rows.sumOf { it.actual })
    }

    @Test fun goldenRatio() {
        assertEquals(100, Balance.IDEALS.sumOf { it.percent })
        assertEquals(setOf("教養・教育", "習いごと・学費"), Balance.IDEALS.first { it.name == "教育費" }.bigs)
        val t = year() + (1..11).map { tx("2026/%02d/05".format(it), "見本材料店", -12_000, Business.BIG, "材料費") }
        val g = Balance.golden(data(t), LocalDate.of(2026, 12, 10))!!
        assertEquals(300_000L, g.income)
        // 項目と貯蓄を足すと100%になる
        assertEquals(g.income, g.rows.sumOf { it.actual })
        val food = g.rows.first { it.name == "食費" }
        assertEquals(100_000L, food.actual)
        assertEquals(100_000L - g.income * 15 / 100, food.diff)
        assertTrue(g.advice.first().contains("届いています"))
    }
}
