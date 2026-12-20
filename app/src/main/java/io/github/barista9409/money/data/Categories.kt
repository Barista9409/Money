package io.github.barista9409.money.data

import java.text.Normalizer

/**
 * マネーフォワードの分類を直す。
 * 1) Money-data の corrections/categories.csv の決まり（内容の正規表現 → 大項目・中項目）を上から順に当てる
 * 2) まだ「未分類」「現金・カード」のままの出金は、同じお店のほかの明細で使われている分類（いちばん多いもの）にそろえる
 * 振替の明細は触らない。分類済みの明細は、決まりで「すべて」と書いたときだけ直す。
 */
object Categories {
    class Rule(val pattern: Regex, val sign: Int, val big: String, val mid: String, val all: Boolean)

    /** categories.csv を読む。# で始まる行は説明 */
    fun parseRules(text: String?): List<Rule> = Csv.parse(text.orEmpty()).drop(1).mapNotNull { r ->
        val p = r.getOrNull(0)?.trim().orEmpty()
        if (p.isEmpty() || p.startsWith("#") || r.size < 4) return@mapNotNull null
        val sign = when (r[1].trim()) { "出金" -> -1; "入金" -> 1; else -> 0 }
        val re = runCatching { Regex(p) }.getOrNull() ?: return@mapNotNull null
        Rule(re, sign, r[2].trim(), r[3].trim(), r.getOrNull(4)?.trim() == "すべて")
    }

    /** 分類がついていない（またはお金の動きの種類だけの）明細。ATM の出し入れはそのままでよい */
    private fun unsorted(t: Tx) = (t.big == "未分類" || t.big == "現金・カード") && t.mid != "ATM引き出し"

    private val PREFIX = Regex("^(VISAデビット|VISAデビツト|JCBデビット|購入|V|CB|ST\\*|SQ \\*?)\\s*", RegexOption.IGNORE_CASE)

    /** お店を見分けるための短い名前（支払い方法の前置き・数字・記号を除く） */
    fun merchant(content: String): String {
        var s = Normalizer.normalize(content, Normalizer.Form.NFKC).uppercase()
        repeat(2) { s = PREFIX.replace(s, ""); s = s.replace(Regex("^\\(A\\)|^(A|B)\\s+"), "") }
        s = s.replace(Regex("利用国[A-Z]+|利用.*$"), "")
        s = s.replace(Regex("[^A-Z\\u3040-\\u30ff\\u4e00-\\u9fff]"), "")
        return s.take(10)
    }

    fun apply(tx: List<Tx>, rules: List<Rule>): List<Tx> {
        if (tx.isEmpty()) return tx
        // 1) 決まり
        val ruled = tx.map { t ->
            if (t.transfer) return@map t
            val r = rules.firstOrNull { r ->
                (r.sign == 0 || (r.sign < 0 && t.amount < 0) || (r.sign > 0 && t.amount > 0)) &&
                    (r.all || unsorted(t) || t.big == "未分類") && r.pattern.containsMatchIn(t.content)
            }
            if (r == null || (r.big == t.big && r.mid == t.mid)) t else t.copy(big = r.big, mid = r.mid)
        }
        // 2) 同じお店のいちばん多い分類にそろえる
        val votes = HashMap<String, HashMap<Pair<String, String>, Int>>()
        for (t in ruled) {
            if (t.transfer || t.amount >= 0 || unsorted(t) || t.big == "収入") continue
            val k = merchant(t.content)
            if (k.isEmpty()) continue
            val m = votes.getOrPut(k) { HashMap() }
            m[t.big to t.mid] = (m[t.big to t.mid] ?: 0) + 1
        }
        val best = votes.mapValues { (_, m) -> m.maxBy { it.value }.key }
        return ruled.map { t ->
            if (t.transfer || t.amount >= 0 || !unsorted(t)) return@map t
            best[merchant(t.content)]?.let { (b, m) -> t.copy(big = b, mid = m) } ?: t
        }
    }
}
