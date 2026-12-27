package io.github.barista9409.money.data

/**
 * 家計の口座から払った事業費を、家計費と分ける。
 * Money-data の corrections/business.csv（会計ソフトの記帳と突き合わせて作る。ID,事業費,科目,…）に挙がった出金の
 * 大項目を「事業費」、中項目を科目にする。事業費が 0 の行は、個人の支出と記帳されたもの（家計のまま）。
 * マネーフォワードで「事業経費」に分類された明細も事業費にする。
 */
object Business {
    const val FILE = "corrections/business.csv"
    const val BIG = "事業費"
    private const val MF_MID = "事業経費"
    /** 1つの明細を事業と家計に分けたとき、家計の分の ID の末尾に付ける */
    private const val REST = "#家計"

    fun apply(tx: List<Tx>, text: String?): List<Tx> {
        val marks = Csv.records(text.orEmpty()).mapNotNull { r ->
            val v = r["事業費"]?.replace(",", "")?.trim()?.toLongOrNull() ?: return@mapNotNull null
            r["ID"].orEmpty() to (v to r["科目"].orEmpty().ifBlank { "その他" })
        }.toMap()
        fun private(t: Tx) = if (t.mid == MF_MID || t.big == BIG) t.copy(big = "その他", mid = "その他") else t
        return tx.flatMap { t ->
            val (v, account) = marks[t.id] ?: return@flatMap listOf(if (t.mid == MF_MID) t.copy(big = BIG, mid = "その他") else t)
            when {
                t.transfer || t.amount >= 0 -> listOf(t)
                v <= 0 -> listOf(private(t))
                v >= -t.amount -> listOf(t.copy(big = BIG, mid = account))
                else -> listOf(t.copy(amount = -v, big = BIG, mid = account), private(t).copy(amount = t.amount + v, id = t.id + REST))
            }
        }
    }

    /** 分けた明細の、もとの ID */
    fun originalId(id: String) = id.removeSuffix(REST)
}
