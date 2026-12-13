# Engine notes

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

The Python packages are not pinned in `app/build.gradle.kts`, so a later build can pick up newer versions.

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
