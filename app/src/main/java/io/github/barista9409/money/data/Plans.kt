package io.github.barista9409.money.data

/**
 * 毎月の積立（定期購入）の設定。どこで（楽天証券・持株会・確定拠出年金など）、誰の名義で、どの銘柄に、毎月いくら買っているか。
 * 証券会社の設定はマネーフォワードから読めないので、Money-data の app/plans.csv に置き、アプリで直す。
 */
object Plans {
    const val FILE = "app/plans.csv"
    const val HEADER = "口座,名義,銘柄,毎月,払い方,メモ"

    /** 口座の候補（並べる順） */
    val PLACES = listOf("楽天証券", "持株会", "確定拠出年金")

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

    /** まとめる先：確定拠出年金は運営先（野村・楽天の iDeCo など）を問わず1つにまとめる */
    fun groupOf(place: String): String = when {
        place.contains("確定拠出") || place.contains("iDeCo", ignoreCase = true) || place.contains("DC") -> "確定拠出年金"
        place.contains("持株") -> "持株会"
        place.contains("楽天証券") -> "楽天証券"
        else -> place
    }

    /** 楽天証券・持株会・確定拠出年金ごと（そのあとはそれ以外）に、額の大きい順 */
    fun byPlace(list: List<Plan>): List<Pair<String, List<Plan>>> =
        list.groupBy { groupOf(it.place) }.toList()
            .sortedWith(compareBy<Pair<String, List<Plan>>> { PLACES.indexOf(it.first).let { i -> if (i < 0) PLACES.size else i } }.thenBy { it.first })
            .map { (k, v) -> k to v.sortedByDescending { it.monthly } }

    /** 名義ごとの毎月の合計（多い順） */
    fun byOwner(list: List<Plan>): List<Pair<String, Long>> =
        list.groupBy { it.owner }.map { (k, v) -> k to v.sumOf { it.monthly } }.sortedByDescending { it.second }

    /** グループで絞るとき：グループの名前か、グループの口座の名前に名義が入っているもの */
    fun forGroup(list: List<Plan>, group: String, accounts: Set<String>): List<Plan> =
        list.filter { p -> p.owner.isNotEmpty() && (group.contains(p.owner) || accounts.any { it.contains(p.owner) }) }
}
