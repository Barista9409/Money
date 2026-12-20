package io.github.barista9409.money.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 「自分の口座どうしのお金の移動」を見つけて振替にする。
 * マネーフォワードは、銀行→銀行の振込、カードの引き落とし、証券口座への入金などの一部を収入・支出に数えてしまうため、
 * 読み込むたびにここで判定し直す（新しく取り込んだ明細にも同じ判定が効く）。
 *
 * 家族の名前（振込の相手が家族なら振替）は公開できないので、Money-data の corrections/family_names.txt から受け取る。
 */
object Transfers {
    private val INVEST = Regex("楽天証券|マネツクス|マネックス|SBIシヨウケン|SBI証券|トウシンツミタテ|NOMURA|ノムラシヨウケン|コインチエツク|ビツトフライ ?ヤ|bitFlyer|XMTRADING|XM TRADING|野村證券|トレイダ-ズ証券|IG証券|証拠金|委託保証金", RegexOption.IGNORE_CASE)
    private val SELF_MOVE = Regex("定額自動入金|ジドウニユウキン|SMBC\\(ミツイスミトモギ|SMBC\\(ソニ-ギンコウ|カ-ド入金 イオン銀行")
    // 「カ)キヤツシユ」は Kyash（プリペイド）への入金
    private val CHARGE = Regex("KYASH|カ\\)キヤツシユ|カ\\)キャッシュ|RS キヤツシユ|チャージ|PayPay銀行チャージ", RegexOption.IGNORE_CASE)
    private val TRANSFER_WORDS = Regex("振込|振替|フリコミ|ジドウキ|ATM|CD |普通預金|チャージ|入金|出金|IB振込|カ-ド|クレジツト|KYASH", RegexOption.IGNORE_CASE)
    private val NAMED = Regex("(?:振込|フリコミ\\d*)\\s*(.+)")
    private val SMBC_CARD = Regex("ミツイスミトモカ-?ド|ミツイスミトモカード|SMBCカ-ド")

    /** 証券・暗号資産の口座との入出金らしい内容か（入金と運用の成果を分けるのに使う） */
    fun isInvest(content: String): Boolean = INVEST.containsMatchIn(content)

    /** 家族の名前（「アオキ レオ」のように1行に1人）から、空白の有無を問わない正規表現を作る */
    fun familyPattern(text: String?): Regex? {
        val names = text.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        if (names.isEmpty()) return null
        return Regex(names.joinToString("|") { n -> n.split(Regex("\\s+")).joinToString(" ?") { Regex.escape(it) } })
    }

    /** 楽天銀行などの「… <受取人>(依頼人名:…」は受取人の部分だけを見る */
    private fun recipient(c: String) = c.substringBefore("(依頼人名")

    /** 口座名の最後の語（「イオン銀行 千絵」なら「千絵」）。同じ人のカードを選ぶのに使う */
    private fun owner(inst: String) = inst.trim().substringAfterLast(' ', "")

    private fun date(t: Tx): LocalDate? = runCatching { LocalDate.parse(t.date.replace('/', '-')) }.getOrNull()

    /**
     * 振替と判定した明細を transfer=true にし、理由を note に入れて返す。
     * すでに振替のもの・計算対象外のものはそのまま。
     */
    fun classify(tx: List<Tx>, family: Regex?): List<Tx> {
        if (tx.isEmpty()) return tx
        val cards = tx.map { it.account }.filter { it.contains("カード") }.toSet()
        // カードごとの、明細がある月
        val cardMonths = HashMap<String, MutableSet<String>>()
        for (t in tx) if (t.account in cards) cardMonths.getOrPut(t.account) { HashSet() }.add(t.month)

        fun namedOther(c: String): Boolean {
            val m = NAMED.find(recipient(c)) ?: return false
            val who = m.groupValues[1]
            return !(family?.containsMatchIn(who) ?: false) && !SELF_MOVE.containsMatchIn(who)
        }

        fun transferLike(t: Tx): Boolean {
            if (kotlin.math.abs(t.amount) < 3000 || namedOther(t.content)) return false
            if (t.account.contains("カード") || t.account.startsWith("楽天市場")) return false
            return t.big == "未分類" || t.big == "現金・カード" || t.mid == "その他入金" || TRANSFER_WORDS.containsMatchIn(t.content)
        }

        fun cardsFor(t: Tx): List<String>? {
            val c = t.content
            val brand: (String) -> Boolean = when {
                c.contains("イオンクレジツト") || c.contains("イオンカ-ド") -> { n -> n.contains("イオン") }
                c.contains("ラクテンカ-ド") || c.contains("楽天カード") -> { n -> n.contains("楽天カード") }
                SMBC_CARD.containsMatchIn(c) -> { n -> n.contains("三井住友カード") || n.contains("アルビス") }
                c.contains("ニコス") || c.uppercase().contains("MUFG") -> { n -> n.contains("MUFG") }
                c.contains("フアミマ") || c.contains("ポケツトカ-ド") -> { n -> n.contains("ファミマ") }
                // PayPayカードは自動でつながらないので、マネーフォワードの「未対応のカード」に PayPay の CSV を読み込んで使う
                c.uppercase().contains("PAYPAYカ-ド") || c.uppercase().contains("PAYPAYカード") -> { n -> n.uppercase().contains("PAYPAYカード") }
                else -> return null
            }
            val all = cards.filter(brand)
            val same = all.filter { owner(it).isNotEmpty() && owner(it) == owner(t.account) }
            return same.ifEmpty { all }
        }

        fun covered(names: List<String>, d: LocalDate): Boolean {
            val months = (0..2).map { d.minusMonths(it.toLong()).toString().take(7) }.toSet()
            return names.any { n -> cardMonths[n]?.any { it in months } == true }
        }

        val result = HashMap<String, String>()
        // 1) 同じ金額の出金と入金が、別の自分の口座で4日以内にあれば、口座間の移動
        val dates = tx.associate { it.id to date(it) }
        val insByAmt = tx.filter { it.amount > 0 }.groupBy { it.amount }
        val used = HashSet<String>()
        for (o in tx.filter { it.amount < 0 }.sortedBy { it.date }) {
            if (!transferLike(o)) continue
            val od = dates[o.id] ?: continue
            var best: Tx? = null; var bestGap = Long.MAX_VALUE
            for (i in insByAmt[-o.amount].orEmpty()) {
                if (i.id in used || i.account == o.account || !transferLike(i)) continue
                val id = dates[i.id] ?: continue
                val gap = kotlin.math.abs(ChronoUnit.DAYS.between(od, id))
                if (gap <= 4 && gap < bestGap) { best = i; bestGap = gap }
            }
            val i = best ?: continue
            if (!(o.inTotals || i.inTotals)) continue
            used += o.id; used += i.id
            val why = "口座間の移動（${o.account}→${i.account}）"
            if (o.inTotals) result[o.id] = why
            if (i.inTotals) result[i.id] = why
        }
        // 2) 片側だけの記録でも、内容から自分の口座どうしと分かるもの
        for (t in tx) {
            if (!t.inTotals || t.id in result) continue
            val c = t.content
            val d = dates[t.id]
            val cs = if (t.amount < 0) cardsFor(t) else null
            when {
                cs != null && cs.isNotEmpty() && d != null && covered(cs, d) -> result[t.id] = "カードの引き落とし（カード側の明細で支出を数えている）"
                INVEST.containsMatchIn(c) -> result[t.id] = "証券・暗号資産口座への入出金（資産の移動）"
                (family?.containsMatchIn(recipient(c)) == true) || SELF_MOVE.containsMatchIn(recipient(c)) -> result[t.id] = "家族の口座どうしの移動"
                CHARGE.containsMatchIn(c) && (t.big == "現金・カード" || t.big == "未分類") -> result[t.id] = "電子マネーへのチャージ"
            }
        }
        if (result.isEmpty()) return tx
        return tx.map { t -> result[t.id]?.let { t.copy(transfer = true, note = it) } ?: t }
    }
}
