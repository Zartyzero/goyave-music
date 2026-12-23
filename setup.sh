#!/usr/bin/env bash
set -e
P=app/src/main/java/com/goyavemusic/app

# 1. Remove the YouTube tab that needed an API key
rm -f $P/YouTube.kt $P/YouTubeScreen.kt YouTube.kt YouTubeScreen.kt
python3 - <<'PY'
import re
p = 'app/src/main/java/com/goyavemusic/app/MainActivity.kt'
s = open(p).read()
s = s.replace('YOUTUBE("YouTube", Icons.Filled.Search)', 'LIBRARY("Library", Icons.Filled.Favorite)')
s = re.sub(r'\} else if \(tab == Tab\.YOUTUBE\) \{.*?\} else Column\(', '} else Column(', s, flags=re.S)
s = s.replace('Tab.YOUTUBE -> Unit', 'Tab.LIBRARY -> Text("Not implemented yet.")')
open(p, 'w').write(s)

# 2. Always sign with the same key, and raise the version on every build
p = 'app/build.gradle.kts'
s = open(p).read()
if 'goyave.keystore' not in s:
    for old, new in [
        ('System.getenv("KEYSTORE_FILE")',
         'System.getenv("KEYSTORE_FILE") ?: file("goyave.keystore").takeIf { it.exists() }?.path'),
        ('versionCode = 2', 'versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 0)'),
        ('System.getenv("KEYSTORE_PASSWORD")', 'System.getenv("KEYSTORE_PASSWORD") ?: "goyave-app"'),
        ('System.getenv("KEY_ALIAS")', 'System.getenv("KEY_ALIAS") ?: "goyave"'),
        ('System.getenv("KEY_PASSWORD")', 'System.getenv("KEY_PASSWORD") ?: "goyave-app"'),
    ]:
        assert old in s, old
        s = s.replace(old, new, 1)
    open(p, 'w').write(s)
PY
[ -f app/goyave.keystore ] || keytool -genkeypair -keystore app/goyave.keystore -storetype PKCS12 \
  -alias goyave -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass goyave-app -keypass goyave-app -dname CN=Goyave

# 3. Publish the APK as a GitHub release on every push
cat >.github/workflows/android-release.yml <<'YML'
name: Android Release
on:
  workflow_dispatch:
  push:
    branches: [main]
permissions:
  contents: write
jobs:
  release:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 17
      - uses: android-actions/setup-android@v3
        with:
          packages: platform-tools
      - uses: gradle/actions/setup-gradle@v4
      - run: chmod +x gradlew && ./gradlew --no-daemon assembleRelease
      - name: Publish APK
        env:
          GH_TOKEN: ${{ github.token }}
        run: |
          cp app/build/outputs/apk/release/app-release.apk goyave-music.apk
          gh release create "build-${{ github.run_number }}" goyave-music.apk \
            --title "Goyave Music ${{ github.run_number }}" --notes "Signed APK" --latest
YML

rm -f setup.sh
git add -A
git add -f app/goyave.keystore
git commit -m "One-tap installable releases"
git push
