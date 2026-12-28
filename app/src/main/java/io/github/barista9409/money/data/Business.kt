package io.github.barista9409.money.data

/**
 * 家計の口座に入った事業の収入と、家計の口座から払った事業費を、家計と分ける。
 * Money-data の corrections/business.csv（会計ソフトの記帳と突き合わせて作る。ID,事業費,科目,日付,…）に挙がった明細の
 * 大項目を「事業費」（入金なら「事業収入」）、中項目を科目にする。事業費が 0 の行は、個人のものと記帳された明細（家計のまま）。
 * マネーフォワードで「事業経費」に分類された明細も事業費にする。
 * 会計ソフトの控えが始まる日（ファイルのいちばん古い日付）より前は、収入も支出も分けない（片方だけ分けると家計の収支がゆがむため）。
 */
object Business {
    const val FILE = "corrections/business.csv"
    const val BIG = "事業費"
    const val INCOME = "事業収入"
    private const val MF_MID = "事業経費"
    /** 1つの明細を事業と家計に分けたとき、家計の分の ID の末尾に付ける */
    private const val REST = "#家計"

    fun isBusiness(t: Tx) = t.big == BIG || t.big == INCOME

    fun apply(tx: List<Tx>, text: String?): List<Tx> {
        val recs = Csv.records(text.orEmpty())
        val since = recs.mapNotNull { r -> r["日付"]?.takeIf { it.isNotBlank() } }.minOrNull().orEmpty()
        val marks = recs.mapNotNull { r ->
            val v = r["事業費"]?.replace(",", "")?.trim()?.toLongOrNull() ?: return@mapNotNull null
            r["ID"].orEmpty() to (v to r["科目"].orEmpty().ifBlank { "その他" })
        }.toMap()
        fun private(t: Tx) = if (t.mid == MF_MID || t.big == BIG) t.copy(big = "その他", mid = "その他") else t
        return tx.flatMap { t ->
            val (v, account) = marks[t.id] ?: return@flatMap listOf(
                if (t.mid == MF_MID) (if (t.date >= since) t.copy(big = BIG, mid = "その他") else private(t)) else t)
            when {
                t.transfer -> listOf(t)
                t.amount >= 0 -> listOf(if (v > 0) t.copy(big = INCOME, mid = account) else t)
                v <= 0 -> listOf(private(t))
                v >= -t.amount -> listOf(t.copy(big = BIG, mid = account))
                else -> listOf(t.copy(amount = -v, big = BIG, mid = account), private(t).copy(amount = t.amount + v, id = t.id + REST))
            }
        }
    }

    /** 分けた明細の、もとの ID */
    fun originalId(id: String) = id.removeSuffix(REST)
}
