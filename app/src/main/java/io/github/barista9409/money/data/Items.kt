package io.github.barista9409.money.data

/**
 * 通販の明細に、買った物の品名と分類を付ける。
 * Money-data の corrections/items.csv（注文のメールと突き合わせてアプリの外で作る。ID,大項目,中項目,品名,…）を読む。
 * 明細の内容にはお店の名前しかなく、何を買ったか分からないため
 */
object Items {
    const val FILE = "corrections/items.csv"

    fun apply(tx: List<Tx>, text: String?): List<Tx> {
        val marks = Csv.records(text.orEmpty()).associateBy { it["ID"].orEmpty() }
        if (marks.isEmpty()) return tx
        return tx.map { t ->
            val r = marks[t.id] ?: return@map t
            val named = t.copy(item = r["品名"].orEmpty().trim())
            val big = r["大項目"].orEmpty().trim()
            if (t.transfer || big.isEmpty()) named else named.copy(big = big, mid = r["中項目"].orEmpty().trim().ifEmpty { "その他" })
        }
    }
}
