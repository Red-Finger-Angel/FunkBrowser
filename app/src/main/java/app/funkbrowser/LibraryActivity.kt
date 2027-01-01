package app.funkbrowser

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** ブックマークと履歴の一覧。mode: 0=ブックマーク 1=履歴 */
class LibraryActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var pal: Palette
    private lateinit var lib: Library
    private lateinit var list: ListView
    private lateinit var filter: EditText
    private lateinit var tabBookmarks: TextView
    private lateinit var tabHistory: TextView
    private lateinit var clearBtn: TextView
    private var mode = 0
    private var items: List<Library.Item> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        pal = Palette.from(this, prefs)
        lib = Library(this)
        mode = intent.getIntExtra("mode", 0)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(pal.bg))
        window.statusBarColor = pal.bar
        window.navigationBarColor = pal.bg

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(pal.bar)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        tabBookmarks = tabLabel("ブックマーク") { setMode(0) }
        tabHistory = tabLabel("履歴") { setMode(1) }
        clearBtn = tabLabel("全削除") { confirmClear() }
        head.addView(tabBookmarks, LinearLayout.LayoutParams(0, dp(44), 1f))
        head.addView(tabHistory, LinearLayout.LayoutParams(0, dp(44), 1f))
        head.addView(clearBtn, LinearLayout.LayoutParams(0, dp(44), 1f))
        col.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))

        filter = EditText(this).apply {
            hint = "絞り込み"
            setSingleLine(true)
            setTextColor(pal.fg)
            setHintTextColor(pal.sub)
            setPadding(dp(20), dp(12), dp(20), dp(12))
            background = roundRect(pal.field, dp(22).toFloat())
        }
        val fl = LinearLayout.LayoutParams(MATCH, WRAP)
        fl.setMargins(dp(12), dp(10), dp(12), dp(6))
        col.addView(filter, fl)
        filter.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { reload() }
        })

        list = ListView(this).apply {
            divider = null
        }
        col.addView(list, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setContentView(col)

        list.setOnItemClickListener { _, _, pos, _ -> open(items[pos], false) }
        list.setOnItemLongClickListener { _, _, pos, _ ->
            showItemMenu(items[pos])
            true
        }
        setMode(mode)
    }

    private fun tabLabel(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        gravity = Gravity.CENTER
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        setOnClickListener { onClick() }
    }

    private fun setMode(m: Int) {
        mode = m
        tabBookmarks.setTextColor(if (m == 0) pal.accent else pal.sub)
        tabHistory.setTextColor(if (m == 1) pal.accent else pal.sub)
        clearBtn.setTextColor(pal.sub)
        clearBtn.visibility = if (m == 1) View.VISIBLE else View.INVISIBLE
        reload()
    }

    private fun reload() {
        val q = filter.text.toString().trim().lowercase()
        val all = if (mode == 0) lib.bookmarks() else lib.history()
        items = if (q.isEmpty()) all
        else all.filter { it.title.lowercase().contains(q) || it.url.lowercase().contains(q) }
        list.adapter = object : BaseAdapter() {
            override fun getCount(): Int = items.size
            override fun getItem(position: Int): Any = items[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val x = items[position]
                val row = LinearLayout(this@LibraryActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(20), dp(10), dp(20), dp(10))
                }
                row.addView(TextView(this@LibraryActivity).apply {
                    text = x.title
                    setTextColor(pal.fg)
                    textSize = 15f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                val sub = if (mode == 1) fmt(x.time) + "  " + x.url else x.url
                row.addView(TextView(this@LibraryActivity).apply {
                    text = sub
                    setTextColor(pal.sub)
                    textSize = 12f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                return row
            }
        }
    }

    private fun fmt(t: Long): String = SimpleDateFormat("M/d HH:mm", Locale.getDefault()).format(Date(t))

    private fun open(x: Library.Item, newTab: Boolean) {
        setResult(RESULT_OK, Intent().putExtra("url", x.url).putExtra("newTab", newTab))
        finish()
    }

    private fun showItemMenu(x: Library.Item) {
        val labels = arrayOf("新しいタブで開く", "URLをコピー", "削除")
        AlertDialog.Builder(this, dialogTheme(pal.dark))
            .setTitle(x.title)
            .setItems(labels) { _, i ->
                when (i) {
                    0 -> open(x, true)
                    1 -> {
                        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("url", x.url))
                        toast("コピーしました")
                    }
                    2 -> {
                        if (mode == 0) lib.removeBookmark(x.url) else lib.removeHistory(x.url)
                        reload()
                    }
                }
            }
            .show()
    }

    private fun confirmClear() {
        AlertDialog.Builder(this, dialogTheme(pal.dark))
            .setMessage("履歴をすべて削除しますか？")
            .setPositiveButton("削除") { _, _ ->
                lib.clearHistory()
                reload()
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }
}
