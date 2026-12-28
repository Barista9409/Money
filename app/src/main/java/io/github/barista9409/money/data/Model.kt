package io.github.barista9409.money.data

/** 資産の種類（マネーフォワードと同じ分け方） */
val KINDS = listOf("預金・現金", "株式(現物)", "投資信託", "暗号資産", "年金", "ポイント")

/** 資産推移の1行。monthEnd が true なら「YYYY-MM」の月末値、false なら「YYYY-MM-DD」の日次値 */
data class HistoryPoint(val date: String, val monthEnd: Boolean, val total: Long, val parts: Map<String, Long>) {
    val label: String get() = if (monthEnd) "${date.replace("-", "年")}月末" else date
    /** 並べるための日付（月末は月の最終日扱い） */
    val sortKey: String get() = if (monthEnd) "$date-99" else date
}

data class Tx(
    val date: String,          // YYYY/MM/DD
    val content: String,
    val amount: Long,          // 入金は正、出金は負
    val account: String,
    val big: String,
    val mid: String,
    val memo: String,
    val transfer: Boolean,
    val counted: Boolean,
    val id: String,
    /** アプリが振替と判定したときの理由（corrections/transfers.csv から） */
    val note: String = "",
    /** 買った物の品名（corrections/items.csv から。分からなければ空） */
    val item: String = "",
) {
    val month: String get() = date.take(7).replace('/', '-')
    /** 集計に入る（計算対象で、振替でない） */
    val inTotals: Boolean get() = counted && !transfer
    /** 収入として数える（「収入」「事業収入」か「未分類」の入金）。ほかの大項目の入金は返金なので、支出から差し引く */
    val isIncome: Boolean get() = amount > 0 && (big == "収入" || big == "未分類" || big == Business.INCOME)
    /** 支出として数える額（返金はマイナス） */
    val spend: Long get() = if (isIncome) 0 else -amount
}

/** 保有資産。dayChange は前日比（マネーフォワードの画面にあるときだけ） */
data class Holding(val id: String, val kind: String, val name: String, val value: Long, val profit: Long?, val institution: String, val dayChange: Long? = null) {
    /** 取得日をまたいで同じ銘柄を見分ける鍵 */
    val key: String get() = "$kind|$name|$institution"
}
data class Account(val name: String, val type: String, val balance: Long?, val registered: String)
/**
 * 負債。manual が true のものはマネーフォワードにないので手で入れたもの（Money-data の app/liabilities.csv）。
 * asOf は残高の基準日、payee は返済の明細の内容（完済の見込みで、どの明細が返済かを見分ける）
 */
data class Liability(val id: String, val kind: String, val name: String, val institution: String, val balance: Long,
                     val manual: Boolean = false, val asOf: String = "", val payee: String = "")
data class Member(val group: String, val institution: String, val subAccount: String)
data class Budget(val big: String, val kind: String, val amount: Long)

data class MonthFlow(val month: String, val income: Long, val expense: Long) { val balance: Long get() = income - expense }
data class BudgetRow(val big: String, val kind: String, val budget: Long, val actual: Long) { val left: Long get() = budget - actual }

/** 取り込んだデータ一式と、画面に出す計算 */
data class MoneyData(
    val snapshot: String,
    val history: List<HistoryPoint>,
    val groups: Map<String, List<HistoryPoint>>,
    val members: List<Member>,
    val transactions: List<Tx>,
    val holdings: List<Holding>,
    val accounts: List<Account>,
    val liabilities: List<Liability>,
    val budgets: List<Budget>,
    /** 取得日ごとの保有資産（moneyforward/<取得日>/holdings.csv。古い順）。値動きを見るのに使う */
    val holdingHistory: List<Pair<String, List<Holding>>> = emptyList(),
    /** アプリで決めたグループ（Money-data の app/groups.csv）。なければ null */
    val appGroups: Map<String, List<String>>? = null,
    /** グループで絞ったデータなら、そのグループの名前（全体なら null） */
    val group: String? = null,
    /** 毎月の積立の設定（Money-data の app/plans.csv） */
    val plans: List<Plans.Plan> = emptyList(),
) {
    val latest: HistoryPoint? get() = history.lastOrNull()
    /**
     * 前日比：日ごとの記録の、最新の日と、その前の平日（なければ null）。
     * 土日は値が動かないので、日曜・月曜に開いても金曜と比べる
     */
    val dayPair: Pair<HistoryPoint, HistoryPoint>? get() {
        val days = history.filter { !it.monthEnd && it.date.length == 10 }.sortedBy { it.date }
        val last = days.lastOrNull() ?: return null
        val prev = days.dropLast(1).lastOrNull { p ->
            runCatching { java.time.LocalDate.parse(p.date).dayOfWeek.value <= 5 }.getOrDefault(true)
        } ?: return null
        return prev to last
    }
    val totalDebt: Long get() = liabilities.sumOf { it.balance }
    val netWorth: Long get() = (latest?.total ?: 0) - totalDebt

    /** 月末の点（グラフ用）＋最新の日次の点 */
    fun chartPoints(points: List<HistoryPoint> = history): List<HistoryPoint> {
        val ends = points.filter { it.monthEnd }
        val last = points.lastOrNull()
        return if (last != null && !last.monthEnd) ends + last else ends
    }

    /** 最新から見た、前月末・1年前の月末 */
    fun previousMonthEnd(points: List<HistoryPoint> = history): HistoryPoint? {
        val last = points.lastOrNull() ?: return null
        val cur = last.date.take(7)
        return points.lastOrNull { it.monthEnd && it.date < cur }
    }

    fun yearAgoMonthEnd(points: List<HistoryPoint> = history): HistoryPoint? {
        val last = points.lastOrNull() ?: return null
        val cur = last.date.take(7)
        val y = (cur.take(4).toInt() - 1).toString() + cur.drop(4)
        return points.lastOrNull { it.monthEnd && it.date < y }
    }

    /** 家計だけ（事業の収入と経費を除いたもの）。収支・貯蓄率・予算・アドバイスはこちらで計算する */
    val house: MoneyData by lazy { if (transactions.none(Business::isBusiness)) this else copy(transactions = transactions.filterNot(Business::isBusiness)) }

    /** 生活費だけを見るとき用：家計から、ふるさと納税も除いたもの */
    val living: MoneyData by lazy { house.let { h -> if (h.transactions.none { it.big == Balance.FURUSATO }) h else h.copy(transactions = h.transactions.filter { it.big != Balance.FURUSATO }) } }

    /** 事業だけ */
    val business: MoneyData by lazy { copy(transactions = transactions.filter(Business::isBusiness)) }

    /** 月ごとの家計のまとめ（生活費と貯蓄）。明細のある月の分 */
    val balances: Map<String, Balance.Month> by lazy { Balance.all(this) }

    val months: List<String> by lazy { transactions.map { it.month }.distinct().sorted() }

    val monthlyFlow: List<MonthFlow> by lazy {
        val m = sortedMapOf<String, LongArray>()
        for (t in transactions) {
            if (!t.inTotals) continue
            val a = m.getOrPut(t.month) { LongArray(2) }
            if (t.isIncome) a[0] += t.amount else a[1] += t.spend
        }
        m.map { (k, v) -> MonthFlow(k, v[0], v[1]) }
    }

    /** その月の大項目ごとの支出（多い順） */
    fun expenseByCategory(month: String): List<Pair<String, Long>> =
        transactions.filter { it.inTotals && !it.isIncome && it.month == month }
            .groupBy { it.big }.map { (k, v) -> k to v.sumOf { it.spend } }
            .filter { it.second > 0 }.sortedByDescending { it.second }

    /** 大項目ごとの月別支出（全期間の月をそろえる） */
    fun categoryTrend(big: String): List<Pair<String, Long>> {
        val sums = transactions.filter { it.inTotals && !it.isIncome && it.big == big }
            .groupBy { it.month }.mapValues { (_, v) -> v.sumOf { it.spend } }
        return months.map { it to (sums[it] ?: 0L) }
    }

    /** 支出のある大項目（全期間の合計が多い順） */
    val expenseCategories: List<String> by lazy {
        transactions.filter { it.inTotals && !it.isIncome }.groupBy { it.big }
            .map { (k, v) -> k to v.sumOf { it.spend } }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
    }

    fun yearlyFlow(): List<Triple<String, Long, Long>> =
        monthlyFlow.groupBy { it.month.take(4) }
            .map { (y, v) -> Triple(y, v.sumOf { it.income }, v.sumOf { it.expense }) }
            .sortedByDescending { it.first }

    fun budgetRows(month: String): List<BudgetRow> {
        val byCat = expenseByCategory(month).toMap()
        return budgets.map { BudgetRow(it.big, it.kind, it.amount, byCat[it.big] ?: 0L) }
    }

    val accountNames: List<String> by lazy { transactions.map { it.account }.filter { it.isNotBlank() }.distinct().sorted() }

    fun search(query: String, year: String?, big: String?, account: String?): List<Tx> {
        val q = Text.normalize(query)
        return transactions.filter { t ->
            (year == null || t.date.startsWith(year)) &&
                (big == null || t.big == big) &&
                (account == null || t.account == account) &&
                (q.isEmpty() || Text.normalize(t.content + " " + t.item + " " + t.memo + " " + t.account + " " + t.mid).contains(q))
        }
    }

    /** 口座ごとの月別の入金・出金（振替も含む。口座のお金の動きそのもの） */
    fun accountFlow(account: String): List<MonthFlow> {
        val m = sortedMapOf<String, LongArray>()
        for (t in transactions) {
            if (t.account != account) continue
            val a = m.getOrPut(t.month) { LongArray(2) }
            if (t.amount >= 0) a[0] += t.amount else a[1] -= t.amount
        }
        return m.map { (k, v) -> MonthFlow(k, v[0], v[1]) }
    }


    /** 前日の点（日次の値どうしで比べる。なければ null） */
    fun previousDay(points: List<HistoryPoint> = history): HistoryPoint? {
        val last = points.lastOrNull() ?: return null
        if (last.monthEnd) return null
        return points.dropLast(1).lastOrNull { !it.monthEnd }
    }

    /** その月の収入・支出（集計に入る明細だけ） */
    fun monthFlow(month: String): MonthFlow = monthlyFlow.firstOrNull { it.month == month } ?: MonthFlow(month, 0, 0)

    /** その月・大項目の中項目ごとの支出（多い順） */
    fun midBreakdown(month: String, big: String): List<Pair<String, Long>> =
        transactions.filter { it.inTotals && !it.isIncome && it.month == month && it.big == big }
            .groupBy { it.mid }.map { (k, v) -> k to v.sumOf { it.spend } }.filter { it.second > 0 }.sortedByDescending { it.second }

    /** その月の明細（新しい順） */
    fun monthTransactions(month: String): List<Tx> = transactions.filter { it.month == month }

    /** 予算の合計と、その月の予算対象の支出 */
    fun budgetTotal(month: String): Pair<Long, Long> {
        val rows = budgetRows(month)
        return rows.sumOf { it.budget } to rows.sumOf { it.actual }
    }

    /** 口座を種別ごとにまとめる（銀行・証券・年金・カード…の順） */
    val accountGroups: List<Pair<String, List<Account>>> by lazy {
        val order = listOf("銀行", "証券", "年金", "電子マネー", "ポイント", "暗号資産", "カード")
        // マネーフォワードで消した口座は出さない（口座一覧の CSV には、過去の明細のために残している）
        accounts.filter { AccountView.isCurrent(this, it) }.groupBy { it.type }.toList().sortedBy { (k, _) -> order.indexOf(k).let { if (it < 0) 99 else it } }
    }

    /** 確定拠出年金の銘柄 → 口座名（AccountView.findPensionOwners） */
    val pensionOwners: Map<String, String> by lazy { AccountView.findPensionOwners(this) }

    /** 資産の種類ごとの合計（保有資産から。多い順） */
    val holdingsByKind: List<Pair<String, Long>> by lazy {
        holdings.groupBy { it.kind }.map { (k, v) -> k to v.sumOf { it.value } }.filter { it.second != 0L }.sortedByDescending { it.second }
    }

    companion object {
        private fun num(s: String?): Long? = s?.replace(",", "")?.replace("円", "")?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { it.toDoubleOrNull()?.toLong() }

        fun parseHistory(text: String): List<HistoryPoint> = Csv.records(text).mapNotNull { r ->
            val d = r["日付"] ?: return@mapNotNull null
            val total = num(r["合計"]) ?: return@mapNotNull null
            HistoryPoint(d, r["区分"] == "月末", total, KINDS.associateWith { num(r[it]) ?: 0L })
        }.sortedBy { it.sortKey }

        fun parseTransactions(text: String): List<Tx> = Csv.parse(text).drop(1).mapNotNull { c ->
            if (c.size < 10) return@mapNotNull null
            Tx(
                date = c[1], content = c[2], amount = num(c[3]) ?: return@mapNotNull null, account = c[4],
                big = c[5], mid = c[6], memo = c[7], transfer = c[8] == "1", counted = c[0] == "1", id = c[9],
            )
        }

        /**
         * 振替の判定（Money-data の corrections/transfers.csv）を当てる。
         * マネーフォワードが収入・支出に数えていた「自分の口座どうしの移動」を振替にする
         */
        fun applyCorrections(tx: List<Tx>, text: String?): List<Tx> {
            if (text.isNullOrBlank()) return tx
            val fix = Csv.records(text).filter { it["判定"] == "振替" || it["判定"] == NOT_TRANSFER }
                .associate { it["ID"].orEmpty() to Pair(it["判定"] == "振替", it["理由"].orEmpty()) }
            if (fix.isEmpty()) return tx
            return tx.map { t ->
                val (on, why) = fix[t.id] ?: return@map t
                if (on) t.copy(transfer = true, note = why.ifBlank { "振替" }) else t.copy(transfer = false, note = "")
            }
        }

        /** 手で直した判定（corrections/manual.csv）で「振替でない」とした明細 */
        const val NOT_TRANSFER = "振替でない"
        const val MANUAL_HEADER = "ID,判定,理由,日付,内容,金額,保有金融機関"

        /**
         * 手で直した判定のファイルに1件足す（同じ ID の行は置き換える）。toTransfer が true なら振替にする、false なら振替をはずす
         */
        fun addManualCorrection(current: String?, t: Tx, toTransfer: Boolean): String {
            val id = Business.originalId(t.id)
            val rows = current?.let { Csv.parse(it).drop(1) }.orEmpty().filter { it.firstOrNull() != id && it.any { c -> c.isNotBlank() } }
            val row = listOf(id, if (toTransfer) "振替" else NOT_TRANSFER, if (toTransfer) "手で振替にした" else "手で振替をはずした",
                t.date, t.content, t.amount.toString(), t.account)
            return MANUAL_HEADER + "\n" + Csv.write(rows + listOf(row))
        }

        fun parseHoldings(text: String) = Csv.records(text).map {
            Holding(it["ID"].orEmpty(), it["種類"].orEmpty(), it["名称"].orEmpty(), num(it["評価額"]) ?: 0, num(it["評価損益"]), it["保有金融機関"].orEmpty(),
                num(it["前日比"]))
        }

        fun parseAccounts(text: String) = Csv.records(text).map {
            Account(it["金融機関"].orEmpty(), it["種別"].orEmpty(), num(it["残高"]), it["登録日"].orEmpty())
        }

        fun parseLiabilities(text: String) = Csv.records(text).map {
            Liability(it["ID"].orEmpty(), it["種類"].orEmpty(), it["名称"].orEmpty(), it["金融機関"].orEmpty(), num(it["残高"]) ?: 0)
        }

        const val MANUAL_LIABILITIES = "app/liabilities.csv"
        const val MANUAL_LIABILITIES_HEADER = "種類,名称,金融機関,残高,基準日,返済の明細"

        fun parseManualLiabilities(text: String) = Csv.records(text).mapIndexedNotNull { i, it ->
            val name = it["名称"].orEmpty().trim()
            if (name.isEmpty()) return@mapIndexedNotNull null
            Liability("m${i + 1}", it["種類"].orEmpty().ifBlank { "ローン" }, name, it["金融機関"].orEmpty().trim(), num(it["残高"]) ?: 0,
                manual = true, asOf = it["基準日"].orEmpty().trim(), payee = it["返済の明細"].orEmpty().trim())
        }

        fun writeManualLiabilities(list: List<Liability>): String =
            MANUAL_LIABILITIES_HEADER + "\n" + Csv.write(list.map { listOf(it.kind, it.name, it.institution, it.balance.toString(), it.asOf, it.payee) })

        fun parseMembers(text: String) = Csv.records(text).map {
            Member(it["グループ"].orEmpty(), it["金融機関"].orEmpty(), it["サブ口座"].orEmpty())
        }

        fun parseBudgets(text: String) = Csv.records(text).map {
            Budget(it["大項目"].orEmpty(), it["区分"].orEmpty(), num(it["予算"]) ?: 0)
        }
    }
}

object Text {
    /** 検索用：全角英数→半角、カタカナ→ひらがな、小文字 */
    fun normalize(s: String): String {
        val b = StringBuilder(s.length)
        for (ch in s) {
            var c = ch
            if (c in '！'..'～') c = (c.code - 0xFEE0).toChar()
            if (c == '　') c = ' '
            if (c in 'ァ'..'ヶ') c = (c.code - 0x60).toChar()
            b.append(c.lowercaseChar())
        }
        return b.toString().trim()
    }
}

object Yen {
    private val nf = java.text.NumberFormat.getIntegerInstance(java.util.Locale.JAPAN)
    fun fmt(v: Long): String = nf.format(v)
    fun yen(v: Long): String = nf.format(v) + "円"
    fun signed(v: Long): String = (if (v > 0) "+" else if (v < 0) "−" else "") + nf.format(kotlin.math.abs(v))
    /** 1234万円 のような短い表記 */
    fun short(v: Long): String {
        val a = kotlin.math.abs(v)
        val s = when {
            a >= 100_000_000 -> String.format(java.util.Locale.JAPAN, "%.2f億", a / 1e8)
            a >= 10_000 -> "${nf.format(a / 10_000)}万"
            else -> nf.format(a)
        }
        return (if (v < 0) "−" else "") + s + "円"
    }
}
