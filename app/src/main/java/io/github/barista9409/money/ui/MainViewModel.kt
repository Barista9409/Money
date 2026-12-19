package io.github.barista9409.money.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.barista9409.money.Settings
import io.github.barista9409.money.data.DataSource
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
            // 前回から6時間以上たっていれば、開いたときに受け取り直す
            if (hasToken && System.currentTimeMillis() - settings.lastSync > 6 * 3600_000L) sync(quiet = true)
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
                message = e.message ?: e.toString()
                settings.lastMfResult = "失敗：${e.message}"
            } finally { mfSyncing = false; mfProgress = null }
        }
    }

    var correcting by mutableStateOf(false); private set

    /** 資産配分の目標（設定で変えたら読み直す） */
    var targets by mutableStateOf(settings.allocationTargets); private set
    fun targetsChanged() { targets = settings.allocationTargets }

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
