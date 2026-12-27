package io.github.barista9409.money.data

import android.content.Context
import io.github.barista9409.money.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Money-data（非公開リポジトリ）から CSV を読む（書き込みは sync/MoneyDataWriter が行う）。
 * moneyforward/<取得日>/ のフォルダを重ね、同じファイルは新しい取得日のものを使う。
 * corrections/transfers.csv があれば、そこに挙がった明細を振替として扱う。
 * corrections/manual.csv（アプリで手で直した判定）は、そのあとに当てる。
 * app/groups.csv（アプリで決めたグループ）も受け取る。
 * mail/ フォルダの CSV（メールの利用速報から作ったカードの明細。列はマネーフォワードの明細と同じ）も明細に足す。
 * mail/ の …_bills.csv はカードごとの請求額で、銀行の引き落としがどのカードの分かを見分けるのに使う。
 * 受け取ったファイルは端末の中（アプリ専用の領域）に控え、通信できないときもそれを表示する。
 * 中身は Git の sha で決まるので、変わっていないファイルは二度取りに行かない。
 */
class DataSource(private val context: Context) {
    class HttpError(val code: Int, message: String) : Exception(message)

    private val settings = Settings(context)
    private val dir = File(context.filesDir, "data").apply { mkdirs() }
    private val blobs = File(dir, "blobs").apply { mkdirs() }
    private val indexFile = File(dir, "index.json")

    /** 控えにあるデータを読む（なければ null） */
    suspend fun loadCached(): MoneyData? = withContext(Dispatchers.Default) {
        val idx = readIndex() ?: return@withContext null
        runCatching { build(idx.first, idx.second) { sha -> File(blobs, sha).readText() } }.getOrNull()
    }

    /** GitHub から最新を受け取り、控えを入れ替える。戻り値は（データ, 新しく受け取ったファイル数） */
    suspend fun sync(): Pair<MoneyData, Int> = withContext(Dispatchers.IO) {
        val token = settings.token
        if (token.isBlank()) throw IllegalStateException("設定で GitHub の鍵を入れてください")
        val repo = settings.dataRepo
        val branch = call(repo, token, "").let { JSONObject(it).optString("default_branch", "main") }
        val tree = JSONObject(call(repo, token, "/git/trees/$branch?recursive=1"))
        if (tree.optBoolean("truncated")) throw IllegalStateException("ファイルが多すぎて一覧を読み切れませんでした")
        val all = mutableMapOf<String, String>()
        val arr: JSONArray = tree.getJSONArray("tree")
        for (i in 0 until arr.length()) {
            val e = arr.getJSONObject(i)
            if (e.optString("type") == "blob") all[e.getString("path")] = e.getString("sha")
        }
        val snapshot = latestSnapshot(all.keys) ?: throw IllegalStateException("$repo に moneyforward/<日付>/asset_history.csv が見つかりません")
        val files = overlay(all).toMutableMap()
        // 振替の判定（取得日によらない）も一緒に受け取る
        for (p in listOf(CORRECTIONS, FAMILY, MANUAL, CATEGORIES, Items.FILE, Business.FILE, Plans.FILE, Groups.FILE, MoneyData.MANUAL_LIABILITIES)) all[p]?.let { files[p] = it }
        // メールの利用速報から作ったカードの明細（取得日によらない）
        for ((p, sha) in all) if (isMailFile(p)) files[p] = sha
        // 取得日ごとの保有資産（値動きを見るため。小さいので全部受け取る）
        files.putAll(holdingSnapshots(all))
        var fetched = 0
        for ((_, sha) in files) {
            val f = File(blobs, sha)
            if (f.isFile) continue
            val bytes = raw(repo, token, "/git/blobs/$sha")
            val tmp = File(blobs, "$sha.tmp"); tmp.writeBytes(bytes); tmp.renameTo(f)
            fetched++
        }
        val data = build(snapshot, files) { sha -> File(blobs, sha).readText() }
        writeIndex(snapshot, files)
        // 使わなくなった控えを消す
        val keep = files.values.toSet()
        blobs.listFiles()?.forEach { if (it.name !in keep) it.delete() }
        settings.lastSync = System.currentTimeMillis()
        data to fetched
    }

    /** 控えにあるファイル（取得日フォルダからの相対パス → 中身）。同期で書き足すときの元にする */
    fun cachedText(path: String): String? {
        val sha = readIndex()?.second?.get(path) ?: return null
        return File(blobs, sha).takeIf { it.isFile }?.readText()
    }

    fun cachedPaths(): Set<String> = readIndex()?.second?.keys.orEmpty()

    fun clear() {
        dir.deleteRecursively(); dir.mkdirs(); blobs.mkdirs()
        settings.lastSync = 0
    }

    private fun build(snapshot: String, files: Map<String, String>, read: (String) -> String): MoneyData {
        fun text(path: String): String? = files[path]?.let(read)
        val groups = files.keys.filter { it.startsWith("groups/asset_history_") }.sorted().associate { p ->
            val name = p.removePrefix("groups/asset_history_").removeSuffix(".csv").replace('_', ' ')
            name to MoneyData.parseHistory(read(files.getValue(p)))
        }
        val bills = files.keys.filter { isMailBills(it) }.flatMap { Transfers.parseBills(read(files.getValue(it))) }
        val tx = files.keys.filter { it.startsWith("transactions/") || (isMailFile(it) && !isMailBills(it)) }.sorted()
            .flatMap { MoneyData.parseTransactions(read(files.getValue(it))) }
            .let { Transfers.classify(it, Transfers.familyPattern(text(FAMILY)), bills) }
            .let { MoneyData.applyCorrections(it, text(CORRECTIONS)) }
            .let { MoneyData.applyCorrections(it, text(MANUAL)) }
            .let { Categories.apply(it, Categories.parseRules(text(CATEGORIES))) }
            .let { Items.apply(it, text(Items.FILE)) }
            .let { Business.apply(it, text(Business.FILE)) }
            .sortedWith(compareByDescending<Tx> { it.date }.thenBy { it.id })
        return MoneyData(
            snapshot = snapshot,
            history = text("asset_history.csv")?.let(MoneyData::parseHistory).orEmpty(),
            groups = groups,
            members = text("groups/group_members.csv")?.let(MoneyData::parseMembers).orEmpty(),
            transactions = tx,
            holdings = text("holdings.csv")?.let(MoneyData::parseHoldings).orEmpty(),
            accounts = text("accounts.csv")?.let(MoneyData::parseAccounts).orEmpty().let { accs ->
                // メールから作ったカードは口座一覧にないので、カードとして足す
                accs + tx.filter { it.id.startsWith(Transfers.MAIL_ID) }.map { it.account }.distinct()
                    .filter { n -> accs.none { it.name == n } }.map { Account(it, "カード", null, "") }
            },
            // メールから作ったカードの利用残高と、マネーフォワードにない負債（手で入れたもの）も足す
            liabilities = text("liabilities.csv")?.let(MoneyData::parseLiabilities).orEmpty() +
                Transfers.mailDebts(tx, bills, java.time.LocalDate.now()) +
                text(MoneyData.MANUAL_LIABILITIES)?.let(MoneyData::parseManualLiabilities).orEmpty(),
            budgets = text("budgets.csv")?.let(MoneyData::parseBudgets).orEmpty(),
            holdingHistory = files.keys.filter { it.startsWith(HOLDINGS_HISTORY) }.sorted().map { p ->
                p.removePrefix(HOLDINGS_HISTORY).removeSuffix(".csv") to MoneyData.parseHoldings(read(files.getValue(p)))
            },
            appGroups = text(Groups.FILE)?.let(Groups::parse),
            plans = Plans.parse(text(Plans.FILE)),
        )
    }

    private fun readIndex(): Pair<String, Map<String, String>>? = runCatching {
        val o = JSONObject(indexFile.readText())
        val f = o.getJSONObject("files")
        o.getString("snapshot") to f.keys().asSequence().associateWith { f.getString(it) }
    }.getOrNull()

    private fun writeIndex(snapshot: String, files: Map<String, String>) {
        val o = JSONObject().put("snapshot", snapshot).put("files", JSONObject(files as Map<*, *>))
        val tmp = File(dir, "index.json.tmp"); tmp.writeText(o.toString()); tmp.renameTo(indexFile)
    }

    private fun open(repo: String, token: String, path: String, accept: String): HttpURLConnection {
        val c = URL("https://api.github.com/repos/$repo$path").openConnection() as HttpURLConnection
        c.connectTimeout = 20_000; c.readTimeout = 120_000
        c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Accept", accept)
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        return c
    }

    private fun call(repo: String, token: String, path: String): String =
        raw(repo, token, path, "application/vnd.github+json").toString(Charsets.UTF_8)

    private fun raw(repo: String, token: String, path: String, accept: String = "application/vnd.github.raw+json"): ByteArray {
        val c = open(repo, token, path, accept)
        try {
            val code = c.responseCode
            if (code >= 400) {
                val text = c.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                throw HttpError(code, explain(code, text))
            }
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }

    private fun explain(code: Int, text: String): String {
        val msg = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
        if (code == 429 || (code == 403 && msg.contains("rate limit", true)))
            return "GitHub の1時間に使える回数を超えました。しばらくしてからもう一度試してください"
        return when (code) {
            401 -> "GitHub の鍵が正しくないか、期限が切れています"
            403 -> "GitHub の鍵に、このリポジトリを読む許可がありません（$msg）"
            404 -> "リポジトリが見つかりません。名前と、鍵で選んだリポジトリを確かめてください"
            409 -> "リポジトリが空です"
            else -> "GitHub から HTTP $code：$msg"
        }
    }

    companion object {
        const val CORRECTIONS = "corrections/transfers.csv"
        const val FAMILY = "corrections/family_names.txt"
        /** アプリで手で直した振替の判定（tools/classify_transfers.py が作り直しても消えないよう、別のファイルにする） */
        const val MANUAL = "corrections/manual.csv"
        /** マネーフォワードの分類を直す決まり（内容の正規表現 → 大項目・中項目） */
        const val CATEGORIES = "corrections/categories.csv"
        /** メールの利用速報から作ったカードの明細を置くフォルダ */
        const val MAIL_DIR = "mail/"
        fun isMailFile(path: String) = path.startsWith(MAIL_DIR) && path.endsWith(".csv")
        /** カードごとの請求額（口座,支払日,請求額,ID）。引き落としがどのカードの分かを見分ける */
        fun isMailBills(path: String) = isMailFile(path) && path.endsWith("_bills.csv")
        private val SNAPSHOT = Regex("^moneyforward/(\\d{4}-\\d{2}-\\d{2})/asset_history\\.csv$")

        private val IN_SNAPSHOT = Regex("^moneyforward/(\\d{4}-\\d{2}-\\d{2})/(.+\\.csv)$")

        /**
         * 取得日ごとのフォルダを重ねる。同じファイルは新しい取得日のものを使う。
         * 同期では変わったファイルだけを新しい日付のフォルダに書くので、こうして全体を組み立てる
         */
        fun overlay(all: Map<String, String>): Map<String, String> {
            val best = HashMap<String, Pair<String, String>>()  // 相対パス → (取得日, sha)
            for ((p, sha) in all) {
                val m = IN_SNAPSHOT.find(p) ?: continue
                val (day, rel) = m.destructured
                val cur = best[rel]
                if (cur == null || day > cur.first) best[rel] = day to sha
            }
            return best.mapValues { it.value.second }
        }

        /** 取得日ごとの holdings.csv を「history/holdings/<取得日>.csv」として並べる（控えの中だけの名前） */
        const val HOLDINGS_HISTORY = "history/holdings/"
        private val HOLDINGS = Regex("^moneyforward/(\\d{4}-\\d{2}-\\d{2})/holdings\\.csv$")
        fun holdingSnapshots(all: Map<String, String>): Map<String, String> =
            all.mapNotNull { (p, sha) -> HOLDINGS.find(p)?.let { "$HOLDINGS_HISTORY${it.groupValues[1]}.csv" to sha } }.toMap()

        /** いちばん新しい取得日のフォルダ名 */
        fun latestSnapshot(paths: Collection<String>): String? =
            paths.mapNotNull { SNAPSHOT.find(it)?.groupValues?.get(1) }.maxOrNull()
    }
}
