package app.funkbrowser

/**
 * 広告・トラッカーのブロック。
 * 1) 通信ブロック: 既知の広告配信ドメインへのリクエストを空応答にします。
 * 2) 見た目ブロック: 残った広告枠をCSSで非表示にします。
 */
object AdBlocker {
    @Volatile
    var extra: Set<String> = emptySet()

    private val hosts: HashSet<String> = hashSetOf(
        // Google
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
        "pagead2.googlesyndication.com", "google-analytics.com", "ssl.google-analytics.com",
        "googletagservices.com", "2mdn.net", "admob.com", "adsense.com",
        // 大手広告ネットワーク
        "adnxs.com", "adsrvr.org", "criteo.com", "criteo.net", "taboola.com", "outbrain.com",
        "scorecardresearch.com", "quantserve.com", "quantcount.com", "moatads.com", "rubiconproject.com",
        "pubmatic.com", "openx.net", "casalemedia.com", "33across.com", "advertising.com",
        "adform.net", "amazon-adsystem.com", "bidswitch.net", "contextweb.com", "lijit.com",
        "sovrn.com", "indexww.com", "mathtag.com", "bluekai.com", "krxd.net", "demdex.net",
        "omtrdc.net", "everesttech.net", "adsafeprotected.com", "serving-sys.com", "zedo.com",
        "yieldmo.com", "smartadserver.com", "teads.tv", "sharethrough.com", "gumgum.com",
        "media.net", "revcontent.com", "mgid.com", "adroll.com", "rlcdn.com", "turn.com",
        "tapad.com", "agkn.com", "exelator.com", "eyeota.net", "adsymptotic.com", "yieldlab.net",
        "triplelift.com", "adition.com", "improvedigital.com", "richaudience.com", "inmobi.com",
        // ポップアップ・低品質広告
        "popads.net", "popcash.net", "propellerads.com", "exoclick.com", "juicyads.com",
        "trafficjunky.com", "adsterra.com", "hilltopads.net", "clickadu.com", "adcash.com",
        "revenuehits.com", "mookie1.com", "onclkds.com", "ad-maven.com",
        // モバイル広告
        "adcolony.com", "applovin.com", "unityads.unity3d.com", "mopub.com", "chartboost.com",
        "vungle.com", "ironsrc.com", "supersonicads.com", "startapp.com", "adjust.com",
        // SNS・解析系トラッカー
        "ads-twitter.com", "ads.twitter.com", "analytics.twitter.com", "ads.linkedin.com",
        "ads.pinterest.com", "ads.tiktok.com", "analytics.tiktok.com", "hotjar.com", "mixpanel.com",
        "fullstory.com", "mouseflow.com", "crazyegg.com", "luckyorange.com", "newrelic.com",
        // 日本の広告ネットワーク
        "i-mobile.co.jp", "microad.jp", "microad.net", "ad-stir.com", "fluct.jp", "nend.net",
        "impact-ad.jp", "zucks.net", "logly.co.jp", "popin.cc", "adingo.jp", "adtdp.com",
        "valuecommerce.com", "yads.c.yimg.jp", "yjtag.jp", "ads.yahoo.co.jp", "b.yjtag.jp",
        "genieesspv.jp", "gssprt.jp", "adlantis.jp", "adplan.ne.jp", "ad-m.asia", "dable.io",
        "pr.rakuten.co.jp", "ad.reachads.net", "ad.pr.shinobi.jp", "kaizenplatform.net"
    )

    private val pathParts = arrayOf(
        "/pagead/", "/doubleclick/", "/adsbygoogle", "/googleads", "/ad-iframe", "/adframe.",
        "/banner_ads/", "/adserver/", "/adserving/"
    )

    fun shouldBlock(host: String, url: String): Boolean {
        var h = host.lowercase()
        while (true) {
            if (hosts.contains(h) || extra.contains(h)) return true
            val i = h.indexOf('.')
            if (i < 0 || h.indexOf('.', i + 1) < 0) break
            h = h.substring(i + 1)
        }
        // 最後の2ラベル（例: example.com）も確認
        if (hosts.contains(h) || extra.contains(h)) return true
        val low = url.lowercase()
        for (p in pathParts) if (low.contains(p)) return true
        return false
    }

    fun parseExtra(text: String): Set<String> =
        text.split('\n').map { it.trim().lowercase().removePrefix("||").removeSuffix("^") }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("!") }.toSet()

    private val cosmeticSelectors = listOf(
        "ins.adsbygoogle", ".adsbygoogle", "[id^=\"google_ads_\"]", "[id^=\"div-gpt-ad\"]",
        "[data-ad-slot]", "[data-google-query-id]", "iframe[src*=\"doubleclick.net\"]",
        "iframe[src*=\"googlesyndication.com\"]", "iframe[src*=\"adnxs.com\"]",
        "iframe[src*=\"amazon-adsystem.com\"]", "iframe[id^=\"google_ads_iframe\"]",
        "div[id^=\"taboola-\"]", "div[id^=\"outbrain\"]", ".OUTBRAIN", ".trc_related_container",
        "[class*=\"adsbygoogle\"]", "[id^=\"ad-slot\"]", "[class^=\"ad-slot\"]"
    )

    /** ページに見た目ブロックを注入するJS。 */
    fun cosmeticJs(): String {
        val css = cosmeticSelectors.joinToString(",") + "{display:none!important;visibility:hidden!important}"
        val q = org.json.JSONObject.quote(css)
        return "(function(){try{if(window.__funkCos)return;window.__funkCos=1;var c=" + q + ";" +
            "try{var sh=new CSSStyleSheet();sh.replaceSync(c);document.adoptedStyleSheets=[].concat(Array.prototype.slice.call(document.adoptedStyleSheets||[]),[sh]);}" +
            "catch(e){var s=document.createElement('style');s.textContent=c;(document.head||document.documentElement).appendChild(s);}" +
            "}catch(e){}})();"
    }
}
