package app.funkbrowser

import android.net.Uri
import java.net.URLEncoder

class Engine(val id: String, val name: String, val base: String, val param: String)

object Engines {
    val list: List<Engine> = listOf(
        Engine("google", "Google", "https://www.google.com/search", "q"),
        Engine("ddg", "DuckDuckGo", "https://duckduckgo.com/", "q"),
        Engine("bing", "Bing", "https://www.bing.com/search", "q"),
        Engine("yahoojp", "Yahoo! JAPAN", "https://search.yahoo.co.jp/search", "p"),
        Engine("brave", "Brave Search", "https://search.brave.com/search", "q"),
        Engine("startpage", "Startpage", "https://www.startpage.com/do/search", "query"),
        Engine("custom", "カスタム（%s を検索語に置換）", "", "")
    )

    fun byId(id: String): Engine = list.firstOrNull { it.id == id } ?: list[0]
}

object Urls {
    /** 内蔵スタートページのベースURL */
    const val HOME_BASE = "https://funk.local/"

    private val ipRe = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
    private val hostRe = Regex("^[A-Za-z0-9.\\u0080-\\uFFFF-]+$")

    fun isHome(u: String?): Boolean =
        u == null || u.isBlank() || u == "about:blank" || u.startsWith(HOME_BASE)

    /** 入力文字列を、開くURLまたは検索URLに変換します。 */
    fun resolve(input: String, p: Prefs): String {
        val s = input.trim()
        if (s.isEmpty()) return ""
        if (s.contains("://") && !s.contains(' ')) return s
        val low = s.lowercase()
        if (low.startsWith("about:") || low.startsWith("javascript:") ||
            low.startsWith("mailto:") || low.startsWith("tel:")
        ) return s
        if (!s.contains(' ')) {
            val hostPart = s.substringBefore('/').substringBefore('?').substringBefore('#')
            val hostOnly = hostPart.substringBefore(':')
            if (ipRe.matches(hostOnly) || hostOnly == "localhost" || hostOnly.endsWith(".local")) {
                return "http://$s"
            }
            if (hostOnly.contains('.') && !hostOnly.startsWith(".") && !hostOnly.endsWith(".") &&
                hostRe.matches(hostOnly)
            ) {
                return "https://$s"
            }
        }
        return search(s, p)
    }

    fun search(q: String, p: Prefs): String {
        val enc = URLEncoder.encode(q, "UTF-8")
        val e = Engines.byId(p.engine)
        if (e.id == "custom") {
            val t = p.customEngine
            if (t.contains("%s")) return t.replace("%s", enc)
        }
        val eng = if (e.id == "custom") Engines.list[0] else e
        return eng.base + "?" + eng.param + "=" + enc
    }

    fun hostOf(url: String?): String? {
        if (url == null || isHome(url)) return null
        return try {
            Uri.parse(url).host
        } catch (e: Exception) {
            null
        }
    }

    /** アドレス欄に表示する短い文字列。 */
    fun display(url: String?): String {
        if (url == null || isHome(url)) return ""
        return try {
            val uri = Uri.parse(url)
            val h = uri.host ?: return url
            val host = h.removePrefix("www.")
            if (uri.scheme == "http") "⚠ $host" else host
        } catch (e: Exception) {
            url
        }
    }
}
