package io.github.barista9409.money.sync

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Money-data にファイルを書き込む。複数のファイルを1つのコミットにまとめる。
 * 鍵（Fine-grained token）に Money-data の Contents「Read and write」が必要。
 */
class MoneyDataWriter(private val repo: String, private val token: String) {

    fun commit(files: Map<String, String>, message: String) {
        if (files.isEmpty()) return
        val branch = JSONObject(call("GET", "", null)).optString("default_branch", "main")
        val head = JSONObject(call("GET", "/git/ref/heads/$branch", null)).getJSONObject("object").getString("sha")
        val baseTree = JSONObject(call("GET", "/git/commits/$head", null)).getJSONObject("tree").getString("sha")
        val entries = JSONArray()
        for ((path, text) in files) {
            entries.put(JSONObject().put("path", path).put("mode", "100644").put("type", "blob").put("content", text))
        }
        val tree = JSONObject(call("POST", "/git/trees", JSONObject().put("base_tree", baseTree).put("tree", entries)))
            .getString("sha")
        val commit = JSONObject(call("POST", "/git/commits",
            JSONObject().put("message", message).put("tree", tree).put("parents", JSONArray().put(head)))).getString("sha")
        call("PATCH", "/git/refs/heads/$branch", JSONObject().put("sha", commit))
    }

    private fun call(method: String, path: String, body: JSONObject?): String {
        val c = URL("https://api.github.com/repos/$repo$path").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 20_000; c.readTimeout = 120_000
            c.requestMethod = method  // Android の HttpURLConnection は PATCH も使える
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code >= 400) c.errorStream else c.inputStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            if (code >= 400) {
                val msg = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
                throw IllegalStateException(when (code) {
                    403, 404 -> "Money-data に書き込めません。GitHub の鍵の Permissions で Contents を「Read and write」にしてください（$msg）"
                    401 -> "GitHub の鍵が正しくないか、期限が切れています"
                    else -> "GitHub へ書き込むときに HTTP $code：$msg"
                })
            }
            return text
        } finally { c.disconnect() }
    }
}
