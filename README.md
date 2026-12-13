# MediaGrab

A small Android app for personal use: paste a social-media link and save the video to your phone's gallery.
It runs [yt-dlp](https://github.com/yt-dlp/yt-dlp) on the phone itself through
[Chaquopy](https://chaquo.com/chaquopy/). There is no server, account or tracking.

**Status: early development.** Downloading a public TikTok video to the gallery works on a Samsung A07 (Android 17).
YouTube does not work yet. Test results are in [docs/ENGINE_NOTES.md](docs/ENGINE_NOTES.md).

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
gradlew.bat test
gradlew.bat lint
gradlew.bat assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The first build downloads Gradle, the Android libraries and the Python packages, so it takes several minutes.

## Licence

MediaGrab is licensed under GPL-2.0-only; see [LICENSE](LICENSE). Bundled components and an open licence
compatibility question are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
