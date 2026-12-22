package com.goyavemusic.app

import org.json.JSONObject
import org.json.JSONTokener

data class Track(val title: String, val artist: String, val art: String, val time: String, val playing: Boolean)

enum class Command(val spotify: String, val youtube: String) {
    PREVIOUS("[data-testid=\"control-button-skip-back\"]", "ytmusic-player-bar .previous-button"),
    TOGGLE("[data-testid=\"control-button-playpause\"]", "ytmusic-player-bar #play-pause-button"),
    NEXT("[data-testid=\"control-button-skip-forward\"]", "ytmusic-player-bar .next-button"),
}

// The sites keep playing; this only reads their player bar. The names can change at any time.
const val READ_TRACK = """(() => {
  const q = s => document.querySelector(s);
  const text = s => q(s)?.textContent?.trim() || '';
  const spotify = location.host === 'open.spotify.com';
  const title = spotify ? text('[data-testid="context-item-info-title"]') : text('ytmusic-player-bar .title');
  document.documentElement.classList.toggle('goyave-has-track', !!title);
  if (!title) return null;
  const video = q('video');
  const fmt = s => Math.floor(s / 60) + ':' + String(Math.floor(s % 60)).padStart(2, '0');
  return {
    title,
    artist: spotify
      ? text('[data-testid="context-item-info-artist"],[data-testid="context-item-info-subtitles"]')
      : text('ytmusic-player-bar .byline'),
    art: q(spotify ? '[data-testid="cover-art-image"]' : 'ytmusic-player-bar img.image')?.src || '',
    time: spotify ? text('[data-testid="playback-position"]') + ' / ' + text('[data-testid="playback-duration"]')
      : video ? fmt(video.currentTime) + ' / ' + fmt(video.duration || 0) : '',
    playing: spotify ? q('[data-testid="control-button-playpause"]')?.getAttribute('aria-label') === 'Pause'
      : !!video && !video.paused
  };
})()"""

fun parseTrack(json: String): Track? {
    val o = JSONTokener(json).nextValue() as? JSONObject ?: return null
    return Track(o.optString("title"), o.optString("artist"), o.optString("art"), o.optString("time"), o.optBoolean("playing"))
}
