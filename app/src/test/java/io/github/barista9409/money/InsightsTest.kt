package io.github.barista9409.money

import io.github.barista9409.money.data.Account
import io.github.barista9409.money.data.Budget
import io.github.barista9409.money.data.Holding
import io.github.barista9409.money.data.HistoryPoint
import io.github.barista9409.money.data.Insights
import io.github.barista9409.money.data.Liability
import io.github.barista9409.money.data.MoneyData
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

    @Test fun seasonalFindsYearlyPayments() {
        val base = (0 until 36).flatMap { i ->
            val ym = YearMonth.of(2023, 12).plusMonths(i.toLong())
            listOf(tx("%04d/%02d/05".format(ym.year, ym.monthValue), "見本スーパー", -50_000))
        }
        val yearly = listOf(2024, 2025, 2026).map { y -> tx("$y/05/10", "見本市 自動車税", -36_000, "税・社会保障", "自動車税") }
        val s = Insights.seasonal(data(base + yearly), today)
        val car = s.single()
        assertEquals(listOf(5), car.months)
        assertEquals(36_000L, car.perYear)
        assertEquals(3_000L, car.reserve)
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

    @Test fun projectionAndAllowance() {
        assertEquals(listOf(1_000L, 2_200L), Insights.project(1_000, 100, 0.0, 1))
        val p = Insights.project(1_000_000, 0, 0.05, 2)
        assertEquals(1_102_500.0, p[2].toDouble(), 2.0)
        val d = data(listOf(tx("2026/12/03", "見本スーパー", -30_000), tx("2026/12/05", "見本家賃", -80_000, "住宅", "家賃")),
            budgets = listOf(Budget("食費", "変動費", 52_000), Budget("住宅", "固定費", 80_000)))
        val a = Insights.allowance(d, today)!!
        // 固定費（家賃）は1日あたりの額に入れない
        assertEquals(52_000L, a.budget)
        assertEquals(22_000L, a.left)
        assertEquals(80_000L, a.fixedBudget)
        assertEquals(80_000L, a.fixedUsed)
        assertEquals(22, a.daysLeft)
        assertEquals(1_000L, a.perDay)
        assertNull(Insights.allowance(data(emptyList()), today))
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
        assertEquals(5, Insights.securitiesTrend(d, 90).size)  // 日次が少ないので月末の点も使う
    }

    @Test fun holdingSnapshotsAndDayChange() {
        val all = mapOf("moneyforward/2026-12-14/holdings.csv" to "a", "moneyforward/2026-12-15/holdings.csv" to "b", "moneyforward/2026-12-15/accounts.csv" to "c")
        assertEquals(mapOf("history/holdings/2026-12-14.csv" to "a", "history/holdings/2026-12-15.csv" to "b"),
            io.github.barista9409.money.data.DataSource.holdingSnapshots(all))
        val h = MoneyData.parseHoldings("ID,種類,名称,評価額,評価損益,保有金融機関,前日比\n1,投資信託,見本,100,10,見本証券,-3\n2,投資信託,見本2,50,,見本証券,\n")
        assertEquals(-3L, h[0].dayChange); assertNull(h[1].dayChange)
    }
}
