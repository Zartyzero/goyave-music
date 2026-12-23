package com.goyavemusic.app

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.launch

// Kept while the app runs, so changing tabs does not cost another search.
private var lastResults = emptyList<Video>()

@Composable
fun YouTubeScreen(onPlay: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("youtube", Context.MODE_PRIVATE) }
    var apiKey by remember { mutableStateOf(prefs.getString("key", "").orEmpty()) }
    var draft by remember { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var videos by remember { mutableStateOf(lastResults) }
    var message by remember { mutableStateOf("") }
    var queue by remember { mutableStateOf(emptyList<String>()) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    if (apiKey.isEmpty()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Paste your YouTube Data API v3 key. It stays on this phone.")
            OutlinedTextField(draft, { draft = it }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            Button({
                apiKey = draft.trim()
                prefs.edit().putString("key", apiKey).apply()
            }, enabled = draft.isNotBlank()) { Text("Save key") }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        if (queue.isNotEmpty()) key(queue) { VideoPlayer(queue) }
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(8.dp), singleLine = true,
            placeholder = { Text("Search music on YouTube") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                focus.clearFocus()
                if (query.isNotBlank()) scope.launch {
                    message = "Searching…"
                    searchYouTube(apiKey, query)
                        .onSuccess {
                            videos = it
                            lastResults = it
                            message = if (it.isEmpty()) "No results." else ""
                        }
                        .onFailure { message = it.message ?: "Search failed." }
                }
            }),
        )
        if (message.isNotEmpty()) Text(message, Modifier.padding(horizontal = 16.dp))
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(videos) { index, video ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        onPlay()
                        queue = videos.drop(index).map { it.id }
                    }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(video.art, Modifier.size(96.dp, 54.dp).clip(RoundedCornerShape(8.dp)))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(video.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(video.channel, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        TextButton({
            prefs.edit().remove("key").apply()
            queue = emptyList()
            apiKey = ""
        }) { Text("Change API key") }
    }
}

/** YouTube's official embedded player. It plays the rest of the results in order. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun VideoPlayer(queue: List<String>) {
    val activity = LocalContext.current as ComponentActivity
    val web = remember {
        WebView(activity).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = false
            webChromeClient = WebChromeClient()
            val rest = queue.drop(1).joinToString(",")
            val src = "https://www.youtube.com/embed/${queue.first()}?autoplay=1&playsinline=1&fs=0&enablejsapi=1" +
                if (rest.isEmpty()) "" else "&playlist=$rest"
            // The base address identifies the app to YouTube; without it the player shows error 153.
            loadDataWithBaseURL(
                "https://com.goyavemusic.app",
                "<body style='margin:0;background:#000'><iframe src='$src' allow='autoplay; encrypted-media' " +
                    "referrerpolicy='strict-origin-when-cross-origin' " +
                    "style='position:fixed;top:0;left:0;width:100%;height:100%;border:0'></iframe></body>",
                "text/html", "utf-8", null,
            )
        }
    }
    DisposableEffect(web) {
        // YouTube does not allow background play, so the player pauses with the app.
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                web.evaluateJavascript(
                    "document.querySelector('iframe').contentWindow.postMessage(" +
                        "'{\"event\":\"command\",\"func\":\"pauseVideo\",\"args\":\"\"}', '*')", null)
                web.onPause()
            }
            if (event == Lifecycle.Event.ON_START) web.onResume()
        }
        activity.lifecycle.addObserver(observer)
        onDispose {
            activity.lifecycle.removeObserver(observer)
            (web.parent as? ViewGroup)?.removeView(web)
            web.destroy()
        }
    }
    AndroidView(factory = { web }, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f))
}
