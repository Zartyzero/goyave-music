package app.tsukine

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject

private const val HOME = "https://appassets.androidplatform.net/assets/ui/index.html"
private val providers = mapOf("ytmusic" to "https://music.youtube.com", "spotify" to "https://open.spotify.com")
private val trusted = listOf("spotify.com", "youtube.com", "google.com", "google.fr", "facebook.com", "apple.com")
private val plugins = listOf(
    "resume" to "Resume last song on launch", "visualizer" to "Audio visualiser", "petals" to "Falling sakura petals",
    "glow" to "Cover art glow", "theme" to "Sakura theme", "speed" to "Playback speed",
    "stillthere" to "Dismiss \"Are you still there?\"", "disliked" to "Skip disliked songs",
    "volume" to "Exponential volume slider", "compressor" to "Audio compressor", "bass" to "Bass boost",
    "vocal" to "Vocal boost", "treble" to "Treble boost", "noautoplay" to "Don't start playing on launch",
    "lowfx" to "Performance mode (no animations)", "sponsor" to "SponsorBlock: skip non-music parts",
    "silence" to "Skip silence", "fade" to "Fade between songs", "colors" to "Album colours",
)

// Android WebView has no Media Session API, which Tsukine's scripts read.
private const val SHIM = """
if (!navigator.mediaSession) {
    window.MediaMetadata = class {
        constructor(init) { Object.assign(this, { title: '', artist: '', album: '', artwork: [] }, init); }
    };
    Object.defineProperty(navigator, 'mediaSession', { configurable: true,
        value: { metadata: null, playbackState: 'none', setActionHandler() {}, setPositionState() {} } });
}
"""

class MainActivity : ComponentActivity() {
    private lateinit var root: FrameLayout
    private lateinit var ui: WebView
    private val players = mutableMapOf<String, WebView>()
    private val prefs by lazy { getSharedPreferences("tsukine", MODE_PRIVATE) }
    private var current = "ytmusic"
    private var visible = false
    private var track: JSONObject? = null
    private var source = ""
    private var fullscreen: View? = null
    private var fullscreenDone: WebChromeClient.CustomViewCallback? = null

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun asset(name: String) = assets.open("js/$name").bufferedReader().use { it.readText() }
    private fun enabled() = prefs.getStringSet("on", emptySet()).orEmpty().toList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this)
        root.setBackgroundColor(Color.parseColor("#0e0714"))
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        ui = web()
        ui.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                loader.shouldInterceptRequest(request.url)
            // The interface never leaves the app's own pages, so only they can reach the bridge.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
        }
        ui.addJavascriptInterface(Bridge(), "Android")
        ui.loadUrl(HOME)
        root.addView(ui, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        onBackPressedDispatcher.addCallback(this) {
            val player = players[current]
            when {
                fullscreen != null -> leaveFullscreen()
                visible && player?.canGoBack() == true -> player.goBack()
                else -> moveTaskToBack(true)
            }
        }
    }

    override fun onStop() {
        CookieManager.getInstance().flush()
        super.onStop()
    }

    override fun onDestroy() {
        (players.values + ui).forEach { root.removeView(it); it.destroy() }
        super.onDestroy()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun web() = WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
    }

    private fun createPlayer(name: String): WebView {
        val player = web()
        if (name == "spotify") {
            // The desktop site: phone browsers may only get previews.
            val chrome = Regex("Chrome/([0-9]+)").find(player.settings.userAgentString)?.groupValues?.get(1)
            if (chrome != null) player.settings.userAgentString =
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chrome.0.0.0 Safari/537.36"
            player.settings.useWideViewPort = true
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            val script = if (name == "ytmusic") {
                val css = JSONObject.quote(prefs.getString("css", "").orEmpty())
                "$SHIM\n(() => { const on = ${JSONArray(enabled())};\nconst css = $css;\n${asset("plugins.js")}\n})();\n" +
                    "(() => {\n${asset("frame.js")}\n})();"
            } else "$SHIM\n${asset("spotify.js")}"
            WebViewCompat.addDocumentStartJavaScript(player, script, setOf(providers.getValue(name)))
        }
        player.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val host = request.url.host.orEmpty()
                return !(request.url.scheme == "https" && trusted.any { host == it || host.endsWith(".$it") })
            }
            override fun onPageFinished(view: WebView, url: String) {
                applyTweaks(view, url)
                if (Uri.parse(url).host == "open.spotify.com") view.evaluateJavascript(
                    "document.querySelector('meta[name=viewport]')?.setAttribute('content','width=device-width,initial-scale=1')", null)
                if (name == "ytmusic") applyPlugins()
            }
        }
        player.webChromeClient = object : WebChromeClient() {
            override fun onReceivedTitle(view: WebView, title: String) = report(name, title)
            override fun onPermissionRequest(request: PermissionRequest) {
                val drm = PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                val host = request.origin.host.orEmpty()
                if (drm in request.resources && (host == "open.spotify.com" || host == "music.youtube.com")) {
                    request.grant(arrayOf(drm))
                } else request.deny()
            }
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                leaveFullscreen()
                fullscreen = view
                fullscreenDone = callback
                view.setBackgroundColor(Color.BLACK)
                root.addView(view, FrameLayout.LayoutParams(-1, -1))
            }
            override fun onHideCustomView() = leaveFullscreen()
        }
        player.loadUrl(providers.getValue(name))
        return player
    }

    private fun leaveFullscreen() {
        val view = fullscreen ?: return
        fullscreen = null
        (view.parent as? ViewGroup)?.removeView(view)
        fullscreenDone?.onCustomViewHidden()
    }

    // The scripts report what plays through the page title, as on PC.
    private fun report(name: String, title: String) {
        if (!title.startsWith("tsk:")) return
        val data = runCatching { JSONObject(title.removePrefix("tsk:")) }.getOrNull() ?: return
        if (data.optBoolean("playing")) {
            players.filterKeys { it != name }.values.forEach { it.evaluateJavascript("window.tskPause?.()", null) }
        } else if (name != source && track?.optBoolean("playing") == true) return
        track = data.put("at", SystemClock.elapsedRealtime())
        source = name
    }

    private fun applyPlugins() {
        players["ytmusic"]?.evaluateJavascript("window.tskSet?.(${JSONArray(enabled())})", null)
    }

    private fun show(show: Boolean, provider: String) {
        require(provider in providers)
        current = provider
        visible = show
        if (show && provider !in players) {
            val player = createPlayer(provider)
            players[provider] = player
            root.addView(player, FrameLayout.LayoutParams(-1, -1).apply { topMargin = dp(48); bottomMargin = dp(56) })
        }
        // Hidden, not removed, so music keeps playing.
        players.forEach { (name, view) -> view.visibility = if (visible && name == current) View.VISIBLE else View.INVISIBLE }
    }

    private fun navigate(action: String) {
        val player = players[current] ?: return
        when (action) {
            "back" -> if (player.canGoBack()) player.goBack()
            "forward" -> if (player.canGoForward()) player.goForward()
            "reload" -> player.reload()
            "library" -> player.evaluateJavascript("document.documentElement.classList.toggle('goyave-library')", null)
        }
    }

    private fun control(action: String) {
        val name = source.ifEmpty { current }
        val spotify = name == "spotify"
        val script = when {
            action.startsWith("seek:") -> {
                if (spotify) return
                "const v = document.querySelector('video'); if (v) v.currentTime = ${action.removePrefix("seek:").toDouble()}"
            }
            action == "play" && !spotify -> "const v = document.querySelector('video'); if (v) v.paused ? v.play() : v.pause()"
            else -> {
                val selector = when (action) {
                    "next" -> if (spotify) "[data-testid=control-button-skip-forward]" else "ytmusic-player-bar .next-button"
                    "prev" -> if (spotify) "[data-testid=control-button-skip-back]" else "ytmusic-player-bar .previous-button"
                    else -> "[data-testid=control-button-playpause]"
                }
                "document.querySelector('$selector')?.click()"
            }
        }
        players[name]?.evaluateJavascript("(() => { $script })()", null)
    }

    private fun nowPlaying(): Any {
        val data = track ?: return JSONObject.NULL
        val copy = JSONObject(data.toString())
        if (copy.optBoolean("playing")) {
            val elapsed = (SystemClock.elapsedRealtime() - copy.getLong("at")) / 1000
            copy.put("position", copy.optLong("position") + elapsed)
        }
        return copy
    }

    private fun run(command: String, args: JSONObject): Any = when (command) {
        "show_player" -> show(args.getBoolean("visible"), args.getString("provider"))
        "navigate" -> navigate(args.getString("action"))
        "control" -> control(args.getString("action"))
        "now_playing" -> nowPlaying()
        "plugin_list" -> JSONArray(plugins.map { JSONArray(listOf(it.first, it.second)) })
        "get_plugins" -> JSONArray(enabled())
        "toggle" -> {
            val id = args.getString("id")
            val on = enabled().toSet()
            prefs.edit().putStringSet("on", if (id in on) on - id else on + id).apply()
            applyPlugins()
            ui.evaluateJavascript("window.__emit('plugins-changed', null)", null)
        }
        "get_css" -> prefs.getString("css", "").orEmpty()
        "set_css" -> prefs.edit().putString("css", args.getString("css")).apply()
        "set_frame" -> Unit
        "open_releases" -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Zartyzero/goyave-music/releases/latest")))
        else -> error("Not available on Android")
    }

    private inner class Bridge {
        @JavascriptInterface
        fun invoke(id: Int, command: String, args: String) {
            runOnUiThread {
                val result = runCatching { run(command, JSONObject(args)) }
                val value = result.fold(
                    { if (it is String) JSONObject.quote(it) else if (it is Unit) "null" else it.toString() },
                    { JSONObject.quote(it.message.orEmpty()) },
                )
                ui.evaluateJavascript("window.__reply($id, ${result.isSuccess}, $value)", null)
            }
        }
    }
}
