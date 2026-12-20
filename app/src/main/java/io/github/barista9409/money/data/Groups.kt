package io.github.barista9409.money.data

/**
 * グループ：口座（金融機関の名前）を集めたもの。選ぶと、すべてのタブがそのグループの口座だけで計算される。
 * 中身は Money-data の app/groups.csv（グループ,口座）に置く。まだなければ、マネーフォワードから書き出した
 * groups/group_members.csv をもとに作る。
 */
object Groups {
    const val FILE = "app/groups.csv"
    private const val HEADER = "グループ,口座"

    fun parse(text: String): Map<String, List<String>> {
        val out = LinkedHashMap<String, MutableList<String>>()
        Csv.records(text).forEach { r ->
            val g = r["グループ"].orEmpty().trim(); val a = r["口座"].orEmpty().trim()
            if (g.isEmpty()) return@forEach
            val l = out.getOrPut(g) { mutableListOf() }
            if (a.isNotEmpty() && a !in l) l += a
        }
        return out
    }

    fun write(groups: Map<String, List<String>>): String =
        HEADER + "\n" + Csv.write(groups.flatMap { (g, l) -> if (l.isEmpty()) listOf(listOf(g, "")) else l.map { listOf(g, it) } })

    /** グループに入れられる口座（口座一覧・明細・保有資産・負債に出てくる名前） */
    fun universe(d: MoneyData): List<String> =
        (d.accounts.map { it.name } + d.accountNames).filter { it.isNotBlank() }.distinct().sorted()

    /** 使うグループ。app/groups.csv があればそれ、なければマネーフォワードのグループから作る */
    fun of(d: MoneyData): Map<String, List<String>> = d.appGroups ?: fromMembers(d)

    /** マネーフォワードのグループ（group_members.csv）を、アプリの口座名に合わせて読み替える */
    fun fromMembers(d: MoneyData): Map<String, List<String>> {
        val uni = universe(d)
        val out = LinkedHashMap<String, MutableList<String>>()
        d.members.forEach { m ->
            val l = out.getOrPut(m.group) { mutableListOf() }
            match(m.institution, uni)?.let { if (it !in l) l += it }
        }
        return out
    }

    private fun n(s: String) = Text.normalize(s).replace(" ", "")

    /** 名前の書き方の違い（全角・半角のかっこ、後ろに付いた説明）を吸収して、口座の名前を探す */
    fun match(name: String, uni: List<String>): String? {
        val k = n(name)
        return uni.firstOrNull { n(it) == k } ?: uni.filter { k.startsWith(n(it)) }.maxByOrNull { it.length }
    }

    /**
     * 金融機関の名前のうち、グループに入る割合（0〜1）。名前が口座と同じなら 0 か 1。
     * 保有資産の「確定拠出年金」のように持ち主が付かず、口座「確定拠出年金（見本）」がいくつもある名前は、
     * それらの口座の残高の比で分ける
     */
    fun portion(d: MoneyData, accounts: Set<String>, institution: String): Double {
        if (institution in accounts) return 1.0
        val uni = universe(d)
        if (institution in uni) return 0.0
        val k = n(institution)
        if (k.isEmpty()) return 0.0
        val owners = uni.filter { n(it).startsWith(k) }
        val inG = owners.filter { it in accounts }
        if (inG.isEmpty()) return 0.0
        if (inG.size == owners.size) return 1.0
        val bal = d.accounts.associate { it.name to (it.balance ?: 0L).coerceAtLeast(0) }
        val total = owners.sumOf { bal[it] ?: 0L }
        return if (total > 0) inG.sumOf { bal[it] ?: 0L }.toDouble() / total else inG.size.toDouble() / owners.size
    }

    private fun scale(v: Long?, p: Double) = v?.let { Math.round(it * p) }

    /** グループの保有資産（分けた名前は、割合をかけた額） */
    fun holdingsOf(d: MoneyData, accounts: Set<String>, list: List<Holding> = d.holdings): List<Holding> {
        val cache = HashMap<String, Double>()
        return list.mapNotNull { h ->
            val p = cache.getOrPut(h.institution) { portion(d, accounts, h.institution) }
            when {
                p <= 0.0 -> null
                p >= 1.0 -> h
                else -> h.copy(value = Math.round(h.value * p), profit = scale(h.profit, p), dayChange = scale(h.dayChange, p))
            }
        }
    }

    /** グループの口座だけで作り直したデータ。資産推移はマネーフォワードのグループの推移と、同期した日ごとの保有資産から作る */
    fun apply(d: MoneyData, name: String, accounts: Set<String>): MoneyData {
        val holdings = holdingsOf(d, accounts)
        val hh = d.holdingHistory.map { (day, l) -> day to holdingsOf(d, accounts, l) }
            .ifEmpty { listOf(d.snapshot to holdings) }
        return d.copy(
            history = history(d, name, accounts, hh),
            transactions = d.transactions.filter { it.account in accounts },
            holdings = holdings,
            accounts = d.accounts.filter { it.name in accounts },
            liabilities = d.liabilities.mapNotNull { l ->
                val p = portion(d, accounts, l.institution)
                if (p <= 0.0) null else if (p >= 1.0) l else l.copy(balance = Math.round(l.balance * p))
            },
            holdingHistory = hh,
            plans = Plans.forGroup(d.plans, name, accounts),
            group = name,
        )
    }

    private fun point(date: String, monthEnd: Boolean, l: List<Holding>): HistoryPoint {
        val parts = KINDS.associateWith { k -> l.filter { it.kind == k }.sumOf { it.value } }
        return HistoryPoint(date, monthEnd, parts.values.sum(), parts)
    }

    /**
     * グループの資産推移。マネーフォワードに同じ名前・同じ口座のグループがあれば、その推移を使い、
     * そのあとは同期した日ごとの保有資産を足して作る（同期していない日の点はない）
     */
    fun history(d: MoneyData, name: String, accounts: Set<String>, hh: List<Pair<String, List<Holding>>>): List<HistoryPoint> {
        val mfSame = d.groups[name]?.takeIf { fromMembers(d)[name]?.toSet() == accounts }.orEmpty()
        val first = hh.firstOrNull()?.first
        val base = if (first == null) mfSame else mfSame.filter { it.sortKey < first && (!it.monthEnd || it.date < first.take(7)) }
        val days = hh.map { (day, l) -> point(day, false, l) }
        // 終わった月は、その月の最後の同期を月末の値にする
        val cur = hh.lastOrNull()?.first?.take(7)
        val ends = hh.groupBy { it.first.take(7) }.filterKeys { cur != null && it < cur }
            .filterKeys { m -> base.none { it.monthEnd && it.date == m } }
            .map { (m, l) -> point(m, true, l.last().second) }
        return (base + ends + days).sortedBy { it.sortKey }
    }
}
