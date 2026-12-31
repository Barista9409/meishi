package io.github.barista9409.meishi.print

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 宛名印刷の設定（差出人・ずれの直し）と、宛名ごとに手で直した分。端末の中だけに置く */
class PrintStore(context: Context) {
    private val p = context.getSharedPreferences("print", Context.MODE_PRIVATE)

    /** 新しい帳面の差出人のひな形（最後に使った差出人） */
    var sender: Sender
        get() = runCatching {
            val o = JSONObject(p.getString("sender", "{}")!!)
            Sender(o.optBoolean("show", true), o.optString("postal"), strings(o.optJSONArray("address")),
                o.optString("family"), o.optString("given"), strings(o.optJSONArray("joint")))
        }.getOrDefault(Sender())
        set(s) { p.edit().putString("sender", JSONObject().put("show", s.show).put("postal", s.postal).put("address", JSONArray(s.address))
            .put("family", s.family).put("given", s.given).put("joint", JSONArray(s.joint)).toString()).apply() }

    /** 登録した差出人（夫婦・家族・仕事用 など）。刷るときに選んで切り替える */
    var senders: List<Sender>
        get() = runCatching {
            val a = JSONArray(p.getString("senders", null) ?: return listOf(sender).filter { it != Sender() })
            (0 until a.length()).map { Book.senderOf(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())
        set(v) { p.edit().putString("senders", JSONArray(v.map(Book::senderJson)).toString()).apply() }

    /** ラベルを選んで刷るとき、帳面そのものではなくラベルとして別に送るか（帳面・ラベルごと） */
    fun sendAsLabel(book: String, label: String): Boolean = p.getBoolean("aslabel:$book:$label", false)
    fun setSendAsLabel(book: String, label: String, on: Boolean) { p.edit().putBoolean("aslabel:$book:$label", on).apply() }

    /** 印刷のずれの直し（mm。右・下が +） */
    var offsetX: Float get() = p.getFloat("ox", 0f); set(v) { p.edit().putFloat("ox", v).apply() }
    var offsetY: Float get() = p.getFloat("oy", 0f); set(v) { p.edit().putFloat("oy", v).apply() }
    /** プリンターを選んだことがあるか（なければ刷る前に聞く） */
    var printerChosen: Boolean get() = p.getBoolean("printer_chosen", false); set(v) { p.edit().putBoolean("printer_chosen", v).apply() }
    /** 印刷の大きさの直し（%）。プリンターが余白の分だけ縮めて刷るとき、その分大きく送る */
    var zoomPercent: Int get() = p.getInt("zoom", 100); set(v) { p.edit().putInt("zoom", v).apply() }

    /** 編集で「連絡先（名刺）も直す」を選んだか（次に開いたときも同じほうを選んでおく） */
    var toSource: Boolean get() = p.getBoolean("to_source", true); set(v) { p.edit().putBoolean("to_source", v).apply() }

    /** 宛名のフォント（Postcard.fonts の ID） */
    var font: String get() = p.getString("font", null) ?: Postcard.DEFAULT_FONT; set(v) { p.edit().putString("font", v).apply() }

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
