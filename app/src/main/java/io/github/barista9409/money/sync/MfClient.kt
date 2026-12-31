package io.github.barista9409.money.sync

import android.webkit.CookieManager
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.HttpURLConnection
import java.net.UnknownHostException
import java.net.URL
import java.net.URLEncoder

/**
 * マネーフォワード（Web 版）に、アプリ内でログインしたときのクッキーで話しかける。
 * パスワードは持たない。ログインが切れていたら LoginRequired を投げる。
 */
class MfClient {
    class LoginRequired : Exception("マネーフォワードのログインが切れています。設定からログインし直してください")

    class Response(val code: Int, val bytes: ByteArray, val url: String) {
        fun doc(): Document = Jsoup.parse(String(bytes, Charsets.UTF_8), url)
    }

    private val cookies = CookieManager.getInstance()

    fun isLoggedIn(): Boolean = try { get("/bs/history"); true } catch (_: LoginRequired) { false }

    fun get(path: String): Response = request("GET", BASE + path, null, emptyMap())

    fun post(url: String, form: Map<String, String>, headers: Map<String, String>): Response {
        val body = form.entries.joinToString("&") { (k, v) -> URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8") }
        return request("POST", if (url.startsWith("http")) url else BASE + url, body.toByteArray(), headers)
    }

    /** スマホが眠りから覚めた直後などは、少しの間だけ名前を引けないことがある。何も送っていない段階なので、少し待ってやり直す */
    private fun request(method: String, start: String, body: ByteArray?, headers: Map<String, String>): Response {
        repeat(3) {
            try { return send(method, start, body, headers) } catch (_: UnknownHostException) { Thread.sleep(5_000) }
        }
        return send(method, start, body, headers)
    }

    private fun send(method: String, start: String, body: ByteArray?, headers: Map<String, String>): Response {
        var url = start
        var m = method
        var b = body
        repeat(6) {
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 20_000; c.readTimeout = 60_000
                c.requestMethod = m
                c.setRequestProperty("User-Agent", DESKTOP_UA)
                c.setRequestProperty("Accept-Language", "ja")
                cookies.getCookie(url)?.let { c.setRequestProperty("Cookie", it) }
                headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
                if (b != null) {
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                    c.outputStream.use { it.write(b!!) }
                }
                val code = c.responseCode
                c.headerFields["Set-Cookie"]?.forEach { cookies.setCookie(url, it) }
                if (code in 300..399) {
                    val next = URL(URL(url), c.getHeaderField("Location") ?: throw LoginRequired()).toString()
                    if (next.contains("sign_in") || next.contains("id.moneyforward.com") || next.contains("/users/")) {
                        cookies.flush(); throw LoginRequired()
                    }
                    url = next; m = "GET"; b = null
                    return@repeat
                }
                val bytes = (if (code >= 400) c.errorStream else c.inputStream)?.use { it.readBytes() } ?: ByteArray(0)
                cookies.flush()
                if (code == 401) throw LoginRequired()
                if (code >= 400) throw IllegalStateException("マネーフォワードから HTTP $code（$url）")
                return Response(code, bytes, url)
            } finally { c.disconnect() }
        }
        throw IllegalStateException("マネーフォワードの転送が多すぎます")
    }

    companion object {
        const val BASE = "https://moneyforward.com"
        const val SIGN_IN = "$BASE/sign_in"
        /** Web 版（パソコン向け）の画面を受け取るため、パソコンのブラウザとして名乗る */
        const val DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        fun logout() {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
    }
}
