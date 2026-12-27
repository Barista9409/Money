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
    /** メールの利用速報から作った明細の ID の頭（Money-data の mail/ フォルダの CSV） */
    const val MAIL_ID = "mail:"
    /** 速報メールが届かなかった利用（引き落とし額と速報の合計の差）の明細の名前 */
    const val MAIL_GAP = "速報メールにない利用（引き落とし額との差）"
    private val INVEST = Regex("楽天証券|マネツクス|マネックス|SBIシヨウケン|SBI証券|トウシンツミタテ|NOMURA|ノムラシヨウケン|コインチエツク|ビツトフライ ?ヤ|bitFlyer|XMTRADING|XM TRADING|野村證券|トレイダ-ズ証券|IG証券|証拠金|委託保証金", RegexOption.IGNORE_CASE)
    private val SELF_MOVE = Regex("定額自動入金|ジドウニユウキン|SMBC\\(ミツイスミトモギ|SMBC\\(ソニ-ギンコウ|カ-ド入金 イオン銀行")
    // 「カ)キヤツシユ」は Kyash（プリペイド）への入金
    private val CHARGE = Regex("KYASH|カ\\)キヤツシユ|カ\\)キャッシュ|RS キヤツシユ|チャージ|PayPay銀行チャージ", RegexOption.IGNORE_CASE)
    private val TRANSFER_WORDS = Regex("振込|振替|フリコミ|ジドウキ|ATM|CD |普通預金|チャージ|入金|出金|IB振込|カ-ド|クレジツト|KYASH", RegexOption.IGNORE_CASE)
    private val NAMED = Regex("(?:振込|フリコミ\\d*)\\s*(.+)")
    private val SMBC_CARD = Regex("ミツイスミトモカ-?ド|ミツイスミトモカード|SMBCカ-ド")

    /** カードごとの請求額（Money-data の mail/ の …_bills.csv） */
    data class Bill(val account: String, val date: LocalDate, val amount: Long)

    fun parseBills(text: String): List<Bill> = Csv.records(text).mapNotNull { r ->
        val d = runCatching { LocalDate.parse(r["支払日"].orEmpty().replace('/', '-')) }.getOrNull() ?: return@mapNotNull null
        val a = r["請求額"]?.trim()?.toLongOrNull() ?: return@mapNotNull null
        Bill(r["口座"].orEmpty().trim(), d, a)
    }

    /**
     * メールから作ったカードの利用残高（まだ引き落とされていない額）＝ 引き落とし前の請求額 ＋ まだ請求に入っていない利用の合計。
     * 利用は月末で締め、翌月に引き落とされる。請求額のお知らせが来ていない月は、先月までさかのぼって利用の合計で数える。
     * 銀行の明細に引き落としがあるか、支払日から10日より多くたった請求は、支払い済みとみなす
     */
    fun mailDebts(tx: List<Tx>, bills: List<Bill>, today: LocalDate): List<Liability> =
        tx.groupBy { it.account }.filter { (_, l) -> l.all { it.id.startsWith(MAIL_ID) } }.map { (card, l) ->
            val mine = bills.filter { it.account == card }.associateBy { it.date }.values
            val unpaid = mine.filter { b ->
                !b.date.isBefore(today.minusDays(10)) && tx.none { t ->
                    t.amount == -b.amount && !t.account.contains("カード") &&
                        date(t)?.let { kotlin.math.abs(ChronoUnit.DAYS.between(it, b.date)) <= 5 } == true
                }
            }.sumOf { it.amount }
            val billed = mine.maxOfOrNull { it.date.minusMonths(1).toString().take(7) } ?: ""
            val lastMonth = today.minusMonths(1).toString().take(7)
            val open = l.filter { it.counted && it.month > billed && it.month >= lastMonth }.sumOf { -it.amount }
            Liability("$MAIL_ID$card", "クレジットカード利用残高", "ご利用残高", card, unpaid + open)
        }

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
    fun classify(tx: List<Tx>, family: Regex?, bills: List<Bill> = emptyList()): List<Tx> {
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
                // PayPayカードは自動でつながらないので、メールの利用速報から作った明細（Money-data の mail/）を使う
                c.uppercase().contains("PAYPAYカ-ド") || c.uppercase().contains("PAYPAYカード") || c.contains("ペイペイカ-ド") || c.contains("ペイペイカード") ->
                    { n -> n.uppercase().contains("PAYPAYカード") }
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
        val debitCard = HashMap<String, String>()  // カードの引き落とし → どのカードの分か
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
                cs != null && cs.isNotEmpty() && d != null && covered(cs, d) -> {
                    result[t.id] = "カードの引き落とし（カード側の明細で支出を数えている）"
                    debitCard[t.id] = whichCard(cs, -t.amount, d, bills, tx)
                }
                INVEST.containsMatchIn(c) -> result[t.id] = "証券・暗号資産口座への入出金（資産の移動）"
                (family?.containsMatchIn(recipient(c)) == true) || SELF_MOVE.containsMatchIn(recipient(c)) -> result[t.id] = "家族の口座どうしの移動"
                CHARGE.containsMatchIn(c) && (t.big == "現金・カード" || t.big == "未分類") -> result[t.id] = "電子マネーへのチャージ"
            }
        }
        if (result.isEmpty()) return tx
        return tx.map { t -> result[t.id]?.let { t.copy(transfer = true, note = it) } ?: t } + mailGaps(tx, debitCard, dates)
    }

    /**
     * 引き落としがどのカードの分か。同じ額の請求（支払日の前後5日）があればそのカード、
     * なければいちばん前から使っているカード（2枚目を作る前の引き落としは1枚目の分のため）
     */
    private fun whichCard(cards: List<String>, amount: Long, d: LocalDate, bills: List<Bill>, tx: List<Tx>): String {
        if (cards.size == 1) return cards.first()
        bills.firstOrNull { it.account in cards && it.amount == amount && kotlin.math.abs(ChronoUnit.DAYS.between(it.date, d)) <= 5 }
            ?.let { return it.account }
        return cards.minByOrNull { c -> tx.filter { it.account == c }.minOfOrNull { it.date } ?: "9999" } ?: cards.first()
    }

    /**
     * 利用速報のメールは、すべての利用に届くわけではない。メールから作ったカードは、引き落とし（利用月の翌月）の額と
     * その月の速報の合計の差を「速報メールにない利用」として利用月の末日に足し、銀行側を振替にしても支出の合計が変わらないようにする。
     * 速報の合計のほうが多い月（翌月の請求に回った利用など）の差は、次の月に持ち越す
     */
    private fun mailGaps(tx: List<Tx>, debitCard: Map<String, String>, dates: Map<String, LocalDate?>): List<Tx> {
        val mailCards = tx.groupBy { it.account }.filter { (_, l) -> l.all { it.id.startsWith(MAIL_ID) } }.keys
        if (mailCards.isEmpty()) return emptyList()
        val out = ArrayList<Tx>()
        for (card in mailCards) {
            // 利用月 → 引き落とし額
            val debits = java.util.TreeMap<String, Long>()
            for (t in tx) {
                if (debitCard[t.id] != card) continue
                val d = dates[t.id] ?: continue
                val m = d.minusMonths(1).toString().take(7)
                debits[m] = (debits[m] ?: 0L) - t.amount
            }
            val used = tx.filter { it.account == card && it.counted }.groupBy { it.month }.mapValues { (_, l) -> -l.sumOf { it.amount } }
            var carry = 0L
            for ((m, paid) in debits) {
                val gap = paid - (used[m] ?: 0L) + carry
                if (gap <= 0) { carry = gap; continue }
                carry = 0L
                val last = java.time.YearMonth.parse(m).atEndOfMonth().toString().replace('-', '/')
                out += Tx(date = last, content = MAIL_GAP, amount = -gap, account = card, big = "未分類", mid = "未分類",
                    memo = "", transfer = false, counted = true, id = "${MAIL_ID}gap:$card:$m", note = "")
            }
        }
        return out
    }
}
