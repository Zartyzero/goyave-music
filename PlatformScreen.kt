package com.goyavemusic.app

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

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
    var expanded by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    LaunchedEffect(web == null) { if (browser.view == null) browser.open(platform) }
    // Reads the player once a second, only while this screen is shown.
    LaunchedEffect(Unit) { while (true) { browser.refreshTrack(); delay(1000) } }
    val track = browser.track
    val full = expanded && track != null
    BackHandler(browser.fullscreen != null || full || browser.canGoBack) {
        when {
            browser.fullscreen != null -> browser.exitFullscreen()
            full -> expanded = false
            else -> browser.view?.goBack()
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ browser.choosing = true }) { Icon(Icons.Filled.Menu, "All platforms") }
                OutlinedTextField(
                    query, { query = it }, Modifier.weight(1f), singleLine = true,
                    placeholder = { Text("Search ${platform.title}") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        if (query.isNotBlank()) browser.search(query)
                        focus.clearFocus()
                    }),
                )
                IconButton({ browser.view?.reload() }) { Icon(Icons.Filled.Refresh, "Refresh") }
            }
            if (platform == Platform.SPOTIFY) Row {
                TextButton({ browser.spotifyHome() }) { Text("Home") }
                TextButton({ browser.toggleLibrary() }) { Text("Library") }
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
            if (track != null) MiniPlayer(browser, track) { expanded = true }
        }
        if (expanded && track != null) FullPlayer(browser, track) { expanded = false }
    }
}

@Composable
private fun Progress(browser: Browser, modifier: Modifier) {
    if (browser.progress < 100) {
        LinearProgressIndicator(progress = { browser.progress / 100f }, modifier = modifier)
    }
}
