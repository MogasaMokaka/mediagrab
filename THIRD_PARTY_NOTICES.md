# Third-party notices

MediaGrab's own code is licensed under GPL-2.0-only. The debug APK also bundles the components below.
Licences were read from each package's published metadata (PyPI, Maven) unless marked otherwise.
None of these components is copied into this repository except the Gradle wrapper; the build downloads the rest.

## Python packages

| Component | Version | Licence | Compatible with GPL-2.0-only? |
|---|---|---|---|
| [yt-dlp](https://github.com/yt-dlp/yt-dlp) | 2026.12.12 | Unlicense | Yes |
| [gallery-dl](https://github.com/mikf/gallery-dl) | 1.32.22 | GPL-2.0-only | Yes |
| [requests](https://github.com/psf/requests) | 2.34.2 | Apache-2.0 | **No**, see below |
| [urllib3](https://github.com/urllib3/urllib3) | 2.8.0 | MIT | Yes |
| [certifi](https://github.com/certifi/python-certifi) | 2026.11.20 | MPL-2.0 | Yes |
| [idna](https://github.com/kjd/idna) | 3.22 | BSD-3-Clause | Yes |
| [charset-normalizer](https://github.com/jawah/charset_normalizer) | 3.5.3 | MIT | Yes |
| [Brotli](https://github.com/google/brotli) | 1.1.0 | MIT | Yes |
| [PyCryptodomex](https://github.com/Legrandin/pycryptodome) | 3.21.0 | BSD and public domain | Yes |
| [mutagen](https://github.com/quodlibet/mutagen) | 1.48.1 | GPL-2.0-or-later | Yes |
| [websockets](https://github.com/python-websockets/websockets) | 17.4 | BSD-3-Clause | Yes |
| [yt-dlp-ejs](https://github.com/yt-dlp/ejs) | 0.9.0 | Unlicense, MIT and ISC | Yes |

## Python runtime

Licences in this table come from general knowledge of the projects, not from package metadata.

| Component | Version | Licence | Compatible with GPL-2.0-only? |
|---|---|---|---|
| [Chaquopy](https://github.com/chaquo/chaquopy) | 17.2.0 | MIT (confirmed from metadata) | Yes |
| [CPython](https://www.python.org/) | 3.13 | PSF-2.0 | Yes |
| [OpenSSL](https://www.openssl.org/) | bundled by Chaquopy | Apache-2.0 for 3.x | **No**, see below |
| [SQLite](https://www.sqlite.org/) | bundled by Chaquopy | Public domain | Yes |

## Android and Kotlin libraries

All of these are Apache-2.0, which is **not** compatible with GPL-2.0-only (see below). Versions are set in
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

## Open issue: Apache-2.0 and GPL-2.0-only

The Free Software Foundation considers Apache-2.0 compatible with GPLv3 but **not** with GPLv2. gallery-dl is
GPL-2.0-only, and the APK combines it with Apache-2.0 components.

- Publishing this source code and building the app for your own use is not the concern.
- **Distributing a built APK** that contains both is the concern, so no APK should be published until this is resolved.
- Changing only MediaGrab's own licence would not fix it, because gallery-dl would still be GPL-2.0-only.
  Removing gallery-dl from distributed builds would remove that constraint and allow a move to GPL-3.0.

This is a plain reading of the licences, not legal advice.
