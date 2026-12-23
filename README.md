# Goyave Music
Lightweight Android music browser, companion to SONORA.

## Status
Milestone 2 (browser), not yet built or tested on a device: one reused WebView for Spotify Web and YouTube Music.
Known limit: Google blocks its sign-in inside embedded WebViews. No media notification, filtering, plugins or themes yet.

## Build
Needs JDK 17 and Android SDK 35: `./gradlew testDebugUnitTest lintDebug assembleDebug`
On GitHub, the debug APK is the `goyave-music-debug` artifact of the Android CI run.

## Release signing
Set the secrets KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS and KEY_PASSWORD. Without them the release APK is unsigned.

Not affiliated with or endorsed by Spotify, Google or YouTube.
