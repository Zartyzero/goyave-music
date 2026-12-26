#!/usr/bin/env bash
# Turns this repository into Tsukine for Android
set -e
git pull
OLD=app/src/main/java/com/goyavemusic/app/SiteTweaks.kt
test -f $OLD
SRC=$(mktemp -d)
git clone -q https://github.com/kaiteki-labs/tsukine $SRC
git -C $SRC checkout -q 3e9950d32294fe225661d6bed63faf3e2f717844
cp $OLD $SRC/SiteTweaks.kt

rm -rf app/src ui .github/workflows/*.yml update.sh background.sh port.sh
J=app/src/main/java/app/tsukine
A=app/src/main/assets/js
mkdir -p ui/src $J $A app/src/main/res/mipmap-xxxhdpi .github/workflows
sed -e 's/^package .*/package app.tsukine/' -e '/user-widget-link/d' $SRC/SiteTweaks.kt >$J/SiteTweaks.kt
cp -r $SRC/src/{Lyrics.tsx,Settings.tsx,shared.tsx,style.css,main.tsx,assets} ui/src/
cp $SRC/src-tauri/src/{plugins.js,frame.js,spotify.js} $SRC/LICENSE $A/
cp $SRC/tsukine-icon.png app/src/main/res/mipmap-xxxhdpi/ic_tsukine.png

cat >ui/src/tauri.ts <<'E'
// The same calls the PC app makes, answered by Android instead of Tauri.
const pending = new Map<number, [(v: any) => void, (e: unknown) => void]>();
const listeners = new Map<string, Set<(e: { payload: any }) => void>>();
let last = 0;
(window as any).__reply = (id: number, ok: boolean, value: unknown) => {
  pending.get(id)?.[ok ? 0 : 1](value);
  pending.delete(id);
};
(window as any).__emit = (name: string, payload: unknown) => listeners.get(name)?.forEach(f => f({ payload }));
export const invoke = <T = unknown>(command: string, args: object = {}) =>
  new Promise<T>((resolve, reject) => {
    pending.set(++last, [resolve, reject]);
    (window as any).Android.invoke(last, command, JSON.stringify(args));
  });
export async function listen<T>(name: string, handler: (e: { payload: T }) => void) {
  const set = listeners.get(name) ?? new Set();
  listeners.set(name, set.add(handler));
  return () => { set.delete(handler); };
}
export const getVersion = async () => "1.0 (Android)";
E
cat >ui/vite.config.ts <<'E'
import { fileURLToPath } from "node:url";
import { defineConfig } from "vite";
const bridge = fileURLToPath(new URL("./src/tauri.ts", import.meta.url));
export default defineConfig({
  base: "./",
  esbuild: { jsx: "automatic" },
  resolve: { alias: { "@tauri-apps/api/core": bridge, "@tauri-apps/api/event": bridge, "@tauri-apps/api/app": bridge } },
  build: { outDir: "../app/src/main/assets/ui", emptyOutDir: true },
});
E
cat >ui/package.json <<'E'
{"name":"tsukine-android-ui","private":true,"type":"module","scripts":{"build":"vite build"},
 "dependencies":{"react":"^18","react-dom":"^18"},"devDependencies":{"vite":"^6.4.6"}}
E
cat >ui/index.html <<'E'
<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>Tsukine</title></head>
<body><div id="root"></div><script type="module" src="/src/main.tsx"></script></body></html>
E
cat >ui/src/mobile.css <<'E'
.app{height:100dvh}
.titlebar{height:48px}
.now span{display:flex}
.tabbar{height:56px;flex:none;display:flex;justify-content:space-around;align-items:center;background:var(--surface);border-top:1px solid var(--line)}
.tabbar .icon{width:72px;height:44px}
.tabbar .active{color:var(--accent);background:var(--raised)}
.settings{grid-template-columns:minmax(0,1fr);grid-template-rows:auto minmax(0,1fr)}
.rail{flex-direction:row;overflow-x:auto;padding:8px;border-right:0;border-bottom:1px solid var(--line)}
.pane{padding:16px}
.rows{grid-template-columns:minmax(0,1fr)}
.lyrics{grid-template-columns:minmax(0,1fr);grid-template-rows:auto minmax(0,1fr);gap:8px;padding:12px 16px}
.lyrics aside img{width:96px;margin-bottom:8px}
.lyrics aside h1{font-size:18px}
.lines{font-size:21px;padding:20vh 0}
E

python3 - <<'PY'
p = 'ui/src/main.tsx'
s = open(p).read()
head = s[:s.index('function App() {')]
for line in ['listen', 'getCurrentWindow', 'Mini', 'Warning']:
    head = '\n'.join(l for l in head.split('\n') if not l.startswith(('import { %s }' % line, 'import %s ' % line)))
head = head.replace('applyTheme, Btn, useNowPlaying, useUpdate', 'applyTheme, Btn, useNowPlaying')
head = head.replace('import "./style.css";', 'import "./style.css";\nimport "./mobile.css";')
app = '''function App() {
  useScrobbler();
  const now = useNowPlaying(2000);
  const [loading, setLoading] = useState(true);
  const [page, setPage] = useState<"music" | "lyrics" | "settings">("music");
  const [service, setService] = useState(() => localStorage.getItem("service") ?? "ytmusic");
  const pick = (id: string) => { localStorage.setItem("service", id); setService(id); setPage("music"); };
  useEffect(() => { invoke("show_player", { visible: !loading && page === "music", provider: service }); }, [loading, page, service]);
  if (loading) return <Splash onDone={() => setLoading(false)} />;
  const nav = (action: string) => invoke("navigate", { action });

  return (
    <div className="app">
      <nav className="titlebar">
        <img src={icon} alt="Tsukine" />
        <Btn icon="back" label="Back" disabled={page !== "music"} onClick={() => nav("back")} />
        <Btn icon="reload" label="Reload" disabled={page !== "music"} onClick={() => nav("reload")} />
        {service === "spotify" && page === "music" && <button onClick={() => nav("library")}>Library</button>}
        <div className="now">{now && <span>{now.art && <img src={now.art} alt="" />}<em><b>{now.title}</b></em></span>}</div>
        <div className="seg">{[["ytmusic", "YT"], ["spotify", "Spotify"]].map(([id, label]) =>
          <button key={id} className={service === id ? "active" : ""} aria-pressed={service === id} onClick={() => pick(id)}>{label}</button>)}
        </div>
      </nav>
      <main>
        {page === "lyrics" && <Lyrics />}
        {page === "settings" && <Settings />}
      </main>
      <nav className="tabbar">
        {(["music", "lyrics", "settings"] as const).map(id =>
          <Btn key={id} icon={id} label={id} className={page === id ? "active" : ""} onClick={() => setPage(id)} />)}
      </nav>
    </div>
  );
}
applyTheme();
createRoot(document.getElementById("root")!).render(<App />);
'''
open(p, 'w').write(head + app)

p = 'ui/src/Settings.tsx'
s = open(p).read()
assert '<Discord /><Scrobbling />' in s
s = s.replace('<Discord /><Scrobbling />', '<Scrobbling />')
s = '\n'.join(l for l in s.split('\n') if 'Ctrl+Alt+Shift' not in l)
open(p, 'w').write(s)
PY

cat >$J/MainActivity.kt <<'E'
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
E

cat >app/src/main/AndroidManifest.xml <<'E'
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.INTERNET" />
    <application android:allowBackup="false" android:icon="@mipmap/ic_tsukine" android:label="Tsukine"
        android:theme="@android:style/Theme.Material.NoActionBar">
        <activity android:name=".MainActivity" android:exported="true" android:launchMode="singleTask"
            android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|uiMode">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
E
cat >app/build.gradle.kts <<'E'
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
val keystore: String? = System.getenv("KEYSTORE_FILE")
android {
    namespace = "app.tsukine"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.tsukine"
        minSdk = 26
        targetSdk = 35
        versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 0)
        versionName = "1.0"
    }
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASSWORD")
        }
    }
    buildTypes { release { signingConfig = signingConfigs.findByName("release") } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.webkit:webkit:1.12.1")
}
E
cat >.github/workflows/android-release.yml <<'E'
name: Android Release
on:
  workflow_dispatch:
  push:
    branches: [main]
permissions:
  contents: write
jobs:
  release:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-node@v4
        with:
          node-version: 22
      - run: cd ui && npm ci && npm run build
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 17
      - uses: android-actions/setup-android@v3
        with:
          packages: platform-tools
      - uses: gradle/actions/setup-gradle@v4
      - name: Build signed APK
        env:
          KEYSTORE_BASE64: ${{ secrets.KEYSTORE_BASE64 }}
          KEYSTORE_PASSWORD: ${{ secrets.KEYSTORE_PASSWORD }}
          KEY_ALIAS: ${{ secrets.KEY_ALIAS }}
          KEY_PASSWORD: ${{ secrets.KEY_PASSWORD }}
        run: |
          test -n "$KEYSTORE_BASE64" || { echo "::error::Signing secrets are missing, run publish.sh"; exit 1; }
          echo "$KEYSTORE_BASE64" | base64 -d > "$RUNNER_TEMP/release.p12"
          export KEYSTORE_FILE="$RUNNER_TEMP/release.p12"
          chmod +x gradlew
          ./gradlew --no-daemon assembleRelease
      - name: Publish APK
        env:
          GH_TOKEN: ${{ github.token }}
        run: |
          cp app/build/outputs/apk/release/app-release.apk tsukine.apk
          gh release create "build-${{ github.run_number }}" tsukine.apk \
            --title "Tsukine ${{ github.run_number }}" --notes "Signed APK" --latest
E
sed -i 's/rootProject.name = .*/rootProject.name = "Tsukine"/' settings.gradle.kts
printf '# Tsukine for Android\nThe Android port of [Tsukine](https://github.com/kaiteki-labs/tsukine) (MIT).\nNot affiliated with Google, YouTube or Spotify.\n' >README.md
printf '\nnode_modules/\napp/src/main/assets/ui/\n' >>.gitignore
(cd ui && npm install --package-lock-only --ignore-scripts --no-audit --no-fund)

rm -f tsukine-android.sh
git add -A
git commit -m "Tsukine for Android"
git push
