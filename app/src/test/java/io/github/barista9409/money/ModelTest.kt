package io.github.barista9409.money

import io.github.barista9409.money.data.Csv
import io.github.barista9409.money.data.DataSource
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelTest {
    private val history = """
        日付,区分,合計,預金・現金,株式(現物),投資信託,暗号資産,年金,ポイント
        2025-10,月末,100,50,0,50,0,0,0
        2025-11,月末,110,55,0,55,0,0,0
        2025-12,月末,120,60,0,60,0,0,0
        2026-11,月末,200,100,0,100,0,0,0
        2026-12-14,日次,210,105,0,105,0,0,0
    """.trimIndent()

    private val tx = """
        計算対象,日付,内容,金額（円）,保有金融機関,大項目,中項目,メモ,振替,ID
        1,2026/11/30,"スーパー, 本店",-3000,見本銀行,食費,食料品,,0,a1
        1,2026/11/25,給与,500000,見本銀行,収入,給与,,0,a2
        1,2026/11/20,口座間の移動,-100000,見本銀行,未分類,未分類,,1,a3
        0,2026/11/10,対象外,-999,見本銀行,食費,外食,,0,a4
        1,2026/10/05,カフェ,-500,見本カード,食費,カフェ,"メモ
        改行",0,a5
    """.trimIndent()

    private fun data() = MoneyData(
        snapshot = "2026-12-14", history = MoneyData.parseHistory(history), groups = emptyMap(), members = emptyList(),
        transactions = MoneyData.parseTransactions(tx), holdings = emptyList(), accounts = emptyList(),
        liabilities = MoneyData.parseLiabilities("ID,種類,名称,金融機関,残高\n1,住宅ローン,ローン,見本銀行,50\n"),
        budgets = MoneyData.parseBudgets("大項目,区分,予算\n食費,変動費,5000\n"),
    )

    @Test fun csvQuotesAndNewlines() {
        val rows = Csv.parse("﻿a,b\n\"x,y\",\"line1\nline2\"\n\"he said \"\"hi\"\"\",z\n")
        assertEquals(listOf("x,y", "line1\nline2"), rows[1])
        assertEquals("he said \"hi\"", rows[2][0])
    }

    @Test fun netWorthAndComparisons() {
        val d = data()
        assertEquals(160L, d.netWorth)
        assertEquals("2026-11", d.previousMonthEnd()!!.date)
        assertEquals("2025-11", d.yearAgoMonthEnd()!!.date)
        assertEquals(5, d.chartPoints().size)
    }

    @Test fun monthlyFlowSkipsTransfersAndExcluded() {
        val f = data().monthlyFlow.associateBy { it.month }
        assertEquals(500000L, f.getValue("2026-11").income)
        assertEquals(3000L, f.getValue("2026-11").expense)
        assertEquals(500L, f.getValue("2026-10").expense)
    }

    @Test fun budgetAndSearch() {
        val d = data()
        val b = d.budgetRows("2026-11").single()
        assertEquals(3000L, b.actual); assertEquals(2000L, b.left)
        assertEquals(listOf("a1"), d.search("スーパー", null, null, null).map { it.id })
        assertEquals(listOf("a5"), d.search("", "2026", null, "見本カード").map { it.id })
        assertEquals("すーぱー abc", Text.normalize("スーパー ＡＢＣ"))
    }

    @Test fun latestSnapshot() {
        assertEquals("2027-01-02", DataSource.latestSnapshot(listOf(
            "moneyforward/2026-12-14/asset_history.csv", "moneyforward/2027-01-02/asset_history.csv", "README.md")))
        assertNull(DataSource.latestSnapshot(listOf("README.md")))
    }
}
