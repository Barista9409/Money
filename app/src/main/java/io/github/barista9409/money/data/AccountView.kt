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

    fun holdingsOf(d: MoneyData, account: String): List<Holding> = d.holdings.filter { matches(account, it.institution) }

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
            l.filter { matches(account, it.institution) }.takeIf { it.isNotEmpty() }?.let { day to it.sumOf { h -> h.value } }
        }

    /** 取得日ごとの銘柄の評価額と取得額（古い順）。取得額は評価額 − 評価損益 */
    data class Point(val date: String, val value: Long, val cost: Long?)

    fun holdingSeries(d: MoneyData, h: Holding): List<Point> =
        d.holdingHistory.sortedBy { it.first }.mapNotNull { (day, l) ->
            l.filter { it.key == h.key }.takeIf { it.isNotEmpty() }?.let { m ->
                Point(day, m.sumOf { it.value }, if (m.all { it.profit != null }) m.sumOf { it.value - (it.profit ?: 0) } else null)
            }
        }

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

    /** 選べる期間：記録がその期間より長いものだけ（それより短いと、どれを選んでも同じ線になるため）。全期間はいつも選べる */
    fun spans(first: String?, last: String?, all: List<Long>): List<Long> {
        val f = first?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: return emptyList()
        val l = last?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: return emptyList()
        return all.filter { f.isBefore(l.minusDays(it)) }
    }

    /** 期間で絞る（days が null なら全期間）。最後の日から数える */
    fun <T> within(list: List<T>, date: (T) -> String, days: Long?): List<T> {
        if (days == null) return list
        val last = list.lastOrNull()?.let { runCatching { java.time.LocalDate.parse(date(it)) }.getOrNull() } ?: return list
        val from = last.minusDays(days).toString()
        return list.filter { date(it) >= from }
    }
}
