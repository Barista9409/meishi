package io.github.barista9409.meishi.ui

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import org.json.JSONArray
import org.json.JSONObject

/**
 * ラベルの並び順と色（本人が「ラベル▼」の一覧で決める）。連絡先と名刺で共通。端末の中だけに置く。
 * 並びは一覧の行・詳細・付け外しの一覧でも同じ（左から＝上から）。決めていないラベルは名前順で後ろに、色は名前から決まる色
 */
object LabelStyle {
    val order = mutableStateListOf<String>()
    val colors = mutableStateMapOf<String, Long>()
    private var ctx: Context? = null

    fun load(context: Context) {
        ctx = context.applicationContext
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        order.clear(); colors.clear()
        runCatching { JSONArray(p.getString("order", "[]")).let { a -> (0 until a.length()).forEach { order += a.getString(it) } } }
        runCatching { JSONObject(p.getString("colors", "{}")).let { o -> o.keys().forEach { k -> colors[k] = o.getLong(k) } } }
    }

    private fun save() {
        val c = ctx ?: return
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("order", JSONArray(order.toList()).toString())
            .putString("colors", JSONObject().apply { colors.forEach { (k, v) -> put(k, v) } }.toString()).apply()
    }

    /** 本人の決めた順（決めていないものは名前順で後ろ） */
    fun sort(names: Collection<String>): List<String> {
        val idx = order.withIndex().associate { it.value to it.index }
        return names.distinct().sortedWith(compareBy<String>({ idx[it] ?: Int.MAX_VALUE }, { it }))
    }

    /** いま見えている並び（all）のうち、name を1つ上（-1）か下（+1）へ */
    fun move(all: List<String>, name: String, by: Int) {
        val list = sort(all).toMutableList()
        val i = list.indexOf(name); val j = i + by
        if (i < 0 || j !in list.indices) return
        list[i] = list[j]; list[j] = name
        val rest = order.filter { it !in list }
        order.clear(); order += list + rest
        save()
    }

    /** 見えている並び（list）をこの順にする */
    fun setOrder(list: List<String>) {
        val rest = order.filter { it !in list }
        order.clear(); order += list + rest
        save()
    }

    fun setColor(name: String, argb: Long?) {
        if (argb == null) colors.remove(name) else colors[name] = argb
        save()
    }

    /** 名前を変えたら、並びと色を引き継ぐ。消したら忘れる */
    fun rename(old: String, new: String?) {
        val i = order.indexOf(old)
        if (i >= 0) { if (new == null || new in order) order.removeAt(i) else order[i] = new }
        colors.remove(old)?.let { if (new != null && new !in colors) colors[new] = it }
        save()
    }

    private const val PREFS = "label_style"
}
