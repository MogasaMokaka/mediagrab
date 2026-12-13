# Platform test results

Tested on 2026-12-13 with app version 0.2.0 on a Samsung A07 (Android 17), yt-dlp 2026.12.12 and gallery-dl 1.32.22,
with "Max video quality" at 1080p unless noted. Resolutions and codecs were read from the saved files with ffprobe,
and each file was fully decoded without errors unless noted.

| Platform | Content | Link | Result | Saved file(s) | Notes |
|---|---|---|---|---|---|
| TikTok | Video | https://www.tiktok.com/@nasa/video/7710449624397450509 | Works | 720x1280 HEVC + AAC | Phase 1 regression test. H.265 is the only codec TikTok offered at 720p |
| TikTok | Photo post, 2 photos | https://www.tiktok.com/@hullcity/photo/7553302113757990166 | Works | 1290x824, 1440x2470 JPEG | The post's music is not saved |
| X | Mixed: 1 video, 2 photos | https://x.com/gopherfootball/status/1950259395432239395 | Works | 1080x1440 H.264 + AAC, 3724x2095 and 3858x2170 JPEG | All three in order, in one album. With the 720p setting the video was 720x960 |
| Pinterest | Single photo | https://www.pinterest.com/pin/858146903966145189/ | Works | 399x600 JPEG | This is the original size |
| Pinterest | Video pin | https://www.pinterest.com/pin/422564377542934214/ | Not tested | none | The pin no longer exists. The app said so correctly |
| Threads | Photo | https://www.threads.com/t/CuWqVLNPbta | Works | 1440x1800 JPEG | Public posts only, through the embed page |
| Threads | Video | https://www.threads.com/@alvinfoo/post/DJULD4lpPsY | Works | 360x546 H.264 + AAC | The embed page offers one size |
| Facebook | Video | https://www.facebook.com/cnn/videos/10155529876156509/ | Works | 1080x1080 VP9 + AAC in mp4 | VP9 in mp4 may not play in every app |
| Facebook | Video with separate sound | https://www.facebook.com/100064860875397/videos/644342003942740 | Works | 1280x720 H.264 + AAC, 32 min, 186 MB | Sound joined on the phone. Streams checked with ffprobe, full decode not checked |
| Reddit | Gallery | https://www.reddit.com/gallery/hrrh23 | **Fails** | none | Reddit refuses anonymous requests from this connection. The app says a login is needed |
| Instagram | Any, logged out | https://www.instagram.com/p/BsOGulcndj-/ | Needs login | none | The app asks the user to log in |
| Instagram | Mixed carousel, logged in | | Not tested yet | | |
| YouTube | Video | https://www.youtube.com/watch?v=jNQXAC9IVRw | **Fails** (Phase 1 result) | none | Needs a JavaScript runtime |

## Not tested

- Threads carousels, Facebook photo posts, Pinterest carousels and Reddit videos.
