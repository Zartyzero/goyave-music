package com.goyavemusic.app

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun glyph(data: String) = ImageVector.Builder(
    defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).addPath(addPathNodes(data), fill = SolidColor(Color.White)).build()

private val pauseIcon = glyph("M6,5h4v14H6zM14,5h4v14h-4z")
private val playIcon = glyph("M8,5v14l11,-7z")
private val nextIcon = glyph("M6,18l8.5,-6L6,6zM16,6h2v12h-2z")
private val previousIcon = glyph("M6,6h2v12H6zM9.5,12L18,18V6z")

@Composable
private fun Control(icon: ImageVector, label: String, size: Dp, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(size + 16.dp)) { Icon(icon, label, Modifier.size(size)) }
}

@Composable
private fun Controls(browser: Browser, track: Track, size: Dp) {
    Control(previousIcon, "Previous", size) { browser.send(Command.PREVIOUS) }
    Control(if (track.playing) pauseIcon else playIcon, "Play or pause", size) { browser.send(Command.TOGGLE) }
    Control(nextIcon, "Next", size) { browser.send(Command.NEXT) }
}

@Composable
private fun Artwork(url: String, modifier: Modifier) {
    var image by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) {
        if (url.startsWith("https://")) image = withContext(Dispatchers.IO) {
            runCatching { URL(url).openStream().use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
        }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainer)) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
fun MiniPlayer(browser: Browser, track: Track, onOpen: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(track.art, Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)))
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
            Controls(browser, track, 24.dp)
        }
    }
}

@Composable
fun FullPlayer(browser: Browser, track: Track, onClose: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TextButton(onClose) { Text("Back to browsing") }
            Artwork(track.art, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)))
            Text(track.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(track.artist, textAlign = TextAlign.Center)
            Text(track.time, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Controls(browser, track, 48.dp)
            }
        }
    }
}
