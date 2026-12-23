#!/usr/bin/env bash
set -e
g() { env -u GITHUB_TOKEN gh "$@"; }
g auth status >/dev/null 2>&1 || g auth login -h github.com -p https -w -s workflow

# A new signing key, kept in GitHub Secrets and in a local backup that git ignores
echo 'signing-backup/' >> .git/info/exclude
mkdir -p signing-backup
if [ ! -f signing-backup/goyave-release.p12 ]; then
  openssl rand -hex 16 > signing-backup/password.txt
  keytool -genkeypair -keystore signing-backup/goyave-release.p12 -storetype PKCS12 -alias goyave \
    -keyalg RSA -keysize 2048 -validity 10000 -dname CN=Goyave \
    -storepass "$(cat signing-backup/password.txt)" -keypass "$(cat signing-backup/password.txt)"
fi
base64 -w0 signing-backup/goyave-release.p12 | g secret set KEYSTORE_BASE64
tr -d '\n' < signing-backup/password.txt | g secret set KEYSTORE_PASSWORD
tr -d '\n' < signing-backup/password.txt | g secret set KEY_PASSWORD
printf goyave | g secret set KEY_ALIAS

# Remove the old committed key and the API-key tab
git rm -q --ignore-unmatch app/goyave.keystore app/src/main/java/com/goyavemusic/app/YouTube*.kt
rm -f app/goyave.keystore setup.sh YouTube.kt YouTubeScreen.kt
python3 - <<'PY'
import re
p = 'app/src/main/java/com/goyavemusic/app/MainActivity.kt'
s = open(p).read()
s = s.replace('YOUTUBE("YouTube", Icons.Filled.Search)', 'LIBRARY("Library", Icons.Filled.Favorite)')
s = re.sub(r'\} else if \(tab == Tab\.YOUTUBE\) \{.*?\} else Column\(', '} else Column(', s, flags=re.S)
s = s.replace('Tab.YOUTUBE -> Unit', 'Tab.LIBRARY -> Text("Not implemented yet.")')
open(p, 'w').write(s)

p = 'app/build.gradle.kts'
s = open(p).read()
for old in [' ?: file("goyave.keystore").takeIf { it.exists() }?.path', ' ?: "goyave-app"', ' ?: "goyave"']:
    s = s.replace(old, '')
s = s.replace('versionCode = 2\n', 'versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 0)\n')
open(p, 'w').write(s)

p = 'README.md'
s = open(p).read()
if 'Not affiliated' not in s:
    open(p, 'w').write(s + '\nNot affiliated with or endorsed by Spotify, Google or YouTube.\n')
PY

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
      - name: Build signed APK
        env:
          KEYSTORE_BASE64: ${{ secrets.KEYSTORE_BASE64 }}
          KEYSTORE_PASSWORD: ${{ secrets.KEYSTORE_PASSWORD }}
          KEY_ALIAS: ${{ secrets.KEY_ALIAS }}
          KEY_PASSWORD: ${{ secrets.KEY_PASSWORD }}
        run: |
          test -n "$KEYSTORE_BASE64" || { echo "::error::Signing secrets are missing"; exit 1; }
          echo "$KEYSTORE_BASE64" | base64 -d > "$RUNNER_TEMP/release.p12"
          export KEYSTORE_FILE="$RUNNER_TEMP/release.p12"
          chmod +x gradlew
          ./gradlew --no-daemon assembleRelease
      - name: Publish APK
        env:
          GH_TOKEN: ${{ github.token }}
        run: |
          cp app/build/outputs/apk/release/app-release.apk goyave-music.apk
          gh release create "build-${{ github.run_number }}" goyave-music.apk \
            --title "Goyave Music ${{ github.run_number }}" --notes "Signed APK" --latest
YML

rm -f publish.sh
git add -A
git commit -m "Sign releases with a secret key"
git push
