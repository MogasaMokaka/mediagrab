# Backlog

Deferred work and things that are not proven yet.

- **Instagram mixed post:** a post with both photos and videos has not been tested. A 5-photo post works.
- **Reddit:** galleries and videos need a login. They fail today.
- **Untested:** the "Import cookies.txt" button, Threads carousels and Pinterest carousels.
- **Engine loader:** bad hash and offline are only unit-tested. They need a real test on the phone.
- **YouTube bot check:** it can come back at any time. There is no fix apart from waiting or changing network.
- **YouTube speed:** the JavaScript step takes 7 to 16 s per video.
- **X:** it needs a VPN on the test network, which probably explains the slow X downloads.
- **Unproven fixes:** the 720p setting fix (the original cause was never confirmed) and the shorter timeouts for X.
- **TikTok quality:** tests were only offered up to 720p. Check with `yt-dlp -F` whether higher versions exist.
- **Older phones:** H.264 is only preferred over H.265 at equal resolution. Consider preferring it more strongly.
- **Licence doubt:** loading gallery-dl (GPL-2.0-only) at runtime in a GPL-3.0-or-later app needs a proper check.
