package io.github.barista9409.meishi.sync

import android.content.Context
import io.github.barista9409.meishi.BuildConfig
import org.json.JSONObject

/**
 * データのリポジトリに配る、AI 向けのファイル。
 * - 仕様.md：アプリに同梱した仕様書（正本は公開リポジトリの docs/ai/spec.md）。いつも上書きする
 * - meishi.json：データの版など。いつも上書きする
 * - CLAUDE.md・AGENTS.md：入口。上の「アプリが書く部分」だけを書き換え、下の本人のメモは残す
 */
object Spec {
    const val SPEC_FILE = "仕様.md"
    const val META_FILE = "meishi.json"
    val ENTRY_FILES = listOf("CLAUDE.md", "AGENTS.md")

    private const val BEGIN = "<!-- Contacts アプリが書く部分：ここから（アプリが上書きします） -->"
    /** 前の名前のころの目印（そのファイルも書き換えられるように） */
    private const val OLD_BEGIN = "<!-- 名刺と連絡先アプリが書く部分：ここから（アプリが上書きします） -->"
    private const val END = "<!-- ここまで。この下は本人のメモ（アプリは書き換えません） -->"

    fun spec(context: Context): String = context.assets.open("spec.md").bufferedReader().use { it.readText() }

    /** 仕様書の頭の「仕様の版：N」 */
    fun version(spec: String): Int = Regex("""仕様の版：(\d+)""").find(spec)?.groupValues?.get(1)?.toInt() ?: 1

    fun meta(spec: String): String = JSONObject()
        .put("app", "Contacts")
        .put("appRepository", "https://github.com/Barista9409/meishi")
        .put("schemaVersion", version(spec))
        .put("spec", SPEC_FILE)
        .put("appVersion", BuildConfig.VERSION_NAME.removeSuffix("-debug"))
        .toString(2) + "\n"

    private fun block(spec: String) = """
        $BEGIN
        # Contacts のデータ（非公開）
        このリポジトリは、Android アプリ「Contacts」（名刺と連絡先）が同期するデータです。**実在の人の個人情報**なので、リポジトリの外へ中身を出さないでください。

        **作業の前に、必ず `$SPEC_FILE`（仕様書。仕様の版 ${version(spec)}）を読んで、それに従ってください。**
        - ファイルの形・同期・直し方の決まりは `$SPEC_FILE` が正です。この下のメモの古い説明と食い違うときは `$SPEC_FILE` に従ってください
        - 進め方の好みなど、本人が書いたことは、この下の「本人のメモ」に従ってください
        - `$SPEC_FILE` と `$META_FILE` はアプリが上書きします。直さないでください
        - Claude は CLAUDE.md、ChatGPT の Codex は AGENTS.md を読みます。アプリが書く部分は同じです
        $END
    """.trimIndent()

    /** 入口のファイルの新しい中身。今の中身（なければ null）の本人のメモは残す */
    fun entry(spec: String, old: String?): String {
        val head = block(spec)
        if (old.isNullOrBlank()) return "$head\n\n## 本人のメモ\n（AI に守ってほしいことを自由に書いてください。アプリはここを書き換えません）\n"
        val s = old.indexOf(BEGIN).takeIf { it >= 0 } ?: old.indexOf(OLD_BEGIN)
        val e = old.indexOf(END)
        return if (s >= 0 && e > s) old.substring(0, s) + head + old.substring(e + END.length)
        else "$head\n\n$old"
    }
}
