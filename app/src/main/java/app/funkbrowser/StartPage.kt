package app.funkbrowser

/** 内蔵スタートページ（JavaScript不要）。 */
object StartPage {
    private fun hex(c: Int): String = String.format("#%06X", c and 0xFFFFFF)

    fun html(pal: Palette, lib: Library): String {
        val tiles = StringBuilder()
        for (b in lib.bookmarks().take(8)) {
            val letter = escHtml(b.title.trim().take(1).uppercase().ifEmpty { "?" })
            tiles.append("<a class=t href=\"").append(escHtml(b.url)).append("\"><div class=i>")
                .append(letter).append("</div><div class=n>").append(escHtml(b.title)).append("</div></a>")
        }
        return "<!doctype html><html><head><meta charset=utf-8>" +
            "<meta name=viewport content=\"width=device-width,initial-scale=1\"><style>" +
            "body{margin:0;min-height:100vh;display:flex;flex-direction:column;align-items:center;justify-content:center;" +
            "background:" + hex(pal.bg) + ";color:" + hex(pal.fg) + ";font-family:system-ui,sans-serif}" +
            ".logo{font-size:34px;font-weight:800;letter-spacing:3px;margin-bottom:22px;color:" + hex(pal.accent) + "}" +
            "form{width:88%;max-width:560px}" +
            "input{width:100%;box-sizing:border-box;font-size:17px;padding:14px 20px;border-radius:30px;border:0;" +
            "background:" + hex(pal.field) + ";color:" + hex(pal.fg) + ";outline:none}" +
            ".grid{display:grid;grid-template-columns:repeat(4,1fr);gap:16px;width:92%;max-width:560px;margin-top:30px}" +
            ".t{display:flex;flex-direction:column;align-items:center;text-decoration:none;color:" + hex(pal.fg) + ";font-size:12px}" +
            ".i{width:52px;height:52px;border-radius:16px;background:" + hex(pal.field) + ";display:flex;align-items:center;" +
            "justify-content:center;font-size:22px;font-weight:700;color:" + hex(pal.accent) + ";margin-bottom:6px}" +
            ".n{max-width:76px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}" +
            "</style></head><body><div class=logo>FUNK</div>" +
            "<form action=\"" + Urls.HOME_BASE + "s\" method=get>" +
            "<input name=q placeholder=\"検索またはURLを入力\" autocomplete=off></form>" +
            "<div class=grid>" + tiles + "</div></body></html>"
    }

    fun errorHtml(pal: Palette, url: String, message: String): String =
        "<!doctype html><html><head><meta charset=utf-8>" +
            "<meta name=viewport content=\"width=device-width,initial-scale=1\"><style>" +
            "body{margin:0;padding:40px 24px;background:" + hex(pal.bg) + ";color:" + hex(pal.fg) + ";font-family:system-ui,sans-serif}" +
            "h1{font-size:20px}p{color:" + hex(pal.sub) + ";word-break:break-all}" +
            "a{display:inline-block;margin-top:18px;padding:12px 22px;border-radius:24px;background:" + hex(pal.accent) +
            ";color:#fff;text-decoration:none}</style></head><body>" +
            "<h1>ページを開けませんでした</h1><p>" + escHtml(message) + "</p><p>" + escHtml(url) + "</p>" +
            "<a href=\"" + escHtml(url) + "\">再読み込み</a></body></html>"
}
