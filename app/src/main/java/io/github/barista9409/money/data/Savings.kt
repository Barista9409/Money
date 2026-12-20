package io.github.barista9409.money.data

/**
 * 毎月の積立。銀行・カードの明細のうち、積立の決まり（Money-data の corrections/savings.csv：内容の正規表現 → 積立先）に
 * 当たる出金を、月ごと・積立先ごと・払った口座ごとにまとめる。
 * 給与天引き（持株会・会社の確定拠出年金）は明細に出ないので入らない。
 */
object Savings {
    class Rule(val pattern: Regex, val dest: String)
    data class Item(val month: String, val dest: String, val account: String, val amount: Long)
    data class Month(val month: String, val total: Long, val byDest: List<Pair<String, Long>>, val byAccount: List<Pair<String, Long>>)

    fun parseRules(text: String?): List<Rule> = Csv.parse(text.orEmpty()).drop(1).mapNotNull { r ->
        val p = r.getOrNull(0)?.trim().orEmpty()
        val dest = r.getOrNull(1)?.trim().orEmpty()
        if (p.isEmpty() || p.startsWith("#") || dest.isEmpty()) return@mapNotNull null
        runCatching { Rule(Regex(p), dest) }.getOrNull()
    }

    fun items(tx: List<Tx>, rules: List<Rule>): List<Item> {
        if (rules.isEmpty()) return emptyList()
        return tx.mapNotNull { t ->
            // 積立は振替なので、マネーフォワードでは計算対象外になっている。計算対象かどうかは見ない
            if (t.amount >= 0) return@mapNotNull null
            val r = rules.firstOrNull { it.pattern.containsMatchIn(t.content) } ?: return@mapNotNull null
            Item(t.month, r.dest, t.account, -t.amount)
        }
    }

    /** 月ごと（古い順）。積立のない月も、最初の月から最後の月まで0で埋める */
    fun monthly(items: List<Item>): List<Month> {
        if (items.isEmpty()) return emptyList()
        val by = items.groupBy { it.month }
        val first = java.time.YearMonth.parse(items.minOf { it.month })
        val last = java.time.YearMonth.parse(items.maxOf { it.month })
        val out = mutableListOf<Month>()
        var m = first
        while (!m.isAfter(last)) {
            val list = by[m.toString()].orEmpty()
            out += Month(
                m.toString(), list.sumOf { it.amount },
                list.groupBy { it.dest }.map { (k, v) -> k to v.sumOf { it.amount } }.sortedByDescending { it.second },
                list.groupBy { it.account }.map { (k, v) -> k to v.sumOf { it.amount } }.sortedByDescending { it.second },
            )
            m = m.plusMonths(1)
        }
        return out
    }
}
