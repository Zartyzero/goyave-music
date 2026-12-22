package com.goyavemusic.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import androidx.compose.runtime.*
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONObject

/** Owns the single WebView, so switching app tabs does not reload the page. */
class Browser(private val activity: Activity) {
    private val prefs = activity.getSharedPreferences("browser", Context.MODE_PRIVATE)
    var platform by mutableStateOf(Platform.entries.find { it.name == prefs.getString("platform", null) })
        private set
    var choosing by mutableStateOf(platform == null)
    var view by mutableStateOf<WebView?>(null)
        private set
    var progress by mutableIntStateOf(100)
        private set
    var canGoBack by mutableStateOf(false)
        private set
    var canGoForward by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var fullscreen by mutableStateOf<View?>(null)
        private set
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    var tweaks by mutableStateOf(prefs.getBoolean("tweaks", true))
        private set

    fun toggleTweaks(on: Boolean) {
        tweaks = on
        prefs.edit().putBoolean("tweaks", on).apply()
        view?.reload()
    }

    private fun tweak(web: WebView, url: String) {
        if (tweaks) applyTweaks(web, url)
        // Phone-width layout when tweaks are on, zoomed-out desktop page otherwise.
        if (Uri.parse(url).host == "open.spotify.com") {
            val viewport = if (tweaks) "width=device-width,initial-scale=1" else "width=800"
            web.evaluateJavascript(
                "document.querySelector('meta[name=viewport]')?.setAttribute('content','$viewport')", null)
        }
    }

    var track by mutableStateOf<Track?>(null)
        private set

    fun refreshTrack() {
        val web = view ?: return
        if (web.windowVisibility == View.VISIBLE) web.evaluateJavascript(READ_TRACK) { track = parseTrack(it) }
    }

    private fun js(code: String) { view?.evaluateJavascript(code, null) }

    fun send(command: Command) {
        val selector = if (platform == Platform.SPOTIFY) command.spotify else command.youtube
        js("document.querySelector(${JSONObject.quote(selector)})?.click()")
    }

    // Spotify's pages change without a reload, so the music keeps playing.
    private fun spotifyGo(path: String) =
        js("history.pushState({}, '', $path); dispatchEvent(new PopStateEvent('popstate'))")

    fun spotifyHome() = spotifyGo("'/'")

    fun toggleLibrary() = js("document.documentElement.classList.toggle('goyave-library')")

    fun search(query: String) {
        val q = JSONObject.quote(query.trim())
        if (platform == Platform.SPOTIFY) spotifyGo("'/search/' + encodeURIComponent($q)")
        else js("""(() => {
            const box = document.querySelector('ytmusic-search-box input');
            if (!box) { location.href = '/search?q=' + encodeURIComponent($q); return; }
            box.value = $q;
            box.dispatchEvent(new Event('input', { bubbles: true }));
            box.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', keyCode: 13, bubbles: true }));
        })()""")
    }

    fun open(target: Platform) {
        val reload = view == null || target != platform
        platform = target
        choosing = false
        prefs.edit().putString("platform", target.name).apply()
        if (reload) {
            track = null
            val web = view ?: create().also { view = it }
            web.settings.userAgentString = userAgent(target)
            web.loadUrl(target.url)
        }
    }

    // Same as a browser's "Desktop site": phone browsers may only get previews from Spotify.
    private fun userAgent(target: Platform): String {
        val default = WebSettings.getDefaultUserAgent(activity)
        val chrome = Regex("Chrome/([0-9]+)").find(default)?.groupValues?.get(1)
        if (target != Platform.SPOTIFY || chrome == null) return default
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chrome.0.0.0 Safari/537.36"
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create() = WebView(activity).apply {
        layoutParams = ViewGroup.LayoutParams(-1, -1)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        webViewClient = client
        webChromeClient = chrome
    }

    private val client = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
            val url = r.url
            if (!r.isForMainFrame || isTrusted(url.scheme, url.host)) return false
            if (url.scheme == "https" && r.hasGesture()) {
                runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, url)) }
            }
            return true
        }
        override fun onPageCommitVisible(v: WebView, url: String) = tweak(v, url)
        override fun onPageFinished(v: WebView, url: String) = tweak(v, url)
        override fun onPageStarted(v: WebView, url: String, favicon: Bitmap?) { failed = false }
        override fun doUpdateVisitedHistory(v: WebView, url: String, isReload: Boolean) {
            canGoBack = v.canGoBack()
            canGoForward = v.canGoForward()
        }
        override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
            if (r.isForMainFrame) failed = true
        }
        override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
            destroy()
            return true
        }
    }

    private val chrome = object : WebChromeClient() {
        override fun onProgressChanged(v: WebView, newProgress: Int) { progress = newProgress }
        // Lets the site use Android's standard DRM playback; nothing is bypassed.
        override fun onPermissionRequest(request: PermissionRequest) {
            val drm = PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
            if (drm in request.resources && isTrusted(request.origin.scheme, request.origin.host)) {
                request.grant(arrayOf(drm))
            } else request.deny()
        }
        override fun onShowCustomView(v: View, callback: CustomViewCallback) {
            if (fullscreen != null) return callback.onCustomViewHidden()
            fullscreen = v
            fullscreenCallback = callback
            v.setBackgroundColor(android.graphics.Color.BLACK)
            (activity.window.decorView as ViewGroup).addView(v, ViewGroup.LayoutParams(-1, -1))
            bars().hide(WindowInsetsCompat.Type.systemBars())
        }
        override fun onHideCustomView() = exitFullscreen()
    }

    private fun bars() = WindowCompat.getInsetsController(activity.window, activity.window.decorView)

    fun exitFullscreen() {
        val v = fullscreen ?: return
        fullscreen = null
        (v.parent as? ViewGroup)?.removeView(v)
        bars().show(WindowInsetsCompat.Type.systemBars())
        fullscreenCallback?.onCustomViewHidden()
        fullscreenCallback = null
    }

    fun destroy() {
        exitFullscreen()
        val web = view ?: return
        view = null
        track = null
        canGoBack = false
        canGoForward = false
        progress = 100
        failed = false
        (web.parent as? ViewGroup)?.removeView(web)
        web.destroy()
    }

    fun clearData() {
        if (view == null) view = create()
        view?.clearCache(true)
        destroy()
        CookieManager.getInstance().removeAllCookies(null)
        WebStorage.getInstance().deleteAllData()
    }
}
