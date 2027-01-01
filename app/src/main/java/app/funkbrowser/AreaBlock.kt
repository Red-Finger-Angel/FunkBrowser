package app.funkbrowser

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** エリアブロック：ユーザーが選んだページ上の部分を、サイトごとに非表示にして保存します。 */
class AreaBlocks(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("funk_area", Context.MODE_PRIVATE)

    private fun norm(h: String): String = h.lowercase().removePrefix("www.")

    private fun read(): JSONObject = try {
        JSONObject(sp.getString("data", "{}") ?: "{}")
    } catch (e: Exception) {
        JSONObject()
    }

    private fun write(o: JSONObject) {
        sp.edit().putString("data", o.toString()).apply()
    }

    fun get(host: String): List<String> {
        val a = read().optJSONArray(norm(host)) ?: return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until a.length()) out.add(a.getString(i))
        return out
    }

    fun add(host: String, selector: String) {
        val o = read()
        val k = norm(host)
        val a = o.optJSONArray(k) ?: JSONArray()
        for (i in 0 until a.length()) if (a.getString(i) == selector) return
        a.put(selector)
        o.put(k, a)
        write(o)
    }

    fun remove(host: String, selectors: Collection<String>) {
        val o = read()
        val k = norm(host)
        val a = o.optJSONArray(k) ?: return
        val keep = JSONArray()
        for (i in 0 until a.length()) if (!selectors.contains(a.getString(i))) keep.put(a.getString(i))
        if (keep.length() == 0) o.remove(k) else o.put(k, keep)
        write(o)
    }

    fun clear(host: String) {
        val o = read()
        o.remove(norm(host))
        write(o)
    }

    /** 登録のあるサイトと件数。 */
    fun hosts(): List<Pair<String, Int>> {
        val o = read()
        val out = ArrayList<Pair<String, Int>>()
        val it = o.keys()
        while (it.hasNext()) {
            val k = it.next()
            out.add(k to (o.optJSONArray(k)?.length() ?: 0))
        }
        return out.sortedBy { p -> p.first }
    }

    companion object {
        /** 保存済みの部分を非表示にするJS。1つのセレクタが壊れていても他に影響しないよう、ルールを分けて出力します。 */
        fun applyJs(selectors: List<String>): String {
            val css = selectors.joinToString("") { it + "{display:none!important}" }
            val q = JSONObject.quote(css)
            return "(function(){try{var c=" + q + ";" +
                "if(window.__funkArea){window.__funkArea.replaceSync(c);return;}" +
                "try{var sh=new CSSStyleSheet();sh.replaceSync(c);" +
                "document.adoptedStyleSheets=[].concat(Array.prototype.slice.call(document.adoptedStyleSheets||[]),[sh]);window.__funkArea=sh;}" +
                "catch(e){var s=document.getElementById('__funk_area')||document.createElement('style');s.id='__funk_area';s.textContent=c;" +
                "(document.head||document.documentElement).appendChild(s);}" +
                "}catch(e){}})();"
        }

        /** 選択モードを開始するJS。タップした要素を枠で囲み、安定したCSSセレクタを作ります。 */
        const val PICK_JS = "(function(){if(window.__funkPickOn)return;window.__funkPickOn=true;var cur=null,po='',pf='';" +
            "function esc(s){return(window.CSS&&CSS.escape)?CSS.escape(s):s.replace(/[^a-zA-Z0-9_-]/g,'\\\\\$&')}" +
            "function part(el){var t=el.tagName.toLowerCase();" +
            "if(el.id&&document.querySelectorAll('#'+esc(el.id)).length===1)return'#'+esc(el.id);" +
            "var cls=[].slice.call(el.classList||[]).filter(function(c){return c.length<=30&&!/\\d{3,}/.test(c)}).slice(0,3);" +
            "var p=t+cls.map(function(c){return'.'+esc(c)}).join('');" +
            "var par=el.parentElement;if(par){var same=[].filter.call(par.children,function(x){return x.matches(p)});" +
            "if(same.length>1){p+=':nth-child('+(1+[].indexOf.call(par.children,el))+')'}}return p}" +
            "function sel(el){var parts=[],c=el;for(var d=0;c&&c.nodeType===1&&c!==document.documentElement&&d<7;d++){" +
            "var p=part(c);parts.unshift(p);var s=parts.join(' > ');" +
            "if(p.charAt(0)==='#')return s;var n=0;try{n=document.querySelectorAll(s).length}catch(e){}" +
            "if(n===1)return s;c=c.parentElement}return parts.join(' > ')}" +
            "function mark(el){if(cur){cur.style.outline=po;cur.style.outlineOffset=pf}cur=el;" +
            "if(el){po=el.style.outline;pf=el.style.outlineOffset;el.style.outline='3px solid #ff2d95';el.style.outlineOffset='-3px'}}" +
            "function onClick(e){e.preventDefault();e.stopPropagation();e.stopImmediatePropagation();" +
            "var t=e.target;if(!t||t===document.documentElement||t===document.body)return;mark(t)}" +
            "document.addEventListener('click',onClick,true);" +
            "window.__funkInfo=function(){if(!cur)return null;var s=sel(cur),n=0;try{n=document.querySelectorAll(s).length}catch(e){}" +
            "var cn=(typeof cur.className==='string'&&cur.className.trim())?'.'+cur.className.trim().split(/\\s+/)[0]:'';" +
            "return{s:s,n:n,t:cur.tagName.toLowerCase()+cn}};" +
            "window.__funkUp=function(){if(cur){var p=cur.parentElement;if(p&&p!==document.body&&p!==document.documentElement)mark(p)}return window.__funkInfo()};" +
            "window.__funkStop=function(){mark(null);document.removeEventListener('click',onClick,true);window.__funkPickOn=false;return true};" +
            "})();"

        /** 保存済みエリアブロックの管理ダイアログ。host=null なら全サイトの一覧から選びます。 */
        fun manage(act: Activity, pal: Palette, store: AreaBlocks, host: String?, onChanged: () -> Unit) {
            if (host != null) {
                showHost(act, pal, store, host, onChanged)
                return
            }
            val hs = store.hosts()
            if (hs.isEmpty()) {
                act.toast("エリアブロックはまだありません")
                return
            }
            AlertDialog.Builder(act, dialogTheme(pal.dark))
                .setTitle("エリアブロックしたサイト")
                .setItems(hs.map { it.first + "（" + it.second + "件）" }.toTypedArray()) { _, i ->
                    showHost(act, pal, store, hs[i].first, onChanged)
                }
                .setNegativeButton("閉じる", null)
                .show()
        }

        private fun showHost(act: Activity, pal: Palette, store: AreaBlocks, host: String, onChanged: () -> Unit) {
            val sels = store.get(host)
            if (sels.isEmpty()) {
                act.toast("このサイトの登録はありません")
                return
            }
            val checked = BooleanArray(sels.size)
            AlertDialog.Builder(act, dialogTheme(pal.dark))
                .setTitle(host + "（チェックしたものを解除）")
                .setMultiChoiceItems(sels.toTypedArray(), checked) { _, i, v -> checked[i] = v }
                .setPositiveButton("選択を解除") { _, _ ->
                    val del = sels.filterIndexed { i, _ -> checked[i] }
                    if (del.isNotEmpty()) {
                        store.remove(host, del)
                        onChanged()
                        act.toast("解除しました")
                    }
                }
                .setNeutralButton("すべて解除") { _, _ ->
                    store.clear(host)
                    onChanged()
                    act.toast("解除しました")
                }
                .setNegativeButton("閉じる", null)
                .show()
        }
    }
}
