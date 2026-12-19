package io.github.barista9409.money.data

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.pow

/**
 * 家計と資産の「見立て」の計算（画面から切り離して、単体テストで確かめられるようにする）。
 * today は今日の日付。今月（と、それより先の月）は途中なので、平均などには入れない。
 */
object Insights {
    /** 運用の資産として数える種類（年金は給与からの掛金が明細に出ないので入れない） */
    val INVEST_KINDS = listOf("株式(現物)", "投資信託", "暗号資産")

    private fun ym(today: LocalDate) = "%04d-%02d".format(today.year, today.monthValue)

    /** 終わった月の収支（古い順）。n が 0 なら全部 */
    fun completeFlows(d: MoneyData, today: LocalDate, n: Int = 0): List<MonthFlow> {
        val cur = ym(today)
        val all = d.monthlyFlow.filter { it.month < cur }
        return if (n > 0) all.takeLast(n) else all
    }

    // ───── 生活防衛資金 ─────

    data class Emergency(val cash: Long, val monthlyLiving: Long, val months: Double)

    /** 預金・現金が、直近1年の月平均の支出の何か月分あるか */
    fun emergency(d: MoneyData, today: LocalDate): Emergency? {
        val cash = d.latest?.parts?.get("預金・現金") ?: return null
        val flows = completeFlows(d, today, 12).filter { it.expense > 0 }
        if (flows.isEmpty()) return null
        val avg = flows.sumOf { it.expense } / flows.size
        if (avg <= 0) return null
        return Emergency(cash, avg, cash.toDouble() / avg)
    }

    // ───── 貯蓄率 ─────

    /** 月ごとの貯蓄率（(収入−支出)÷収入）。収入のない月は除く */
    fun savingsRates(flows: List<MonthFlow>): List<Pair<String, Double>> =
        flows.filter { it.income > 0 }.map { it.month to (it.income - it.expense).toDouble() / it.income }

    /** 期間全体の貯蓄率（合計で割る） */
    fun savingsRate(flows: List<MonthFlow>): Double? {
        val inc = flows.sumOf { it.income }
        if (inc <= 0) return null
        return (inc - flows.sumOf { it.expense }).toDouble() / inc
    }

    // ───── 固定費（毎月の支払い） ─────

    data class Recurring(val name: String, val big: String, val mid: String, val monthly: Long, val yearly: Long, val months: Int, val last: String)

    /** 明細の内容から、日付や番号を除いた「同じ支払い」を見分けるための鍵 */
    fun payKey(content: String): String = Text.normalize(content)
        .replace(Regex("[0-9#*/().:\\-（）＃＊・]+"), " ")
        .replace(Regex("\\s+"), " ").trim()

    private fun spendTx(d: MoneyData, window: Set<String>) = d.transactions.filter {
        it.inTotals && !it.isIncome && it.amount < 0 && it.month in window && it.big != "現金・カード"
    }

    private fun median(v: List<Long>): Long = v.sorted().let { if (it.isEmpty()) 0 else it[it.size / 2] }

    /**
     * 毎月のように同じくらいの額を払っているもの（サブスク・保険・通信費など）。
     * 直近1年（終わった月）のうち6割以上の月にあり、その月の額の多くが中央値の半分〜1.5倍に収まるもの
     */
    fun recurring(d: MoneyData, today: LocalDate): List<Recurring> {
        val months = completeFlows(d, today, 12).map { it.month }
        if (months.size < 4) return emptyList()
        val need = maxOf(4, ceil(months.size * 0.6).toInt())
        return spendTx(d, months.toSet())
            .groupBy { payKey(it.content) + "|" + it.big }
            .filterKeys { !it.startsWith("|") }
            .mapNotNull { (_, list) ->
                val byMonth = list.groupBy { it.month }.mapValues { (_, v) -> v.sumOf { -it.amount } }
                if (byMonth.size < need) return@mapNotNull null
                val m = median(byMonth.values.toList())
                if (m <= 0) return@mapNotNull null
                val steady = byMonth.values.count { it >= m / 2 && it <= m * 3 / 2 }
                if (steady < byMonth.size * 3 / 4) return@mapNotNull null
                val first = list.maxBy { it.date }
                Recurring(first.content, first.big, first.mid, m, byMonth.values.sum() * 12 / months.size, byMonth.size, first.date)
            }
            .sortedByDescending { it.yearly }
    }

    // ───── 年に1回の大きな出費 ─────

    data class Seasonal(val name: String, val big: String, val perYear: Long, val months: List<Int>, val years: Int, val last: String) {
        /** 毎月積み立てておく額 */
        val reserve: Long get() = perYear / 12
    }

    /**
     * 決まった時期（毎年ほぼ同じ月）にだけ払っているもの（税金・年払いの保険・車検など）。
     * 直近3年の終わった月で、2年以上同じ月に払い（払う月は年に2か月まで）、その時期（前後1か月）に7割以上が集まり、年に1万円以上のもの
     */
    fun seasonal(d: MoneyData, today: LocalDate): List<Seasonal> {
        val months = completeFlows(d, today, 36).map { it.month }
        if (months.size < 13) return emptyList()
        val years = months.size / 12.0
        val monthly = recurring(d, today).map { payKey(it.name) + "|" + it.big }.toSet()
        return spendTx(d, months.toSet())
            .groupBy { payKey(it.content) + "|" + it.big }
            .filterKeys { !it.startsWith("|") && it !in monthly }
            .mapNotNull { (_, list) ->
                val byMonth = list.groupBy { it.month }.mapValues { (_, v) -> v.sumOf { -it.amount } }
                val yearsSeen = byMonth.keys.map { it.take(4) }.toSet()
                if (yearsSeen.size < 2 || byMonth.size > yearsSeen.size * 2) return@mapNotNull null
                // 月（1〜12）ごとに、払った年の数。前後1か月も同じ時期とみなす
                val counts = (1..12).associateWith { c ->
                    byMonth.keys.filter { k -> val m = k.takeLast(2).toInt(); m == c || (m % 12) + 1 == c || (c % 12) + 1 == m }
                        .map { it.take(4) }.toSet().size
                }
                val peak = counts.filterValues { it >= 2 }.keys
                if (peak.isEmpty()) return@mapNotNull null
                val total = byMonth.values.sum()
                val inPeak = byMonth.filterKeys { it.takeLast(2).toInt() in peak }.values.sum()
                if (inPeak < total * 0.7) return@mapNotNull null
                val perYear = (total / years).toLong()
                if (perYear < 10_000) return@mapNotNull null
                // いつもの月：ちょうどその月に2年以上払っている月
                val usual = byMonth.keys.groupBy { it.takeLast(2).toInt() }.filterValues { ks -> ks.map { it.take(4) }.toSet().size >= 2 }.keys.sorted()
                if (usual.isEmpty()) return@mapNotNull null
                val first = list.maxBy { it.date }
                Seasonal(first.content, first.big, perYear, usual, yearsSeen.size, first.date)
            }
            .sortedByDescending { it.perYear }
            .take(30)
    }

    // ───── ローン ─────

    data class Loan(val balance: Long, val monthly: Long, val monthsLeft: Int, val payoff: YearMonth, val paidTotal: Long, val since: String,
                    val yearly: List<Pair<String, Long>>)

    /** 住宅ローンなどの残高と、明細の「ローン返済」から、完済までの目安（利息は考えない） */
    fun loan(d: MoneyData, today: LocalDate): Loan? {
        val balance = d.liabilities.filter { it.kind.contains("ローン") }.sumOf { it.balance }
        if (balance <= 0) return null
        val pays = d.transactions.filter { it.mid == "ローン返済" && it.amount < 0 }
        if (pays.isEmpty()) return null
        val byMonth = pays.groupBy { it.month }.mapValues { (_, v) -> v.sumOf { -it.amount } }.toSortedMap()
        val monthly = median(byMonth.values.toList().takeLast(6))
        if (monthly <= 0) return null
        val left = ceil(balance.toDouble() / monthly).toInt()
        val yearly = pays.groupBy { it.date.take(4) }.map { (y, v) -> y to v.sumOf { -it.amount } }.sortedBy { it.first }
        return Loan(balance, monthly, left, YearMonth.from(today).plusMonths(left.toLong()), pays.sumOf { -it.amount },
            byMonth.firstKey(), yearly)
    }

    // ───── 資産配分 ─────

    data class AllocRow(val kind: String, val value: Long, val share: Double, val target: Double?, val move: Long?)

    /** 今の資産の配分と、目標（％）とのずれ。move は目標に戻すのに足す額（マイナスは減らす額） */
    fun allocation(d: MoneyData, targets: Map<String, Int>): List<AllocRow> {
        val last = d.latest ?: return emptyList()
        val total = last.total.takeIf { it > 0 } ?: return emptyList()
        val hasTarget = targets.values.sum() > 0
        return KINDS.mapNotNull { k ->
            val v = last.parts[k] ?: 0
            val t = targets[k]?.takeIf { hasTarget }?.div(100.0)
            if (v == 0L && (t ?: 0.0) == 0.0) return@mapNotNull null
            AllocRow(k, v, v.toDouble() / total, t, t?.let { (it * total).toLong() - v })
        }
    }

    // ───── 入金と運用の成果 ─────

    data class Attribution(val month: String, val change: Long, val contribution: Long) {
        val gain: Long get() = change - contribution
    }

    private val PAIR = Regex("口座間の移動（(.*)→(.*)）")

    /** 証券・暗号資産の口座の名前（口座一覧の種別と、保有資産の金融機関から） */
    fun investAccounts(d: MoneyData): Set<String> =
        (d.accounts.filter { it.type == "証券" || it.type == "暗号資産" }.map { it.name } +
            d.holdings.filter { it.kind in INVEST_KINDS }.map { it.institution }).filter { it.isNotBlank() }.toSet()

    /** 月ごとの、証券・暗号資産口座への入金（出金はマイナス）。銀行・カード側の明細から数える */
    fun contributions(d: MoneyData): Map<String, Long> {
        val inv = investAccounts(d)
        val out = HashMap<String, Long>()
        for (t in d.transactions) {
            if (t.account in inv) continue
            val pair = PAIR.find(t.note)
            val hit = Transfers.isInvest(t.content) || t.note.startsWith("証券・暗号資産") ||
                (pair != null && (pair.groupValues[1] in inv || pair.groupValues[2] in inv))
            if (hit) out[t.month] = (out[t.month] ?: 0) - t.amount
        }
        return out
    }

    /** 運用の資産（株式・投資信託・暗号資産）の月ごとの増減を、入金と運用の成果に分ける */
    fun attribution(d: MoneyData): List<Attribution> {
        val pts = d.chartPoints()
        if (pts.size < 2) return emptyList()
        val c = contributions(d)
        fun v(p: HistoryPoint) = INVEST_KINDS.sumOf { p.parts[it] ?: 0L }
        return pts.zipWithNext { a, b ->
            val m = b.date.take(7)
            Attribution(m, v(b) - v(a), c[m] ?: 0L)
        }
    }

    // ───── 保有資産 ─────

    /** 損益率（評価損益 ÷ 取得額）。取得額が分からなければ null */
    fun profitRate(h: Holding): Double? {
        val p = h.profit ?: return null
        val cost = h.value - p
        return if (cost > 0) p.toDouble() / cost else null
    }

    data class Concentration(val label: String, val value: Long, val share: Double, val limit: Double, val what: String)

    const val STOCK_LIMIT = 0.10
    const val COMPANY_LIMIT = 0.50

    /** かたよりの警告：個別株の1銘柄が資産総額の10％超、1つの金融機関（会社）が50％超 */
    fun concentration(d: MoneyData): List<Concentration> {
        val total = d.latest?.total?.takeIf { it > 0 } ?: return emptyList()
        val out = mutableListOf<Concentration>()
        d.holdings.filter { it.kind == "株式(現物)" }.groupBy { it.name }.forEach { (name, v) ->
            val s = v.sumOf { it.value }
            if (s > total * STOCK_LIMIT) out += Concentration(name, s, s.toDouble() / total, STOCK_LIMIT, "個別株")
        }
        d.holdings.filter { it.institution.isNotBlank() }.groupBy { company(it.institution) }.forEach { (c, v) ->
            val s = v.sumOf { it.value }
            if (s > total * COMPANY_LIMIT) out += Concentration(c, s, s.toDouble() / total, COMPANY_LIMIT, "金融機関")
        }
        return out.sortedByDescending { it.share }
    }

    /** 「楽天証券 見本」→「楽天証券」（持ち主の名前を除いた会社名） */
    fun company(institution: String): String = institution.trim().substringBefore(' ').substringBefore('　')

    data class AccountClass(val label: String, val note: String, val value: Long, val profit: Long?, val items: Int)

    /**
     * 運用の資産を、制度・口座ごとにまとめる（確定拠出年金・持株会・証券口座）。
     * マネーフォワードのデータには NISA と課税口座の区別がないので、証券口座は口座（持ち主）ごとに分ける
     */
    fun accountClasses(d: MoneyData): List<AccountClass> {
        val inv = d.holdings.filter { it.kind in INVEST_KINDS || it.kind == "年金" }
        fun cls(h: Holding): Pair<String, String> = when {
            h.kind == "年金" || h.institution.contains("確定拠出") -> "確定拠出年金" to "運用益が非課税"
            h.institution.contains("持株") -> "持株会" to "給与からの積立"
            else -> h.institution.ifBlank { "その他" } to "証券口座"
        }
        return inv.groupBy { cls(it) }.map { (k, v) ->
            val profits = v.mapNotNull { it.profit }
            AccountClass(k.first, k.second, v.sumOf { it.value }, if (profits.isEmpty()) null else profits.sum(), v.size)
        }.sortedByDescending { it.value }
    }

    // ───── 固定費・変動費の推移 ─────

    /** 月ごとの支出を、予算の区分（固定費・変動費）で分けたもの。予算のない項目（現金・カード、特別な支出など）は other */
    data class ExpenseMix(val month: String, val income: Long, val fixed: Long, val variable: Long, val other: Long) {
        val expense: Long get() = fixed + variable + other
        val savingsRate: Double? get() = if (income > 0) (income - expense).toDouble() / income else null
    }

    fun expenseMix(d: MoneyData, today: LocalDate, n: Int = 0): List<ExpenseMix> {
        val kindOf = d.budgets.associate { it.big to it.kind }
        val months = completeFlows(d, today, n)
        val want = months.map { it.month }.toSet()
        val m = HashMap<String, LongArray>()
        for (t in d.transactions) {
            if (!t.inTotals || t.isIncome || t.month !in want) continue
            val a = m.getOrPut(t.month) { LongArray(3) }
            when (kindOf[t.big]) { "固定費" -> a[0] += t.spend; "変動費" -> a[1] += t.spend; else -> a[2] += t.spend }
        }
        return months.map { f -> val a = m[f.month] ?: LongArray(3); ExpenseMix(f.month, f.income, a[0], a[1], a[2]) }
    }

    // ───── 有価証券 ─────

    /** 資産推移の点の日付（月末の点はその月の最後の日） */
    private fun dayOf(p: HistoryPoint): LocalDate? = runCatching {
        if (p.monthEnd) YearMonth.parse(p.date).atEndOfMonth() else LocalDate.parse(p.date)
    }.getOrNull()

    data class Securities(val value: Long, val profit: Long?, val dayChange: Long?, val changes: List<Pair<String, Long>>) {
        val cost: Long? get() = profit?.let { value - it }
        val rate: Double? get() = cost?.takeIf { it > 0 }?.let { (profit ?: 0).toDouble() / it }
    }

    /**
     * 有価証券（株式・投資信託・暗号資産）の今の評価と、資産推移から見た前日・1週間・1か月・1年の変化（入金を含む）
     */
    fun securities(d: MoneyData): Securities? {
        val hs = d.holdings.filter { it.kind in INVEST_KINDS }
        if (hs.isEmpty()) return null
        val profits = hs.mapNotNull { it.profit }
        val days = hs.mapNotNull { it.dayChange }
        val last = d.latest
        val changes = mutableListOf<Pair<String, Long>>()
        val lastDay = last?.let(::dayOf)
        if (last != null && lastDay != null) {
            fun v(p: HistoryPoint) = INVEST_KINDS.sumOf { p.parts[it] ?: 0L }
            for ((label, back) in listOf("前日" to 1L, "1週間" to 7L, "1か月" to 30L, "1年" to 365L)) {
                val target = lastDay.minusDays(back)
                val p = d.history.dropLast(1).lastOrNull { q -> dayOf(q)?.let { !it.isAfter(target) } == true } ?: continue
                // 前日は、すぐ前の日次の点があるときだけ
                if (back == 1L && (p.monthEnd || dayOf(p)!!.isBefore(lastDay.minusDays(4)))) continue
                changes += label to (v(last) - v(p))
            }
        }
        return Securities(hs.sumOf { it.value }, if (profits.isEmpty()) null else profits.sum(), if (days.isEmpty()) null else days.sum(), changes)
    }

    /** 有価証券の評価額の推移（日次の点、直近 n 日）。日次がなければ月末の点 */
    fun securitiesTrend(d: MoneyData, days: Long): List<Pair<String, Long>> {
        val last = d.latest?.let(::dayOf) ?: return emptyList()
        val from = last.minusDays(days)
        val pts = d.history.filter { p -> dayOf(p)?.let { !it.isBefore(from) } == true }
        val daily = pts.filter { !it.monthEnd }
        val use = if (daily.size >= 5) daily else pts
        return use.map { p -> p.date to INVEST_KINDS.sumOf { p.parts[it] ?: 0L } }
    }

    /**
     * 銘柄ごとの値動き。評価損益の差を見るので、買い増し・売却の分は入らない（値動きだけ）。
     * prev は前回の取得日、month は1か月以上前でいちばん近い取得日との比較
     */
    data class HoldingMove(val h: Holding, val prevDate: String?, val prevMove: Long?, val monthDate: String?, val monthMove: Long?) {
        val rate: Double? get() = profitRate(h)
    }

    fun holdingMoves(d: MoneyData): List<HoldingMove> {
        val hist = d.holdingHistory
        val latestDate = hist.lastOrNull()?.first
        val older = hist.filter { latestDate == null || it.first < latestDate }
        val monthLimit = latestDate?.let { runCatching { LocalDate.parse(it).minusDays(30).toString() }.getOrNull() }
        val prev = older.lastOrNull()
        val month = monthLimit?.let { lim -> older.lastOrNull { it.first <= lim } }
        fun find(snap: Pair<String, List<Holding>>?, h: Holding) = snap?.second?.firstOrNull { it.key == h.key }
        return d.holdings.filter { it.kind in INVEST_KINDS }.sortedByDescending { it.value }.map { h ->
            val p = find(prev, h); val m = find(month, h)
            HoldingMove(h,
                prev?.first?.takeIf { p != null }, if (p?.profit != null && h.profit != null) h.profit - p.profit else null,
                month?.first?.takeIf { m != null }, if (m?.profit != null && h.profit != null) h.profit - m.profit else null)
        }
    }

    // ───── 将来の見込み ─────

    /** 毎月の積立（直近1年の終わった月の、収入−支出の平均。マイナスなら0） */
    fun monthlySaving(d: MoneyData, today: LocalDate): Long {
        val f = completeFlows(d, today, 12)
        if (f.isEmpty()) return 0
        return (f.sumOf { it.balance } / f.size).coerceAtLeast(0)
    }

    /** 年ごとの資産の見込み（0年目＝今）。毎月 monthly を足し、年利 rate で増える */
    fun project(start: Long, monthly: Long, rate: Double, years: Int): List<Long> {
        val r = (1 + rate).pow(1.0 / 12) - 1
        var v = start.toDouble()
        val out = mutableListOf(start)
        for (y in 1..years) {
            repeat(12) { v = v * (1 + r) + monthly }
            out += v.toLong()
        }
        return out
    }

    // ───── 今月あと使える額 ─────

    /**
     * 今月の変動費（食費・日用品など、日々の使い方で変わる支出）の予算の残りと、今日を含めた残りの日数。
     * 固定費（住宅・保険・通信費など）は引き落とし日が決まっていて日々の使い方では変わらないので、1日あたりの額には入れず別に持つ
     */
    data class Allowance(val budget: Long, val used: Long, val daysLeft: Int, val fixedBudget: Long, val fixedUsed: Long) {
        val left: Long get() = budget - used
        val perDay: Long get() = if (daysLeft > 0) left.coerceAtLeast(0) / daysLeft else 0
    }

    fun allowance(d: MoneyData, today: LocalDate): Allowance? {
        val rows = d.budgetRows(ym(today))
        // 区分が「変動費」の予算だけを使う（区分が書かれていなければ全部を変動費とみなす）
        val variable = rows.filter { it.kind == "変動費" }.ifEmpty { rows.filter { it.kind != "固定費" } }
        val fixed = rows.filter { it.kind == "固定費" }
        val budget = variable.sumOf { it.budget }
        if (budget <= 0) return null
        return Allowance(budget, variable.sumOf { it.actual }, today.lengthOfMonth() - today.dayOfMonth + 1,
            fixed.sumOf { it.budget }, fixed.sumOf { it.actual })
    }

    // ───── ひとことの変化 ─────

    /** good が true なら良い変化、false なら注意、null はどちらでもない */
    data class Highlight(val text: String, val good: Boolean?)

    /** 目立つ変化を2〜4個、文章で（前の月どうしの項目の増減、資産、貯蓄率） */
    fun highlights(d: MoneyData, today: LocalDate): List<Highlight> {
        val out = mutableListOf<Highlight>()
        val flows = completeFlows(d, today)
        val last = flows.lastOrNull()
        val prev = flows.getOrNull(flows.size - 2)
        if (last != null && prev != null) {
            val a = d.expenseByCategory(last.month).toMap()
            val b = d.expenseByCategory(prev.month).toMap()
            // 現金・カード（ATM・チャージ）と未分類は中身が分からないので除く
            val diffs = (a.keys + b.keys).filter { it != "現金・カード" && it != "未分類" }.map { k -> k to (a[k] ?: 0L) - (b[k] ?: 0L) }
                .filter { abs(it.second) >= 5_000 }.sortedByDescending { abs(it.second) }.take(2)
            val lm = last.month.takeLast(2).trimStart('0')
            for ((k, v) in diffs) out += Highlight("${lm}月の${k}は前の月より ${Yen.signed(v)}円", v < 0)
        }
        val now = d.latest
        val pm = d.previousMonthEnd()
        if (now != null && pm != null && pm.total > 0) {
            val c = now.total - pm.total
            val pct = c * 100.0 / pm.total
            out += Highlight("資産は前月末から ${Yen.signed(c)}円（${if (pct >= 0) "+" else "−"}${"%.1f".format(abs(pct))}%）", c >= 0)
        }
        if (last != null) {
            val r = savingsRate(listOf(last))
            val avg = savingsRate(completeFlows(d, today, 12))
            if (r != null && avg != null) {
                val lm = last.month.takeLast(2).trimStart('0')
                out += Highlight("${lm}月の貯蓄率は ${pct(r)}（1年の平均 ${pct(avg)}）", r >= avg)
            }
        }
        return out
    }

    fun pct(r: Double): String = "%.0f%%".format(r * 100)
}
