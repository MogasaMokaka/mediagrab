import json
import unittest

import engine
import quality
import threads


def fmt(fid, h, vcodec="avc1", acodec="mp4a", **kw):
    return {"format_id": fid, "url": "https://x/" + fid, "ext": "mp4", "width": h * 9 // 16 if h else None,
            "height": h, "vcodec": vcodec, "acodec": acodec, **kw}


class QualityTest(unittest.TestCase):
    def ids(self, formats, cap=1080):
        v, a = quality.pick(formats, cap)
        return v and v["format_id"], a and a["format_id"]

    def wide(self, fid, h, vcodec="avc1", acodec="none", **kw):
        return {**fmt(fid, h, vcodec, acodec, **kw), "width": h * 16 // 9}

    def test_cap_and_best(self):
        f = [self.wide("720", 720, acodec="mp4a"), self.wide("1080", 1080, acodec="mp4a"),
             self.wide("2160", 2160, acodec="mp4a")]
        self.assertEqual("1080", self.ids(f)[0])
        self.assertEqual("720", self.ids(f, 720)[0])
        self.assertEqual("2160", self.ids(f, 0)[0])

    def test_vertical_1080x1920_is_kept(self):
        f = [{**fmt(f"v{w}", h), "width": w} for w, h in ((576, 1024), (720, 1280), (1080, 1920), (1440, 2560))]
        self.assertEqual("v1080", self.ids(f)[0])
        self.assertEqual("v720", self.ids(f, 720)[0])
        self.assertEqual("v1440", self.ids(f, 1440)[0])

    def test_square(self):
        f = [{**fmt(str(s), s), "width": s} for s in (540, 720, 1080, 1440)]
        self.assertEqual("1080", self.ids(f)[0])

    def test_landscape(self):
        f = [self.wide(str(h), h, acodec="mp4a") for h in (360, 720, 1080, 1440)]
        self.assertEqual("1080", self.ids(f)[0])

    def test_nothing_at_1080_takes_closest_below(self):
        f = [self.wide(str(h), h, acodec="mp4a") for h in (480, 720, 1440, 2160)]
        self.assertEqual("720", self.ids(f)[0])

    def test_resolution_beats_codec_and_bitrate(self):
        self.assertEqual("big", self.ids([{**fmt("big", 1920, "hevc", tbr=500), "width": 1080},
                                          {**fmt("small", 1280, "h264", tbr=9000), "width": 720}])[0])

    def test_describe(self):
        f = [{**fmt("a", 1280), "width": 720}, {**fmt("b", 1920), "width": 1080}]
        self.assertEqual("quality: limit 1080p; offered 720p, 1080p; picked 1080x1920 avc1",
                         quality.describe(f, f[1], 1080))

    def test_everything_above_cap_takes_smallest(self):
        self.assertEqual("1440", self.ids([self.wide("1440", 1440, acodec="mp4a"),
                                           self.wide("2160", 2160, acodec="mp4a")])[0])

    def test_h264_wins_at_equal_resolution_only(self):
        f = [fmt("hevc", 1280, "hevc", tbr=900), fmt("avc", 1280, "h264", tbr=500)]
        self.assertEqual("avc", self.ids(f)[0])
        self.assertEqual("hevc", self.ids([fmt("hevc", 1280, "hevc"), fmt("avc", 960, "h264")])[0])

    def test_bitrate_breaks_ties(self):
        self.assertEqual("hi", self.ids([fmt("lo", 1280, tbr=100), fmt("hi", 1280, tbr=200)])[0])

    def test_separate_audio_matches_container(self):
        aac = {"format_id": "aac", "url": "u", "vcodec": "none", "acodec": "mp4a.40.2", "abr": 128}
        opus = {"format_id": "opus", "url": "u", "vcodec": "none", "acodec": "opus", "abr": 160}
        self.assertEqual(("v", "aac"), self.ids([self.wide("v", 1080), aac, opus]))
        self.assertEqual(("v", "opus"), self.ids([self.wide("v", 1080, "vp9"), aac, opus]))

    def test_silent_format_loses_to_one_with_sound(self):
        self.assertEqual("sd", self.ids([self.wide("silent", 1080), self.wide("sd", 480, acodec="mp4a")])[0])

    def test_watermarked_and_drm_are_avoided(self):
        self.assertEqual("ok", self.ids([fmt("wm", 1920, format_note="watermarked"), fmt("ok", 1280),
                                         fmt("drm", 1920, has_drm=True)])[0])

    def test_unknown_sizes_use_site_order(self):
        self.assertEqual("hd", self.ids([fmt("sd", None, None, None), fmt("hd", None, None, None)])[0])

    def test_vp9_without_matching_audio_falls_back(self):
        aac = {"format_id": "aac", "url": "u", "vcodec": "none", "acodec": "mp4a.40.2"}
        self.assertEqual(("hd", None), self.ids([aac, fmt("hd", None, None, None), self.wide("v", 1080, "vp9")]))

    def test_nothing(self):
        self.assertEqual((None, None), quality.pick([]))


class RoutingTest(unittest.TestCase):
    def test_platform(self):
        for url, name in {
            "https://www.tiktok.com/@a/video/1": "TikTok", "https://vm.tiktok.com/Z/": "TikTok",
            "https://x.com/a/status/1": "X", "https://netflix.com/1": "Other", "https://pin.it/a": "Pinterest",
            "https://jp.pinterest.com/pin/1/": "Pinterest", "https://www.threads.net/@a/post/b": "Threads",
            "https://fb.watch/x/": "Facebook", "https://instagram.com.evil.example/p/1": "Other",
        }.items():
            self.assertEqual(name, engine.platform_of(url), url)

    def test_first_engine(self):
        for url, name in {
            "https://www.tiktok.com/@a/video/1": "ytdlp", "https://www.tiktok.com/@a/photo/1": "gallery",
            "https://www.instagram.com/p/abc/": "gallery", "https://www.instagram.com/reel/abc/": "ytdlp",
            "https://x.com/a/status/1": "gallery", "https://www.facebook.com/a/videos/1": "ytdlp",
            "https://www.facebook.com/photo/?fbid=1": "gallery", "https://www.threads.com/@a/post/b": "threads",
            "https://vimeo.com/1": "ytdlp",
        }.items():
            self.assertEqual(name, engine.route(url)[0], url)


class HelpersTest(unittest.TestCase):
    def test_names_sort_in_order(self):
        names = [engine.item_name("nasa", "AbC", n, 12) for n in range(1, 13)]
        self.assertEqual("nasa_AbC_01", names[0])
        self.assertEqual(names, sorted(names))
        self.assertEqual("a_1_001", engine.item_name("a", 1, 1, 100))

    def test_known_size(self):
        url = "https://video.twimg.com/amplify_video/1/vid/avc1/1080x1440/a.mp4"
        self.assertEqual({"width": 1080, "height": 1440}, engine._known_size(url, {"width": 0, "height": 0}))
        self.assertEqual({"width": 5, "height": 6}, engine._known_size(url, {"width": 5, "height": 6}))
        self.assertEqual({}, engine._known_size("https://video.twimg.com/a.mp4", {}))

    def test_x_limit_applies_even_without_size_data(self):
        log, found = engine._Log(), {"source": "ytdlp"}
        original = engine._smaller_x_video
        try:
            url, kw = "https://video.twimg.com/vid/avc1/1080x1440/a.mp4", {"extension": "mp4", "tweet_id": 1}
            engine._smaller_x_video = lambda *a: found
            self.assertIs(found, engine._gallery_item(url, kw, None, {"cap": 720}, log, 0))
            self.assertEqual("http", engine._gallery_item(url, kw, None, {"cap": 1080}, log, 0)["source"])
            self.assertEqual("http", engine._gallery_item(url, kw, None, {"cap": 0}, log, 0)["source"])
            engine._smaller_x_video = lambda *a: None
            with self.assertRaises(engine.EngineError):
                engine._gallery_item(url, kw, None, {"cap": 720}, log, 0)
        finally:
            engine._smaller_x_video = original

    def test_safe_name(self):
        self.assertEqual("a_b_c", engine.safe_name("a/b:c"))
        self.assertEqual("title", engine.safe_name("title﻿") .rstrip("_"))
        self.assertEqual("media", engine.safe_name("..."))
        self.assertLessEqual(len(engine.safe_name("🔥" * 100).encode()), 150)

    def test_sniff(self):
        self.assertEqual("jpg", engine.sniff_ext(b"\xff\xd8\xff\xe0", "webp"))
        self.assertEqual("webp", engine.sniff_ext(b"RIFF\0\0\0\0WEBPVP8 ", "jpg"))
        self.assertEqual("heic", engine.sniff_ext(b"\0\0\0\x18ftypheic", "jpg"))
        self.assertEqual("mp4", engine.sniff_ext(b"\0\0\0\x18ftypisom", "jpg"))
        with self.assertRaises(engine.EngineError):
            engine.sniff_ext(b"<!DOCTYPE html>", "jpg")

    def test_classify(self):
        for text, kind in {
            "HTTP redirect to login page": "login", "HTTP redirect to home page (https://x/)": "login",
            "HTTP redirect to challenge page": "login", "Unsupported URL: x": "unsupported",
            "AuthRequired: Account credentials required": "login", "This video is private": "private",
            "NotFoundError: Requested post could not be found": "deleted", "HTTP Error 404: Not Found": "deleted",
            "You've been blocked by network security": "blocked", "KeyError: 'formats'": "engine",
            "Failed to resolve 'x.com'": "network", "": "engine",
            "Account authentication is required. Use --cookies": "login",
        }.items():
            self.assertEqual(kind, engine.classify(text), text)

    def test_cookie_dict(self):
        text = "# Netscape HTTP Cookie File\n#HttpOnly_.instagram.com\tTRUE\t/\tTRUE\t0\tsessionid\tabc\nbroken line\n"
        self.assertEqual({"sessionid": "abc"}, engine._cookie_dict(text))

    def test_download_without_analyze_fails_cleanly(self):
        class Cb:
            def onLog(self, line):
                pass
        engine._plan = None
        self.assertFalse(json.loads(engine.download(".", Cb()))["ok"])


class ThreadsTest(unittest.TestCase):
    def test_media_in_order_without_profile_pictures(self):
        html = ('<img src="https://s.cdninstagram.com/v/t51.2885-19/me.jpg" alt="someone">'
                '<img src="https://s.cdninstagram.com/v/t51.82787-15/1.jpg?a=1&amp;b=2">'
                '<video controls><source src="https://s.cdninstagram.com/o1/2.mp4"></video>'
                '<img src="https://static.example/icon.png">')
        items, author = threads.parse(html)
        self.assertEqual([("image", "https://s.cdninstagram.com/v/t51.82787-15/1.jpg?a=1&b=2"),
                          ("video", "https://s.cdninstagram.com/o1/2.mp4")], [(i["type"], i["url"]) for i in items])
        self.assertEqual("someone", author)

    def test_profile_link_is_not_a_post(self):
        self.assertIsNone(threads.fetch("https://www.threads.com/@nasa", None))


if __name__ == "__main__":
    unittest.main()
