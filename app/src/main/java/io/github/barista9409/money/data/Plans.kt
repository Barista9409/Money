package io.github.barista9409.money.data

/**
 * 毎月の積立（定期購入）の設定。どこで（楽天証券・持株会・確定拠出年金など）、誰の名義で、どの銘柄に、毎月いくら買っているか。
 * 証券会社の設定はマネーフォワードから読めないので、Money-data の app/plans.csv に置き、アプリで直す。
 */
object Plans {
    const val FILE = "app/plans.csv"
    const val HEADER = "口座,名義,銘柄,毎月,払い方,メモ"

    /** 口座の候補（並べる順） */
    val PLACES = listOf("楽天証券", "持株会", "野村確定拠出年金")

    /** 払い方の候補 */
    val PAYS = listOf("楽天カード", "楽天キャッシュ", "銀行から", "証券口座から", "給与天引き")

    data class Plan(val place: String, val owner: String, val name: String, val monthly: Long, val pay: String = "", val memo: String = "")

    fun parse(text: String?): List<Plan> = Csv.records(text.orEmpty()).mapNotNull { r ->
        val name = r["銘柄"].orEmpty().trim()
        val monthly = r["毎月"].orEmpty().filter { it.isDigit() }.toLongOrNull() ?: return@mapNotNull null
        if (name.isEmpty()) return@mapNotNull null
        Plan(r["口座"].orEmpty().trim(), r["名義"].orEmpty().trim(), name, monthly, r["払い方"].orEmpty().trim(), r["メモ"].orEmpty().trim())
    }

    fun write(list: List<Plan>): String =
        HEADER + "\n" + Csv.write(list.map { listOf(it.place, it.owner, it.name, it.monthly.toString(), it.pay, it.memo) })

    /** 口座ごと（候補の順、そのあとはそれ以外）に、額の大きい順 */
    fun byPlace(list: List<Plan>): List<Pair<String, List<Plan>>> =
        list.groupBy { it.place }.toList()
            .sortedWith(compareBy<Pair<String, List<Plan>>> { PLACES.indexOf(it.first).let { i -> if (i < 0) PLACES.size else i } }.thenBy { it.first })
            .map { (k, v) -> k to v.sortedByDescending { it.monthly } }

    /** 名義ごとの毎月の合計（多い順） */
    fun byOwner(list: List<Plan>): List<Pair<String, Long>> =
        list.groupBy { it.owner }.map { (k, v) -> k to v.sumOf { it.monthly } }.sortedByDescending { it.second }

    /** グループで絞るとき：グループの名前か、グループの口座の名前に名義が入っているもの */
    fun forGroup(list: List<Plan>, group: String, accounts: Set<String>): List<Plan> =
        list.filter { p -> p.owner.isNotEmpty() && (group.contains(p.owner) || accounts.any { it.contains(p.owner) }) }

    // ── 保有資産の取得額から、買い付けと積立を推し量る ──

    /** 買い付け（取得額が増えた分）。date は増えたのが見えた取得日 */
    data class Buy(val date: String, val place: String, val owner: String, val name: String, val amount: Long)

    /** 積立らしいもの：同じ銘柄を何か月か続けて買っている */
    data class Guess(val place: String, val owner: String, val name: String, val monthly: Long, val months: Int)

    /** 末尾の（…）を外す（入れ子も）。「…(オール・カントリー)(オルカン)」と「…(オール・カントリー)」を同じ銘柄として扱うため */
    fun baseName(s: String): String {
        var t = s.trim()
        while (t.endsWith(")") || t.endsWith("）")) {
            var depth = 0
            var start = -1
            for (i in t.indices.reversed()) {
                val c = t[i]
                if (c == ')' || c == '）') depth++
                else if (c == '(' || c == '（') { depth--; if (depth == 0) { start = i; break } }
            }
            if (start <= 0) break
            t = t.substring(0, start).trim()
        }
        return t
    }

    private val KINDS = setOf("株式(現物)", "投資信託", "年金")

    /** 口座の名前から、どこの（楽天証券・持株会・確定拠出年金）と誰の（最後の語）を出す */
    fun placeOf(kind: String, institution: String): Pair<String, String> {
        val inst = baseName(institution)
        val owner = inst.substringAfterLast(' ', "").takeIf { inst.contains(' ') }.orEmpty()
        val place = when {
            inst.contains("楽天証券") -> "楽天証券"
            inst.contains("持株") -> "持株会"
            kind == "年金" -> "確定拠出年金"
            else -> inst.substringBeforeLast(' ')
        }
        return place to owner
    }

    private data class Key(val place: String, val owner: String, val name: String)

    private fun costs(l: List<Holding>): Map<Key, Long> = l.filter { it.kind in KINDS && it.profit != null }
        .groupBy { h -> placeOf(h.kind, h.institution).let { (p, o) -> Key(p, o, baseName(h.name)) } }
        .mapValues { (_, v) -> v.sumOf { it.value - (it.profit ?: 0) } }

    /**
     * 取得日ごとの保有資産を並べ、取得額（評価額 − 評価損益）が増えた分を買い付けとして拾う（古い順）。
     * 売ったときや分配金で減った分は数えない。前の取得日にその口座がなかった銘柄は、増えたかどうか分からないので数えない
     */
    fun buys(history: List<Pair<String, List<Holding>>>, min: Long = 1000): List<Buy> {
        val out = mutableListOf<Buy>()
        val snaps = history.sortedBy { it.first }.map { it.first to costs(it.second) }
        for (i in 1 until snaps.size) {
            val (_, prev) = snaps[i - 1]
            val (day, cur) = snaps[i]
            val places = prev.keys.map { it.place to it.owner }.toSet()
            for ((k, c) in cur) {
                val before = prev[k] ?: if ((k.place to k.owner) in places) 0L else continue
                if (c - before >= min) out += Buy(day, k.place, k.owner, k.name, c - before)
            }
        }
        return out
    }

    /**
     * 買い付けのあった銘柄を、月の額の真ん中の値で積立の候補にする（続いた月の多い順、額の大きい順）。
     * 記録が短いうちは1回だけの買い付けも出す（months が1なら、まとめ買いかもしれない）。
     * since より前にしか買っていない銘柄は出さない（やめた積立）
     */
    fun guesses(buys: List<Buy>, since: String? = null): List<Guess> =
        buys.groupBy { Key(it.place, it.owner, it.name) }.mapNotNull { (k, l) ->
            if (since != null && l.none { it.date >= since }) return@mapNotNull null
            val perMonth = l.groupBy { it.date.take(7) }.values.map { m -> m.sumOf { it.amount } }.sorted()
            Guess(k.place, k.owner, k.name, perMonth[perMonth.size / 2], perMonth.size)
        }.sortedWith(compareByDescending<Guess> { it.months }.thenByDescending { it.monthly })

    /** 設定にもうある銘柄か（名前の末尾の（…）は見ない。名義が空ならどの名義でもよい） */
    fun planned(plans: List<Plan>, owner: String, name: String): Boolean =
        plans.any { baseName(it.name) == baseName(name) && (owner.isEmpty() || it.owner.isEmpty() || it.owner == owner) }
}
