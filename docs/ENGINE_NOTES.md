# Engine notes

Per-platform results are in [PLATFORM_MATRIX.md](PLATFORM_MATRIX.md).

## Version 0.3.2

- **Lost sound:** AAC sound often starts slightly before time zero. `VideoMuxer.kt` took the negative time for the end of the
  track and saved the video without sound. It affected Pinterest and some Instagram videos. Now all tracks are shifted to
  start at zero, and losing the whole sound track is an error instead of passing silently.
- **Threads:** profile pictures and topic icons were saved as photos. Only images of type `-15` are post photos.
- **Debug builds** use the app id `com.mediagrab.app.debug`, so they install beside the signed app.

## Phase 4 (versions 0.3.0 and 0.3.1)

- **Release APK:** 24.9 MB, shrunk with R8, arm64-v8a only. The debug APK is 58 MB.
- **Engine updates, tested on the phone:** gallery-dl 1.32.21 updated itself to 1.32.22 at app start.
- **Rollback, tested on the phone:** the active version was damaged on disk, and the app went back to the previous one.
- **Retry, tested on the phone:** with a damaged engine and no previous version, the app fetched a new engine and
  downloaded the post by itself.
- **Bad checksum and offline, tested on the phone with the debug build:** a download with one changed byte was refused, and with
  no internet nothing changed. Both times the old version kept working, and the next update succeeded.
- **App update, tested on the phone:** 0.3.0 found, checked and installed 0.3.1 from GitHub after the user confirmed. The
  quality setting survived. With no internet the app said so, and a wrong checksum was refused.
- **Stale checksum:** GitHub's download servers can keep serving an old file for some minutes after it is replaced. The
  app then refuses the update until the servers catch up. Never replace files in a release; publish a new version.

## Phase 3: YouTube

- **JavaScript:** YouTube needs a JavaScript runtime. quickjs-ng 0.18.0 is built by `tools/build-qjs.ps1`, shipped as
  `libqjs.so` and started by yt-dlp. Android allows this because the file is in the app's native library folder, which
  needs `extractNativeLibs=true`.
- **Cost:** solving the challenge took about 16 s the first time and about 7 s once the parsed player was cached. The cache
  uses a private yt-dlp setting that is off by default. If yt-dlp removes it, YouTube is only slower.
- **When YouTube changes:** yt-dlp and yt-dlp-ejs update together from PyPI, daily on Wi-Fi or after an engine error,
  and roll back together. A new app version is needed only if quickjs-ng itself becomes too old.
- **Bot check:** it appeared once, and the same video worked minutes later.
- **Account cookies:** yt-dlp supports them, but the app does not use them because they can get the account blocked.

## Phase 2 (version 0.2.0)

- **Packages:** gallery-dl is no longer in the APK. `engine_loader.py` downloads its wheel from PyPI, checks the SHA-256,
  and keeps the current and previous versions in private storage. Bundled Python packages are now pinned.
- **Loader tests on the phone:** the first-use download worked. A copy relabelled as 1.32.1 was updated to 1.32.22, with the
  old one kept for rollback. Rollback, bad hash and offline cases are covered by unit tests only.
- **Debug APK:** 66.4 MB.
- **Album:** files go to `Pictures/MediaGrab <Platform>`. `Pictures/` accepted photos and videos, and MediaStore put a mixed
  post in one album, so `DCIM/` was not needed. The first version used `Pictures/MediaGrab/<Platform>`, but Samsung Gallery
  merges albums that share a name, so "X" appeared together with the phone's other "X" folders.
- **Quality limit:** it applies to the short side, so 1080x1920 counts as 1080p. An early test with the 720p setting saved a
  1080p X video. The exact cause was not proven. One gap was found and closed: when X sent no video size, the limit was
  skipped. The log now shows the limit, the sizes offered (when a site lists them) and what was saved.
- **Instagram:** an expired session is redirected to the home page, which the app now reports as an expired login.
- **Joining sound:** sites such as Facebook send picture and sound separately. `VideoMuxer.kt` joins them with Android's
  MediaMuxer, without re-encoding. It cannot join VP9 video with AAC sound, so a ready-made file is used in that case.
- **Threads:** neither engine supports it, so `threads.py` reads the public embed page.
- **X:** one request on the PC hung and one phone download took 102 s; others took 7 to 17 s. A later run took 98 s. Stalled connections now
  give up after 8 s instead of 30 s.

## Phase 1 (version 0.1.0)

Measured on 2026-12-13 with the debug build on a Samsung A07 (SM-A075F, Android 17, arm64).

## Decision

Chaquopy runs yt-dlp on the phone without problems, so the youtubedl-android fallback was not needed.

## Versions

| Component | Version |
|---|---|
| Python (on the phone) | 3.13.16 |
| Chaquopy | 17.2.0 |
| yt-dlp | 2026.12.12 |
| gallery-dl | 1.32.22 (only checked that it imports) |

The Python packages were not pinned in this version.

## Packages

| Package | Result on the phone |
|---|---|
| requests 2.34.2, urllib3 2.8.0, certifi 2026.11.20 | Loads (pulled in by gallery-dl) |
| brotli 1.1.0 | Loads |
| pycryptodomex 3.21.0 | Loads |
| mutagen 1.48.1 | Loads |
| websockets 17.4 | Loads |
| yt-dlp-ejs 0.9.0 | Loads, but has no use without a JavaScript runtime |
| curl-cffi | **Failed to install** |

pip found Android builds of curl-cffi 0.15.0 to 0.17.1 but rejected all of them for conflicting dependencies.
curl-cffi 0.17.1 needs cffi 2.1.1 or newer, while the newest cffi found in Chaquopy's repository is 1.17.1. Without
curl-cffi, yt-dlp cannot imitate a browser, which some sites may require.

## Measurements

| Measurement | Result |
|---|---|
| Debug APK without the optional packages | 65.0 MB |
| Debug APK with them | 76.6 MB |
| Engine cold start, first launch after install | 1.9 s and 2.3 s (one run of each build) |
| TikTok download on Wi-Fi | 2.6 MB in 3.8 s including link lookup; 1.1 MB/s transfer average |

This is one small file, so the speed is only a rough figure.

## End-to-end TikTok test: passed

- Link: https://www.tiktok.com/@nasa/video/7710449624397450509 (pasted with extra words in front)
- Saved to Movies/MediaGrab: 2,774,289 bytes, 50 s, 720x1280, HEVC video with AAC audio.
- Listed in MediaStore with `is_pending=0`, and the cache copy was deleted.
- ffmpeg decoded the whole file without errors, and it played in Samsung's video player.
- No app crashes in logcat.

yt-dlp chose HEVC (H.265) here. Older devices and some apps may not play it.

## Error messages on the phone

| Case | Message shown |
|---|---|
| Text with no link | No link found |
| https://example.com/ | Not supported |
| App's network access switched off | No internet connection |
| Private YouTube video | Needs a login or is private |
| Page that returns 404 | The download engine failed |
| Site blocks the request | Not tested on the phone (unit test only) |

## YouTube test: failed (recorded only)

https://www.youtube.com/watch?v=jNQXAC9IVRw gave "Requested format is not available". yt-dlp also warned that no
supported JavaScript runtime was found. The app has no ffmpeg either, so it can only use formats that already
contain both video and audio.
