package com.goyavemusic.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import androidx.compose.runtime.*
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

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
    }

    fun open(target: Platform) {
        val reload = view == null || target != platform
        platform = target
        choosing = false
        prefs.edit().putString("platform", target.name).apply()
        if (reload) (view ?: create().also { view = it }).loadUrl(target.url)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create() = WebView(activity).apply {
        layoutParams = ViewGroup.LayoutParams(-1, -1)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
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
