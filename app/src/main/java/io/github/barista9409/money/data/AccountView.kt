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

    /** 期間で絞る（days が null なら全期間）。最後の日から数える */
    fun <T> within(list: List<T>, date: (T) -> String, days: Long?): List<T> {
        if (days == null) return list
        val last = list.lastOrNull()?.let { runCatching { java.time.LocalDate.parse(date(it)) }.getOrNull() } ?: return list
        val from = last.minusDays(days).toString()
        return list.filter { date(it) >= from }
    }
}
