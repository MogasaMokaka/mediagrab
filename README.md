# MediaGrab

A small Android app for personal use: paste a social-media link and save its videos and photos to your phone's gallery.
It runs [yt-dlp](https://github.com/yt-dlp/yt-dlp) and [gallery-dl](https://github.com/mikf/gallery-dl) on the phone
itself through [Chaquopy](https://chaquo.com/chaquopy/). There is no server, account or tracking.

**Status: early development.** Public posts from YouTube, TikTok, X, Pinterest, Threads and Facebook, and Instagram
photo posts with a login, were tested on a Samsung A07 (Android 17). See
[docs/PLATFORM_MATRIX.md](docs/PLATFORM_MATRIX.md) for each test and
[docs/ENGINE_NOTES.md](docs/ENGINE_NOTES.md) for technical notes.

## What it does

- Saves every photo and video of a post, in order, to the album `MediaGrab <Platform>`.
- Videos: the best quality up to 1080p (you can change the limit in Settings). Photos: the largest size the site offers.
- Photos need gallery-dl, a separate program with its own licence (GPL-2.0-only). It is not part of the app. The app asks
  before it downloads gallery-dl from PyPI. If you tap **Cancel**, videos still work. **Settings > Remove gallery-dl**
  deletes it again.
- "Update engine" in Settings updates the engines and goes back to the previous version if a new one is broken.
- Instagram needs a login for most posts. You log in on Instagram's own page inside the app, or import a `cookies.txt`.
  The session stays in the app's private storage. Heavy use can get an account flagged.

## Install and update

1. Download the APK from the [latest release](https://github.com/MogasaMokaka/mediagrab/releases/latest) and open it.
2. After that the app updates itself. It checks GitHub once a day on Wi-Fi, or when you tap **Settings > Check for
   updates**. It shows what is new, downloads the update and installs it only if the checksum and the signing key match.
   Android asks you to allow MediaGrab to install apps (once) and to confirm each update with one tap.
3. The download engines (yt-dlp, yt-dlp-ejs and gallery-dl) update separately from PyPI, once a day on Wi-Fi and after a
   download fails with an engine error. A version that does not work is rolled back. gallery-dl is only included after you
   have agreed to download it.

## YouTube

- Videos, Shorts and playlists work. The app asks before it downloads a whole playlist.
- A link to a video inside a playlist downloads only that video.
- YouTube sometimes asks to "confirm you're not a bot". Waiting or using another network usually helps.
- yt-dlp can use cookies from a YouTube account for age-restricted or members-only videos. MediaGrab does not do this,
  because it can get the account blocked.

## Personal use only

- This app is for **personal use only**.
- **Respect creators** and the terms of the platforms you use.
- There are **no re-uploading features**, and none are planned.
- **You are responsible** for what you download and what you do with it.

## Requirements

- Android 10 (API 29) or newer, arm64 phone.
- To build: JDK 17, the Android SDK command-line tools, and Python 3.13 on the computer.
  Android Studio is not needed.

## Setup

1. Install the SDK packages and accept the licences:

   ```
   sdkmanager "platform-tools" "platforms;android-37.2" "build-tools;37.0.0"
   sdkmanager --licenses
   ```

2. Set `ANDROID_HOME` to the SDK folder, and `JAVA_HOME` to the JDK 17 folder.
3. If Python 3.13 is not found automatically, add its path to `local.properties` (this file is not committed):

   ```
   chaquopy.buildPython=C:/path/to/python.exe
   ```

## Build and run

On Windows (on Linux or macOS use `./gradlew`):

```
gradlew.bat test            (Kotlin and Python unit tests)
gradlew.bat lint
gradlew.bat assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

To publish a release (this needs the private signing key, which is not in the repository):

```
powershell -ExecutionPolicy Bypass -File tools\release.ps1 -Version X.Y.Z -Notes "What changed"
```

The first build downloads Gradle, the Android libraries and the Python packages, so it takes several minutes.

## Licence

MediaGrab is licensed under GPL-3.0-or-later; see [LICENSE](LICENSE). Bundled components, and why gallery-dl is not one
of them, are explained in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
