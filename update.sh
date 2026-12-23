#!/usr/bin/env bash
set -e
git pull
P=app/src/main/java/com/goyavemusic/app
R=app/src/main/res/drawable

cat >$P/Platform.kt <<'E'
package com.goyavemusic.app

enum class Platform(val title: String, val url: String) {
    SPOTIFY("Spotify Web", "https://open.spotify.com"),
    YOUTUBE_MUSIC("YouTube Music", "https://music.youtube.com"),
    SOUNDCLOUD("SoundCloud", "https://m.soundcloud.com"),
}
E
sed -i 's/"apple.com")/"apple.com", "soundcloud.com")/' $P/Links.kt

cat >$P/Plugins.kt <<'E'
package com.goyavemusic.app

import android.content.Context
import android.webkit.WebView
import java.io.File
import org.json.JSONObject

/** Declarative plugins: a manifest and CSS. They contain no code. */
data class Plugin(
    val id: String, val name: String, val version: String, val description: String,
    val platforms: Set<Platform>, val css: String,
)

fun parsePlugin(json: String): Plugin {
    require(json.length <= 20_000) { "the file is too large" }
    val o = JSONObject(json)
    val id = o.getString("id")
    require(id.matches(Regex("[a-z0-9._-]{3,64}")) && !id.startsWith("goyave.")) { "invalid id" }
    val permissions = o.getJSONArray("permissions")
    require(permissions.length() == 1 && permissions.getString(0) == "css") { "only the css permission is supported" }
    val targets = o.getJSONArray("platforms")
    val platforms = (0 until targets.length()).map { Platform.valueOf(targets.getString(it)) }.toSet()
    val css = o.getString("css")
    val blocked = listOf("url(", "image(", "image-set(", "src(", "@import", "\\")
    require(blocked.none { css.contains(it, ignoreCase = true) }) { "the CSS may not load anything from the network" }
    return Plugin(id, o.getString("name"), o.getString("version"), o.getString("description"), platforms, css)
}

private val builtIn = Plugin(
    "goyave.rounded", "Rounded artwork", "1.0", "Rounds cover images.",
    Platform.entries.toSet(), "img { border-radius: 12px !important; }",
)

class PluginStore(context: Context) {
    private val dir = File(context.filesDir, "plugins")
    private val prefs = context.getSharedPreferences("plugins", Context.MODE_PRIVATE)

    fun all(): List<Plugin> = listOf(builtIn) +
        dir.listFiles().orEmpty().mapNotNull { runCatching { parsePlugin(it.readText()) }.getOrNull() }

    fun isEnabled(id: String) = prefs.getBoolean(id, false)
    fun setEnabled(id: String, on: Boolean) = prefs.edit().putBoolean(id, on).apply()
    fun isBuiltIn(id: String) = id == builtIn.id

    // A newly imported or replaced plugin starts switched off.
    fun add(json: String): Plugin {
        val plugin = parsePlugin(json)
        dir.mkdirs()
        File(dir, "${plugin.id}.json").writeText(json)
        setEnabled(plugin.id, false)
        return plugin
    }

    fun remove(id: String) {
        File(dir, "$id.json").delete()
        prefs.edit().remove(id).apply()
    }

    fun css(platform: Platform) =
        all().filter { isEnabled(it.id) && platform in it.platforms }.joinToString("\n") { it.css }
}

// Never matches sign-in pages.
fun platformOf(host: String?): Platform? = when (host) {
    "open.spotify.com" -> Platform.SPOTIFY
    "music.youtube.com" -> Platform.YOUTUBE_MUSIC
    "soundcloud.com", "m.soundcloud.com" -> Platform.SOUNDCLOUD
    else -> null
}

fun applyPluginCss(web: WebView, css: String) = web.evaluateJavascript(
    """(() => {
        let s = document.getElementById('goyave-plugins');
        if (!s) {
            s = document.createElement('style');
            s.id = 'goyave-plugins';
            (document.head || document.documentElement).appendChild(s);
        }
        s.textContent = ${JSONObject.quote(css)};
    })()""",
    null,
)
E

cat >$P/PluginsScreen.kt <<'E'
package com.goyavemusic.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun PluginsScreen(browser: Browser) {
    val context = LocalContext.current
    var revision by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            message = runCatching {
                val text = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                "Added ${browser.plugins.add(text).name}. Turn it on below."
            }.getOrElse { "Not added: ${it.message}" }
            revision++
            browser.refreshPlugins()
        }
    }
    val plugins = remember(revision) { browser.plugins.all() }
    Button({ picker.launch(arrayOf("*/*")) }) { Text("Import plugin (.json)") }
    if (message.isNotEmpty()) Text(message)
    plugins.forEach { plugin ->
        val enabled = remember(plugin.id, revision) { browser.plugins.isEnabled(plugin.id) }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${plugin.name} ${plugin.version}", Modifier.weight(1f))
                    Switch(enabled, {
                        browser.plugins.setEnabled(plugin.id, it)
                        revision++
                        browser.refreshPlugins()
                    })
                }
                Text(plugin.description, style = MaterialTheme.typography.bodySmall)
                Text("Can change appearance (CSS)", style = MaterialTheme.typography.bodySmall)
                if (!browser.plugins.isBuiltIn(plugin.id)) TextButton({
                    browser.plugins.remove(plugin.id)
                    revision++
                    browser.refreshPlugins()
                }) { Text("Remove") }
            }
        }
    }
}
E

python3 - <<'PY'
def patch(f, old, new, marker):
    s = open(f).read()
    if marker in s:
        return
    assert old in s, (f, old)
    open(f, 'w').write(s.replace(old, new, 1))

b = 'app/src/main/java/com/goyavemusic/app/Browser.kt'
patch(b, '    var platform by', '    val plugins = PluginStore(activity)\n    var platform by', 'PluginStore(')
patch(b, '        if (tweaks) applyTweaks(web, url)\n',
      '        if (tweaks) applyTweaks(web, url)\n        applyPlugins(web, url)\n', 'applyPlugins(web, url)')
patch(b, '    fun open(target: Platform) {', '''    private fun applyPlugins(web: WebView, url: String) {
        val target = platformOf(Uri.parse(url).host) ?: return
        applyPluginCss(web, plugins.css(target))
    }

    fun refreshPlugins() { view?.let { web -> web.url?.let { applyPlugins(web, it) } } }

    fun open(target: Platform) {''', 'fun refreshPlugins')

m = 'app/src/main/java/com/goyavemusic/app/MainActivity.kt'
patch(m, 'Tab.PLUGINS -> Text("Not implemented yet (Milestone 5).")', 'Tab.PLUGINS -> PluginsScreen(browser)', 'PluginsScreen(')
patch(m, 'Tab.HOME -> {\n', 'Tab.HOME -> {\n                    Image(painterResource(R.drawable.ic_goyave), "Goyave logo", Modifier.size(120.dp))\n', 'ic_goyave')
patch(m, 'import androidx.activity.enableEdgeToEdge\n',
      'import androidx.activity.enableEdgeToEdge\nimport androidx.compose.foundation.Image\nimport androidx.compose.ui.res.painterResource\n', 'painterResource\n')
PY

cat >$R/ic_goyave.xml <<'E'
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#4C9A2A" android:pathData="M55,33C58,23 66,21 71,24C69,32 62,35 55,33z" />
    <path android:fillColor="#8BD450" android:pathData="M54,32a25,25 0,1 0,0 50a25,25 0,1 0,0 -50z" />
    <path android:fillColor="#EAF7C8" android:pathData="M54,35a22,22 0,1 0,0 44a22,22 0,1 0,0 -44z" />
    <path android:fillColor="#FF6F7D" android:pathData="M54,38a19,19 0,1 0,0 38a19,19 0,1 0,0 -38z" />
    <path android:fillColor="#FFE9A8" android:pathData="M67,55a2,2 0,1 0,0 4a2,2 0,1 0,0 -4zM60.5,66.3a2,2 0,1 0,0 4a2,2 0,1 0,0 -4zM47.5,66.3a2,2 0,1 0,0 4a2,2 0,1 0,0 -4zM41,55a2,2 0,1 0,0 4a2,2 0,1 0,0 -4zM47.5,43.7a2,2 0,1 0,0 4a2,2 0,1 0,0 -4zM60.5,43.7a2,2 0,1 0,0 4a2,2 0,1 0,0 -4z" />
    <path android:fillColor="#FFFFFF" android:pathData="M50,50L63,57L50,64z" />
</vector>
E
cat >$R/ic_launcher.xml <<'E'
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background><shape><solid android:color="#121212" /></shape></background>
    <foreground android:drawable="@drawable/ic_goyave" />
</adaptive-icon>
E

grep -q '## Plugins' README.md || cat >>README.md <<'E'

## Plugins
A plugin is a JSON file, imported in the Plugins tab. CSS only; it cannot load anything from the network.

    {"id": "me.big-text", "name": "Big text", "version": "1.0", "description": "Larger text.",
     "permissions": ["css"], "platforms": ["SPOTIFY", "YOUTUBE_MUSIC", "SOUNDCLOUD"],
     "css": "body { font-size: 18px !important; }"}
E

rm -f update.sh
git add -A
git commit -m "Add SoundCloud, plugins and guava logo"
git push
