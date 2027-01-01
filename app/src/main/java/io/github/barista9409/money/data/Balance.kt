package io.github.barista9409.money.data

import java.time.LocalDate
import java.time.YearMonth

/**
 * 家計のその月に「使ったお金」（生活費）と「貯蓄に回したお金」（積立）を合わせ、収入から引いた残りを出す。事業の分は入れない。
 * 積立は自分の口座どうしの移動（振替）なので支出には数えないが、手元から出ていくお金として並べて見る。
 */
object Balance {
    /**
     * ふるさと納税の大項目（Money-data の corrections/categories.csv で付ける）。翌年の税金が減る「税の前払い」なので、
     * 生活費・予算には入れない。手元から出たお金ではあるので、家計の残りと貯蓄率からは引く
     */
    const val FURUSATO = "ふるさと納税"

    /** 決まって積み立てるもの：投資信託・株の積立、iDeCo の掛金 */
    private val STEADY = Regex("積立|ツミタテ|カクテイキヨシユツ|カクテイキョシュツ|確定拠出")
    /** 証券口座とのお金の出し入れ（積立のほかの買付、口座に戻ったお金） */
    private val BROKER = Regex("シ[ヨョ]ウケン|証券")
    private val BUY = Regex("買付")
    private val BACK = Regex("自動スイ|スイープ|出金")

    /** 貯蓄に回した明細。証券口座の側の記録は二重になるので見ない */
    fun isSaving(t: Tx): Boolean = t.transfer && t.amount < 0 && !BROKER.containsMatchIn(t.account) && STEADY.containsMatchIn(t.content)

    /**
     * どの月の積立か。毎月1日の積立は、証券会社への引き落としが前の月の月末（最後の3日）になることがあるので、次の月に数える
     */
    fun savingMonth(t: Tx): String {
        val d = runCatching { LocalDate.parse(t.date.replace('/', '-')) }.getOrNull() ?: return t.month
        val shift = BROKER.containsMatchIn(t.content) && !t.account.contains("カード") && d.dayOfMonth > d.lengthOfMonth() - 3
        return YearMonth.from(if (shift) d.plusMonths(1).withDayOfMonth(1) else d).toString()
    }

    data class Month(
        val month: String, val income: Long,
        /** 生活費（事業費とふるさと納税を除く支出） */
        val living: Long,
        /** 積立の明細（新しい順） */
        val savings: List<Tx>,
        /** 積立のほかに買った額（証券口座から戻ったお金を差し引いた、手元から出た分だけ） */
        val extra: Long,
        val furusato: Long = 0,
    ) {
        val saving: Long get() = savings.sumOf { -it.amount } + extra
        /** 生活費・貯蓄・ふるさと納税を合わせた、手元から出たお金 */
        val out: Long get() = living + saving + furusato
        /** 収入に対する残り。プラスなら黒字、マイナスなら赤字 */
        val left: Long get() = income - out
    }

    fun of(d: MoneyData, month: String): Month = d.balances[month] ?: Month(month, 0, 0, emptyList(), 0)

    /** 全部の月をまとめて計算する（MoneyData.balances から1回だけ呼ぶ） */
    fun all(d: MoneyData): Map<String, Month> {
        val moves = d.transactions.filter { it.transfer }
        val savings = moves.filter(::isSaving).groupBy(::savingMonth)
        val broker = moves.filter { !BROKER.containsMatchIn(it.account) && BROKER.containsMatchIn(it.content) && !isSaving(it) }.groupBy(::savingMonth)
        val flows = d.house.monthlyFlow.associateBy { it.month }
        val gifts = d.house.categoryTrend(FURUSATO).toMap()
        return d.months.associateWith { m ->
            val b = broker[m].orEmpty()
            val bought = b.filter { it.amount < 0 && BUY.containsMatchIn(it.content) }.sumOf { -it.amount }
            val back = b.filter { it.amount > 0 && BACK.containsMatchIn(it.content) }.sumOf { it.amount }
            val gift = gifts[m] ?: 0
            Month(m, flows[m]?.income ?: 0, (flows[m]?.expense ?: 0) - gift, savings[m].orEmpty(), (bought - back).coerceAtLeast(0), gift)
        }
    }

    // ───── 家計の黄金比との比較 ─────

    /** 目安の1行。mids が空なら大項目の全部 */
    class Ideal(val name: String, val percent: Int, val bigs: Set<String>)

    const val SAVE = "貯蓄（残り）"
    const val OTHER = "その他・こづかい"
    const val UNKNOWN = "中身の分からない支出"
    private val UNKNOWN_BIGS = setOf("現金・カード", "未分類")

    /** 子育て世帯（夫婦＋子ども1〜2人）の目安。手取りに対する割合（合計100%） */
    const val IDEAL_SOURCE = "Habitto「家計の支出割合の理想は？」（2026年8月）の子育て世帯の表"
    val IDEALS = listOf(
        Ideal("住居費", 25, setOf("住宅")), Ideal("食費", 15, setOf("食費")), Ideal("水道・光熱費", 6, setOf("水道・光熱費")),
        Ideal("通信費", 5, setOf("通信費")), Ideal("教育費", 5, setOf("教養・教育", "習いごと・学費")), Ideal("保険料", 6, setOf("保険")),
        Ideal("趣味・娯楽費", 2, setOf("趣味・娯楽")), Ideal("被服費", 3, setOf("衣服・美容")), Ideal("交際費", 2, setOf("交際費")),
        Ideal("日用品", 3, setOf("日用品")), Ideal(OTHER, 13, emptySet()), Ideal(SAVE, 15, emptySet()),
    )

    /** actual・ideal は月平均の円。ideal が null なら目安がない */
    data class Compare(val name: String, val percent: Int?, val actual: Long, val ideal: Long?, val share: Double) {
        /** 目安との差（円）。プラスなら目安より多い */
        val diff: Long? get() = ideal?.let { actual - it }
    }

    /** income は月平均の家計の収入（比べるときの100%） */
    data class Golden(val months: Int, val income: Long, val rows: List<Compare>, val advice: List<String>)

    /** 直近 n か月（終わった月）の月平均を、家計の黄金比と比べる。ボーナスのある月とない月をならすため、1年で見る */
    fun golden(all: MoneyData, today: LocalDate, n: Int = 12): Golden? {
        val d = all.house
        val flows = Insights.completeFlows(d, today, n)
        if (flows.isEmpty()) return null
        val want = flows.map { it.month }.toSet()
        val by = d.transactions.filter { it.inTotals && !it.isIncome && it.month in want }.groupBy { it.big }.mapValues { (_, l) -> l.sumOf { it.spend } / flows.size }
        val base = flows.sumOf { it.income } / flows.size
        if (base <= 0) return null
        val named = IDEALS.flatMap { it.bigs }.toSet() + UNKNOWN_BIGS + FURUSATO
        val spent = by.values.sum()
        fun row(name: String, percent: Int?, v: Long) = Compare(name, percent, v, percent?.let { base * it / 100 }, v.toDouble() / base)
        val rows = IDEALS.map { i ->
            row(i.name, i.percent, when (i.name) {
                SAVE -> base - spent
                OTHER -> by.filterKeys { it !in named }.values.sum()
                else -> i.bigs.sumOf { by[it] ?: 0L }
            })
        } + listOfNotNull(by[FURUSATO]?.let { row(FURUSATO, null, it) }) + row(UNKNOWN, null, UNKNOWN_BIGS.sumOf { by[it] ?: 0L })
        return Golden(flows.size, base, rows, advice(rows))
    }

    /** 目安から大きく離れているものを、言葉で（貯蓄 → 多い項目 → 中身の分からない支出） */
    private fun advice(rows: List<Compare>): List<String> {
        val out = mutableListOf<String>()
        val save = rows.first { it.name == SAVE }
        val sd = save.diff ?: 0
        out += if (sd >= 0) "貯蓄は手取りの${Insights.pct(save.share)}で、目安の${save.percent}%に届いています"
        else "貯蓄は手取りの${Insights.pct(save.share)}。目安の${save.percent}%まで、あと月${Yen.yen(-sd)}です"
        rows.filter { it.name != SAVE && (it.diff ?: 0) > 0 && it.share * 100 - (it.percent ?: 0) >= 2 }.sortedByDescending { it.diff }.take(3)
            .forEach { out += "${it.name}は${Insights.pct(it.share)}で、目安の${it.percent}%より月${Yen.yen(it.diff ?: 0)}多めです" }
        rows.firstOrNull { it.name == UNKNOWN }?.takeIf { it.share >= 0.05 }?.let {
            out += "中身の分からない支出（現金・チャージ・カードの引き落とし・未分類）が${Insights.pct(it.share)}あります。その分、ほかの項目は実際より少なく出ています"
        }
        return out
    }
}
