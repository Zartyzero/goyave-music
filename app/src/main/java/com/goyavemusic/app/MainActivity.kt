package com.goyavemusic.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

private enum class Tab(val title: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    PLATFORMS("Platforms", Icons.Filled.PlayArrow),
    YOUTUBE("YouTube", Icons.Filled.Search),
    PLUGINS("Plugins", Icons.Filled.Build),
    SETTINGS("Settings", Icons.Filled.Settings),
}

private val colors = darkColorScheme(
    primary = Color(0xFF8BD450),
    onPrimary = Color(0xFF102000),
    secondaryContainer = Color(0xFF2C4A1A),
    background = Color(0xFF121212),
    surface = Color(0xFF121212),
    surfaceContainer = Color(0xFF1C1C1C),
)

class MainActivity : ComponentActivity() {
    private val browser by lazy { Browser(this) }

    override fun onStop() {
        android.webkit.CookieManager.getInstance().flush()
        super.onStop()
    }

    override fun onDestroy() {
        browser.destroy()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = colors) { App(browser) } }
    }
}

@Composable
private fun App(browser: Browser) {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    BackHandler(enabled = tab != Tab.HOME) { tab = Tab.HOME }
    Scaffold(bottomBar = {
        if (tab != Tab.PLATFORMS || browser.choosing || browser.platform == null) NavigationBar {
            Tab.entries.forEach {
                NavigationBarItem(
                    selected = tab == it,
                    onClick = { tab = it },
                    icon = { Icon(it.icon, contentDescription = null) },
                    label = { Text(it.title, maxLines = 1) },
                )
            }
        }
    }) { padding ->
        val area = Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize()
        if (tab == Tab.PLATFORMS) {
            Box(area) { PlatformScreen(browser) }
        } else if (tab == Tab.YOUTUBE) {
            // Stops Spotify before a video starts, so the two never play together.
            Box(area) { YouTubeScreen(onPlay = { browser.destroy() }) }
        } else Column(
            area
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(tab.title, style = MaterialTheme.typography.headlineMedium)
            when (tab) {
                Tab.HOME -> {
                    val last = browser.platform
                    if (last == null) Text("Open Platforms to start listening.")
                    else Button({ browser.open(last); tab = Tab.PLATFORMS }) { Text("Resume ${last.title}") }
                }
                Tab.PLATFORMS -> Unit
                Tab.YOUTUBE -> Unit
                Tab.PLUGINS -> Text("Not implemented yet (Milestone 5).")
                Tab.SETTINGS -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Adapt websites to the app", Modifier.weight(1f))
                        Switch(browser.tweaks, { browser.toggleTweaks(it) })
                    }
                    var confirm by remember { mutableStateOf(false) }
                    Button({ confirm = true }) { Text("Clear website data") }
                    if (confirm) AlertDialog(
                        onDismissRequest = { confirm = false },
                        title = { Text("Clear website data?") },
                        text = { Text("Cookies, cache and site storage are erased. You will be signed out.") },
                        confirmButton = { TextButton({ browser.clearData(); confirm = false }) { Text("Clear") } },
                        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
                    )
                }
            }
        }
    }
}
