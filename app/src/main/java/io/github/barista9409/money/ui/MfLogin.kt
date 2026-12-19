package io.github.barista9409.money.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.barista9409.money.sync.MfClient

/**
 * マネーフォワードのログイン画面をアプリの中で開く。
 * 入力したIDとパスワードはマネーフォワードにだけ送られ、アプリは保存しない（残るのはログイン状態のクッキーだけ）
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MfLoginDialog(onClose: (loggedIn: Boolean) -> Unit) {
    Dialog(onDismissRequest = { onClose(false) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("マネーフォワードにログイン", Modifier.weight(1f).padding(8.dp), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { onClose(false) }) { Text("閉じる") }
                }
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.userAgentString = MfClient.DESKTOP_UA
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.saveFormData = false
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView, url: String) {
                                    // ログインが済むと moneyforward.com のトップなどに戻ってくる
                                    val u = android.net.Uri.parse(url)
                                    if (u.host == "moneyforward.com" && !url.contains("sign_in") && !url.contains("/users/")) {
                                        CookieManager.getInstance().flush()
                                        onClose(true)
                                    }
                                }
                            }
                            loadUrl(MfClient.SIGN_IN)
                        }
                    },
                )
            }
        }
    }
}
