package com.goyavemusic.app

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

@Composable
fun PlatformScreen(browser: Browser) {
    val platform = browser.platform
    if (browser.choosing || platform == null) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Platforms", style = MaterialTheme.typography.headlineMedium)
            Platform.entries.forEach {
                Button({ browser.open(it) }, Modifier.fillMaxWidth()) { Text(it.title) }
            }
        }
        return
    }
    val web = browser.view
    LaunchedEffect(web == null) { if (browser.view == null) browser.open(platform) }
    BackHandler(browser.fullscreen != null || browser.canGoBack) {
        if (browser.fullscreen != null) browser.exitFullscreen() else browser.view?.goBack()
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.height(40.dp)) {
            IconButton({ browser.choosing = true }) { Icon(Icons.Filled.Menu, "All platforms") }
            IconButton({ browser.view?.goBack() }, enabled = browser.canGoBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
            }
            IconButton({ browser.view?.goForward() }, enabled = browser.canGoForward) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, "Forward")
            }
            IconButton({ browser.view?.reload() }) { Icon(Icons.Filled.Refresh, "Refresh") }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (web != null) key(web) {
                AndroidView(
                    factory = { web.also { (it.parent as? ViewGroup)?.removeView(it) } },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // Drawn over the page: resizing the WebView would make the site lay out again.
            Progress(browser, Modifier.fillMaxWidth().align(Alignment.TopCenter))
            if (browser.failed) Button({ browser.view?.reload() }, Modifier.align(Alignment.Center)) {
                Text("Page failed to load. Tap to retry.")
            }
        }
    }
}

@Composable
private fun Progress(browser: Browser, modifier: Modifier) {
    if (browser.progress < 100) {
        LinearProgressIndicator(progress = { browser.progress / 100f }, modifier = modifier)
    }
}
