package com.goyavemusic.app

import android.net.Uri
import android.webkit.WebView
import org.json.JSONObject

// Cosmetic only: lighter effects and fewer banners. Site selectors can change at any time.
private const val COMMON = """
html, body { overscroll-behavior: none !important; }
* { -webkit-tap-highlight-color: transparent !important; backdrop-filter: none !important;
    box-shadow: none !important; text-shadow: none !important; }
::-webkit-scrollbar { display: none !important; }
"""

private const val YOUTUBE_MUSIC = """
ytmusic-mealbar-promo-renderer, ytmusic-statement-banner-renderer { display: none !important; }
ytmusic-carousel-shelf-renderer, ytmusic-shelf-renderer {
    content-visibility: auto; contain-intrinsic-size: auto 280px; }
"""

fun applyTweaks(web: WebView, url: String) {
    val css = when (Uri.parse(url).host) {
        "music.youtube.com" -> COMMON + YOUTUBE_MUSIC
        "open.spotify.com" -> COMMON
        else -> return
    }
    web.evaluateJavascript(
        """(() => {
            let s = document.getElementById('goyave');
            if (!s) {
                s = document.createElement('style');
                s.id = 'goyave';
                (document.head || document.documentElement).appendChild(s);
            }
            s.textContent = ${JSONObject.quote(css)};
        })()""",
        null,
    )
}
