package com.goyavemusic.app

private val trusted = listOf("spotify.com", "youtube.com", "google.com", "facebook.com", "apple.com")

fun isTrusted(scheme: String?, host: String?): Boolean {
    val h = host?.lowercase() ?: return false
    return scheme == "https" && trusted.any { h == it || h.endsWith(".$it") }
}
