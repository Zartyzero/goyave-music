package com.goyavemusic.app

import android.net.Uri
import android.text.Html
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class Video(val id: String, val title: String, val channel: String, val art: String)

/** Official YouTube Data API. The key is the user's own and stays on the phone. */
suspend fun searchYouTube(apiKey: String, query: String): Result<List<Video>> = withContext(Dispatchers.IO) {
    runCatching {
        val address = Uri.parse("https://www.googleapis.com/youtube/v3/search").buildUpon()
            .appendQueryParameter("part", "snippet")
            .appendQueryParameter("type", "video")
            .appendQueryParameter("videoCategoryId", "10")
            .appendQueryParameter("videoEmbeddable", "true")
            .appendQueryParameter("maxResults", "25")
            .appendQueryParameter("q", query)
            .appendQueryParameter("key", apiKey)
            .build().toString()
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        try {
            val code = connection.responseCode
            check(code == 200) { "YouTube refused the search (HTTP $code). Check the key and daily quota." }
            val items = JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).getJSONArray("items")
            List(items.length()) { i ->
                val item = items.getJSONObject(i)
                val snippet = item.getJSONObject("snippet")
                Video(
                    item.getJSONObject("id").getString("videoId"),
                    plain(snippet.getString("title")),
                    plain(snippet.getString("channelTitle")),
                    snippet.getJSONObject("thumbnails").getJSONObject("medium").getString("url"),
                )
            }
        } finally {
            connection.disconnect()
        }
    }
}

private fun plain(text: String) = Html.fromHtml(text, Html.FROM_HTML_MODE_LEGACY).toString()
