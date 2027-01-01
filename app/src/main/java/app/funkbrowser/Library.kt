package app.funkbrowser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** ブックマークと履歴の保存。 */
class Library(ctx: Context) {
    class Item(val title: String, val url: String, val time: Long)

    private val sp = ctx.applicationContext.getSharedPreferences("funk_lib", Context.MODE_PRIVATE)
    private val lock = Any()

    private fun read(key: String): MutableList<Item> {
        val out = ArrayList<Item>()
        try {
            val a = JSONArray(sp.getString(key, "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Item(o.optString("t"), o.getString("u"), o.optLong("m")))
            }
        } catch (e: Exception) {
            // 壊れていたら空として扱う
        }
        return out
    }

    private fun write(key: String, list: List<Item>) {
        val a = JSONArray()
        for (x in list) a.put(JSONObject().put("t", x.title).put("u", x.url).put("m", x.time))
        sp.edit().putString(key, a.toString()).apply()
    }

    // ---- ブックマーク ----
    fun bookmarks(): List<Item> = synchronized(lock) { read("bookmarks") }

    fun isBookmarked(url: String): Boolean = synchronized(lock) { read("bookmarks").any { it.url == url } }

    /** 追加したら true、解除したら false。 */
    fun toggleBookmark(title: String, url: String): Boolean = synchronized(lock) {
        val l = read("bookmarks")
        val idx = l.indexOfFirst { it.url == url }
        if (idx >= 0) {
            l.removeAt(idx)
            write("bookmarks", l)
            false
        } else {
            l.add(0, Item(if (title.isBlank()) url else title, url, System.currentTimeMillis()))
            write("bookmarks", l)
            true
        }
    }

    fun removeBookmark(url: String) = synchronized(lock) {
        val l = read("bookmarks")
        l.removeAll { it.url == url }
        write("bookmarks", l)
    }

    // ---- 履歴 ----
    fun history(): List<Item> = synchronized(lock) { read("history") }

    fun addHistory(title: String, url: String) = synchronized(lock) {
        val l = read("history")
        l.removeAll { it.url == url }
        l.add(0, Item(if (title.isBlank()) url else title, url, System.currentTimeMillis()))
        while (l.size > 800) l.removeAt(l.size - 1)
        write("history", l)
    }

    fun removeHistory(url: String) = synchronized(lock) {
        val l = read("history")
        l.removeAll { it.url == url }
        write("history", l)
    }

    fun clearHistory() = synchronized(lock) { write("history", emptyList()) }

    /** アドレス入力中の候補。 */
    fun suggest(q: String, limit: Int): List<Item> {
        val s = q.trim().lowercase()
        if (s.isEmpty()) return bookmarks().take(limit)
        val seen = HashSet<String>()
        val out = ArrayList<Item>()
        for (x in bookmarks() + history()) {
            if (out.size >= limit) break
            if ((x.title.lowercase().contains(s) || x.url.lowercase().contains(s)) && seen.add(x.url)) out.add(x)
        }
        return out
    }
}
