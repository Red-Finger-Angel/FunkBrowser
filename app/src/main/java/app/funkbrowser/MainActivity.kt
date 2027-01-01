package app.funkbrowser

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import kotlin.math.abs

/**
 * Funk Browser 本体。
 * 画面はすべてコードで組み立てており、外部ライブラリには依存しません。
 */
class MainActivity : Activity() {

    class Tab(val id: Int, val incognito: Boolean) {
        var webView: WebView? = null
        var url: String = ""
        var title: String = ""
        var pendingUrl: String? = null
        var saved: Bundle? = null
        var desktop: Boolean? = null
        var parentId: Int = -1
        var progress: Int = 100
        var blank: Boolean = false
        var favicon: Bitmap? = null

        @Volatile
        var blocked: Int = 0
    }

    private class Suggestion(val title: String, val url: String, val isSearch: Boolean)

    companion object {
        private const val REQ_FILE = 1
        private const val REQ_MEDIA = 2
        private const val REQ_GEO = 3
        private const val REQ_STORAGE = 4
        private const val REQ_LIB = 5
    }

    // ---------- 状態 ----------
    private lateinit var prefs: Prefs
    private lateinit var lib: Library
    private lateinit var scriptStore: UserScripts
    private lateinit var pal: Palette
    private lateinit var mobileUa: String
    private lateinit var desktopUa: String

    private val tabs = ArrayList<Tab>()
    private var cur = -1
    private var nextId = 1
    private var lastRev = -1
    private var editing = false
    private var chromeHidden = false
    private var addressAtBottom = true

    @Volatile
    private var adBlockOn = true

    @Volatile
    private var whitelist: Set<String> = emptySet()

    // ---------- 画面部品 ----------
    private lateinit var root: FrameLayout
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var addressRow: LinearLayout
    private lateinit var buttonsRow: LinearLayout
    private lateinit var urlBox: FrameLayout
    private lateinit var urlView: TextView
    private lateinit var urlEdit: EditText
    private lateinit var reloadBtn: ImageButton
    private lateinit var progressBar: ProgressBar
    private lateinit var webContainer: FrameLayout
    private lateinit var suggestList: ListView
    private lateinit var findBar: LinearLayout
    private lateinit var findEdit: EditText
    private lateinit var findCount: TextView
    private lateinit var filterView: View
    private lateinit var fullscreenHolder: FrameLayout
    private lateinit var restoreFab: ImageButton
    private var backBtn: ImageButton? = null
    private var forwardBtn: ImageButton? = null
    private var starBtn: ImageButton? = null
    private var tabCountView: TextView? = null
    private var tabCountBox: View? = null
    private val tintViews = ArrayList<ImageView>()
    private val findTexts = ArrayList<TextView>()

    // ---------- 動画の全画面・各種コールバック ----------
    private var customView: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingMedia: Pair<PermissionRequest, Array<String>>? = null
    private var pendingGeo: Pair<String, GeolocationPermissions.Callback>? = null
    private var pendingDownload: (() -> Unit)? = null

    // ---------- エリアブロック ----------
    private lateinit var areaStore: AreaBlocks
    private lateinit var pickBar: LinearLayout
    private lateinit var pickInfo: TextView
    private val ui = Handler(Looper.getMainLooper())
    private var picking = false
    private var pickTab: Tab? = null
    private var pickSelector: String? = null

    // =====================================================================
    //  ライフサイクル
    // =====================================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        lib = Library(this)
        scriptStore = UserScripts(this)
        areaStore = AreaBlocks(this)

        val def = WebSettings.getDefaultUserAgent(this)
        mobileUa = def.replace("; wv", "").replace(" Version/4.0", "")
        val ver = Regex("Chrome/([\\d.]+)").find(def)?.groupValues?.get(1) ?: "120.0.0.0"
        desktopUa = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$ver Safari/537.36"

        lastRev = prefs.uiRev
        syncRuntimeFlags()
        buildUi()

        if (prefs.restoreTabs) restoreTabs()
        if (savedInstanceState == null) handleIntent(intent)
        if (tabs.isEmpty()) newTab(null)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (prefs.uiRev != lastRev) {
            lastRev = prefs.uiRev
            syncRuntimeFlags()
            rebuildUi()
            refreshWebSettings()
        }
        current()?.webView?.onResume()
    }

    override fun onPause() {
        super.onPause()
        saveTabs()
        CookieManager.getInstance().flush()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (prefs.theme == 0) rebuildUi()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) discardBackgroundTabs()
    }

    override fun onDestroy() {
        for (t in tabs) destroyWebView(t)
        super.onDestroy()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        when {
            customView != null -> hideCustomView()
            editing -> endEdit()
            findBar.visibility == View.VISIBLE -> hideFind()
            chromeHidden -> setChromeHidden(false)
            else -> {
                val t = current()
                val wv = t?.webView
                if (wv != null && wv.canGoBack()) {
                    wv.goBack()
                } else if (t != null && t.parentId >= 0 && tabs.any { it.id == t.parentId }) {
                    closeTab(cur)
                } else {
                    finish()
                }
            }
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_FILE -> {
                val cb = fileCallback
                fileCallback = null
                cb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            }
            REQ_LIB -> {
                if (resultCode == RESULT_OK && data != null) {
                    val u = data.getStringExtra("url")
                    if (u != null) {
                        if (data.getBooleanExtra("newTab", false)) newTab(u)
                        else current()?.let { load(it, u) }
                    }
                }
            }
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val ok = grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        when (requestCode) {
            REQ_MEDIA -> {
                val p = pendingMedia
                pendingMedia = null
                if (p != null) {
                    if (ok) p.first.grant(p.second) else p.first.deny()
                }
            }
            REQ_GEO -> {
                val g = pendingGeo
                pendingGeo = null
                g?.second?.invoke(g.first, ok, false)
            }
            REQ_STORAGE -> {
                val d = pendingDownload
                pendingDownload = null
                if (ok) d?.invoke() else toast("保存の許可が必要です")
            }
        }
    }

    private fun handleIntent(i: Intent?) {
        if (i == null) return
        when (i.action) {
            Intent.ACTION_VIEW -> i.dataString?.let { newTab(it) }
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)?.let {
                if (it.isNotBlank()) newTab(Urls.resolve(it, prefs))
            }
        }
    }

    private fun syncRuntimeFlags() {
        adBlockOn = prefs.adBlock
        whitelist = prefs.whitelist()
        AdBlocker.extra = AdBlocker.parseExtra(prefs.customBlock)
        if (prefs.keepScreenOn) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // =====================================================================
    //  画面の組み立て
    // =====================================================================

    private fun current(): Tab? = tabs.getOrNull(cur)

    private fun ripple(): Drawable? {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)
        return getDrawable(tv.resourceId)
    }

    private fun iconBtn(res: Int, desc: String, tint: Boolean = true, onClick: () -> Unit): ImageButton {
        val b = ImageButton(this)
        b.setImageResource(res)
        b.scaleType = ImageView.ScaleType.CENTER_INSIDE
        b.contentDescription = desc
        b.background = ripple()
        b.setPadding(dp(11), dp(11), dp(11), dp(11))
        b.setOnClickListener { onClick() }
        if (tint) tintViews.add(b)
        return b
    }

    private fun buildUi() {
        pal = Palette.from(this, prefs)
        tintViews.clear()
        findTexts.clear()
        backBtn = null
        forwardBtn = null
        starBtn = null
        tabCountView = null
        tabCountBox = null

        val scale = prefs.uiScale / 100f
        val rowH = (dp(46) * scale).toInt()
        val btnH = (dp(48) * scale).toInt()

        root = FrameLayout(this)

        // --- アドレス欄 ---
        urlView = TextView(this).apply {
            textSize = 15f
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            hint = "検索またはURLを入力"
            setPadding(dp(16), 0, dp(12), 0)
        }
        urlEdit = EditText(this).apply {
            visibility = View.GONE
            textSize = 15f
            setSingleLine(true)
            background = null
            hint = "検索またはURLを入力"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setPadding(dp(16), 0, dp(12), 0)
        }
        urlBox = FrameLayout(this)
        urlBox.addView(urlView, FrameLayout.LayoutParams(MATCH, MATCH))
        urlBox.addView(urlEdit, FrameLayout.LayoutParams(MATCH, MATCH))
        setupUrlGestures()
        setupUrlEdit()

        reloadBtn = iconBtn(R.drawable.ic_refresh, "更新") { reloadOrStop() }

        addressRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(5), dp(4), dp(5))
        }
        addressRow.addView(urlBox, LinearLayout.LayoutParams(0, rowH, 1f))
        addressRow.addView(reloadBtn, LinearLayout.LayoutParams(rowH, rowH))

        // --- ボタン行 ---
        buttonsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (id in prefs.buttonList()) {
            val v = makeToolButton(id) ?: continue
            buttonsRow.addView(v, LinearLayout.LayoutParams(0, btnH, 1f))
        }
        buttonsRow.addView(
            iconBtn(R.drawable.ic_menu, "メニュー") { showMenu() },
            LinearLayout.LayoutParams(0, btnH, 1f)
        )

        topBar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        bottomBar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        when (prefs.layoutMode) {
            0 -> { topBar.addView(addressRow); bottomBar.addView(buttonsRow) }
            1 -> { bottomBar.addView(addressRow); bottomBar.addView(buttonsRow) }
            else -> { topBar.addView(addressRow); topBar.addView(buttonsRow) }
        }
        addressAtBottom = prefs.layoutMode == 1

        // --- 進捗バー・Web領域 ---
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            isIndeterminate = false
            visibility = View.INVISIBLE
        }
        webContainer = FrameLayout(this)
        suggestList = ListView(this).apply {
            visibility = View.GONE
            divider = null
            elevation = dp(8).toFloat()
        }
        suggestList.setOnItemClickListener { _, _, pos, _ ->
            val a = suggestList.adapter as? SuggestAdapter ?: return@setOnItemClickListener
            val s = a.items[pos]
            val target = if (s.isSearch) Urls.resolve(s.title, prefs) else s.url
            endEdit()
            current()?.let { load(it, target) }
        }
        webContainer.addView(
            suggestList,
            FrameLayout.LayoutParams(MATCH, WRAP, if (addressAtBottom) Gravity.BOTTOM else Gravity.TOP)
        )

        findBar = buildFindBar()

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(topBar, LinearLayout.LayoutParams(MATCH, WRAP))
        col.addView(progressBar, LinearLayout.LayoutParams(MATCH, dp(3)))
        col.addView(webContainer, LinearLayout.LayoutParams(MATCH, 0, 1f))
        col.addView(findBar, LinearLayout.LayoutParams(MATCH, WRAP))
        col.addView(bottomBar, LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))

        // --- 画面フィルター（ブルーライト軽減） ---
        filterView = View(this).apply {
            isClickable = false
            isFocusable = false
        }
        root.addView(filterView, FrameLayout.LayoutParams(MATCH, MATCH))

        // --- 動画の全画面表示 ---
        fullscreenHolder = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(Color.BLACK)
        }
        root.addView(fullscreenHolder, FrameLayout.LayoutParams(MATCH, MATCH))

        // --- 全画面表示から戻るボタン ---
        restoreFab = ImageButton(this).apply {
            setImageResource(R.drawable.ic_fullscreen_exit)
            background = roundRect(0xCC000000.toInt(), dp(22).toFloat())
            setColorFilter(Color.WHITE)
            visibility = View.GONE
            setOnClickListener { setChromeHidden(false) }
        }
        val fabLp = FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM or Gravity.END)
        fabLp.setMargins(0, 0, dp(12), dp(12))
        root.addView(restoreFab, fabLp)

        // --- エリアブロックの選択バー ---
        pickInfo = TextView(this).apply {
            textSize = 13f
            setTextColor(pal.fg)
            text = "消したい部分をタップしてください"
            setPadding(dp(4), dp(2), dp(4), dp(8))
        }
        pickBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = dp(12).toFloat()
            background = roundRect(pal.bar, dp(14).toFloat(), pal.accent, dp(2))
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        pickBar.addView(pickInfo)
        val pickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun pickBtn(label: String, fill: Boolean, onClick: () -> Unit): TextView = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (fill) Color.WHITE else pal.fg)
            background = roundRect(if (fill) pal.accent else pal.field, dp(10).toFloat())
            setOnClickListener { onClick() }
        }
        val bl = LinearLayout.LayoutParams(0, dp(42), 1f)
        bl.setMargins(dp(3), 0, dp(3), 0)
        pickRow.addView(pickBtn("ひとつ上へ", false) { pickUp() }, bl)
        pickRow.addView(pickBtn("消す", true) { pickConfirm() }, LinearLayout.LayoutParams(bl))
        pickRow.addView(pickBtn("キャンセル", false) { endPick() }, LinearLayout.LayoutParams(bl))
        pickBar.addView(pickRow, LinearLayout.LayoutParams(MATCH, WRAP))
        val pickLp = FrameLayout.LayoutParams(MATCH, WRAP, if (addressAtBottom) Gravity.TOP else Gravity.BOTTOM)
        pickLp.setMargins(dp(8), dp(8), dp(8), dp(8))
        root.addView(pickBar, pickLp)

        setContentView(root)
        applyTheme()
        if (chromeHidden) setChromeHidden(true)
    }

    private fun makeToolButton(id: String): View? = when (id) {
        "back" -> iconBtn(R.drawable.ic_back, "戻る") { perform(Act.BACK) }.also { backBtn = it }
        "forward" -> iconBtn(R.drawable.ic_forward, "進む") { perform(Act.FORWARD) }.also { forwardBtn = it }
        "home" -> iconBtn(R.drawable.ic_home, "ホーム") { goHome() }.also {
            it.setOnLongClickListener { openLibrary(0); true }
        }
        "newtab" -> iconBtn(R.drawable.ic_add, "新しいタブ") { newTab(null) }
        "bookmark" -> iconBtn(R.drawable.ic_star_border, "ブックマーク") { toggleBookmark() }.also { starBtn = it }
        "library" -> iconBtn(R.drawable.ic_bookmarks, "ブックマーク・履歴") { openLibrary(0) }
        "tabs" -> makeTabsButton()
        else -> null
    }

    private fun makeTabsButton(): View {
        val fl = FrameLayout(this)
        val box = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
        }
        tabCountView = box
        tabCountBox = box
        fl.addView(box, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        fl.background = ripple()
        fl.contentDescription = "タブ一覧"
        fl.setOnClickListener { showTabs() }
        fl.setOnLongClickListener { newTab(null); true }
        return fl
    }

    private fun applyTheme() {
        window.setBackgroundDrawable(ColorDrawable(pal.bg))
        topBar.setBackgroundColor(pal.bar)
        bottomBar.setBackgroundColor(pal.bar)
        findBar.setBackgroundColor(pal.bar)
        val r = dp(prefs.fieldRadius).toFloat()
        urlBox.background = roundRect(pal.field, r)
        urlView.setTextColor(pal.fg)
        urlView.setHintTextColor(pal.sub)
        urlEdit.setTextColor(pal.fg)
        urlEdit.setHintTextColor(pal.sub)
        for (v in tintViews) v.setColorFilter(pal.fg)
        for (t in findTexts) {
            t.setTextColor(pal.fg)
            t.setHintTextColor(pal.sub)
        }
        tabCountView?.apply {
            setTextColor(pal.fg)
            background = roundRect(0, dp(6).toFloat(), pal.fg, dp(2))
        }
        progressBar.progressTintList = ColorStateList.valueOf(pal.accent)
        progressBar.progressBackgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        suggestList.setBackgroundColor(pal.bar)

        val a = (prefs.screenFilter.coerceIn(0, 60) * 255 / 100)
        if (a > 0) {
            filterView.setBackgroundColor(Color.argb(a, 255, 120, 0))
            filterView.visibility = View.VISIBLE
        } else {
            filterView.visibility = View.GONE
        }

        window.statusBarColor = pal.bar
        window.navigationBarColor = pal.bar
        setLightBars(!pal.dark)
        updateBookmarkIcon()
    }

    @Suppress("DEPRECATION")
    private fun setLightBars(light: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (light) mask else 0, mask)
        } else {
            val flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            var f = window.decorView.systemUiVisibility
            f = if (light) f or flags else f and flags.inv()
            window.decorView.systemUiVisibility = f
        }
    }

    @Suppress("DEPRECATION")
    private fun setImmersiveMode(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) {
            val c = window.insetsController ?: return
            if (on) {
                c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                c.hide(WindowInsets.Type.systemBars())
            } else {
                c.show(WindowInsets.Type.systemBars())
            }
        } else {
            window.decorView.systemUiVisibility = if (on) {
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            } else {
                View.SYSTEM_UI_FLAG_VISIBLE
            }
        }
        if (!on) setLightBars(!pal.dark)
    }

    private fun rebuildUi() {
        if (picking) endPick()
        val wv = current()?.webView
        if (wv != null) (wv.parent as? ViewGroup)?.removeView(wv)
        buildUi()
        val t = current()
        if (t != null) {
            ensureWebView(t)
            t.webView?.let { webContainer.addView(it, 0) }
            updateUiForTab(t)
        }
    }

    // =====================================================================
    //  アドレス欄（表示・入力・ジェスチャー）
    // =====================================================================

    @SuppressLint("ClickableViewAccessibility")
    private fun setupUrlGestures() {
        val gd = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent?): Boolean = true

            override fun onSingleTapUp(e: MotionEvent?): Boolean {
                startEdit()
                return true
            }

            override fun onLongPress(e: MotionEvent?) {
                perform(Act.of(prefs.gLong))
            }

            override fun onFling(e1: MotionEvent?, e2: MotionEvent?, velocityX: Float, velocityY: Float): Boolean {
                if (e1 == null || e2 == null) return false
                val dx = e2.x - e1.x
                val dy = e2.y - e1.y
                if (abs(dx) > abs(dy)) {
                    if (abs(dx) > dp(40) && abs(velocityX) > 300) {
                        perform(Act.of(if (dx < 0) prefs.gLeft else prefs.gRight))
                    }
                } else if (abs(dy) > dp(30) && abs(velocityY) > 300) {
                    perform(Act.of(if (dy < 0) prefs.gUp else prefs.gDown))
                }
                return true
            }
        })
        urlView.setOnTouchListener { _, ev ->
            gd.onTouchEvent(ev)
            true
        }
    }

    private fun setupUrlEdit() {
        urlEdit.setOnEditorActionListener { _, actionId, event ->
            val enter = event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_GO || enter) {
                loadInput(urlEdit.text.toString())
                true
            } else {
                false
            }
        }
        urlEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (editing) refreshSuggestions(s?.toString() ?: "")
            }
        })
        urlEdit.setOnFocusChangeListener { _, has -> if (!has) endEdit() }
    }

    private fun startEdit() {
        val t = current()
        urlView.visibility = View.GONE
        urlEdit.visibility = View.VISIBLE
        urlEdit.setText(if (t == null || Urls.isHome(t.url)) "" else t.url)
        editing = true
        urlEdit.requestFocus()
        urlEdit.selectAll()
        urlEdit.post {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .showSoftInput(urlEdit, InputMethodManager.SHOW_IMPLICIT)
        }
        refreshSuggestions(urlEdit.text.toString())
    }

    private fun endEdit() {
        if (!editing) return
        editing = false
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(urlEdit.windowToken, 0)
        urlEdit.clearFocus()
        urlEdit.visibility = View.GONE
        urlView.visibility = View.VISIBLE
        suggestList.visibility = View.GONE
    }

    private fun loadInput(text: String) {
        val u = Urls.resolve(text, prefs)
        endEdit()
        if (u.isEmpty()) return
        val t = current() ?: return
        load(t, u)
    }

    private fun refreshSuggestions(q: String) {
        val items = ArrayList<Suggestion>()
        if (q.isNotBlank()) items.add(Suggestion(q.trim(), "", true))
        for (x in lib.suggest(q, 6)) items.add(Suggestion(x.title, x.url, false))
        suggestList.adapter = SuggestAdapter(items)
        suggestList.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
    }

    private inner class SuggestAdapter(val items: List<Suggestion>) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val s = items[position]
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(10), dp(16), dp(10))
            }
            val t1 = TextView(this@MainActivity).apply {
                text = if (s.isSearch) "「" + s.title + "」を検索・移動" else s.title
                setTextColor(pal.fg)
                textSize = 15f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            row.addView(t1)
            if (!s.isSearch) {
                val t2 = TextView(this@MainActivity).apply {
                    text = s.url
                    setTextColor(pal.sub)
                    textSize = 12f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                row.addView(t2)
            }
            return row
        }
    }

    private fun updateUrlDisplay(t: Tab) {
        urlView.text = Urls.display(t.url)
    }

    private fun updateBookmarkIcon() {
        val b = starBtn ?: return
        val t = current()
        val marked = t != null && !Urls.isHome(t.url) && lib.isBookmarked(t.url)
        b.setImageResource(if (marked) R.drawable.ic_star else R.drawable.ic_star_border)
        b.setColorFilter(if (marked) pal.accent else pal.fg)
    }

    private fun updateNavState() {
        val wv = current()?.webView
        backBtn?.alpha = if (wv != null && wv.canGoBack()) 1f else 0.35f
        forwardBtn?.alpha = if (wv != null && wv.canGoForward()) 1f else 0.35f
    }

    private fun updateTabCount() {
        tabCountView?.text = tabs.size.toString()
    }

    private fun showProgress(p: Int) {
        progressBar.progress = p
        progressBar.visibility = if (p in 1..99) View.VISIBLE else View.INVISIBLE
        reloadBtn.setImageResource(if (p in 1..99) R.drawable.ic_close else R.drawable.ic_refresh)
    }

    private fun updateUiForTab(t: Tab) {
        if (editing) endEdit()
        updateUrlDisplay(t)
        showProgress(t.progress)
        updateNavState()
        updateTabCount()
        updateBookmarkIcon()
    }

    private fun setChromeHidden(hidden: Boolean) {
        chromeHidden = hidden
        val vis = if (hidden) View.GONE else View.VISIBLE
        topBar.visibility = vis
        bottomBar.visibility = vis
        if (hidden) findBar.visibility = View.GONE
        restoreFab.visibility = if (hidden) View.VISIBLE else View.GONE
        if (hidden && editing) endEdit()
    }

    // =====================================================================
    //  タブ管理
    // =====================================================================

    private fun newTab(
        url: String?,
        incognito: Boolean = false,
        select: Boolean = true,
        parent: Tab? = null,
        blank: Boolean = false
    ): Tab {
        val t = Tab(nextId++, incognito)
        t.parentId = parent?.id ?: -1
        t.pendingUrl = url
        t.blank = blank
        if (url != null) t.url = url
        tabs.add(t)
        if (select) selectTab(tabs.size - 1) else updateTabCount()
        return t
    }

    private fun selectTab(index: Int) {
        if (index !in tabs.indices) return
        if (editing) endEdit()
        if (picking) endPick()
        val old = current()
        old?.webView?.let {
            it.onPause()
            (it.parent as? ViewGroup)?.removeView(it)
        }
        cur = index
        val t = tabs[index]
        ensureWebView(t)
        val wv = t.webView
        if (wv != null) {
            (wv.parent as? ViewGroup)?.removeView(wv)
            webContainer.addView(wv, 0)
            wv.onResume()
        }
        updateUiForTab(t)
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val t = tabs.removeAt(index)
        destroyWebView(t)
        if (tabs.isEmpty()) {
            cur = -1
            newTab(null)
            return
        }
        if (index == cur) {
            val parentIdx = tabs.indexOfFirst { it.id == t.parentId }
            val target = if (parentIdx >= 0) parentIdx else minOf(index, tabs.size - 1)
            cur = -1
            selectTab(target)
        } else {
            if (index < cur) cur--
            updateTabCount()
        }
    }

    private fun ensureWebView(t: Tab) {
        if (t.webView != null) return
        val wv = createWebView(t)
        t.webView = wv
        val st = t.saved
        if (st != null) {
            t.saved = null
            wv.restoreState(st)
        } else if (!t.blank) {
            val u = t.pendingUrl
            t.pendingUrl = null
            if (u.isNullOrEmpty()) loadHome(t) else load(t, u)
        }
    }

    private fun destroyWebView(t: Tab) {
        val wv = t.webView ?: return
        (wv.parent as? ViewGroup)?.removeView(wv)
        wv.stopLoading()
        wv.webChromeClient = null
        wv.webViewClient = WebViewClient()
        wv.destroy()
        t.webView = null
    }

    /** メモリが足りないとき、表示していないタブのWebViewを破棄します（開き直すと復元）。 */
    private fun discardBackgroundTabs() {
        val keep = current()
        for (t in tabs) {
            if (t === keep) continue
            val wv = t.webView ?: continue
            val b = Bundle()
            wv.saveState(b)
            t.saved = b
            destroyWebView(t)
        }
    }

    private fun saveTabs() {
        val list = tabs.filter { !it.incognito }
        val arr = JSONArray()
        for (t in list) {
            arr.put(
                JSONObject()
                    .put("u", if (Urls.isHome(t.url)) "" else t.url)
                    .put("t", t.title)
            )
        }
        prefs.savedTabs = arr.toString()
        prefs.savedCur = list.indexOf(current()).coerceAtLeast(0)
    }

    private fun restoreTabs() {
        try {
            val arr = JSONArray(prefs.savedTabs)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val u = o.optString("u")
                val t = newTab(if (u.isEmpty()) null else u, select = false)
                t.title = o.optString("t")
            }
        } catch (e: Exception) {
            // 壊れていたら無視
        }
        if (tabs.isNotEmpty()) selectTab(prefs.savedCur.coerceIn(0, tabs.size - 1))
    }

    private fun showTabs() {
        val lv = ListView(this)
        var dlg: AlertDialog? = null
        val adapter = object : BaseAdapter() {
            override fun getCount(): Int = tabs.size
            override fun getItem(position: Int): Any = tabs[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val t = tabs[position]
                val row = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14), dp(6), dp(4), dp(6))
                    if (position == cur) setBackgroundColor((pal.accent and 0xFFFFFF) or 0x33000000)
                }
                val col = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
                val prefix = if (t.incognito) "🕶 " else ""
                val name = if (t.title.isNotBlank()) t.title else if (Urls.isHome(t.url)) "新しいタブ" else t.url
                col.addView(TextView(this@MainActivity).apply {
                    text = prefix + name
                    setTextColor(pal.fg)
                    textSize = 15f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                col.addView(TextView(this@MainActivity).apply {
                    text = Urls.display(t.url)
                    setTextColor(pal.sub)
                    textSize = 12f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
                val close = ImageButton(this@MainActivity).apply {
                    setImageResource(R.drawable.ic_close)
                    setColorFilter(pal.fg)
                    background = ripple()
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    setOnClickListener {
                        closeTab(position)
                        notifyDataSetChanged()
                        dlg?.setTitle("タブ (" + tabs.size + ")")
                    }
                }
                row.addView(close, LinearLayout.LayoutParams(dp(44), dp(44)))
                return row
            }
        }
        lv.adapter = adapter
        lv.setOnItemClickListener { _, _, pos, _ ->
            dlg?.dismiss()
            selectTab(pos)
        }
        val d = AlertDialog.Builder(this, dialogTheme(pal.dark))
            .setTitle("タブ (" + tabs.size + ")")
            .setView(lv)
            .setPositiveButton("＋ 新規") { _, _ -> newTab(null) }
            .setNeutralButton("シークレット") { _, _ -> newTab(null, incognito = true) }
            .setNegativeButton("閉じる", null)
            .create()
        dlg = d
        d.show()
    }

    // =====================================================================
    //  ページの読み込み・操作
    // =====================================================================

    private fun load(t: Tab, url: String) {
        ensureWebView(t)
        val wv = t.webView ?: return
        t.url = url
        if (t === current()) updateUrlDisplay(t)
        if (prefs.sendDnt && url.startsWith("http")) {
            wv.loadUrl(url, mapOf("DNT" to "1", "Sec-GPC" to "1"))
        } else {
            wv.loadUrl(url)
        }
    }

    private fun loadHome(t: Tab) {
        val h = prefs.homeUrl
        if (h.isNotBlank()) {
            load(t, Urls.resolve(h, prefs))
            return
        }
        t.url = ""
        t.webView?.loadDataWithBaseURL(
            Urls.HOME_BASE, StartPage.html(pal, lib), "text/html", "UTF-8", "about:blank"
        )
    }

    private fun goHome() {
        val t = current() ?: return
        ensureWebView(t)
        loadHome(t)
    }

    private fun reloadOrStop() {
        val t = current() ?: return
        val wv = t.webView ?: return
        if (t.progress in 1..99) wv.stopLoading() else wv.reload()
    }

    private fun toggleBookmark() {
        val t = current() ?: return
        if (Urls.isHome(t.url)) {
            toast("このページは登録できません")
            return
        }
        val added = lib.toggleBookmark(t.title, t.url)
        toast(if (added) "ブックマークに追加しました" else "ブックマークを解除しました")
        updateBookmarkIcon()
    }

    private fun toggleDesktop(t: Tab) {
        val now = !(t.desktop ?: prefs.desktop)
        t.desktop = now
        t.webView?.let {
            applySettings(it, t)
            it.reload()
        }
        toast(if (now) "PC版サイトで表示します" else "スマホ版サイトで表示します")
    }

    private fun toggleSiteBlock(host: String) {
        val set = prefs.whitelist().toMutableSet()
        val nowAllowed = set.add(host)
        if (!nowAllowed) set.remove(host)
        prefs.setWhitelist(set)
        whitelist = set
        toast(if (nowAllowed) "このサイトの広告ブロックをオフにしました" else "このサイトの広告ブロックをオンにしました")
        current()?.webView?.reload()
    }

    private fun share(text: String) {
        try {
            val i = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            startActivity(Intent.createChooser(i, null))
        } catch (e: Exception) {
            toast("共有できませんでした")
        }
    }

    private fun copyText(text: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("text", text))
        toast("コピーしました")
    }

    private fun pasteAndGo() {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (text.isNullOrBlank()) {
            toast("クリップボードが空です")
            return
        }
        loadInput(text)
    }

    private fun openLibrary(mode: Int) {
        startActivityForResult(Intent(this, LibraryActivity::class.java).putExtra("mode", mode), REQ_LIB)
    }

    fun perform(a: Act) {
        val t = current()
        when (a) {
            Act.NONE -> {}
            Act.PREV_TAB -> if (tabs.size > 1) selectTab((cur - 1 + tabs.size) % tabs.size)
            Act.NEXT_TAB -> if (tabs.size > 1) selectTab((cur + 1) % tabs.size)
            Act.TAB_LIST -> showTabs()
            Act.NEW_TAB -> newTab(null)
            Act.CLOSE_TAB -> closeTab(cur)
            Act.RELOAD -> reloadOrStop()
            Act.BACK -> {
                val wv = t?.webView
                if (wv != null && wv.canGoBack()) wv.goBack()
                else if (t != null && t.parentId >= 0 && tabs.any { it.id == t.parentId }) closeTab(cur)
            }
            Act.FORWARD -> t?.webView?.let { if (it.canGoForward()) it.goForward() }
            Act.HOME -> goHome()
            Act.TOP -> t?.webView?.pageUp(true)
            Act.BOTTOM -> t?.webView?.pageDown(true)
            Act.FIND -> showFind()
            Act.SHARE -> if (t != null && !Urls.isHome(t.url)) share(t.url)
            Act.BOOKMARK -> toggleBookmark()
            Act.DESKTOP -> if (t != null) toggleDesktop(t)
            Act.MENU -> showMenu()
            Act.PASTE_GO -> pasteAndGo()
            Act.FULLSCREEN -> setChromeHidden(true)
            Act.AREA_BLOCK -> startAreaPick()
        }
    }

    // =====================================================================
    //  ページ内検索
    // =====================================================================

    private fun buildFindBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(12), dp(2), dp(4), dp(2))
        }
        findEdit = EditText(this).apply {
            hint = "ページ内を検索"
            setSingleLine(true)
            textSize = 15f
            background = null
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        }
        findTexts.add(findEdit)
        findCount = TextView(this).apply {
            textSize = 12f
            setPadding(dp(6), 0, dp(6), 0)
        }
        findTexts.add(findCount)
        findEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString() ?: ""
                val wv = current()?.webView ?: return
                if (q.isEmpty()) {
                    wv.clearMatches()
                    findCount.text = ""
                } else {
                    wv.findAllAsync(q)
                }
            }
        })
        findEdit.setOnEditorActionListener { _, _, _ ->
            current()?.webView?.findNext(true)
            true
        }
        bar.addView(findEdit, LinearLayout.LayoutParams(0, dp(44), 1f))
        bar.addView(findCount, LinearLayout.LayoutParams(WRAP, WRAP))
        bar.addView(iconBtn(R.drawable.ic_up, "前へ") { current()?.webView?.findNext(false) }, LinearLayout.LayoutParams(dp(44), dp(44)))
        bar.addView(iconBtn(R.drawable.ic_down, "次へ") { current()?.webView?.findNext(true) }, LinearLayout.LayoutParams(dp(44), dp(44)))
        bar.addView(iconBtn(R.drawable.ic_close, "閉じる") { hideFind() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        return bar
    }

    private fun showFind() {
        if (chromeHidden) setChromeHidden(false)
        findBar.visibility = View.VISIBLE
        findEdit.setText("")
        findCount.text = ""
        current()?.webView?.setFindListener { active, total, _ ->
            findCount.text = if (total == 0) "0" else "" + (active + 1) + "/" + total
        }
        findEdit.requestFocus()
        findEdit.post {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .showSoftInput(findEdit, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun hideFind() {
        findBar.visibility = View.GONE
        current()?.webView?.clearMatches()
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(findEdit.windowToken, 0)
    }

    // =====================================================================
    //  メニュー・ダイアログ
    // =====================================================================

    private fun choose(title: String?, items: List<Pair<String, () -> Unit>>) {
        val b = AlertDialog.Builder(this, dialogTheme(pal.dark))
        if (title != null) b.setTitle(title)
        b.setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second() }
        b.show()
    }

    private fun showMenu() {
        val t = current() ?: return
        val items = ArrayList<Pair<String, () -> Unit>>()
        fun add(label: String, action: () -> Unit) {
            items.add(label to action)
        }
        val isDesktop = t.desktop ?: prefs.desktop
        val host = Urls.hostOf(t.url)
        val home = Urls.isHome(t.url)

        add("新しいタブ") { newTab(null) }
        add("シークレットタブ") { newTab(null, incognito = true) }
        if (!home) add(if (lib.isBookmarked(t.url)) "★ ブックマークを解除" else "☆ ブックマークに追加") { toggleBookmark() }
        add("ブックマーク・履歴") { openLibrary(0) }
        add("ダウンロード一覧") {
            try {
                startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
            } catch (e: Exception) {
                toast("開けませんでした")
            }
        }
        add("ページ内検索") { showFind() }
        if (!home) add("エリアをブロック（消したい部分を選ぶ）") { startAreaPick() }
        if (host != null && areaStore.get(host).isNotEmpty()) {
            add("このサイトのエリアブロックを管理（" + areaStore.get(host).size + "件）") {
                AreaBlocks.manage(this, pal, areaStore, host) { current()?.webView?.reload() }
            }
        }
        add((if (isDesktop) "✓ " else "") + "PC版サイト") { toggleDesktop(t) }
        add((if (prefs.forceDark) "✓ " else "") + "Webページをダーク表示") {
            prefs.forceDark = !prefs.forceDark
            prefs.bump()
            lastRev = prefs.uiRev
            refreshWebSettings()
            current()?.webView?.reload()
        }
        if (host != null) {
            val active = adBlockOn && !whitelist.contains(host)
            add((if (active) "✓ " else "") + "このサイトの広告ブロック（" + t.blocked + "件ブロック）") { toggleSiteBlock(host) }
        }
        if (!home) {
            add("共有") { share(t.url) }
            add("URLをコピー") { copyText(t.url) }
        }
        add("全画面表示（バーを隠す）") { setChromeHidden(true) }
        add("ユーザースクリプト") { startActivity(Intent(this, ScriptsActivity::class.java)) }
        add("設定") { startActivity(Intent(this, SettingsActivity::class.java)) }

        choose(if (home) "Funk Browser" else Urls.display(t.url), items)
    }

    private fun showLinkMenu(t: Tab, link: String, imageSrc: String?) {
        val items = ArrayList<Pair<String, () -> Unit>>()
        items.add("新しいタブで開く" to { newTab(link, incognito = t.incognito, parent = t) })
        items.add("バックグラウンドで開く" to { newTab(link, incognito = t.incognito, select = false, parent = t); toast("バックグラウンドで開きました") })
        items.add("リンクをコピー" to { copyText(link) })
        items.add("リンクを共有" to { share(link) })
        if (imageSrc != null) items.add("画像を保存" to { confirmDownload(imageSrc, null, null, null) })
        choose(link, items)
    }

    private fun showImageMenu(t: Tab, src: String) {
        val items = ArrayList<Pair<String, () -> Unit>>()
        items.add("画像を新しいタブで開く" to { newTab(src, incognito = t.incognito, parent = t) })
        items.add("画像を保存" to { confirmDownload(src, null, null, null) })
        items.add("画像のURLをコピー" to { copyText(src) })
        items.add("画像を共有" to { share(src) })
        choose(src, items)
    }

    private fun onWebLongPress(wv: WebView, t: Tab): Boolean {
        val r = wv.hitTestResult
        when (r.type) {
            WebView.HitTestResult.SRC_ANCHOR_TYPE -> showLinkMenu(t, r.extra ?: return false, null)
            WebView.HitTestResult.IMAGE_TYPE -> showImageMenu(t, r.extra ?: return false)
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                val h = Handler(Looper.getMainLooper()) { m: Message ->
                    val link = m.data.getString("url")
                    val src = m.data.getString("src")
                    if (link != null) showLinkMenu(t, link, src)
                    else if (src != null) showImageMenu(t, src)
                    true
                }
                wv.requestFocusNodeHref(h.obtainMessage())
            }
            else -> return false
        }
        return true
    }

    // =====================================================================
    //  ダウンロード
    // =====================================================================

    private fun confirmDownload(url: String, ua: String?, cd: String?, mime: String?) {
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            toast("このURLのダウンロードには未対応です")
            return
        }
        val name = URLUtil.guessFileName(url, cd, mime)
        AlertDialog.Builder(this, dialogTheme(pal.dark))
            .setTitle("ダウンロード")
            .setMessage(name)
            .setPositiveButton("保存") { _, _ -> startDownload(url, ua, cd, mime, name) }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    private fun startDownload(url: String, ua: String?, cd: String?, mime: String?, name: String) {
        if (Build.VERSION.SDK_INT < 29 &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingDownload = { startDownload(url, ua, cd, mime, name) }
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_STORAGE)
            return
        }
        try {
            val req = DownloadManager.Request(Uri.parse(url))
            req.setMimeType(mime ?: "application/octet-stream")
            if (!ua.isNullOrEmpty()) req.addRequestHeader("User-Agent", ua)
            CookieManager.getInstance().getCookie(url)?.let { req.addRequestHeader("Cookie", it) }
            req.setTitle(name)
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            toast("ダウンロードを開始しました")
        } catch (e: Exception) {
            toast("ダウンロードを開始できませんでした")
        }
    }

    // =====================================================================
    //  WebView の生成と設定
    // =====================================================================

    @SuppressLint("SetJavaScriptEnabled")
    @Suppress("DEPRECATION")
    private fun applySettings(wv: WebView, t: Tab) {
        val s = wv.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.setSupportZoom(true)
        s.builtInZoomControls = true
        s.displayZoomControls = false
        s.useWideViewPort = true
        s.loadWithOverviewMode = true
        s.javaScriptCanOpenWindowsAutomatically = !prefs.blockPopups
        s.setSupportMultipleWindows(true)
        s.mediaPlaybackRequiresUserGesture = prefs.blockAutoplay
        s.textZoom = prefs.textZoom
        s.allowFileAccess = false
        s.setGeolocationEnabled(true)
        val desk = t.desktop ?: prefs.desktop
        s.userAgentString = if (desk) desktopUa else mobileUa
        s.cacheMode = if (t.incognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
        if (Build.VERSION.SDK_INT >= 33) {
            s.isAlgorithmicDarkeningAllowed = prefs.forceDark
        } else if (Build.VERSION.SDK_INT >= 29) {
            s.forceDark = if (prefs.forceDark) WebSettings.FORCE_DARK_ON else WebSettings.FORCE_DARK_OFF
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, prefs.thirdPartyCookies)
    }

    private fun refreshWebSettings() {
        for (t in tabs) t.webView?.let { applySettings(it, t) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createWebView(t: Tab): WebView {
        val wv = WebView(this)
        wv.layoutParams = FrameLayout.LayoutParams(MATCH, MATCH)
        wv.setBackgroundColor(pal.bg)
        applySettings(wv, t)
        wv.webViewClient = FunkClient(t)
        wv.webChromeClient = FunkChrome(t)
        wv.setDownloadListener(DownloadListener { url, ua, cd, mime, _ -> confirmDownload(url, ua, cd, mime) })
        wv.setOnLongClickListener { onWebLongPress(wv, t) }
        return wv
    }

    private fun handleNav(t: Tab, uri: Uri, gesture: Boolean): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme == "http" || scheme == "https") {
            if (uri.host == "funk.local") {
                if (uri.path == "/s") {
                    val q = uri.getQueryParameter("q") ?: ""
                    if (q.isNotBlank()) load(t, Urls.resolve(q, prefs))
                    return true
                }
                return false
            }
            return false
        }
        if (scheme == "about" || scheme == "blob" || scheme == "data" || scheme == "javascript" || scheme == "file") {
            return false
        }
        // 外部アプリ（mailto:, tel:, intent: など）。ユーザー操作があったときだけ開く
        if (!gesture) return true
        openExternal(t, uri)
        return true
    }

    private fun openExternal(t: Tab, uri: Uri) {
        try {
            val intent = if (uri.scheme == "intent") {
                Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
            } else {
                Intent(Intent.ACTION_VIEW, uri)
            }
            intent.addCategory(Intent.CATEGORY_BROWSABLE)
            intent.component = null
            intent.selector = null
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            val fb = try {
                if (uri.scheme == "intent") {
                    Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME).getStringExtra("browser_fallback_url")
                } else {
                    null
                }
            } catch (x: Exception) {
                null
            }
            if (fb != null) load(t, fb) else toast("開けるアプリがありません")
        } catch (e: Exception) {
            toast("開けませんでした")
        }
    }

    private fun recordHistory(t: Tab) {
        if (t.incognito) return
        val u = t.url
        if (Urls.isHome(u) || !u.startsWith("http")) return
        lib.addHistory(t.title, u)
    }

    private fun runUserScripts(view: WebView, url: String, startPhase: Boolean) {
        if (!url.startsWith("http")) return
        val list = scriptStore.load()
        for (s in list) {
            if (!s.enabled) continue
            val atStart = ScriptEngine.runAt(s.code) == "document-start"
            if (atStart == startPhase) view.evaluateJavascript(ScriptEngine.wrap(s), null)
        }
    }

    // ---------------- エリアブロック ----------------

    private fun applyAreaBlocks(view: WebView, url: String) {
        if (!url.startsWith("http")) return
        val host = Urls.hostOf(url) ?: return
        val sels = areaStore.get(host)
        if (sels.isEmpty()) return
        view.evaluateJavascript(AreaBlocks.applyJs(sels), null)
    }

    private fun startAreaPick() {
        val t = current() ?: return
        val wv = t.webView ?: return
        if (Urls.isHome(t.url) || !t.url.startsWith("http")) {
            toast("このページでは使えません")
            return
        }
        if (picking) endPick()
        if (editing) endEdit()
        picking = true
        pickTab = t
        pickSelector = null
        pickInfo.text = "消したい部分をタップしてください"
        pickBar.visibility = View.VISIBLE
        wv.evaluateJavascript(AreaBlocks.PICK_JS, null)
        ui.postDelayed(pickPoll, 500)
    }

    private val pickPoll = object : Runnable {
        override fun run() {
            if (!picking) return
            pickTab?.webView?.evaluateJavascript("(window.__funkInfo&&window.__funkInfo())||null") { v ->
                updatePickInfo(v)
            }
            ui.postDelayed(this, 600)
        }
    }

    private fun updatePickInfo(v: String?) {
        if (!picking) return
        if (v == null || v == "null" || v.isEmpty()) return
        try {
            val o = JSONObject(v)
            val s = o.optString("s")
            if (s.isEmpty()) return
            pickSelector = s
            val n = o.optInt("n")
            val warn = if (n > 15) "　⚠ 範囲が広すぎるかも" else ""
            pickInfo.text = "選択中: " + o.optString("t") + "（" + n + "件に一致）" + warn
        } catch (e: Exception) {
            // 解析できなければ表示を変えない
        }
    }

    private fun pickUp() {
        if (!picking) return
        pickTab?.webView?.evaluateJavascript("(window.__funkUp&&window.__funkUp())||null") { v -> updatePickInfo(v) }
    }

    private fun pickConfirm() {
        val t = pickTab
        val s = pickSelector
        val host = Urls.hostOf(t?.url)
        if (t == null || s == null || host == null) {
            toast("先に消したい部分をタップしてください")
            return
        }
        areaStore.add(host, s)
        t.webView?.let { applyAreaBlocks(it, t.url) }
        endPick()
        toast("ブロックしました（メニューから解除できます）")
    }

    private fun endPick() {
        val wasPicking = picking
        picking = false
        ui.removeCallbacks(pickPoll)
        if (wasPicking) pickTab?.webView?.evaluateJavascript("window.__funkStop&&window.__funkStop()", null)
        pickBar.visibility = View.GONE
        pickSelector = null
        pickTab = null
    }

    // ---------------- WebViewClient ----------------

    private inner class FunkClient(private val t: Tab) : WebViewClient() {

        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val req = request ?: return false
            return handleNav(t, req.url, req.hasGesture())
        }

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            if (!adBlockOn || request == null || request.isForMainFrame) return null
            val uri = request.url
            val host = uri.host ?: return null
            if (!AdBlocker.shouldBlock(host, uri.toString())) return null
            val pageHost = Urls.hostOf(t.url)
            if (pageHost != null && whitelist.contains(pageHost)) return null
            t.blocked++
            return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            val u = url ?: return
            if (!Urls.isHome(u)) t.url = u
            t.blocked = 0
            t.progress = 1
            if (t === current()) {
                updateUrlDisplay(t)
                showProgress(1)
                updateBookmarkIcon()
            }
            if (picking && pickTab === t) endPick()
            if (view != null) {
                applyAreaBlocks(view, u)
                runUserScripts(view, u, true)
            }
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            val u = url ?: return
            if (view == null) return
            if (!Urls.isHome(u)) t.url = u
            t.progress = 100
            val title = view.title
            if (!title.isNullOrBlank() && !Urls.isHome(u)) t.title = title
            if (t === current()) {
                updateUrlDisplay(t)
                showProgress(100)
                updateNavState()
                updateBookmarkIcon()
            }
            val pageHost = Urls.hostOf(u)
            if (adBlockOn && prefs.cosmetic && (pageHost == null || !whitelist.contains(pageHost))) {
                view.evaluateJavascript(AdBlocker.cosmeticJs(), null)
            }
            applyAreaBlocks(view, u)
            recordHistory(t)
            runUserScripts(view, u, false)
        }

        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
            super.doUpdateVisitedHistory(view, url, isReload)
            val u = url ?: return
            if (!Urls.isHome(u)) {
                t.url = u
                if (t === current()) {
                    updateUrlDisplay(t)
                    updateNavState()
                    updateBookmarkIcon()
                }
            }
        }

        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
            super.onReceivedError(view, request, error)
            if (view == null || request == null || !request.isForMainFrame) return
            val msg = error?.description?.toString() ?: "接続できませんでした"
            val u = request.url.toString()
            view.loadDataWithBaseURL(u, StartPage.errorHtml(pal, u, msg), "text/html", "UTF-8", u)
        }

        override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
            if (handler == null) return
            AlertDialog.Builder(this@MainActivity, dialogTheme(pal.dark))
                .setTitle("証明書のエラー")
                .setMessage("このサイトの安全性を確認できません。続行しますか？\n" + (error?.url ?: ""))
                .setPositiveButton("続行") { _, _ -> handler.proceed() }
                .setNegativeButton("中止") { _, _ -> handler.cancel() }
                .setOnCancelListener { handler.cancel() }
                .show()
        }

        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
            val wasCurrent = t === current()
            destroyWebView(t)
            t.pendingUrl = if (Urls.isHome(t.url)) null else t.url
            if (wasCurrent) selectTab(cur)
            toast("メモリ不足のため再読み込みしました")
            return true
        }
    }

    // ---------------- WebChromeClient ----------------

    private inner class FunkChrome(private val t: Tab) : WebChromeClient() {

        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            t.progress = newProgress
            if (t === current()) showProgress(newProgress)
        }

        override fun onReceivedTitle(view: WebView?, title: String?) {
            if (title.isNullOrBlank()) return
            if (Urls.isHome(t.url) || title.startsWith("data:")) return
            t.title = title
            recordHistory(t)
        }

        override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
            t.favicon = icon
        }

        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?
        ): Boolean {
            if (filePathCallback == null || fileChooserParams == null) return false
            fileCallback?.onReceiveValue(null)
            fileCallback = filePathCallback
            return try {
                startActivityForResult(fileChooserParams.createIntent(), REQ_FILE)
                true
            } catch (e: Exception) {
                fileCallback = null
                filePathCallback.onReceiveValue(null)
                false
            }
        }

        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
            if (view == null) {
                callback?.onCustomViewHidden()
                return
            }
            if (customView != null) hideCustomView()
            customView = view
            customCallback = callback
            fullscreenHolder.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
            fullscreenHolder.visibility = View.VISIBLE
            setImmersiveMode(true)
        }

        override fun onHideCustomView() {
            hideCustomView()
        }

        override fun getDefaultVideoPoster(): Bitmap? =
            Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

        override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean {
            if (resultMsg == null) return false
            if (prefs.blockPopups && !isUserGesture) return false
            val nt = newTab(null, incognito = t.incognito, select = true, parent = t, blank = true)
            val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
            transport.webView = nt.webView
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView?) {
            val i = tabs.indexOfFirst { it.webView === window }
            if (i >= 0) closeTab(i)
        }

        override fun onPermissionRequest(request: PermissionRequest?) {
            if (request == null) return
            val needed = ArrayList<String>()
            val grant = ArrayList<String>()
            for (r in request.resources) {
                when (r) {
                    PermissionRequest.RESOURCE_VIDEO_CAPTURE -> { needed.add(Manifest.permission.CAMERA); grant.add(r) }
                    PermissionRequest.RESOURCE_AUDIO_CAPTURE -> { needed.add(Manifest.permission.RECORD_AUDIO); grant.add(r) }
                }
            }
            if (grant.isEmpty()) {
                request.deny()
                return
            }
            val host = request.origin?.host ?: ""
            AlertDialog.Builder(this@MainActivity, dialogTheme(pal.dark))
                .setTitle("許可の確認")
                .setMessage("$host がカメラ／マイクの使用を求めています。許可しますか？")
                .setPositiveButton("許可") { _, _ ->
                    val missing = needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                    if (missing.isEmpty()) {
                        request.grant(grant.toTypedArray())
                    } else {
                        pendingMedia = Pair(request, grant.toTypedArray())
                        requestPermissions(missing.toTypedArray(), REQ_MEDIA)
                    }
                }
                .setNegativeButton("拒否") { _, _ -> request.deny() }
                .setOnCancelListener { request.deny() }
                .show()
        }

        override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) {
            if (origin == null || callback == null) return
            AlertDialog.Builder(this@MainActivity, dialogTheme(pal.dark))
                .setTitle("位置情報")
                .setMessage("$origin が現在地の使用を求めています。許可しますか？")
                .setPositiveButton("許可") { _, _ ->
                    if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                        callback.invoke(origin, true, false)
                    } else {
                        pendingGeo = Pair(origin, callback)
                        requestPermissions(
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                            REQ_GEO
                        )
                    }
                }
                .setNegativeButton("拒否") { _, _ -> callback.invoke(origin, false, false) }
                .setOnCancelListener { callback.invoke(origin, false, false) }
                .show()
        }

        override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
            if (result == null) return false
            AlertDialog.Builder(this@MainActivity, dialogTheme(pal.dark))
                .setTitle(Urls.hostOf(url) ?: "")
                .setMessage(message)
                .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm() }
                .setOnCancelListener { result.cancel() }
                .show()
            return true
        }

        override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
            if (result == null) return false
            AlertDialog.Builder(this@MainActivity, dialogTheme(pal.dark))
                .setTitle(Urls.hostOf(url) ?: "")
                .setMessage(message)
                .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm() }
                .setNegativeButton(android.R.string.cancel) { _, _ -> result.cancel() }
                .setOnCancelListener { result.cancel() }
                .show()
            return true
        }

        override fun onJsPrompt(view: WebView?, url: String?, message: String?, defaultValue: String?, result: JsPromptResult?): Boolean {
            if (result == null) return false
            val input = EditText(this@MainActivity)
            input.setText(defaultValue ?: "")
            AlertDialog.Builder(this@MainActivity, dialogTheme(pal.dark))
                .setTitle(Urls.hostOf(url) ?: "")
                .setMessage(message)
                .setView(input)
                .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm(input.text.toString()) }
                .setNegativeButton(android.R.string.cancel) { _, _ -> result.cancel() }
                .setOnCancelListener { result.cancel() }
                .show()
            return true
        }

        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true
    }

    private fun hideCustomView() {
        val v = customView ?: return
        fullscreenHolder.removeView(v)
        fullscreenHolder.visibility = View.GONE
        customCallback?.onCustomViewHidden()
        customView = null
        customCallback = null
        setImmersiveMode(false)
    }
}
