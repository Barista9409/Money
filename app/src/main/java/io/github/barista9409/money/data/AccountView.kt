package io.github.barista9409.money.data

/**
 * 口座タブの計算。口座ごとの今の残高・前日比・中身（保有資産）・残高の移り変わり。
 * 口座の残高は、保有資産（日ごとに同期される）の合計を先に使い、なければ口座一覧の残高を使う。
 * 移り変わりは、同期した日ごとの保有資産（moneyforward/<取得日>/holdings.csv）から作るので、同期を始めた日から先の分だけ
 */
object AccountView {
    /** 保有資産の「保有金融機関」がこの口座のものか。「野村持株WEBサービス(メールアドレスでログイン)」のような後ろの（…）は見ない */
    fun matches(account: String, institution: String): Boolean =
        institution == account || institution.startsWith("$account(") || institution.startsWith("$account（")

    /**
     * 確定拠出年金の銘柄には、口座の名前が書かれていない（同期では空、書き出しでは「確定拠出年金」とだけ）ので、どの口座のものかを残高から見分ける。
     * 取得日ごとに、口座の分からない年金の銘柄から、口座一覧の年金の口座の残高とちょうど合う組み合わせを探し、銘柄名 → 口座名を決める
     */
    fun pensionOwners(d: MoneyData): Map<String, String> = d.pensionOwners

    internal fun findPensionOwners(d: MoneyData): Map<String, String> {
        run {
            val accs = d.accounts.filter { it.type == "年金" && it.balance != null }
            val out = mutableMapOf<String, String>()
            if (accs.isEmpty()) return out
            for ((_, l) in d.holdingHistory.sortedByDescending { it.first } + listOf("" to d.holdings)) {
                val rows = l.filter { it.kind == "年金" && unowned(d, it) }
                if (rows.isEmpty() || rows.size > 14) continue
                val used = BooleanArray(rows.size)
                val found = mutableMapOf<String, String>()
                for (a in accs) {
                    val free = rows.indices.filter { !used[it] }
                    val pick = (1 until (1 shl free.size)).firstOrNull { m ->
                        free.indices.filter { m shr it and 1 == 1 }.sumOf { rows[free[it]].value } == a.balance
                    } ?: continue
                    free.indices.filter { pick shr it and 1 == 1 }.forEach { used[free[it]] = true; found[rows[free[it]].name] = a.name }
                }
                found.forEach { (k, v) -> out.putIfAbsent(k, v) }
            }
            return out
        }
    }

    /** 口座一覧のどの口座の名前とも合わない金融機関（空、または「確定拠出年金」とだけ書かれたもの） */
    private fun unowned(d: MoneyData, h: Holding): Boolean = d.accounts.none { matches(it.name, h.institution) }

    /** この銘柄がこの口座のものか */
    fun belongs(d: MoneyData, account: String, h: Holding): Boolean =
        matches(account, h.institution) || (h.kind == "年金" && unowned(d, h) && pensionOwners(d)[h.name] == account)

    fun holdingsOf(d: MoneyData, account: String): List<Holding> = d.holdings.filter { belongs(d, account, it) }

    /** 今の残高（保有資産があればその合計） */
    fun balance(d: MoneyData, a: Account): Long? = holdingsOf(d, a.name).takeIf { it.isNotEmpty() }?.sumOf { it.value } ?: a.balance

    /** 前日比（保有資産に前日比があるときだけ） */
    fun dayChange(d: MoneyData, account: String): Long? =
        holdingsOf(d, account).mapNotNull { it.dayChange }.takeIf { it.isNotEmpty() }?.sum()

    /** カードの利用残高（負債のうち、この口座のもの）。なければ null */
    fun cardDebt(d: MoneyData, account: String): Long? =
        d.liabilities.filter { !it.manual && matches(account, it.institution) }.takeIf { it.isNotEmpty() }?.sumOf { it.balance }

    /** 取得日ごとの口座の残高（古い順） */
    fun series(d: MoneyData, account: String): List<Pair<String, Long>> =
        d.holdingHistory.sortedBy { it.first }.mapNotNull { (day, l) ->
            l.filter { belongs(d, account, it) }.takeIf { it.isNotEmpty() }?.let { day to it.sumOf { h -> h.value } }
        }

    /**
     * マネーフォワードに今もある口座か。最新の保有資産・負債に出てくるか、最近（いちばん新しい明細から45日以内）に明細があるもの。
     * マネーフォワードで消した口座は、口座一覧の CSV に残っていても、ここで外れる。同期の記録がまだなければ全部出す
     */
    fun isCurrent(d: MoneyData, a: Account): Boolean {
        if (d.holdingHistory.isEmpty()) return true
        if (d.holdings.any { belongs(d, a.name, it) }) return true
        if (d.liabilities.any { !it.manual && matches(a.name, it.institution) }) return true
        val latest = d.transactions.maxOfOrNull { it.date } ?: return false
        val since = runCatching { java.time.LocalDate.parse(latest.replace('/', '-')).minusDays(45).toString().replace('-', '/') }.getOrNull() ?: return false
        return d.transactions.any { it.account == a.name && it.date >= since }
    }

    /**
     * 確定拠出年金の推移：マネーフォワードの資産推移の「年金」の合計（年金の口座すべての合計。口座ごとには分けられない）。
     * 今月より前は月末の値（月の最後の日として置く）、今月は日ごとの値
     */
    fun pensionTotal(d: MoneyData): List<Pair<String, Long>> {
        val pts = d.history.filter { it.parts.containsKey("年金") }
        val daily = pts.filter { !it.monthEnd && it.date.length == 10 }.sortedBy { it.date }
        val firstMonth = daily.firstOrNull()?.date?.take(7)
        val months = pts.filter { it.monthEnd && (firstMonth == null || it.date < firstMonth) }.mapNotNull { p ->
            runCatching { java.time.YearMonth.parse(p.date).atEndOfMonth().toString() }.getOrNull()?.let { it to (p.parts["年金"] ?: 0L) }
        }
        return (months + daily.map { it.date to (it.parts["年金"] ?: 0L) }).sortedBy { it.first }
    }

    /** いちばん新しい明細の月の利用額（出金の合計。振替は入れない） */
    fun monthUse(tx: List<Tx>): Long {
        val m = tx.maxOfOrNull { it.date.take(7) } ?: return 0
        return tx.filter { !it.transfer && it.amount < 0 && it.date.startsWith(m) }.sumOf { -it.amount }
    }

    /** その月（YYYY/MM）の利用を大項目ごとに（多い順）。返金は差し引く。振替は入れない */
    fun byCategory(tx: List<Tx>, month: String): List<Pair<String, Long>> =
        tx.filter { !it.transfer && it.date.startsWith(month) }.groupBy { it.big.ifBlank { "未分類" } }
            .map { (k, v) -> k to -v.sumOf { it.amount } }.filter { it.second > 0 }.sortedByDescending { it.second }

    /** この口座の明細（新しい順） */
    fun txOf(d: MoneyData, account: String): List<Tx> = d.transactions.filter { it.account == account }.sortedByDescending { it.date }

    /**
     * 銀行などの日ごとの残高（古い順）。今の残高（保有資産の最後の取得日の値）から、明細を新しいほうから引いて戻していく。
     * マネーフォワードの残高推移と同じ考え方。明細がなければ取得日ごとの値だけ
     */
    fun balanceSeries(d: MoneyData, a: Account): List<Pair<String, Long>> {
        val snaps = series(d, a.name)
        val anchor = snaps.lastOrNull() ?: return emptyList()
        val tx = d.transactions.filter { it.account == a.name }
        if (tx.isEmpty()) return snaps
        val end = runCatching { java.time.LocalDate.parse(anchor.first) }.getOrNull() ?: return snaps
        val byDay = tx.groupBy { it.date.replace('/', '-') }.mapValues { (_, v) -> v.sumOf { it.amount } }
        val start = runCatching { java.time.LocalDate.parse(byDay.keys.min()) }.getOrNull() ?: return snaps
        // 取得日より後の明細は、取得日の残高に入っていないので数えない
        var bal = anchor.second
        val out = ArrayList<Pair<String, Long>>()
        var day = end
        while (!day.isBefore(start.minusDays(1))) {
            out += day.toString() to bal
            bal -= byDay[day.toString()] ?: 0L   // その日の入出金を戻すと、前の日の終わりの残高
            day = day.minusDays(1)
        }
        return out.reversed()
    }

    /** 月ごとの支出（income が false）か収入の合計（古い順、最後の n か月。明細の最後の月まで）。振替は数えない（マネーフォワードと同じ） */
    fun monthly(tx: List<Tx>, income: Boolean, n: Int = 8): List<Pair<String, Long>> {
        val last = tx.maxOfOrNull { it.date.take(7) } ?: return emptyList()
        val lastYm = runCatching { java.time.YearMonth.parse(last.replace('/', '-')) }.getOrNull() ?: return emptyList()
        return (n - 1 downTo 0).map { k ->
            val ym = lastYm.minusMonths(k.toLong()).toString().replace('-', '/')
            ym to tx.filter { !it.transfer && it.date.startsWith(ym) && (if (income) it.amount > 0 else it.amount < 0) }.sumOf { kotlin.math.abs(it.amount) }
        }
    }

    /** 点が多すぎるとグラフが重いので、max 個ほどに間引く（最後の点は残す） */
    fun <T> thin(list: List<T>, max: Int = 200): List<T> {
        if (list.size <= max) return list
        val step = (list.size + max - 1) / max
        return list.filterIndexed { i, _ -> i % step == 0 || i == list.size - 1 }
    }

    /** 期間で絞る（days が null なら全期間）。最後の日から数える */
    fun <T> within(list: List<T>, date: (T) -> String, days: Long?): List<T> {
        if (days == null) return list
        val last = list.lastOrNull()?.let { runCatching { java.time.LocalDate.parse(date(it)) }.getOrNull() } ?: return list
        val from = last.minusDays(days).toString()
        return list.filter { date(it) >= from }
    }
}
