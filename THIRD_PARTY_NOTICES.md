# Third-party notices

MediaGrab's own code is licensed under GPL-3.0-or-later. The APK also bundles the components below.
Licences were read from each package's published metadata (PyPI, Maven) unless marked otherwise.
Only the Gradle wrapper and the quickjs-ng program are stored in this repository; the build downloads the rest.

## Python packages

| Component | Version | Licence | Compatible with GPL-3.0-or-later? |
|---|---|---|---|
| [yt-dlp](https://github.com/yt-dlp/yt-dlp) | 2026.12.12 | Unlicense | Yes |
| [requests](https://github.com/psf/requests) | 2.34.2 | Apache-2.0 | Yes |
| [urllib3](https://github.com/urllib3/urllib3) | 2.8.0 | MIT | Yes |
| [certifi](https://github.com/certifi/python-certifi) | 2026.11.20 | MPL-2.0 | Yes |
| [idna](https://github.com/kjd/idna) | 3.22 | BSD-3-Clause | Yes |
| [charset-normalizer](https://github.com/jawah/charset_normalizer) | 3.5.3 | MIT | Yes |
| [Brotli](https://github.com/google/brotli) | 1.1.0 | MIT | Yes |
| [PyCryptodomex](https://github.com/Legrandin/pycryptodome) | 3.21.0 | BSD and public domain | Yes |
| [mutagen](https://github.com/quodlibet/mutagen) | 1.48.1 | GPL-2.0-or-later | Yes, under version 3 |
| [websockets](https://github.com/python-websockets/websockets) | 17.4 | BSD-3-Clause | Yes |
| [yt-dlp-ejs](https://github.com/yt-dlp/ejs) | 0.9.0 | Unlicense, MIT and ISC | Yes |

## Python runtime

Licences in this table come from general knowledge of the projects, not from package metadata.

| Component | Version | Licence | Compatible with GPL-3.0-or-later? |
|---|---|---|---|
| [Chaquopy](https://github.com/chaquo/chaquopy) | 17.2.0 | MIT (confirmed from metadata) | Yes |
| [CPython](https://www.python.org/) | 3.13 | PSF-2.0 | Yes |
| [OpenSSL](https://www.openssl.org/) | 3.5.9, bundled by Chaquopy | Apache-2.0 | Yes |
| [SQLite](https://www.sqlite.org/) | bundled by Chaquopy | Public domain | Yes |

## Programs

| Component | Version | Licence | Compatible with GPL-3.0-or-later? |
|---|---|---|---|
| [quickjs-ng](https://github.com/quickjs-ng/quickjs) | 0.18.0 | MIT | Yes |

quickjs-ng runs YouTube's JavaScript for yt-dlp. It is built from source by [tools/build-qjs.ps1](tools/build-qjs.ps1) and
stored as `app/src/main/jniLibs/arm64-v8a/libqjs.so`. Its SHA-256 is in [tools/libqjs.sha256](tools/libqjs.sha256).

## Android and Kotlin libraries

All of these are Apache-2.0, which is compatible with GPL-3.0-or-later. Versions are set in
[gradle/libs.versions.toml](gradle/libs.versions.toml).

- AndroidX, including Jetpack Compose, Material 3, Activity, Lifecycle and Core
- Kotlin standard library, kotlinx libraries and JetBrains annotations
- JetBrains Compose Multiplatform and JetBrains AndroidX libraries (used by Coil)
- Coil 3
- OkHttp and Okio
- Accompanist
- Guava (ListenableFuture)
- JSpecify annotations

## Build and test only (not in the APK)

- Gradle and the Gradle wrapper: Apache-2.0
- Android Gradle Plugin: Apache-2.0
- JUnit 4: EPL-1.0

## Downloaded by the app, not distributed in the APK

[gallery-dl](https://github.com/mikf/gallery-dl) is licensed under **GPL-2.0-only**. It is not in this repository or in the
APK. The first time it is needed, or when the user taps "Update engine", the app shows a dialog that names this licence and
links to the source code and the licence text. Only if the user taps "Download" does the app fetch it from PyPI onto the
device. The answer is saved, and later updates of gallery-dl need no new question. Without it, the app still downloads
videos with yt-dlp. "Remove gallery-dl" in Settings deletes it and the saved answer.

"Update engine" can also download newer versions of yt-dlp and yt-dlp-ejs from PyPI.

## Points a lawyer would need to settle

This file is a plain reading of the licences, not legal advice.

- The Free Software Foundation treats GPL-2.0-only and GPL-3.0 as incompatible when combined in one distributed work, and
  GPL-2.0-only and Apache-2.0 likewise. MediaGrab avoids distributing gallery-dl, but `engine.py` is written to load it
  and call it inside the same process. The GPL allows a user to combine programs for private use. Whether an app designed
  around that combination is fully in the clear is less certain.
- Anyone who shares an APK must also offer the matching source code under the GPL, and keep these notices. Each release
  and the About screen link to the source code of that exact version.
