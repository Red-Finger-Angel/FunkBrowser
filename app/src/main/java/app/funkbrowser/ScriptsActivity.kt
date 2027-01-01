package app.funkbrowser

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Switch
import android.widget.TextView
import java.util.UUID

/** ユーザースクリプト（Tampermonkey風）の管理画面。 */
class ScriptsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var pal: Palette
    private lateinit var store: UserScripts
    private lateinit var list: ListView
    private lateinit var empty: TextView
    private var scripts: MutableList<UserScript> = ArrayList()

    private val sample = "// ==UserScript==\n" +
        "// @name         サンプル\n" +
        "// @match        https://*/*\n" +
        "// @run-at       document-idle\n" +
        "// ==/UserScript==\n\n" +
        "// ここにJavaScriptを書きます\n" +
        "console.log('Funk script running');\n"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        pal = Palette.from(this, prefs)
        store = UserScripts(this)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(pal.bg))
        window.statusBarColor = pal.bar
        window.navigationBarColor = pal.bg

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(pal.bar)
            setPadding(dp(16), dp(8), dp(8), dp(8))
        }
        head.addView(TextView(this).apply {
            text = "ユーザースクリプト"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pal.fg)
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        head.addView(button("貼り付けて追加") { addFromClipboard() })
        head.addView(button("＋ 新規") { edit(null) })
        col.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))

        empty = TextView(this).apply {
            text = "スクリプトはまだありません。\n「＋ 新規」で作成するか、Tampermonkey形式のスクリプトをコピーして「貼り付けて追加」を押してください。\n\n※ @match / @include / @exclude / @run-at と GM_addStyle / GM_getValue / GM_setValue に対応。GM_xmlhttpRequest は未対応です。"
            setTextColor(pal.sub)
            textSize = 14f
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }
        col.addView(empty, LinearLayout.LayoutParams(MATCH, WRAP))
        list = ListView(this).apply { divider = null }
        col.addView(list, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setContentView(col)
        refresh()
    }

    private fun button(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        setTextColor(pal.accent)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(12), dp(10), dp(12), dp(10))
        setOnClickListener { onClick() }
    }

    private fun refresh() {
        scripts = store.load()
        empty.visibility = if (scripts.isEmpty()) View.VISIBLE else View.GONE
        list.adapter = object : BaseAdapter() {
            override fun getCount(): Int = scripts.size
            override fun getItem(position: Int): Any = scripts[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val s = scripts[position]
                val row = LinearLayout(this@ScriptsActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(20), dp(10), dp(16), dp(10))
                    setOnClickListener { edit(s) }
                }
                val col = LinearLayout(this@ScriptsActivity).apply { orientation = LinearLayout.VERTICAL }
                col.addView(TextView(this@ScriptsActivity).apply {
                    text = ScriptEngine.nameOf(s.code, s.name)
                    textSize = 16f
                    setTextColor(pal.fg)
                })
                val m = ScriptEngine.meta(s.code)["match"]?.firstOrNull() ?: "（全ページ）"
                col.addView(TextView(this@ScriptsActivity).apply {
                    text = m
                    textSize = 12f
                    setTextColor(pal.sub)
                    maxLines = 1
                })
                row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
                val sw = Switch(this@ScriptsActivity).apply { isChecked = s.enabled }
                sw.setOnCheckedChangeListener { _, v ->
                    s.enabled = v
                    store.save(scripts)
                }
                row.addView(sw)
                return row
            }
        }
    }

    private fun addFromClipboard() {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (text.isNullOrBlank()) {
            toast("クリップボードが空です")
            return
        }
        val s = UserScript(UUID.randomUUID().toString().take(8), "スクリプト", true, text)
        s.name = ScriptEngine.nameOf(text, "スクリプト")
        scripts.add(s)
        store.save(scripts)
        refresh()
        toast("追加しました")
    }

    private fun edit(existing: UserScript?) {
        val input = EditText(this).apply {
            setText(existing?.code ?: sample)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 12
            gravity = Gravity.TOP
            textSize = 13f
            typeface = Typeface.MONOSPACE
        }
        val holder = LinearLayout(this).apply {
            setPadding(dp(16), dp(8), dp(16), 0)
            addView(input, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        val b = AlertDialog.Builder(this, dialogTheme(pal.dark))
            .setTitle(if (existing == null) "新規スクリプト" else "スクリプトを編集")
            .setView(holder)
            .setPositiveButton("保存") { _, _ ->
                val code = input.text.toString()
                if (existing == null) {
                    val s = UserScript(UUID.randomUUID().toString().take(8), "スクリプト", true, code)
                    s.name = ScriptEngine.nameOf(code, "スクリプト")
                    scripts.add(s)
                } else {
                    existing.code = code
                    existing.name = ScriptEngine.nameOf(code, existing.name)
                }
                store.save(scripts)
                refresh()
            }
            .setNegativeButton("キャンセル", null)
        if (existing != null) {
            b.setNeutralButton("削除") { _, _ ->
                scripts.remove(existing)
                store.save(scripts)
                refresh()
            }
        }
        b.show()
    }
}
