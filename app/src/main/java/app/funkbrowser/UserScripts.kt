package app.funkbrowser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class UserScript(val id: String, var name: String, var enabled: Boolean, var code: String)

/** ユーザースクリプトの保存。 */
class UserScripts(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("funk_scripts", Context.MODE_PRIVATE)

    fun load(): MutableList<UserScript> {
        val out = ArrayList<UserScript>()
        try {
            val a = JSONArray(sp.getString("list", "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(UserScript(o.getString("id"), o.optString("name"), o.optBoolean("on", true), o.optString("code")))
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun save(list: List<UserScript>) {
        val a = JSONArray()
        for (s in list) a.put(JSONObject().put("id", s.id).put("name", s.name).put("on", s.enabled).put("code", s.code))
        sp.edit().putString("list", a.toString()).apply()
    }
}

/** Tampermonkey形式のスクリプトを、ページ内で実行できるJSに変換します。 */
object ScriptEngine {
    fun meta(code: String): Map<String, List<String>> {
        val m = LinkedHashMap<String, MutableList<String>>()
        var inside = false
        val re = Regex("^//\\s*@(\\S+)\\s*(.*)$")
        for (raw in code.lineSequence()) {
            val line = raw.trim()
            if (!inside) {
                if (line.startsWith("// ==UserScript==")) inside = true
                continue
            }
            if (line.startsWith("// ==/UserScript==")) break
            val mt = re.find(line) ?: continue
            m.getOrPut(mt.groupValues[1]) { ArrayList() }.add(mt.groupValues[2].trim())
        }
        return m
    }

    fun nameOf(code: String, fallback: String): String =
        meta(code)["name"]?.firstOrNull()?.takeIf { it.isNotBlank() } ?: fallback

    fun runAt(code: String): String = meta(code)["run-at"]?.firstOrNull() ?: "document-idle"

    private fun esc(s: String): String {
        val special = ".\\+?^\$|(){}[]/"
        val sb = StringBuilder()
        for (c in s) {
            if (c == '*') sb.append(".*")
            else if (special.indexOf(c) >= 0) sb.append('\\').append(c)
            else sb.append(c)
        }
        return sb.toString()
    }

    /** @match / @include のパターンを正規表現文字列に変換します。 */
    fun toRegex(p: String): String {
        val s = p.trim()
        if (s == "*" || s == "<all_urls>") return "^.*\$"
        if (s.length > 2 && s.startsWith("/") && s.endsWith("/")) return s.substring(1, s.length - 1)
        val m = Regex("^(\\*|https?|file|ftp)://([^/]*)(/.*)?\$").find(s)
            ?: return "^" + esc(s) + "\$"
        val scheme = m.groupValues[1]
        val host = m.groupValues[2]
        val path = if (m.groupValues[3].isEmpty()) "/*" else m.groupValues[3]
        val sch = if (scheme == "*") "https?" else scheme
        val h = when {
            host == "*" -> "[^/]*"
            host.startsWith("*.") -> "([^/]*\\.)?" + esc(host.substring(2))
            else -> esc(host)
        }
        return "^" + sch + ":\\/\\/" + h + esc(path) + "\$"
    }

    fun wrap(s: UserScript): String {
        val md = meta(s.code)
        val inc = ArrayList<String>()
        md["match"]?.let { inc.addAll(it) }
        md["include"]?.let { inc.addAll(it) }
        if (inc.isEmpty()) inc.add("*")
        val exc = ArrayList<String>()
        md["exclude"]?.let { exc.addAll(it) }
        md["exclude-match"]?.let { exc.addAll(it) }
        val incJs = inc.joinToString(",", "[", "]") { JSONObject.quote(toRegex(it)) }
        val excJs = exc.joinToString(",", "[", "]") { JSONObject.quote(toRegex(it)) }
        val name = JSONObject.quote(nameOf(s.code, s.name))
        val id = JSONObject.quote(s.id)
        val at = JSONObject.quote(runAt(s.code))
        return "(function(){var ID=" + id + ",NAME=" + name + ",INC=" + incJs + ",EXC=" + excJs + ",AT=" + at + ";" +
            "if(window['__fs_'+ID])return;var U=location.href;" +
            "function T(a){for(var i=0;i<a.length;i++){try{if(new RegExp(a[i]).test(U))return true}catch(e){}}return false}" +
            "if(!T(INC)||T(EXC))return;window['__fs_'+ID]=1;" +
            "var unsafeWindow=window;var GM_info={script:{name:NAME}};" +
            "function GM_addStyle(c){var s=document.createElement('style');s.textContent=c;(document.head||document.documentElement).appendChild(s);return s}" +
            "function GM_getValue(k,d){try{var v=localStorage.getItem('__gm_'+ID+k);return v===null?d:JSON.parse(v)}catch(e){return d}}" +
            "function GM_setValue(k,v){try{localStorage.setItem('__gm_'+ID+k,JSON.stringify(v))}catch(e){}}" +
            "function GM_log(){console.log.apply(console,arguments)}" +
            "function R(f){if(AT==='document-start'||document.readyState!=='loading'){f()}else{document.addEventListener('DOMContentLoaded',f)}}" +
            "R(function(){try{\n" + s.code + "\n}catch(e){console.error('[Funk script] '+NAME,e)}});" +
            "})();"
    }
}
