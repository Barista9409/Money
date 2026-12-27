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
                    val yearly: List<Pair<String, Long>>, val name: String = "", val asOf: String = "")

    /** 手で入れたローンの返済の明細か（内容に返済の明細の文字を含み、口座が同じ） */
    fun isPayOf(t: Tx, l: Liability): Boolean =
        l.payee.isNotBlank() && t.amount < 0 && Text.normalize(t.content).contains(Text.normalize(l.payee)) &&
            (l.institution.isBlank() || t.account == l.institution)

    private fun loanOf(name: String, asOf: String, balance: Long, pays: List<Tx>, today: LocalDate): Loan? {
        if (balance <= 0 || pays.isEmpty()) return null
        val byMonth = pays.groupBy { it.month }.mapValues { (_, v) -> v.sumOf { -it.amount } }.toSortedMap()
        val monthly = median(byMonth.values.toList().takeLast(6))
        if (monthly <= 0) return null
        val left = ceil(balance.toDouble() / monthly).toInt()
        val yearly = pays.groupBy { it.date.take(4) }.map { (y, v) -> y to v.sumOf { -it.amount } }.sortedBy { it.first }
        return Loan(balance, monthly, left, YearMonth.from(today).plusMonths(left.toLong()), pays.sumOf { -it.amount },
            byMonth.firstKey(), yearly, name, asOf)
    }

    /**
     * ローンごとの完済の目安（残高 ÷ 毎月の返済。利息は考えない）。
     * マネーフォワードのローンは明細の「ローン返済」、手で入れたローンは返済の明細の内容で返済を見分ける
     */
    fun loans(d: MoneyData, today: LocalDate): List<Loan> {
        val all = d.liabilities.filter { it.kind.contains("ローン") && it.balance > 0 }
        val manual = all.filter { it.manual }
        val out = mutableListOf<Loan>()
        val mf = all.filter { !it.manual }
        if (mf.isNotEmpty()) {
            val pays = d.transactions.filter { t -> t.mid == "ローン返済" && t.amount < 0 && manual.none { isPayOf(t, it) } }
            loanOf(mf.joinToString("・") { it.name }, "", mf.sumOf { it.balance }, pays, today)?.let { out += it }
        }
        manual.forEach { l -> loanOf(l.name, l.asOf, l.balance, d.transactions.filter { isPayOf(it, l) }, today)?.let { out += it } }
        return out
    }

    /** 全部のローンをまとめた完済の目安（いちばん遅いローンの完済） */
    fun loan(d: MoneyData, today: LocalDate): Loan? {
        val l = loans(d, today)
        if (l.size <= 1) return l.firstOrNull()
        val last = l.maxBy { it.payoff }
        return Loan(l.sumOf { it.balance }, l.sumOf { it.monthly }, last.monthsLeft, last.payoff, l.sumOf { it.paidTotal },
            l.minOf { it.since }, l.flatMap { it.yearly }.groupBy { it.first }.map { (y, v) -> y to v.sumOf { it.second } }.sortedBy { it.first }, "合計")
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

    val EXPENSE_KINDS = listOf("変動費", "固定費", "その他")

    /** その月の家計費（事業費を除く支出）を大項目ごとに、予算の区分（変動費・固定費）で分けたもの。区分のない項目は「その他」。支出のない区分は出さない */
    fun expenseByKind(d: MoneyData, month: String): List<Pair<String, List<Pair<String, Long>>>> {
        val kindOf = d.budgets.associate { it.big to it.kind }
        val by = d.expenseByCategory(month).filter { it.first != Business.BIG }.groupBy { (k, _) -> kindOf[k].takeIf { it in EXPENSE_KINDS } ?: "その他" }
        return EXPENSE_KINDS.mapNotNull { k -> by[k]?.let { k to it } }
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
        // 日ごとの記録は今月の分しかないことが多いので、それより前は月末の値でつなぐ（期間を変えても同じ線にならないように）
        val daily = pts.filter { !it.monthEnd }
        val firstDay = daily.minOfOrNull { it.date }
        // 長い期間では日ごとの点を1週間おきに間引き、月末の点と間隔をそろえる（最後の日は残す）
        val thin = if (days > 31) daily.filterIndexed { i, _ -> i % 7 == 0 || i == daily.size - 1 } else daily
        val use = if (firstDay == null) pts else pts.filter { it.monthEnd && it.date < firstDay.take(7) } + thin
        return use.sortedBy { dayOf(it) }.map { p -> p.date to INVEST_KINDS.sumOf { p.parts[it] ?: 0L } }
    }

    /**
     * 銘柄ごとの値動き。評価損益の差を見るので、買い増し・売却の分は入らない（値動きだけ）。
     * prev は前回の取得日、month は1か月以上前でいちばん近い取得日との比較
     */
    data class HoldingMove(val h: Holding, val prevDate: String?, val prevMove: Long?, val monthDate: String?, val monthMove: Long?) {
        val rate: Double? get() = profitRate(h)
    }

    /** 負債のまとまり（クレジットカード・住宅ローン・その他）。残高のあるものだけ */
    fun debtGroups(d: MoneyData): List<Pair<String, List<Liability>>> {
        val order = listOf("クレジットカード", "住宅ローン", "その他")
        return d.liabilities.filter { it.balance != 0L }.groupBy { l ->
            val t = l.kind + " " + l.name
            when {
                t.contains("カード") -> "クレジットカード"
                t.contains("住宅") || l.manual || t.contains("ローン") -> "住宅ローン"
                else -> "その他"
            }
        }.toList().sortedBy { order.indexOf(it.first) }
    }

    fun holdingMoves(d: MoneyData, kinds: List<String> = INVEST_KINDS): List<HoldingMove> {
        val hist = d.holdingHistory
        val latestDate = hist.lastOrNull()?.first
        val older = hist.filter { latestDate == null || it.first < latestDate }
        val monthLimit = latestDate?.let { runCatching { LocalDate.parse(it).minusDays(30).toString() }.getOrNull() }
        val prev = older.lastOrNull()
        val month = monthLimit?.let { lim -> older.lastOrNull { it.first <= lim } }
        fun find(snap: Pair<String, List<Holding>>?, h: Holding) = snap?.second?.firstOrNull { it.key == h.key }
        return d.holdings.filter { it.kind in kinds }.sortedByDescending { it.value }.map { h ->
            val p = find(prev, h); val m = find(month, h)
            HoldingMove(h,
                prev?.first?.takeIf { p != null }, if (p?.profit != null && h.profit != null) h.profit - p.profit else null,
                month?.first?.takeIf { m != null }, if (m?.profit != null && h.profit != null) h.profit - m.profit else null)
        }
    }

    // ───── 銘柄ごとのまとめと、持ち続けるかの目安 ─────

    /** 銘柄の型（名前と種類から見分ける） */
    enum class Style(val label: String, val swing: String) {
        STOCK("個別株", "大"), ETF("ETF", "中"), INDEX("インデックス", "中"), BALANCE("バランス", "小〜中"), BOND("債券", "小"),
        GOLD("金", "中"), EMERGING("新興国", "大"), ACTIVE("アクティブ", "中〜大"), LEVERAGE("レバレッジ", "特大"), CRYPTO("暗号資産", "特大"),
    }

    fun style(kind: String, name: String): Style {
        val n = Text.normalize(name)
        fun has(vararg w: String) = w.any { n.contains(Text.normalize(it)) }
        return when {
            kind == "暗号資産" -> Style.CRYPTO
            has("レバレッジ", "ブル", "ベア", "2倍", "3倍", "4.3倍") -> Style.LEVERAGE
            has("ゴールド", "純金", "金上場", "金etf", "金ファンド") -> Style.GOLD
            has("新興国", "エマ株", "エマージング") && !has("債") -> Style.EMERGING
            has("バランス", "8資産", "4資産") -> Style.BALANCE
            has("債") -> Style.BOND
            kind == "株式(現物)" && has("etf", "上場投信", "上場信託", "etn") -> Style.ETF
            kind == "株式(現物)" -> Style.STOCK
            has("インデックス", "インデ", "s&p", "オール・カントリー", "オールカントリー", "全世界", "全米", "topix", "日経225", "先進国", "vti") -> Style.INDEX
            else -> Style.ACTIVE
        }
    }

    /** 持ち続けるかの目安。level 0＝持ち続けやすい、1＝確かめたい点がある、2＝見直し候補 */
    data class Risk(val level: Int, val reasons: List<String>) {
        val label: String get() = when (level) { 0 -> "持ち続けやすい"; 1 -> "確かめたい点あり"; else -> "見直し候補" }
    }

    /** 同じ銘柄（種類と名前が同じ）を口座をまたいでまとめたもの */
    data class SecurityGroup(
        val kind: String, val name: String, val style: Style, val items: List<HoldingMove>,
        val value: Long, val profit: Long?, val dayChange: Long?, val prevMove: Long?, val monthMove: Long?,
        /** 資産総額に占める割合 */
        val share: Double, val risk: Risk,
    ) {
        val rate: Double? get() = profit?.let { p -> (value - p).takeIf { it > 0 }?.let { p.toDouble() / it } }
    }

    const val RISK_KINDS_NOTE = "一般的な目安です。投資の助言ではありません"

    /**
     * 有価証券を銘柄ごとにまとめ、持ち続けるかの目安をつける（株式・投資信託・暗号資産・年金の商品）。
     * 目安は、銘柄の型（個別株・インデックス・アクティブなど）、資産総額に占める割合、評価損益率から決める
     */
    fun securityGroups(d: MoneyData): List<SecurityGroup> {
        val total = (d.latest?.total ?: d.holdings.sumOf { it.value }).takeIf { it > 0 } ?: 1L
        val kinds = INVEST_KINDS + "年金"
        val moves = holdingMoves(d, kinds).filter { it.h.value > 0 }
        fun sumOrNull(v: List<Long?>) = if (v.all { it == null }) null else v.sumOf { it ?: 0L }
        return moves.groupBy { it.h.kind to it.h.name }.map { (k, v) ->
            val value = v.sumOf { it.h.value }
            val profit = sumOrNull(v.map { it.h.profit })
            val st = style(k.first, k.second)
            val share = value.toDouble() / total
            val rate = profit?.let { p -> (value - p).takeIf { it > 0 }?.let { p.toDouble() / it } }
            SecurityGroup(k.first, k.second, st, v.sortedByDescending { it.h.value }, value, profit,
                sumOrNull(v.map { it.h.dayChange }), sumOrNull(v.map { it.prevMove }), sumOrNull(v.map { it.monthMove }),
                share, risk(st, share, rate, v.any { it.h.institution.contains("持株") }))
        }.sortedByDescending { it.value }
    }

    /** 持ち続けるかの目安（型・割合・損益率から） */
    fun risk(st: Style, share: Double, rate: Double?, holdingsPlan: Boolean = false): Risk {
        var level = 0
        val why = mutableListOf<String>()
        fun add(l: Int, s: String) { level = maxOf(level, l); why += s }
        val sh = pct(share)
        when (st) {
            Style.STOCK -> {
                when {
                    share > STOCK_LIMIT -> add(2, "1社で資産の$sh。業績や不祥事で大きく減るおそれがあるので、少しずつ分散を")
                    share > 0.05 -> add(1, "1社で資産の$sh。10%を超えないように見ておく")
                    else -> add(0, "資産に占める割合は$sh で小さめ")
                }
                if (holdingsPlan) add(if (share > 0.05) 1 else 0, "持株会：給料と資産が同じ会社にかたよる")
                if (rate != null && rate >= 1.0) add(1, "評価益が元本の2倍超。割合が増えすぎていないか確かめる")
                if (rate != null && rate <= -0.3) add(1, "大きく値下がり。買った理由が今も成り立つか確かめる（損だけを理由に売らない）")
            }
            Style.LEVERAGE -> add(2, "レバレッジ型は、上げ下げをくり返すと目減りしやすく、長く持つのに向かない")
            Style.CRYPTO -> when {
                share > 0.05 -> add(2, "値動きがとても大きい暗号資産が資産の$sh。5%以内が目安")
                share > 0.02 -> add(1, "値動きがとても大きい。資産の$sh なので増やしすぎない")
                else -> add(0, "値動きはとても大きいが、資産の$sh と少額")
            }
            Style.ACTIVE -> add(1, "アクティブ型・テーマ型は手数料が高めで、指数に勝ち続けるのは難しい。成績と信託報酬を指数と比べる")
            Style.EMERGING -> if (share > 0.15) add(1, "新興国は値動きが大きい。資産の$sh は多め（1〜2割までが目安）")
                else add(0, "値動きは大きいが、分散の一部として持つなら続けやすい")
            Style.GOLD -> if (share > 0.15) add(1, "金は利息・配当がない。資産の$sh は多め（1割前後が目安）")
                else add(0, "株と違う動きをして、全体のぶれを抑える（利息・配当はない）")
            Style.ETF -> add(0, "上場している投資信託。中身の指数と手数料を確かめておく")
            Style.BOND -> add(0, "値動きが小さく、全体のぶれを抑える")
            Style.BALANCE -> add(0, "1本で幅広く分散。そのまま続けやすい")
            Style.INDEX -> add(0, "低い手数料で幅広く分散。長く持つのに向く")
        }
        if (st != Style.STOCK && st != Style.INDEX && st != Style.BALANCE && st != Style.BOND && share > 0.25)
            add(1, "1本で資産の$sh。かたよりすぎていないか確かめる")
        if (st != Style.STOCK && rate != null && rate <= -0.2)
            add(level, "含み損は一時的なことも多い。分散された商品なら、下がったことだけを理由に売らない")
        return Risk(level, why)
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

    // ───── 今月の予算 ─────

    /**
     * 今月の予算の対比。over は予算を超えた項目（超えた額の多い順）、within は予算内の項目（使った額の多い順）、
     * unplanned は予算を決めていない（0円を含む）のに支出のある項目（多い順。budget は 0。事業費は家計ではないので入れない）。
     * budget・used は予算のある項目だけの合計
     */
    data class BudgetView(val over: List<BudgetRow>, val within: List<BudgetRow>, val unplanned: List<BudgetRow>) {
        val budget: Long get() = (over + within).sumOf { it.budget }
        val used: Long get() = (over + within).sumOf { it.actual }
        val left: Long get() = budget - used
    }

    /** 予算がないとき・グループを選んでいるとき（予算は家計全体のもの）は null */
    fun budgetView(d: MoneyData, today: LocalDate): BudgetView? {
        if (d.group != null) return null
        val month = ym(today)
        val planned = d.budgetRows(month).filter { it.budget > 0 }
        if (planned.isEmpty()) return null
        val names = planned.map { it.big }.toSet()
        return BudgetView(
            over = planned.filter { it.left < 0 }.sortedBy { it.left },
            within = planned.filter { it.left >= 0 }.sortedByDescending { it.actual },
            unplanned = d.expenseByCategory(month).filter { it.first !in names && it.first != Business.BIG }.map { (k, v) -> BudgetRow(k, "", 0, v) },
        )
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
