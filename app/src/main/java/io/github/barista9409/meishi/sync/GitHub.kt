package io.github.barista9409.meishi.sync

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** GitHub の REST API（Git のデータを直接読み書きする）。同期に要る分だけ */
class GitHub(private val repo: String, private val token: String) {
    class HttpError(val code: Int, message: String) : Exception(message)

    data class Head(val branch: String, val commit: String, val tree: String)

    /** ツリーの1項目。sha が null なら削除、content があれば中身をそのまま置く */
    data class Change(val path: String, val sha: String? = null, val content: String? = null, val delete: Boolean = false)

    private fun open(path: String, method: String, accept: String = "application/vnd.github+json"): HttpURLConnection {
        val c = URL("https://api.github.com/repos/$repo$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 20_000; c.readTimeout = 60_000
        c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Accept", accept)
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        return c
    }

    private fun call(path: String, method: String = "GET", body: JSONObject? = null): JSONObject? {
        val c = open(path, method)
        try {
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            if (code >= 400) throw HttpError(code, explain(code, text))
            return if (text.isBlank()) null else JSONObject(text)
        } finally { c.disconnect() }
    }

    private fun explain(code: Int, text: String): String {
        val msg = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
        return when (code) {
            401 -> "GitHub の鍵が正しくないか、期限が切れています"
            403 -> "GitHub の鍵に、このリポジトリの書き込みの許可がありません（$msg）"
            404 -> "リポジトリが見つかりません。名前と、鍵で選んだリポジトリを確かめてください"
            409 -> "リポジトリが空です"
            else -> "GitHub から HTTP $code：$msg"
        }
    }

    fun head(): Head {
        val branch = call("")!!.optString("default_branch", "main")
        val ref = try {
            call("/git/ref/heads/$branch")!!
        } catch (e: HttpError) {
            if (e.code != 409 && e.code != 404) throw e
            // 空のリポジトリには、まず説明のファイルを1つ置く（Git のデータの API は空だと使えない）
            val readme = "# Contacts のデータ\n\nAndroid アプリ「Contacts」（名刺と連絡先）が同期するデータです。非公開のまま使ってください。AI は 仕様.md を読んでください。\n"
            call("/contents/README.md", "PUT", JSONObject().put("message", "はじめのファイル").put("content",
                android.util.Base64.encodeToString(readme.toByteArray(), android.util.Base64.NO_WRAP)))
            call("/git/ref/heads/$branch")!!
        }
        val commit = ref.getJSONObject("object").getString("sha")
        val tree = call("/git/commits/$commit")!!.getJSONObject("tree").getString("sha")
        return Head(branch, commit, tree)
    }

    /** パス → blob の sha */
    fun tree(sha: String): Map<String, String> {
        val j = call("/git/trees/$sha?recursive=1")!!
        val out = mutableMapOf<String, String>()
        val a = j.getJSONArray("tree")
        for (i in 0 until a.length()) {
            val e = a.getJSONObject(i)
            if (e.optString("type") == "blob") out[e.getString("path")] = e.getString("sha")
        }
        if (j.optBoolean("truncated")) throw IllegalStateException("ファイルが多すぎて一覧を読み切れませんでした")
        return out
    }

    fun blob(sha: String): ByteArray {
        val c = open("/git/blobs/$sha", "GET", "application/vnd.github.raw+json")
        try {
            val code = c.responseCode
            if (code >= 400) throw HttpError(code, explain(code, c.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()))
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }

    fun uploadBlob(bytes: ByteArray): String =
        call("/git/blobs", "POST", JSONObject()
            .put("content", android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)).put("encoding", "base64"))!!
            .getString("sha")

    /** まとめて1つのコミットにする。ほかから先に書き込まれていたら HttpError(422) */
    fun commit(head: Head, changes: List<Change>, message: String): String {
        val entries = JSONArray()
        changes.forEach { ch ->
            val e = JSONObject().put("path", ch.path).put("mode", "100644").put("type", "blob")
            when {
                ch.delete -> e.put("sha", JSONObject.NULL)
                ch.content != null -> e.put("content", ch.content)
                else -> e.put("sha", ch.sha)
            }
            entries.put(e)
        }
        val tree = call("/git/trees", "POST", JSONObject().put("base_tree", head.tree).put("tree", entries))!!.getString("sha")
        val commit = call("/git/commits", "POST", JSONObject().put("message", message).put("tree", tree)
            .put("parents", JSONArray().put(head.commit)))!!.getString("sha")
        call("/git/refs/heads/${head.branch}", "PATCH", JSONObject().put("sha", commit).put("force", false))
        return commit
    }

    companion object {
        /** Git が中身から付ける名前（blob の sha1）。送らずに変わったかを確かめるのに使う */
        fun blobSha(bytes: ByteArray): String {
            val md = java.security.MessageDigest.getInstance("SHA-1")
            md.update("blob ${bytes.size}\u0000".toByteArray())
            md.update(bytes)
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
