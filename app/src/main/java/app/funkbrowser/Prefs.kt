package app.funkbrowser

import android.content.Context
import android.content.SharedPreferences
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

private class BoolP(private val key: String, private val def: Boolean) : ReadWriteProperty<Prefs, Boolean> {
    override fun getValue(thisRef: Prefs, property: KProperty<*>): Boolean = thisRef.sp.getBoolean(key, def)
    override fun setValue(thisRef: Prefs, property: KProperty<*>, value: Boolean) {
        thisRef.sp.edit().putBoolean(key, value).apply()
    }
}

private class IntP(private val key: String, private val def: Int) : ReadWriteProperty<Prefs, Int> {
    override fun getValue(thisRef: Prefs, property: KProperty<*>): Int = thisRef.sp.getInt(key, def)
    override fun setValue(thisRef: Prefs, property: KProperty<*>, value: Int) {
        thisRef.sp.edit().putInt(key, value).apply()
    }
}

private class StrP(private val key: String, private val def: String) : ReadWriteProperty<Prefs, String> {
    override fun getValue(thisRef: Prefs, property: KProperty<*>): String = thisRef.sp.getString(key, def) ?: def
    override fun setValue(thisRef: Prefs, property: KProperty<*>, value: String) {
        thisRef.sp.edit().putString(key, value).apply()
    }
}

/** すべての設定。SharedPreferencesに保存されます。 */
class Prefs(ctx: Context) {
    val sp: SharedPreferences = ctx.applicationContext.getSharedPreferences("funk_prefs", Context.MODE_PRIVATE)

    // 画面の再構築を通知するための版数
    var uiRev by IntP("uiRev", 0)
    var scriptRev by IntP("scriptRev", 0)

    // 外観
    var theme by IntP("theme", 0)                       // 0=システム 1=ライト 2=ダーク
    var accent by IntP("accent", 0xFF7C4DFF.toInt())
    var layoutMode by IntP("layoutMode", 1)             // 0=上下分割 1=下にまとめる 2=上にまとめる
    var buttons by StrP("buttons", "back,forward,home,tabs,menu")
    var uiScale by IntP("uiScale", 100)                 // ツールバーの大きさ(%)
    var fieldRadius by IntP("fieldRadius", 22)          // アドレス欄の角丸(dp)
    var screenFilter by IntP("screenFilter", 0)         // 画面フィルター(%)
    var keepScreenOn by BoolP("keepScreenOn", false)

    // ブラウジング
    var engine by StrP("engine", "google")
    var customEngine by StrP("customEngine", "")
    var homeUrl by StrP("homeUrl", "")
    var desktop by BoolP("desktop", false)
    var textZoom by IntP("textZoom", 100)
    var forceDark by BoolP("forceDark", false)
    var restoreTabs by BoolP("restoreTabs", true)

    // ブロック・プライバシー
    var adBlock by BoolP("adBlock", true)
    var cosmetic by BoolP("cosmetic", true)
    var customBlock by StrP("customBlock", "")
    var adWhitelist by StrP("adWhitelist", "")
    var blockPopups by BoolP("blockPopups", true)
    var blockAutoplay by BoolP("blockAutoplay", true)
    var thirdPartyCookies by BoolP("thirdPartyCookies", false)
    var sendDnt by BoolP("sendDnt", true)

    // ジェスチャー（アドレス欄の上での操作）
    var gLeft by StrP("gLeft", "NEXT_TAB")
    var gRight by StrP("gRight", "PREV_TAB")
    var gUp by StrP("gUp", "TAB_LIST")
    var gDown by StrP("gDown", "RELOAD")
    var gLong by StrP("gLong", "PASTE_GO")

    // タブの保存
    var savedTabs by StrP("savedTabs", "[]")
    var savedCur by IntP("savedCur", 0)

    fun bump() { uiRev = uiRev + 1 }

    fun whitelist(): Set<String> =
        adWhitelist.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    fun setWhitelist(s: Set<String>) { adWhitelist = s.joinToString("\n") }

    fun buttonList(): List<String> =
        buttons.split(',').map { it.trim() }.filter { it.isNotEmpty() }
}
