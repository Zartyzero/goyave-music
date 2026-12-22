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

// The desktop web player, rearranged for a phone. Spotify can rename these at any time.
private const val GRID = ".Root > div:has(> #main-view)"

private const val SPOTIFY = """
html, body, #main, .Root { min-width: 0 !important; }
$GRID { min-width: 0 !important; grid-template-columns: minmax(0, 1fr) !important;
    grid-template-rows: auto minmax(0, 1fr) auto !important;
    grid-template-areas: "gy-top" "gy-main" "gy-bar" !important; }
#global-nav-bar { grid-area: gy-top !important; min-width: 0 !important; }
#main-view { grid-area: gy-main !important; min-width: 0 !important; }
$GRID > :has([data-testid="now-playing-bar"]), $GRID > [data-testid="now-playing-bar"] {
    grid-area: gy-bar !important; min-width: 0 !important; }
#Desktop_LeftSidebar_Id, #Desktop_PanelContainer_Id, $GRID > :has(> #Desktop_PanelContainer_Id),
#global-nav-bar a[href*="download"], [data-testid="upgrade-button"] { display: none !important; }
[data-testid="now-playing-bar"] { min-width: 0 !important; height: auto !important; }
[data-testid="now-playing-bar"] > div { flex-direction: column !important; height: auto !important; }
[data-testid="now-playing-bar"] > div > div { width: 100% !important; min-width: 0 !important; }
[data-testid="now-playing-bar"] > div > div:last-child { display: none !important; }
#goyave-lib { position: fixed; right: 8px; bottom: 140px; z-index: 9999; border: 0;
    border-radius: 20px; padding: 10px 16px; background: #8BD450; color: #102000; }
html.goyave-library #Desktop_LeftSidebar_Id { display: flex !important; position: fixed !important;
    inset: 64px 0 150px 0 !important; width: auto !important; z-index: 9998 !important;
    background: #121212 !important; }
"""

// Adds the Library button once, and closes the library after a choice.
private const val LIBRARY_BUTTON = """
if (location.host === 'open.spotify.com' && document.body && !document.getElementById('goyave-lib')) {
    const b = document.createElement('button');
    b.id = 'goyave-lib';
    b.textContent = 'Library';
    b.onclick = () => document.documentElement.classList.toggle('goyave-library');
    document.body.appendChild(b);
    const side = '#Desktop_LeftSidebar_Id ';
    document.addEventListener('click', e => {
        if (e.target.closest(side + '[role=row],' + side + '[role=listitem],' + side + 'a'))
            document.documentElement.classList.remove('goyave-library');
    });
}
"""

fun applyTweaks(web: WebView, url: String) {
    val css = when (Uri.parse(url).host) {
        "music.youtube.com" -> COMMON + YOUTUBE_MUSIC
        "open.spotify.com" -> COMMON + SPOTIFY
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
            $LIBRARY_BUTTON
        })()""",
        null,
    )
}
