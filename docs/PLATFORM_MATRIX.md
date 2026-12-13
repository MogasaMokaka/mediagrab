# Platform test results

Tested on 2026-12-13 with app version 0.2.0 on a Samsung A07 (Android 17), yt-dlp 2026.12.12 and gallery-dl 1.32.22,
with "Max video quality" at 1080p unless noted. Resolutions and codecs were read from the saved files with ffprobe,
and each file was fully decoded without errors unless noted.

The TikTok video, X post, CNN Facebook video and Threads photo were tested again later that day, after the quality and
album changes, with the same resolutions. For those, the app read the size and codec from each file before saving it.

| Platform | Content | Link | Result | Saved file(s) | Notes |
|---|---|---|---|---|---|
| TikTok | Video | https://www.tiktok.com/@nasa/video/7710449624397450509 | Works | 720x1280 HEVC + AAC | Phase 1 regression test. TikTok offered 576p and 720p, so 720p was the best available. H.265 was the only codec at 720p |
| TikTok | Photo post, 2 photos | https://www.tiktok.com/@hullcity/photo/7553302113757990166 | Works | 1290x824, 1440x2470 JPEG | The post's music is not saved |
| X | Mixed: 1 video, 2 photos | https://x.com/gopherfootball/status/1950259395432239395 | Works | 1080x1440 H.264 + AAC, 3724x2095 and 3858x2170 JPEG | All three in order, in one album. With the 720p setting the video was 720x960, three times out of three. Also tested with the signed 0.3.1 and 0.3.2 releases |
| Pinterest | Single photo | https://www.pinterest.com/pin/858146903966145189/ | Works | 399x600 JPEG | This is the original size |
| Pinterest | Video pin | https://www.pinterest.com/pin/422564377542934214/ | Not tested | none | The pin no longer exists. The app said so correctly |
| Pinterest | 3 photos | https://www.pinterest.com/pin/858146904010573850/ | Works | 225x400 (two) and 675x1200 PNG | These are the original sizes |
| Pinterest | Video with separate sound | https://www.pinterest.com/pin/606508274845593025/ | Works since 0.3.2 | 720x1280 H.264 + AAC | 0.3.1 and older lost the sound |
| Threads | Photo | https://www.threads.com/t/CuWqVLNPbta | Works | 1440x1800 JPEG | Public posts only, through the embed page |
| Threads | Video | https://www.threads.com/@alvinfoo/post/DJULD4lpPsY | Works | 360x546 H.264 + AAC | The embed page offers one size |
| Threads | Mixed: 7 photos, 3 videos | https://www.threads.com/@alpinef1team/post/DVEIY2hjdFo | Works since 0.3.2 | 1440x1920 JPEG, 360x480 H.264 + AAC | 0.3.1 and older also saved the profile picture |
| Threads | 18 photos | https://www.threads.com/@wnba/post/DP4e0OdkaW9 | Works | Mostly 1440x1800 JPEG | Tested with 0.3.1, which also saved the profile picture |
| Facebook | Video | https://www.facebook.com/cnn/videos/10155529876156509/ | Works | 1080x1080 VP9 + AAC in mp4 | VP9 in mp4 may not play in every app |
| Facebook | Video with separate sound | https://www.facebook.com/100064860875397/videos/644342003942740 | Works | 1280x720 H.264 + AAC, 32 min, 186 MB | Sound joined on the phone. Streams checked with ffprobe, full decode not checked |
| Instagram | Any, logged out | https://www.instagram.com/p/BsOGulcndj-/ | Needs login | none | The app asks the user to log in |
| Instagram | 5-photo carousel, logged in | https://www.instagram.com/p/BoHk1haB5tM/ | Works | 5 JPEG, 1080x1080 | In order, in one album. Sizes read by the app, full decode not checked |
| Instagram | Expired login | same post, with a fake session | Correct message | none | "Instagram login expired, log in again." |
| Instagram | Mixed: 2 photos, 1 video, logged in | https://www.instagram.com/p/Dg3pr_ZmB4x/ | Works | 1600x2000 and 1080x1350 JPEG, 720x900 H.264 + AAC | Signed 0.3.2 release. In order, in one album. 0.3.1 and older lost the sound. Instagram has a 1080p copy only in VP9, which Android cannot join with AAC sound |
| Instagram | Single photo, logged in | https://www.instagram.com/p/Dg0DbeijEXY/ | Works | 1440x1440 JPEG | Signed 0.3.1 release |
| Instagram | 3 videos, logged in | https://www.instagram.com/p/BQ0eAlwhDrw/ | Works | 3 files, 640x640 H.264 | Instagram lists all three as silent |
| YouTube | Video, 5.5 min | https://www.youtube.com/watch?v=_T8cn2J13-4 | Works, flaky | 1920x1080 H.264 + AAC, 76 MB | The first try hit YouTube's "not a bot" check, a later try worked. Sizes read by the app only |
| YouTube | Short | https://www.youtube.com/shorts/myZ9kn9MIWQ | Works | 1080x1920 H.264 + AAC, 19 MB | Downloaded in 13 s. Also tested with the signed 0.3.0 release |
| YouTube | Music video | https://www.youtube.com/watch?v=60ItHLz5WEA | Works | 1920x1080 H.264 + AAC, 42 MB | Downloaded in 15 s. Sizes read by the app only |
| YouTube | Long video, 26 min | https://www.youtube.com/watch?v=ynBIjTkaJZA | Works | 1920x1080 H.264 + AAC, 257 MB | Downloaded in 156 s with the signed 0.3.0 release. Plays in Samsung's player |
| YouTube | Playlist, 2 videos | https://www.youtube.com/playlist?list=PLav47HAVZMjlPZSKtsGMQItVVAjaq-WQe | Works | 2 files, 1920x1080 H.264 + AAC | The app asks first. Sizes read by the app only |
| YouTube | Age-restricted, region-blocked, private, deleted, live | several | Correct message | none | Members-only videos show "not available", because YouTube says nothing more |

## Not tested

- The "Import cookies.txt" button.
- Facebook photo posts.
