package io.github.barista9409.money.sync

import io.github.barista9409.money.data.Csv
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.nio.charset.Charset

/**
 * マネーフォワード（Web 版）の画面から必要な値を読み出す。
 * 画面の作りが少し変わっても読めるよう、表は見出しの文字で列を探す。
 */
object MfParse {
    data class Day(val date: String, val total: Long, val parts: Map<String, Long>)
    data class Holding(val kind: String, val name: String, val value: Long, val profit: Long?, val institution: String, val dayChange: Long? = null)
    data class Liability(val kind: String, val name: String, val institution: String, val balance: Long)

    /** 資産推移の列（Money-data の asset_history.csv と同じ並び） */
    val HISTORY_PARTS = listOf("預金・現金", "株式(現物)", "投資信託", "暗号資産", "年金", "ポイント")

    /** 「73,450,188円」「-1,234円」→ 数。数字がなければ null */
    fun yen(s: String): Long? {
        val t = s.replace('−', '-').replace('－', '-').replace("円", "").replace(",", "").replace("¥", "").trim()
        val m = Regex("-?\\d+").find(t) ?: return null
        return m.value.toLongOrNull()
    }

    /** 「2026/12/14」「2026-12-14」「2026年12月14日」→「2026-12-14」 */
    fun date(s: String): String? {
        val m = Regex("(\\d{4})\\D(\\d{1,2})\\D(\\d{1,2})").find(s) ?: return null
        val (y, mo, d) = m.destructured
        return "%s-%02d-%02d".format(y, mo.toInt(), d.toInt())
    }

    private fun cells(tr: Element): List<String> = tr.select("> th, > td").map { it.text().trim() }

    /** 見出し行（th を含む最初の行）と、残りの行 */
    private fun headAndRows(table: Element): Pair<List<String>, List<List<String>>>? {
        val trs = table.select("tr")
        val headIdx = trs.indexOfFirst { it.select("> th").isNotEmpty() }
        if (headIdx < 0) return null
        val head = cells(trs[headIdx])
        val rows = trs.drop(headIdx + 1).map { cells(it) }.filter { r -> r.any { it.isNotEmpty() } }
        return head to rows
    }

    private fun col(head: List<String>, vararg keys: String): Int =
        keys.firstNotNullOfOrNull { k -> head.indexOfFirst { it.contains(k) }.takeIf { it >= 0 } } ?: -1

    /** 資産推移（/bs/history）の表。日付と各資産の額 */
    fun history(doc: Document): List<Day> {
        for (table in doc.select("table")) {
            val (head, rows) = headAndRows(table) ?: continue
            val dIdx = col(head, "日付")
            val tIdx = col(head, "合計")
            if (dIdx < 0 || tIdx < 0) continue
            val partIdx = mapOf(
                "預金・現金" to col(head, "預金"),
                "株式(現物)" to col(head, "株式"),
                "投資信託" to col(head, "投資信託"),
                "暗号資産" to head.indexOfFirst { it.contains("暗号") && !it.contains("預金") },
                "年金" to col(head, "年金"),
                "ポイント" to col(head, "ポイント"),
            )
            val out = rows.mapNotNull { r ->
                val d = r.getOrNull(dIdx)?.let(::date) ?: return@mapNotNull null
                val total = r.getOrNull(tIdx)?.let(::yen) ?: return@mapNotNull null
                Day(d, total, partIdx.mapValues { (_, i) -> if (i >= 0) r.getOrNull(i)?.let(::yen) ?: 0L else 0L })
            }
            if (out.isNotEmpty()) return out.sortedBy { it.date }
        }
        return emptyList()
    }

    /** 表の前にある見出し（h1〜h4）か、囲んでいる section の見出し */
    private fun headingOf(table: Element): String {
        var e: Element? = table
        while (e != null) {
            var p = e.previousElementSibling()
            while (p != null) {
                val h = if (p.tagName().matches(Regex("h[1-4]"))) p else p.selectFirst("h1, h2, h3, h4")
                if (h != null) return h.text()
                p = p.previousElementSibling()
            }
            e = e.parent()
        }
        return ""
    }

    private fun kindOf(heading: String): String? = when {
        heading.contains("預金") || heading.contains("現金") -> "預金・現金"
        heading.contains("株式") -> "株式(現物)"
        heading.contains("投資信託") -> "投資信託"
        heading.contains("年金") -> "年金"
        heading.contains("ポイント") || heading.contains("マイル") -> "ポイント"
        heading.contains("債券") -> "債券"
        heading.contains("暗号") -> "暗号資産"
        heading.contains("その他") -> "その他"
        else -> null
    }

    /**
     * 表を囲む要素の id・class から種類を見分ける（マネーフォワードの保有資産の画面は
     * portfolio_det_depo・_eq・_mf・_pns・_po などの区切りに分かれている）
     */
    private fun kindOfBlock(table: Element): String? {
        val kinds = mapOf("depo" to "預金・現金", "eq" to "株式(現物)", "mf" to "投資信託", "pns" to "年金", "po" to "ポイント", "bd" to "債券")
        table.classNames().firstNotNullOfOrNull { c -> kinds[c.removePrefix("table-").takeIf { c.startsWith("table-") }] }?.let { return it }
        var e: Element? = table
        while (e != null) {
            Regex("portfolio_det_([a-z]+)").find(e.id())?.let { m -> kinds[m.groupValues[1]]?.let { return it } }
            e = e.parent()
        }
        return null
    }

    /** 保有資産（/bs/portfolio）。種類ごとの表から、名称・評価額・評価損益・金融機関 */
    fun portfolio(doc: Document): List<Holding> {
        val out = mutableListOf<Holding>()
        for (table in doc.select("table")) {
            val (head, rows) = headAndRows(table) ?: continue
            // 見出しは前の区切りのものを拾うことがある（ポイントの表が「年金」になっていた）ので、表の作りを先に見る
            // ポイントの表は「ポイント・マイル数」の列で見分ける（実機では囲みの名前でも年金と読まれていた）
            val kind = if (head.any { it.contains("ポイント") }) "ポイント" else kindOfBlock(table) ?: kindOf(headingOf(table)) ?: continue
            val nameIdx = col(head, "銘柄名", "種類・名称", "名称")
            val valIdx = col(head, "評価額", "残高", "現在価値", "現在の価値")
            val instIdx = col(head, "保有金融機関", "金融機関")
            if (nameIdx < 0 || valIdx < 0) continue
            val profitIdx = head.indexOfFirst { it.contains("評価損益") && !it.contains("率") }
            val dayIdx = head.indexOfFirst { it.contains("前日比") && !it.contains("率") }
            for (r in rows) {
                val name = r.getOrNull(nameIdx).orEmpty()
                val v = r.getOrNull(valIdx)?.let(::yen) ?: continue
                if (name.isBlank() || name.startsWith("合計")) continue
                out += Holding(kind, name, v, if (profitIdx >= 0) r.getOrNull(profitIdx)?.let(::yen) else null,
                    if (instIdx >= 0) r.getOrNull(instIdx).orEmpty() else "",
                    if (dayIdx >= 0) r.getOrNull(dayIdx)?.let(::yen) else null)
            }
        }
        return out
    }

    /** 負債（/bs/liability）。種類・名称・金融機関・残高 */
    fun liabilities(doc: Document): List<Liability> {
        val out = mutableListOf<Liability>()
        for (table in doc.select("table")) {
            val (head, rows) = headAndRows(table) ?: continue
            val kIdx = col(head, "種類")
            val nIdx = col(head, "名称")
            val bIdx = col(head, "残高")
            val iIdx = col(head, "金融機関")
            if (kIdx < 0 || bIdx < 0 || iIdx < 0) continue
            for (r in rows) {
                val b = r.getOrNull(bIdx)?.let(::yen) ?: continue
                val k = r.getOrNull(kIdx).orEmpty()
                if (k.isBlank() || k.startsWith("合計")) continue
                out += Liability(k, if (nIdx >= 0) r.getOrNull(nIdx).orEmpty() else "", r.getOrNull(iIdx).orEmpty(), b)
            }
        }
        return out
    }

    /** 口座一覧（/accounts）。金融機関の名前 → 残高 */
    fun accountBalances(doc: Document): Map<String, Long> {
        val out = LinkedHashMap<String, Long>()
        for (table in doc.select("table")) {
            val (head, rows) = headAndRows(table) ?: continue
            val nIdx = col(head, "金融機関")
            val bIdx = col(head, "残高")
            if (nIdx < 0 || bIdx < 0) continue
            for (tr in table.select("tr")) {
                val tds = tr.select("> th, > td")
                if (tds.size <= maxOf(nIdx, bIdx) || tr.select("> td").isEmpty()) continue
                // 名前の欄には「編集」などの文字も入るので、最初のリンクの文字を名前にする
                val cell = tds[nIdx]
                val n = (cell.selectFirst("a")?.text() ?: cell.text()).trim()
                val b = yen(tds[bIdx].text()) ?: continue
                if (n.isNotBlank() && !n.startsWith("合計")) out[n] = b
            }
        }
        return out
    }

    /**
     * 画面にある表の見出しと行数（読めなかったときに、画面の作りを知るため）。
     * 金額や口座の名前を出さないよう、見出しだけの行に限り、数字の入った見出しは伏せる
     */
    fun tableHeads(doc: Document): String = doc.select("table").joinToString(" / ") { table ->
        val trs = table.select("tr")
        val head = trs.firstOrNull { it.select("> th").isNotEmpty() && it.select("> td").isEmpty() }
        val names = head?.let(::cells)?.joinToString("・") { c -> if (c.any(Char::isDigit)) "（数字）" else c.take(12) } ?: "見出しなし"
        "$names（${trs.size - (if (head != null) 1 else 0)}行）"
    }.ifEmpty { "表なし" }

    /** 「一括更新」の送り先。見つからなければ null */
    fun aggregationUrl(doc: Document): String? {
        val el = doc.select("a, button, input[type=submit]").firstOrNull {
            it.text().trim() == "一括更新" || it.attr("value").trim() == "一括更新"
        } ?: return null
        el.closest("form")?.let { f -> return f.absUrl("action").ifBlank { f.attr("action") } }
        val href = el.absUrl("href").ifBlank { el.attr("href") }
        return href.takeIf { it.isNotBlank() && !it.startsWith("javascript") && it != "#" }
            ?: el.attr("data-url").takeIf { it.isNotBlank() }
    }

    fun csrfToken(doc: Document): String? = doc.selectFirst("meta[name=csrf-token]")?.attr("content")

    /** 入出金の CSV（Shift_JIS）を、Money-data と同じ列の行にする。見出しは返さない */
    fun cfCsv(bytes: ByteArray): List<List<String>> {
        val cs = runCatching { Charset.forName("windows-31j") }.getOrElse { Charset.forName("Shift_JIS") }
        val rows = Csv.parse(String(bytes, cs))
        if (rows.isEmpty()) return emptyList()
        val head = rows[0]
        val want = listOf("計算対象", "日付", "内容", "金額（円）", "保有金融機関", "大項目", "中項目", "メモ", "振替", "ID")
        val idx = want.map { w -> head.indexOfFirst { it.trim() == w } }
        if (idx.any { it < 0 }) throw IllegalStateException("入出金の CSV の列が変わりました（${head.joinToString()}）")
        return rows.drop(1).map { r -> idx.map { r.getOrElse(it) { "" } } }
    }

    const val TX_HEADER = "計算対象,日付,内容,金額（円）,保有金融機関,大項目,中項目,メモ,振替,ID"
}
