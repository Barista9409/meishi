package io.github.barista9409.meishi.print

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 宛名印刷の設定（差出人・ずれの直し）と、宛名ごとに手で直した分。端末の中だけに置く */
class PrintStore(context: Context) {
    private val p = context.getSharedPreferences("print", Context.MODE_PRIVATE)

    /** 送り主（差出人）の一覧。最初の1つが「いつもの」送り主 */
    var senders: List<Sender>
        get() = runCatching {
            val arr = p.getString("senders", null)?.let(::JSONArray)
            if (arr == null) listOf(parseSender(JSONObject(p.getString("sender", "{}")!!)).let { it.copy(profile = it.profile.ifEmpty { "いつもの" }) })
            else (0 until arr.length()).map { parseSender(arr.getJSONObject(it)) }.ifEmpty { listOf(Sender(profile = "いつもの")) }
        }.getOrDefault(listOf(Sender(profile = "いつもの")))
        set(list) { p.edit().putString("senders", JSONArray(list.map(::senderJson)).toString()).apply() }

    /** 選んでいる送り主の番号 */
    var current: Int get() = p.getInt("sender_index", 0).coerceIn(0, senders.size - 1); set(v) { p.edit().putInt("sender_index", v).apply() }

    /** 選んでいる送り主 */
    var sender: Sender
        get() = senders[current]
        set(s) { senders = senders.toMutableList().also { it[current] = s } }

    /** 年の記録の名前のうしろに付ける送り主（最初の送り主は付けない） */
    fun profileTag(i: Int = current): String? = if (i == 0) null else senders.getOrNull(i)?.profile

    private fun parseSender(o: JSONObject) = Sender(o.optString("profile"), o.optString("label").ifEmpty { null }, o.optBoolean("show", true), o.optString("postal"),
        strings(o.optJSONArray("address")), o.optString("family"), o.optString("given"), strings(o.optJSONArray("joint")))

    private fun senderJson(s: Sender) = JSONObject().put("profile", s.profile).put("label", s.label ?: "").put("show", s.show).put("postal", s.postal)
        .put("address", JSONArray(s.address)).put("family", s.family).put("given", s.given).put("joint", JSONArray(s.joint))

    /** 印刷のずれの直し（mm。右・下が +） */
    var offsetX: Float get() = p.getFloat("ox", 0f); set(v) { p.edit().putFloat("ox", v).apply() }
    var offsetY: Float get() = p.getFloat("oy", 0f); set(v) { p.edit().putFloat("oy", v).apply() }

    /** 編集で「連絡先（名刺）も直す」を選んだか（次に開いたときも同じほうを選んでおく） */
    var toSource: Boolean get() = p.getBoolean("to_source", false); set(v) { p.edit().putBoolean("to_source", v).apply() }

    /** 宛名のフォント（Postcard.fonts の ID） */
    var font: String get() = p.getString("font", "serif")!!; set(v) { p.edit().putString("font", v).apply() }

    fun fix(key: String): Atena.Fix? = runCatching {
        val o = JSONObject(p.getString("fix:$key", null) ?: return null)
        Atena.Fix(o.optString("honorific").ifEmpty { null }, o.optJSONArray("joint")?.let(::strings), o.str("postal"),
            o.optJSONArray("address")?.let(::strings), o.optBoolean("skip"), if (o.has("showOrg")) o.optBoolean("showOrg") else null,
            o.str("family"), o.str("given"), o.str("company"), o.str("department"))
    }.getOrNull()

    fun setFix(key: String, f: Atena.Fix?) {
        if (f == null || f == Atena.Fix()) { p.edit().remove("fix:$key").apply(); return }
        p.edit().putString("fix:$key", JSONObject().apply {
            f.honorific?.let { put("honorific", it) }; f.joint?.let { put("joint", JSONArray(it)) }
            f.postal?.let { put("postal", it) }; f.address?.let { put("address", JSONArray(it)) }; put("skip", f.skip); f.showOrg?.let { put("showOrg", it) }
            f.family?.let { put("family", it) }; f.given?.let { put("given", it) }; f.company?.let { put("company", it) }; f.department?.let { put("department", it) }
        }.toString()).apply()
    }

    private fun JSONObject.str(k: String): String? = if (has(k)) optString(k) else null

    private fun strings(a: JSONArray?): List<String> = a?.let { (0 until it.length()).map(it::getString) }.orEmpty()
}
