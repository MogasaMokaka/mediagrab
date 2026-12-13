# MediaGrab

A small Android app for personal use: paste a social-media link and save its videos and photos to your phone's gallery.
It runs [yt-dlp](https://github.com/yt-dlp/yt-dlp) and [gallery-dl](https://github.com/mikf/gallery-dl) on the phone
itself through [Chaquopy](https://chaquo.com/chaquopy/). There is no server, account or tracking.

**Status: early development.** Public posts from TikTok, X, Pinterest, Threads and Facebook were tested on a Samsung A07
(Android 17). Reddit and YouTube do not work yet. See [docs/PLATFORM_MATRIX.md](docs/PLATFORM_MATRIX.md) for each test and
[docs/ENGINE_NOTES.md](docs/ENGINE_NOTES.md) for technical notes.

## What it does

- Saves every photo and video of a post, in order, to the album `MediaGrab <Platform>`.
- Videos: the best quality up to 1080p (you can change the limit in Settings). Photos: the largest size the site offers.
- Downloads gallery-dl from PyPI the first time it is needed. "Update engine" in Settings updates the engines and goes
  back to the previous version if a new one is broken.
- Instagram needs a login for most posts. You log in on Instagram's own page inside the app, or import a `cookies.txt`.
  The session stays in the app's private storage. Heavy use can get an account flagged.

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

The first build downloads Gradle, the Android libraries and the Python packages, so it takes several minutes.

## Licence

MediaGrab is licensed under GPL-3.0-or-later; see [LICENSE](LICENSE). Bundled components, and why gallery-dl is not one
of them, are explained in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
