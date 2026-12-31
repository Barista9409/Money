package io.github.barista9409.money.ui

import android.app.Application
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.barista9409.money.Settings
import io.github.barista9409.money.data.DataSource
import io.github.barista9409.money.data.Groups
import io.github.barista9409.money.data.MoneyData
import io.github.barista9409.money.data.Tx
import io.github.barista9409.money.sync.MfSync
import io.github.barista9409.money.sync.MoneyDataWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val source = DataSource(app)
    val settings = Settings(app)

    var data by mutableStateOf<MoneyData?>(null); private set
    var syncing by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    var hasToken by mutableStateOf(settings.token.isNotBlank()); private set

    init {
        viewModelScope.launch {
            data = source.loadCached()
            // 前回から10分以上たっていれば、開いたときに受け取り直す（変わったファイルだけ受け取るので軽い）
            if (hasToken && System.currentTimeMillis() - settings.lastSync > 10 * 60_000L) sync(quiet = true)
        }
    }

    var mfSyncing by mutableStateOf(false); private set
    var mfProgress by mutableStateOf<String?>(null); private set

    /** マネーフォワードから同期して、Money-data に書き込み、読み込み直す */
    fun mfSync() {
        if (mfSyncing) return
        mfSyncing = true
        viewModelScope.launch {
            try {
                message = "同期しました：" + MfSync.run(getApplication()) { mfProgress = it }
                data = source.loadCached()
            } catch (e: Exception) {
                message = MfSync.errorText(e)
                settings.lastMfResult = "失敗：${MfSync.errorText(e)}"
            } finally { mfSyncing = false; mfProgress = null }
        }
    }

    var correcting by mutableStateOf(false); private set

    /** 見ているグループ（空なら全体）。選ぶと、ホーム・入出金・分析・資産のすべてがそのグループの口座だけで計算される */
    var group by mutableStateOf(settings.selectedGroup); private set
    /** 使えるグループ（名前 → 口座） */
    val groups: Map<String, List<String>> by derivedStateOf { data?.let(Groups::of).orEmpty() }
    /** 画面に出すデータ（グループを選んでいれば、その口座だけ） */
    val view: MoneyData? by derivedStateOf {
        val d = data ?: return@derivedStateOf null
        val acc = groups[group]
        if (group.isBlank() || acc == null) d else Groups.apply(d, group, acc.toSet())
    }

    fun selectGroup(name: String) { group = name; settings.selectedGroup = name }

    var savingGroups by mutableStateOf(false); private set

    /** マネーフォワードにないローン（手で入れたもの）を保存する（Money-data の app/liabilities.csv） */
    /** 毎月の積立の設定を保存する（Money-data の app/plans.csv） */
    fun savePlans(list: List<io.github.barista9409.money.data.Plans.Plan>, what: String) {
        if (savingGroups) return
        savingGroups = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    MoneyDataWriter(settings.dataRepo, settings.token)
                        .commit(mapOf(io.github.barista9409.money.data.Plans.FILE to io.github.barista9409.money.data.Plans.write(list)), "積立：$what（Money アプリ）")
                }
                data = source.sync().first
                message = "保存しました（$what）"
            } catch (e: Exception) {
                message = "保存できませんでした：${e.message ?: e.javaClass.simpleName}"
            } finally { savingGroups = false }
        }
    }

    fun saveManualLiabilities(list: List<io.github.barista9409.money.data.Liability>, what: String) {
        if (savingGroups) return
        savingGroups = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    MoneyDataWriter(settings.dataRepo, settings.token)
                        .commit(mapOf(MoneyData.MANUAL_LIABILITIES to MoneyData.writeManualLiabilities(list)), "ローン：$what（Money アプリ）")
                }
                data = source.sync().first
                message = "保存しました（$what）"
            } catch (e: Exception) {
                message = "保存できませんでした：${e.message ?: e.javaClass.simpleName}"
            } finally { savingGroups = false }
        }
    }

    /**
     * グループを保存する（Money-data の app/groups.csv。GitHub の鍵に Contents の Read and write が必要）。
     * select を渡すと、保存のあとそのグループを選ぶ（空なら全体）
     */
    fun saveGroups(next: Map<String, List<String>>, what: String, select: String? = null) {
        if (savingGroups) return
        savingGroups = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    MoneyDataWriter(settings.dataRepo, settings.token).commit(mapOf(Groups.FILE to Groups.write(next)), "グループ：$what（Money アプリ）")
                }
                data = source.sync().first
                if (select != null) selectGroup(select) else if (group.isNotBlank() && group !in next) selectGroup("")
                message = "グループを保存しました（$what）"
            } catch (e: Exception) {
                message = "保存できませんでした：${e.message ?: e.javaClass.simpleName}"
            } finally { savingGroups = false }
        }
    }

    /** 資産配分の目標（設定で変えたら読み直す） */
    var targets by mutableStateOf(settings.allocationTargets); private set
    var targetsDefault by mutableStateOf(settings.allocationIsDefault); private set
    fun targetsChanged() { targets = settings.allocationTargets; targetsDefault = settings.allocationIsDefault }

    /**
     * 明細を手で「振替にする／振替をはずす」。Money-data の corrections/manual.csv に書き、読み込み直す
     * （GitHub の鍵に Contents の Read and write が必要）
     */
    fun setTransfer(t: Tx, toTransfer: Boolean) {
        if (correcting) return
        correcting = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    source.sync()  // 最新の manual.csv に足すため、先に受け取り直す
                    val text = MoneyData.addManualCorrection(source.cachedText(DataSource.MANUAL), t, toTransfer)
                    MoneyDataWriter(settings.dataRepo, settings.token)
                        .commit(mapOf(DataSource.MANUAL to text), (if (toTransfer) "振替にする" else "振替をはずす") + "：${t.date} ${t.content}（Money アプリ）")
                }
                data = source.sync().first
                message = if (toTransfer) "振替にしました（収入・支出に数えません）" else "振替をはずしました（収入・支出に数えます）"
            } catch (e: Exception) {
                message = "直せませんでした：${e.message ?: e.javaClass.simpleName}"
            } finally { correcting = false }
        }
    }

    fun sync(quiet: Boolean = false) {
        if (syncing) return
        if (!hasToken) { message = "設定で GitHub の鍵を入れてください"; return }
        syncing = true
        viewModelScope.launch {
            try {
                val (d, n) = source.sync()
                data = d
                if (!quiet) message = if (n == 0) "最新です（${d.snapshot} 取得のデータ）" else "${n}件のファイルを受け取りました（${d.snapshot} 取得のデータ）"
            } catch (e: Exception) {
                message = "受け取れませんでした：${e.message ?: e.javaClass.simpleName}"
            } finally {
                syncing = false
            }
        }
    }

    fun saveConnection(repo: String, token: String) {
        settings.dataRepo = repo
        if (token.isNotBlank()) settings.token = token
        hasToken = settings.token.isNotBlank()
        sync()
    }

    fun forget() {
        settings.token = ""
        hasToken = false
        source.clear()
        data = null
        message = "鍵と端末の中のデータを消しました"
    }
}
