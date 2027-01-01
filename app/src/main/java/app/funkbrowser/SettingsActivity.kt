package app.funkbrowser

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/** 設定画面。すべてコードで組み立てています。 */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var pal: Palette
    private lateinit var box: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        pal = Palette.from(this, prefs)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(pal.bg))
        window.statusBarColor = pal.bar
        window.navigationBarColor = pal.bg

        val scroll = ScrollView(this)
        box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(32))
        }
        scroll.addView(box)
        setContentView(scroll)
        build()
    }

    private fun changed() {
        prefs.bump()
    }

    private fun rebuild() {
        box.removeAllViews()
        build()
    }

    // ---------- 行の部品 ----------

    private fun header(text: String) {
        box.addView(TextView(this).apply {
            this.text = text
            textSize = 13f
            setTextColor(pal.accent)
            setPadding(dp(20), dp(24), dp(20), dp(6))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
    }

    private fun row(title: String, summary: String, onClick: (() -> Unit)?): TextView {
        val sum = TextView(this).apply {
            text = summary
            textSize = 13f
            setTextColor(pal.sub)
            visibility = if (summary.isEmpty()) View.GONE else View.VISIBLE
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(12))
            if (onClick != null) setOnClickListener { onClick() }
        }
        col.addView(TextView(this).apply {
            text = title
            textSize = 16f
            setTextColor(pal.fg)
        })
        col.addView(sum)
        box.addView(col, LinearLayout.LayoutParams(MATCH, WRAP))
        return sum
    }

    private fun switchRow(title: String, summary: String, get: () -> Boolean, set: (Boolean) -> Unit) {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(10), dp(16), dp(10))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = title
            textSize = 16f
            setTextColor(pal.fg)
        })
        if (summary.isNotEmpty()) {
            col.addView(TextView(this).apply {
                text = summary
                textSize = 13f
                setTextColor(pal.sub)
            })
        }
        val sw = Switch(this).apply { isChecked = get() }
        sw.setOnCheckedChangeListener { _, v ->
            set(v)
            changed()
        }
        wrap.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        wrap.addView(sw)
        wrap.setOnClickListener { sw.toggle() }
        box.addView(wrap, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    private fun choiceRow(title: String, options: List<String>, get: () -> Int, set: (Int) -> Unit) {
        lateinit var sum: TextView
        sum = row(title, options.getOrElse(get()) { "" }) {
            AlertDialog.Builder(this, dialogTheme(pal.dark))
                .setTitle(title)
                .setSingleChoiceItems(options.toTypedArray(), get()) { d, which ->
                    set(which)
                    sum.text = options[which]
                    changed()
                    d.dismiss()
                }
                .setNegativeButton("キャンセル", null)
                .show()
        }
    }

    private fun sliderRow(
        title: String, min: Int, max: Int, unit: String,
        get: () -> Int, set: (Int) -> Unit
    ) {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }
        val label = TextView(this).apply {
            text = title + "：" + get() + unit
            textSize = 16f
            setTextColor(pal.fg)
        }
        val bar = SeekBar(this).apply {
            this.max = max - min
            progress = get().coerceIn(min, max) - min
        }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                label.text = title + "：" + (p + min) + unit
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {
                set((s?.progress ?: 0) + min)
                changed()
            }
        })
        col.addView(label)
        col.addView(bar)
        box.addView(col, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    private fun textRow(
        title: String, hint: String, multiline: Boolean,
        get: () -> String, set: (String) -> Unit
    ) {
        lateinit var sum: TextView
        fun shown(): String {
            val v = get()
            return if (v.isEmpty()) hint else if (multiline) v.lines().size.toString() + " 行" else v
        }
        sum = row(title, shown()) {
            val input = EditText(this).apply {
                setText(get())
                this.hint = hint
                if (multiline) {
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    minLines = 5
                    gravity = Gravity.TOP
                } else {
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                    setSingleLine(true)
                }
            }
            val holder = LinearLayout(this).apply {
                setPadding(dp(20), dp(8), dp(20), 0)
                addView(input, LinearLayout.LayoutParams(MATCH, WRAP))
            }
            AlertDialog.Builder(this, dialogTheme(pal.dark))
                .setTitle(title)
                .setView(holder)
                .setPositiveButton("保存") { _, _ ->
                    set(input.text.toString().trim())
                    sum.text = shown()
                    changed()
                }
                .setNegativeButton("キャンセル", null)
                .show()
        }
    }

    private fun gestureRow(title: String, get: () -> String, set: (String) -> Unit) {
        val acts = Act.values().toList()
        choiceRow(title, acts.map { it.label }, { acts.indexOfFirst { a -> a.id == get() }.coerceAtLeast(0) }) {
            set(acts[it].id)
        }
    }

    // ---------- 画面の中身 ----------

    private fun build() {
        box.addView(TextView(this).apply {
            text = "設定"
            textSize = 26f
            setTextColor(pal.fg)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(dp(20), dp(24), dp(20), dp(4))
        })

        header("外観")
        choiceRow("テーマ", listOf("システムに合わせる", "ライト", "ダーク"), { prefs.theme }) { prefs.theme = it }
        choiceRow("アクセントカラー", ACCENTS.map { it.first },
            { ACCENTS.indexOfFirst { a -> a.second == prefs.accent }.coerceAtLeast(0) }) { prefs.accent = ACCENTS[it].second }
        choiceRow("ツールバーの配置", listOf("アドレス欄は上・ボタンは下", "すべて下にまとめる（片手向け）", "すべて上にまとめる"),
            { prefs.layoutMode }) { prefs.layoutMode = it }
        row("ツールバーのボタン", "表示するボタンを選びます（メニューは常に表示）") {
            val shown = prefs.buttonList().toMutableSet()
            val labels = TOOLBAR_BUTTONS.map { it.second }.toTypedArray()
            val checked = BooleanArray(TOOLBAR_BUTTONS.size) { shown.contains(TOOLBAR_BUTTONS[it].first) }
            AlertDialog.Builder(this, dialogTheme(pal.dark))
                .setTitle("ツールバーのボタン")
                .setMultiChoiceItems(labels, checked) { _, i, v -> checked[i] = v }
                .setPositiveButton("保存") { _, _ ->
                    prefs.buttons = TOOLBAR_BUTTONS.filterIndexed { i, _ -> checked[i] }.joinToString(",") { it.first }
                    changed()
                }
                .setNegativeButton("キャンセル", null)
                .show()
        }
        sliderRow("ツールバーの大きさ", 80, 130, "%", { prefs.uiScale }) { prefs.uiScale = it }
        sliderRow("アドレス欄の角の丸み", 0, 28, "dp", { prefs.fieldRadius }) { prefs.fieldRadius = it }
        sliderRow("画面フィルター（ブルーライト軽減）", 0, 60, "%", { prefs.screenFilter }) { prefs.screenFilter = it }
        switchRow("画面を常にオンにする", "", { prefs.keepScreenOn }) { prefs.keepScreenOn = it }

        header("ブラウジング")
        choiceRow("検索エンジン", Engines.list.map { it.name }, { Engines.list.indexOfFirst { e -> e.id == prefs.engine }.coerceAtLeast(0) }) {
            prefs.engine = Engines.list[it].id
        }
        textRow("カスタム検索URL", "例: https://example.com/?q=%s", false, { prefs.customEngine }) { prefs.customEngine = it }
        textRow("ホームページ", "空欄＝内蔵スタートページ", false, { prefs.homeUrl }) { prefs.homeUrl = it }
        switchRow("PC版サイトを既定にする", "", { prefs.desktop }) { prefs.desktop = it }
        sliderRow("文字サイズ", 50, 200, "%", { prefs.textZoom }) { prefs.textZoom = it }
        switchRow("Webページを強制ダーク表示", "ページの色を暗く変換します", { prefs.forceDark }) { prefs.forceDark = it }
        switchRow("起動時にタブを復元", "", { prefs.restoreTabs }) { prefs.restoreTabs = it }

        header("ブロック・プライバシー")
        switchRow("広告ブロック", "既知の広告・トラッカーへの通信を遮断します", { prefs.adBlock }) { prefs.adBlock = it }
        switchRow("広告枠を非表示にする", "通信ブロックで消えない広告枠を隠します", { prefs.cosmetic }) { prefs.cosmetic = it }
        textRow("カスタムブロックリスト", "ブロックしたいドメインを1行ずつ入力", true, { prefs.customBlock }) { prefs.customBlock = it }
        row("エリアブロックの管理", "メニュー →「エリアをブロック」で消した部分の一覧・解除") {
            AreaBlocks.manage(this, pal, AreaBlocks(this), null) {}
        }
        switchRow("ポップアップをブロック", "操作していないのに開くウィンドウを止めます", { prefs.blockPopups }) { prefs.blockPopups = it }
        switchRow("動画の自動再生をブロック", "", { prefs.blockAutoplay }) { prefs.blockAutoplay = it }
        switchRow("サードパーティCookieを許可", "オフが安全です（一部サイトのログインに影響）", { prefs.thirdPartyCookies }) { prefs.thirdPartyCookies = it }
        switchRow("Do Not Track を送信", "", { prefs.sendDnt }) { prefs.sendDnt = it }
        row("閲覧データを削除", "履歴・Cookie・キャッシュ・サイトデータ") {
            AlertDialog.Builder(this, dialogTheme(pal.dark))
                .setTitle("閲覧データを削除")
                .setMessage("履歴、Cookie、キャッシュ、サイトデータを削除します。ログイン状態も解除されます。")
                .setPositiveButton("削除") { _, _ ->
                    Library(this).clearHistory()
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                    WebStorage.getInstance().deleteAllData()
                    try {
                        val w = WebView(this)
                        w.clearCache(true)
                        w.clearHistory()
                        w.destroy()
                    } catch (e: Exception) {
                    }
                    toast("削除しました")
                }
                .setNegativeButton("キャンセル", null)
                .show()
        }

        header("ジェスチャー（アドレス欄の上で操作）")
        gestureRow("左にスワイプ", { prefs.gLeft }) { prefs.gLeft = it }
        gestureRow("右にスワイプ", { prefs.gRight }) { prefs.gRight = it }
        gestureRow("上にスワイプ", { prefs.gUp }) { prefs.gUp = it }
        gestureRow("下にスワイプ", { prefs.gDown }) { prefs.gDown = it }
        gestureRow("長押し", { prefs.gLong }) { prefs.gLong = it }

        header("その他")
        row("ユーザースクリプト", "Tampermonkey形式のスクリプトを追加・管理") {
            startActivity(Intent(this, ScriptsActivity::class.java))
        }
        row("既定のブラウザに設定", "Androidの設定画面を開きます") {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            } catch (e: Exception) {
                toast("設定画面を開けませんでした")
            }
        }
        row("設定を初期化", "すべての設定を初期値に戻します（履歴・ブックマークは残ります）") {
            AlertDialog.Builder(this, dialogTheme(pal.dark))
                .setMessage("設定を初期値に戻しますか？")
                .setPositiveButton("初期化") { _, _ ->
                    prefs.sp.edit().clear().apply()
                    changed()
                    pal = Palette.from(this, prefs)
                    toast("初期化しました")
                    recreate()
                }
                .setNegativeButton("キャンセル", null)
                .show()
        }
        row("Funk Browser 1.0.0", "外部ライブラリなし・Android標準のWebViewで動作", null)
    }
}
