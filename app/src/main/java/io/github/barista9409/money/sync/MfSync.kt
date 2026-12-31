package io.github.barista9409.money.sync

import android.content.Context
import io.github.barista9409.money.Settings
import io.github.barista9409.money.data.AccountView
import io.github.barista9409.money.data.Csv
import io.github.barista9409.money.data.DataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth

/**
 * マネーフォワードから同期する：一括更新を頼む → 待つ → 入出金・資産推移・保有資産・負債・口座の残高を読む
 * → 今の Money-data に書き足す（変わったファイルだけ、moneyforward/<今日>/ に書く）→ 読み込み直す。
 */
object MfSync {
    data class Fetched(
        val months: Map<YearMonth, List<List<String>>>,
        val days: List<MfParse.Day>,
        val holdings: List<MfParse.Holding>,
        val liabilities: List<MfParse.Liability>,
        val balances: Map<String, Long>,
    )

    /** 失敗の理由を、画面に出す言葉にする（つながらないときは英語の説明しか出ないため） */
    fun errorText(e: Throwable): String =
        if (e is IOException) "ネットにつながりませんでした。電波のよいところで「今すぐ同期」を押すか、自動のやり直しを待ってください" else e.message ?: e.toString()

    /** 同期を1回行い、結果の説明を返す。進み具合は progress に渡す */
    suspend fun run(context: Context, progress: (String) -> Unit = {}): String = withContext(Dispatchers.IO) {
        val settings = Settings(context)
        val source = DataSource(context)
        if (settings.token.isBlank()) throw IllegalStateException("設定で GitHub の鍵を入れてください")
        val mf = MfClient()

        progress("マネーフォワードに一括更新を頼んでいます")
        val accounts = mf.get("/accounts").doc()
        val aggUrl = MfParse.aggregationUrl(accounts)
        if (aggUrl != null) {
            val token = MfParse.csrfToken(accounts).orEmpty()
            runCatching {
                mf.post(aggUrl, mapOf("authenticity_token" to token), mapOf(
                    "X-CSRF-Token" to token, "X-Requested-With" to "XMLHttpRequest",
                    "Referer" to MfClient.BASE + "/accounts", "Origin" to MfClient.BASE,
                ))
            }
            // 金融機関からの取得が終わるのを待つ（最大3分）
            delay(30_000)
            for (i in 0 until 15) {
                val t = mf.get("/accounts").doc().text()
                if (!t.contains("更新中") && !t.contains("取得中")) break
                progress("金融機関から取得しています（${(i + 1) * 10 + 30}秒）")
                delay(10_000)
            }
        }

        progress("入出金を読んでいます")
        val today = LocalDate.now()
        val latest = source.cachedPaths().mapNotNull { Regex("^transactions/(\\d{4})\\.csv$").find(it)?.groupValues?.get(1) }.maxOrNull()
        val lastMonth = latest?.let { y -> source.cachedText("transactions/$y.csv")?.let(::latestMonth) }
        val months = monthsToFetch(lastMonth, YearMonth.from(today))
        val fetchedMonths = months.associateWith { ym ->
            MfParse.cfCsv(mf.get("/cf/csv?from=${ym.year}/%02d/01&month=${ym.monthValue}&year=${ym.year}".format(ym.monthValue)).bytes)
        }

        progress("資産と口座を読んでいます")
        val days = MfParse.history(mf.get("/bs/history").doc())
        if (days.isEmpty()) throw IllegalStateException("資産推移の画面が読めませんでした（画面の作りが変わったかもしれません）")
        val accountsPage = mf.get("/accounts").doc()
        val fetched = Fetched(
            months = fetchedMonths,
            days = days,
            holdings = MfParse.portfolio(mf.get("/bs/portfolio").doc()),
            liabilities = runCatching { MfParse.liabilities(mf.get("/bs/liability").doc()) }.getOrDefault(emptyList()),
            balances = MfParse.accountBalances(accountsPage),
        )

        val changed = merge(source::cachedText, fetched)
        val n = fetched.months.values.sumOf { it.size }
        val accountRows = source.cachedText("accounts.csv")?.let { Csv.parse(it).drop(1) }.orEmpty().filter { it.size >= 3 }
        val matched = accountRows.count { balanceOf(fetched.balances, it[0]) != null }
        val filled = accountRows.count { balanceOf(fetched.balances, it[0]) == null && balanceFromHoldings(fetched.holdings, it) != null }
        val summary = "入出金 ${months.size}か月分（${n}件）、資産推移 ${days.last().date} まで、保有資産 ${fetched.holdings.size}件、口座の残高 ${matched}件" +
            (if (filled > 0) "（ほかに保有資産の合計から ${filled}件）" else "") +
            (if (fetched.holdings.isEmpty()) "（保有資産の画面が読めませんでした）" else "") +
            (if (matched == 0) "（口座の画面が読めませんでした：${fetched.balances.size}件、表の見出し：${MfParse.tableHeads(accountsPage)}）" else "")
        if (changed.isNotEmpty()) {
            progress("Money-data に書き込んでいます")
            val dir = "moneyforward/$today/"
            MoneyDataWriter(settings.dataRepo, settings.token)
                .commit(changed.mapKeys { dir + it.key }, "マネーフォワードから同期（$today、Money アプリ）")
        }
        progress("読み込み直しています")
        source.sync()
        settings.lastMfSync = System.currentTimeMillis()
        settings.lastMfResult = summary
        summary
    }

    private fun norm(s: String) = io.github.barista9409.money.data.Text.normalize(s).replace(" ", "")

    /** 新しく見つかった口座の種別を名前から決める（口座タブの並びに使う） */
    fun typeOf(name: String): String = when {
        name.contains("カード") -> "カード"
        name.contains("証券") || name.contains("持株") -> "証券"
        name.contains("年金") -> "年金"
        name.contains("銀行") || name.contains("信金") || name.contains("信用金庫") || name.contains("金庫") -> "銀行"
        name.contains("ビットコイン") || name.contains("bitFlyer", true) || name.contains("コイン") -> "暗号資産"
        name.contains("ポイント") || name.contains("マイル") -> "ポイント"
        name.contains("Pay", true) || name.contains("Suica") || name.contains("Kyash", true) || name.contains("WAON") || name.contains("nanaco") -> "電子マネー"
        else -> "その他"
    }

    /** 口座の名前で残高を探す（全角・半角や空白の違い、後ろに付いた説明は気にしない） */
    fun balanceOf(balances: Map<String, Long>, name: String): Long? {
        balances[name]?.let { return it }
        val k = norm(name)
        if (k.isEmpty()) return null
        balances.entries.firstOrNull { norm(it.key) == k }?.let { return it.value }
        return balances.entries.filter { norm(it.key).startsWith(k) }.singleOrNull()?.value
    }

    /**
     * 口座の画面で残高が読めなかった口座（accounts.csv の行）の残高を、保有資産の合計から出す。保有資産にない口座は null。
     * カードは保有資産に出るのがポイントだけで、残高ではないので対象にしない
     */
    fun balanceFromHoldings(holdings: List<MfParse.Holding>, row: List<String>): Long? =
        if (row[1] == "カード") null
        else holdings.filter { AccountView.matches(row[0], it.institution) }.takeIf { it.isNotEmpty() }?.sumOf { it.value }

    /** 入出金の CSV（見出し付き）で、いちばん新しい月 */
    fun latestMonth(text: String): YearMonth? = Csv.parse(text).drop(1).mapNotNull { r ->
        r.getOrNull(1)?.let { d -> runCatching { YearMonth.of(d.substring(0, 4).toInt(), d.substring(5, 7).toInt()) }.getOrNull() }
    }.maxOrNull()

    /** 読む月：手元のいちばん新しい月の前の月から、今月まで（手元になければ先月と今月） */
    fun monthsToFetch(last: YearMonth?, now: YearMonth): List<YearMonth> {
        var m = (last ?: now).minusMonths(1)
        if (m.isBefore(now.minusMonths(12))) m = now.minusMonths(12)
        val out = mutableListOf<YearMonth>()
        while (!m.isAfter(now)) { out += m; m = m.plusMonths(1) }
        return out
    }

    /**
     * 読んだものを今のファイルに書き足し、変わったファイル（取得日フォルダからの相対パス → 中身）を返す。
     * current は今のファイルの中身（なければ null）
     */
    fun merge(current: (String) -> String?, f: Fetched, today: LocalDate = LocalDate.now()): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        fun put(path: String, text: String) { if (current(path) != text) out[path] = text }

        // 入出金：読んだ月の行を入れ替える（年ごとのファイル）
        for (year in f.months.keys.map { it.year }.distinct()) {
            val path = "transactions/$year.csv"
            val monthsOfYear = f.months.keys.filter { it.year == year }.map { "%04d/%02d".format(it.year, it.monthValue) }.toSet()
            val keep = current(path)?.let { Csv.parse(it).drop(1) }.orEmpty().filter { r -> r.getOrNull(1)?.take(7) !in monthsOfYear }
            val add = f.months.filterKeys { it.year == year }.values.flatten()
            val rows = (keep + add).sortedWith(compareByDescending<List<String>> { it.getOrNull(1).orEmpty() })
            put(path, MfParse.TX_HEADER + "\n" + Csv.write(rows))
        }

        // 資産推移：日次の行を入れ替え、終わった月で月末の行がなければ、その月の最後の日次から作る
        val histText = current("asset_history.csv")
        val head = listOf("日付", "区分", "合計") + MfParse.HISTORY_PARTS
        val rows = histText?.let { Csv.parse(it).drop(1) }.orEmpty().associateBy { it[0] to it[1] }.toMutableMap()
        for (d in f.days) {
            rows[d.date to "日次"] = listOf(d.date, "日次", d.total.toString()) + MfParse.HISTORY_PARTS.map { (d.parts[it] ?: 0L).toString() }
        }
        val thisMonth = f.days.maxOf { it.date }.take(7)
        val daily = rows.values.filter { it[1] == "日次" }.groupBy { it[0].take(7) }
        for ((month, list) in daily) {
            if (month >= thisMonth || rows.containsKey(month to "月末")) continue
            val last = list.maxBy { it[0] }
            rows[month to "月末"] = listOf(month, "月末") + last.drop(2)
        }
        val sorted = rows.values.sortedBy { if (it[1] == "月末") it[0] + "-99" else it[0] }
        put("asset_history.csv", "\uFEFF" + Csv.write(listOf(head) + sorted))

        // 保有資産・負債：読めたときだけ入れ替える
        if (f.holdings.isNotEmpty()) {
            val h = listOf(listOf("ID", "種類", "名称", "評価額", "評価損益", "保有金融機関", "前日比")) +
                f.holdings.mapIndexed { i, x -> listOf((i + 1).toString(), x.kind, x.name, x.value.toString(), x.profit?.toString().orEmpty(), x.institution, x.dayChange?.toString().orEmpty()) }
            put("holdings.csv", Csv.write(h))
        }
        if (f.liabilities.isNotEmpty()) {
            val l = listOf(listOf("ID", "種類", "名称", "金融機関", "残高")) +
                f.liabilities.mapIndexed { i, x -> listOf((i + 1).toString(), x.kind, x.name, x.institution, x.balance.toString()) }
            put("liabilities.csv", Csv.write(l))
        }

        // 口座：残高を新しくし、マネーフォワードで新しく登録した口座を足す（消した口座は残す。過去の明細があるため）。
        // 口座の画面で読めなかった口座は、保有資産の合計を残高にする
        val acc = current("accounts.csv")?.let { Csv.parse(it) }.orEmpty().filter { r -> r.any { it.isNotBlank() } }
        if ((f.balances.isNotEmpty() || f.holdings.isNotEmpty()) && acc.isNotEmpty()) {
            val old = acc.drop(1)
            val body = old.map { r -> (balanceOf(f.balances, r[0]) ?: balanceFromHoldings(f.holdings, r))?.let { b -> r.toMutableList().also { it[2] = b.toString() } } ?: r }
            // 読み取りが正しいと分かるとき（今の口座の半分以上が見つかったとき）だけ足す。読み違いで変な口座が増えないように
            val found = old.count { balanceOf(f.balances, it[0]) != null }
            val added = if (found * 2 < old.size) emptyList() else f.balances.filterKeys { k -> old.none { balanceOf(mapOf(k to 0L), it[0]) != null } }
                .map { (k, b) -> listOf(k, typeOf(k), b.toString(), today.toString().replace('-', '/')) }
            put("accounts.csv", Csv.write(listOf(acc[0]) + body + added))
        }
        return out
    }
}
