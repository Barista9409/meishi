package io.github.barista9409.meishi.update

import org.json.JSONObject

/** 配布元の update.json の中身 */
data class UpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val apkUrl: String,
    val sha256: String,
    val notes: String,
    val publishedAt: String,
) {
    fun toJson(): String = JSONObject()
        .put("versionName", versionName).put("versionCode", versionCode).put("apkUrl", apkUrl)
        .put("sha256", sha256).put("notes", notes).put("publishedAt", publishedAt).toString()

    companion object {
        fun parse(json: String): UpdateInfo? = runCatching {
            val o = JSONObject(json)
            val name = o.getString("versionName")
            UpdateInfo(
                versionName = name,
                versionCode = o.optInt("versionCode", codeOf(name)),
                apkUrl = o.getString("apkUrl"),
                sha256 = o.getString("sha256").lowercase().trim(),
                notes = o.optString("notes"),
                publishedAt = o.optString("publishedAt"),
            ).takeIf { it.apkUrl.startsWith("https://") && it.sha256.length == 64 }
        }.getOrNull()

        /** 1.2.3 → 10203 */
        fun codeOf(versionName: String): Int = runCatching {
            versionName.trim().removePrefix("v").split(".").map { it.toInt() }.let { it[0] * 10000 + it[1] * 100 + it[2] }
        }.getOrDefault(0)
    }
}
