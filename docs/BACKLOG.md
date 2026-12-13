# Backlog

Deferred work and things that are not proven yet.

- **Instagram 1080p:** some videos have 1080p only as VP9, so the app saves 720p H.264. VP9 cannot be joined with AAC sound.
- **Untested:** the "Import cookies.txt" button. The signed app keeps the login private, so no test file could be made from it.
- **YouTube bot check:** it can come back at any time. There is no fix apart from waiting or changing network.
- **YouTube speed:** the JavaScript step takes 7 to 16 s per video.
- **X:** it needs a VPN on the test network, which probably explains the slow X downloads.
- **Unproven fixes:** the 720p setting fix (the original cause was never confirmed) and the shorter timeouts for X.
- **TikTok quality:** tests were only offered up to 720p. Check with `yt-dlp -F` whether higher versions exist.
- **Older phones:** H.264 is only preferred over H.265 at equal resolution. Consider preferring it more strongly.
- **Licence doubt:** loading gallery-dl (GPL-2.0-only) at runtime in a GPL-3.0-or-later app needs a proper check.
- **Test cleanup:** done on 2026-12-13. All test downloads were deleted from the phone and the PC.
