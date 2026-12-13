"""MediaGrab download engine (runs inside Chaquopy on Android).

Kotlin calls:
    init(files_dir, native_dir)      set up private storage and the engine loader
    versions() / update_engine(cb, gallery)   installed engine packages; gallery: may gallery-dl be downloaded?
    remove_gallery()                 deletes gallery-dl
    analyze(url, opts, cb)           -> JSON {ok, platform, title, items: [...]} or {ok: false, kind, error}
    download(out_dir, cb)            downloads the post found by the last analyze()

`cb` implements com.mediagrab.app.EngineCallback:
    onLog(line), onStage(text), onProgress(index, count, fraction, done, total, speed), onItem(json) -> bool
"""

import copy
import io
import json
import logging
import os
import platform
import re
import time
import traceback

import engine_loader
import quality
import threads

UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"
MAX_ITEMS = 100
_loader = None
_files = None
_qjs = None
_plan = None
_progress = None

PLATFORMS = (
    ("TikTok", r"tiktokv?\.com"), ("Instagram", r"instagram\.com|instagr\.am"),
    ("X", r"twitter\.com|x\.com|t\.co"), ("Pinterest", r"pinterest\.[a-z.]+|pin\.it"),
    ("Threads", r"threads\.(?:com|net)"),
    ("Facebook", r"facebook\.com|fb\.watch|fb\.com"), ("YouTube", r"youtube\.com|youtu\.be"),
)
_REDDIT = re.compile(r"https?://(?:[^/?#]+\.)?(?:reddit\.com|redd\.it)(?:[/:?#]|$)", re.I)
VIDEO_EXT = {"mp4", "webm", "mov", "m4v", "mkv"}
IMAGE_EXT = {"jpg", "jpeg", "png", "webp", "gif", "heic", "avif"}


class EngineError(Exception):
    def __init__(self, kind, message):
        super().__init__(message)
        self.kind = kind


# --- small helpers -------------------------------------------------------------------------------

def platform_of(url):
    host = re.sub(r"^https?://", "", url, flags=re.I)
    host = re.split(r"[/?#:]", host)[0].lower()
    return next((name for name, rx in PLATFORMS if re.search(rf"(?:^|\.)(?:{rx})$", host)), "Other")


def route(url):
    """Engines to try, in order."""
    p, path = platform_of(url), re.sub(r"^https?://[^/]+", "", url, flags=re.I)
    if p == "Threads":
        return ["threads"]
    if p == "YouTube":
        return ["ytdlp"]
    if p in ("Pinterest", "X"):
        return ["gallery", "ytdlp"]
    if p == "TikTok":
        return ["gallery", "ytdlp"] if "/photo/" in path else ["ytdlp", "gallery"]
    if p == "Instagram":
        return ["ytdlp", "gallery"] if re.search(r"/(?:reels?|tv)/", path) else ["gallery", "ytdlp"]
    if p == "Facebook":
        if "fb.watch" in url or re.search(r"/(?:videos?|reel|watch|share/[vr])\b", path):
            return ["ytdlp", "gallery"]
        return ["gallery", "ytdlp"]
    return ["ytdlp", "gallery"]


def safe_name(text, limit=150):
    text = re.sub(r'[\\/:*?"<>|\x00-\x1f\u200b-\u200f\u2028-\u202e\ufeff]+', "_", str(text or "")).strip(" ._")
    return text.encode("utf-8")[:limit].decode("utf-8", "ignore").strip() or "media"


def item_name(author, post_id, index, count):
    return f"{safe_name(author, 60)}_{safe_name(post_id, 60)}_{index:0{max(2, len(str(count)))}d}"


def sniff_ext(head, fallback):
    """The real type from the file's first bytes; sites often mislabel images."""
    if head.startswith(b"\xff\xd8\xff"):
        return "jpg"
    if head.startswith(b"\x89PNG"):
        return "png"
    if head.startswith(b"GIF8"):
        return "gif"
    if head[:4] == b"RIFF" and head[8:12] == b"WEBP":
        return "webp"
    if head[4:8] == b"ftyp":
        brand = head[8:12]
        if brand in (b"heic", b"heix", b"mif1", b"msf1"):
            return "heic"
        if brand in (b"avif", b"avis"):
            return "avif"
        return "mov" if brand == b"qt  " else "mp4"
    if head.startswith(b"\x1a\x45\xdf\xa3"):
        return "webm"
    if head.lstrip()[:1] in (b"<", b"{"):
        raise EngineError("engine", "The site sent a web page instead of the media file")
    return fallback


_KINDS = (
    ("bot", ("not a bot",)),
    ("age", ("confirm your age", "age-restricted", "age restricted", "inappropriate for some users")),
    ("members", ("members-only", "members only", "join this channel", "available to this channel's members")),
    ("region", ("in your country", "geo restriction", "geo-restricted", "from your location")),
    ("live", ("live event will begin", "premieres in", "premiere will begin", "is live", "live stream is offline")),
    # Instagram redirects like this when the session is no longer accepted.
    ("login", ("redirect to home page", "redirect to login page", "redirect to challenge page")),
    ("unsupported", ("unsupported url", "no suitable extractor", "is not a valid url")),
    ("blocked", ("ip address is blocked", "error 429", "'429", "too many requests", "blocked by network security",
                 "captcha", "rate limit", "challenge")),
    ("private", ("private", "protected", "not authorized", "registered users who follow")),
    ("login", ("login", "log in", "sign in", "--cookies", "authrequired", "credentials", "insufficient privileges",
               "401 ", "empty media response", "requested content is not available")),
    ("deleted", ("404", "410 ", "not found", "deleted", "does not exist", "doesn't exist", "no longer available",
                 "could not be found", "been removed", "video unavailable", "video is unavailable", "tombstone", "status code 10204")),
    ("unavailable", ("video is not available", "content isn't available")),
    ("network", ("getaddrinfo", "name or service not known", "no address associated", "name resolution",
                 "failed to resolve", "network is unreachable", "connection refused", "connection reset", "timed out",
                 "unable to connect", "failed to establish", "connection aborted", "remote end closed",
                 "max retries exceeded")),
)
_PRIORITY = ("login_expired", "bot", "age", "members", "region", "live", "private", "login", "deleted", "unavailable", "blocked", "network", "consent", "engine",
             "unsupported")


def classify(text):
    text = (text or "").lower().replace("\u2019", "'")
    return next((kind for kind, words in _KINDS if any(w in text for w in words)), "engine")


def most_specific(lines):
    """The warning or error that says most about why a video cannot be downloaded, or ""."""
    said = [x for x in lines if x.startswith(("[warn]", "[error]")) and classify(x) != "engine"]
    return min(said, key=lambda x: _PRIORITY.index(classify(x)), default="")


class _Log:
    """yt-dlp logger that forwards to Kotlin and keeps a copy."""

    def __init__(self, cb=None):
        self.cb, self.lines = cb, []

    def add(self, level, msg):
        line = f"[{level}] {msg}"[:1000]
        self.lines.append(line)
        if self.cb is not None:
            self.cb.onLog(line)

    def debug(self, msg):
        if not msg.startswith("[debug] "):
            self.add("info", msg)

    def info(self, msg):
        self.add("info", msg)

    def warning(self, msg):
        self.add("warn", msg)

    def error(self, msg):
        self.add("error", msg)


class _GalleryLog(logging.Handler):
    def __init__(self, log):
        super().__init__(logging.INFO)
        self.log = log

    def emit(self, record):
        if not record.name.startswith(("urllib3", "requests")):
            self.log.add("gallery-dl", record.getMessage())


def _fail(exc, log=None):
    kind = getattr(exc, "kind", None) or classify(str(exc))
    if isinstance(exc, engine_loader.LoaderError) and kind != "network":
        kind = "engine"
    return json.dumps({"ok": False, "kind": kind, "error": str(exc) or exc.__class__.__name__,
                       "trace": traceback.format_exc(), "log": log.lines if log and log.cb is None else []})


# --- setup and updates ---------------------------------------------------------------------------

def init(files_dir, native_dir=None):
    global _loader, _files, _qjs
    _files = files_dir
    qjs = os.path.join(native_dir or "", "libqjs.so")  # quickjs-ng, which yt-dlp needs for YouTube
    _qjs = qjs if os.path.exists(qjs) else None
    _loader = engine_loader.Loader(os.path.join(files_dir, "engine"), ask_first=("gallery-dl",))
    _loader.activate()
    _clear_cache(older_than_days=14)


def versions():
    out = {"python": platform.python_version(), "packages": _loader.versions(), "optional": {}}
    for mod in ("requests", "certifi", "brotli", "Cryptodome", "mutagen", "websockets"):
        try:
            out["optional"][mod] = str(getattr(__import__(mod), "__version__", "ok"))
        except Exception as e:
            out["optional"][mod] = f"missing ({e.__class__.__name__})"
    return json.dumps(out)


def remove_gallery():
    global _plan
    _plan = None
    _loader.remove("gallery-dl")
    cache = os.path.join(_files, "gallery-dl-cache.sqlite3")
    if os.path.exists(cache):
        os.remove(cache)
    return json.dumps({"ok": True})


def update_engine(cb=None, gallery=False):
    global _plan
    _plan = None
    try:
        _loader.allow("gallery-dl", gallery)
        return json.dumps({"ok": True, "result": _loader.update_all(_loader_progress(cb, "Updating engine"))})
    except Exception as e:
        return _fail(e)


def _loader_progress(cb, label):
    last = [None]

    def show(done, total):
        text = f"{label}… {done * 100 // total}%" if total else f"{label}… {done // 1024} KB"
        if cb is not None and text != last[0]:
            last[0] = text
            cb.onStage(text)
    return show


# --- yt-dlp --------------------------------------------------------------------------------------

def _hook(d):
    if _progress and d.get("status") == "downloading":
        _progress(d.get("downloaded_bytes") or 0, d.get("total_bytes") or d.get("total_bytes_estimate") or 0,
                  d.get("speed") or -1)


def _cache_dir():
    return os.path.join(_files, "yt-dlp-cache")


def _clear_cache(older_than_days=0):
    for folder, _, names in os.walk(_cache_dir()):
        for name in names:
            path = os.path.join(folder, name)
            if time.time() - os.path.getmtime(path) >= older_than_days * 86400:
                os.remove(path)


def _enable_player_cache():
    """Keeps YouTube's parsed player script, which saves most of the JS challenge time on later videos.

    yt-dlp has this feature but leaves it off, so this touches a private setting and must never be required.
    """
    try:
        from yt_dlp.extractor.youtube.jsc._builtin.quickjs import QuickJSJCP
        if hasattr(QuickJSJCP, "_ENABLE_PREPROCESSED_PLAYER_CACHE"):
            QuickJSJCP._ENABLE_PREPROCESSED_PLAYER_CACHE = True
    except Exception:
        pass


def _ydl(log, opts):
    """A YoutubeDL whose format is chosen per download through params['mg_format']."""
    ydl = None

    def select(ctx):
        wanted = ydl.params.get("mg_format")
        for f in ctx["formats"]:
            if wanted is None or f.get("format_id") == wanted:
                yield f
                return

    params = {
        "logger": log, "quiet": True, "noplaylist": True, "noprogress": True, "socket_timeout": 20, "retries": 3,
        "extractor_retries": 1, "format": select, "playlistend": MAX_ITEMS, "overwrites": True, "continuedl": False,
        "fixup": "never", "progress_hooks": [_hook], "ignore_no_formats_error": True, "cachedir": _cache_dir(),
    }
    if _qjs:
        params["js_runtimes"] = {"quickjs": {"path": _qjs}}
    params.update(opts.get("ydl") or {})
    if opts.get("cookies"):
        params["cookiefile"] = io.StringIO(opts["cookies"])  # in memory, so yt-dlp never rewrites the file
        if opts.get("user_agent"):
            params["http_headers"] = {"User-Agent": opts["user_agent"]}
    ydl = _loader.module("yt-dlp").YoutubeDL(params)
    if _qjs:
        _enable_player_cache()
    return ydl


def _yt_item(ydl, info, cap):
    video, audio = quality.pick(info.get("formats"), cap)
    if video is None:
        return None
    ydl.params["logger"].info(quality.describe(info["formats"], video, cap))
    return {"source": "ytdlp", "type": "video", "ydl": ydl, "info": info, "video": video, "audio": audio,
            "ext": video.get("ext") or "mp4", "width": video.get("width"), "height": video.get("height")}


# TikTok sometimes answers the first request with "Your IP address is blocked" and works a second later.
_RETRYABLE = ("ip address is blocked", "unable to extract", "timed out", "http error 5", "connection reset",
              "remote end closed")


def _retry(fn, log, attempts=3):
    for attempt in range(1, attempts + 1):
        try:
            return fn()
        except Exception as e:
            if attempt == attempts or not any(k in str(e).lower() for k in _RETRYABLE):
                raise
            log.warning(f"attempt {attempt} failed, retrying: {e}")
            time.sleep(1.5 * attempt)


def _extract(ydl, url, log):
    """Returns (info, entries)."""
    info = _retry(lambda: ydl.extract_info(url, download=False), log)
    if info.get("entries") is None:
        return info, [info]
    return info, [e for e in info["entries"] if e]


def _check_live(info):
    if info.get("live_status") in ("is_live", "is_upcoming", "post_live"):
        raise EngineError("live", f"This video is not finished yet ({info['live_status']})")


_YT_LIST = re.compile(r"youtube\.com/playlist\?(?:.*&)?list=", re.I)
_YT_FEED = re.compile(r"youtube\.com/(?:@|channel/|c/|user/|feed/|results|hashtag/|$)(?!.*(?:/live\b))", re.I)


def _analyze_playlist(url, opts, log):
    """Lists a YouTube playlist without opening its videos. Each video is read just before its download."""
    ydl = _ydl(log, {**opts, "ydl": {"extract_flat": "in_playlist", "noplaylist": False}})
    info, entries = _extract(ydl, url, log)
    entries = [e for e in entries if e.get("url") and e.get("title") not in ("[Private video]", "[Deleted video]")]
    if not entries:
        raise EngineError("deleted", "This playlist has no videos that can be downloaded")
    choice = opts.get("playlist")
    if not choice:
        return {"ask": {"title": info.get("title") or "Playlist", "count": len(entries)}}
    if choice == "first":
        return _analyze_ytdlp(entries[0]["url"], opts, log, None)
    items = [{"source": "lazy", "type": "video", "ext": "mp4", "url": e["url"], "title": e.get("title"),
              "opts": opts} for e in entries]
    return {"title": info.get("title"), "author": info.get("uploader") or info.get("channel"), "items": items,
            "thumbnail": ((entries[0].get("thumbnails") or [{}])[-1]).get("url"), "post_id": info.get("id")}


def _analyze_ytdlp(url, opts, log, cb):
    if _YT_LIST.search(url):
        return _analyze_playlist(url, opts, log)
    if _YT_FEED.search(url):
        raise EngineError("unsupported", "This is a channel or feed, not a single video")
    start = len(log.lines)
    ydl = _ydl(log, opts)
    info, entries = _extract(ydl, url, log)
    _check_live(entries[0] if entries else info)
    if platform_of(url) in ("YouTube", "Other"):
        entries = entries[:1]  # a playlist link is not one post
    items = [i for i in (_yt_item(ydl, e, opts["cap"]) for e in entries) if i]
    if not items:
        # yt-dlp reports the real reason (bot check, age limit and so on) only as a warning here.
        reason = most_specific(log.lines[start:])
        if not reason and any("challenge" in line.lower() for line in log.lines[start:]):
            _clear_cache()  # in case the saved player script is the problem
        raise EngineError(classify(reason), reason or "No video found in this link")
    first = entries[0]
    author = first.get("uploader_id") if platform_of(url) == "X" else first.get("uploader") or first.get("channel")
    return {"title": info.get("title") or first.get("title"), "author": author,
            "thumbnail": first.get("thumbnail") or info.get("thumbnail"),
            "post_id": info.get("id") or first.get("id"), "items": items}


# --- gallery-dl ----------------------------------------------------------------------------------

# Extractors that list whole profiles, boards or feeds rather than one post.
_LISTING = re.compile(r"user|board|home|timeline|profile|search|tag|follow|likes|bookmark|feed|saved|"
                      r"collection|info|avatar|photos$|explore|list")


def _first(d, *paths):
    for path in paths:
        v = d
        for key in path.split("."):
            v = v.get(key) if isinstance(v, dict) else None
        if v and isinstance(v, (str, int)):
            return v
    return None


def _gallery_meta(kw):
    return {
        "author": _first(kw, "author.name", "author.uniqueId", "username", "user.name", "native_creator.username",
                         "pinner.username", "author", "user", "uploader"),
        "post_id": _first(kw, "post_shortcode", "tweet_id", "set_id", "id", "post_id"),
        "title": _first(kw, "title", "grid_title", "content", "description", "desc", "caption"),
    }


def _manifest_item(url, kw, opts, log):
    """Builds a yt-dlp item from a DASH/HLS manifest that gallery-dl found."""
    ydl = _ydl(log, opts)
    ie = ydl.get_info_extractor("Generic")
    vid = str(kw.get("media_id") or kw.get("id") or "video")
    formats = []
    try:
        if kw["_ytdl_manifest"] == "hls":
            formats, _ = ie._extract_m3u8_formats_and_subtitles(url, vid, "mp4", "m3u8_native")
        elif kw.get("_ytdl_manifest_data"):
            from xml.etree import ElementTree
            formats, _ = ie._parse_mpd_formats_and_subtitles(
                ElementTree.fromstring(kw["_ytdl_manifest_data"]), mpd_id="dash")
        else:
            formats, _ = ie._extract_mpd_formats_and_subtitles(url, vid, mpd_id="dash")
    except Exception as e:
        log.warning(f"manifest could not be read: {e}")
    for n, u in enumerate(kw.get("_fallback") or ()):
        formats.append({"format_id": f"direct{n}", "url": u, "ext": "mp4", "protocol": "https",
                        "width": kw.get("width"), "height": kw.get("height"),
                        "http_headers": dict(kw.get("_http_headers") or {})})
    return _yt_item(ydl, {"id": vid, "title": vid, "formats": formats, "extractor": "mediagrab",
                          "extractor_key": "Generic", "webpage_url": url}, opts["cap"])


def _known_size(url, kw):
    """Width and height from the post data, or from the address (X puts /1080x1440/ in it)."""
    size = {k: kw[k] for k in ("width", "height") if isinstance(kw.get(k), int) and kw[k] > 0}
    if len(size) < 2 and (m := re.search(r"/(\d{2,5})x(\d{2,5})/", url)):
        size = {"width": int(m[1]), "height": int(m[2])}
    return size


def _smaller_x_video(tweet_id, index, opts, log, attempts=3):
    for attempt in range(1, attempts + 1):
        try:
            ydl = _ydl(log, opts)
            _, entries = _extract(ydl, f"https://x.com/i/web/status/{tweet_id}", log)
            return _yt_item(ydl, entries[index], opts["cap"])
        except Exception as e:
            log.warning(f"smaller versions not readable (attempt {attempt}): {e}")
            time.sleep(attempt)
    return None


def _gallery_item(url, kw, session, opts, log, videos_before):
    """One engine item for one gallery-dl file, or None for things we do not save (music, text)."""
    ext = (kw.get("extension") or "").lower()
    if url.startswith("ytdl:"):
        if ext in ("m4a", "mp3"):
            return None
        if kw.get("_ytdl_manifest"):
            return _manifest_item(url[5:], kw, opts, log)
        ydl = _ydl(log, opts)
        _, entries = _extract(ydl, url[5:], log)
        return _yt_item(ydl, entries[min(kw.get("_ytdl_index") or 0, len(entries) - 1)], opts["cap"])
    kind = "video" if ext in VIDEO_EXT else "image" if ext in IMAGE_EXT else None
    if kind is None or not url.startswith("http"):
        return None
    size = _known_size(url, kw)
    if kind == "video" and kw.get("tweet_id") and opts["cap"] and "/tweet_video/" not in url:
        # gallery-dl only offers X's largest file; yt-dlp also knows the smaller ones.
        short = quality.short_side(size)
        log.info(f"quality: limit {opts['cap']}p; X's largest file is {f'{short}p' if short else 'of unknown size'}")
        if not short or short > opts["cap"]:
            item = _smaller_x_video(kw["tweet_id"], videos_before, opts, log)
            if item:
                return item
            if short:
                raise EngineError("network", f"Only the {short}p version could be read, which is above the limit")
    fallback = kw.get("_fallback") or ()
    return {"source": "http", "type": kind, "url": url, "ext": "jpg" if ext == "jpeg" else ext, "session": session,
            "headers": dict(kw.get("_http_headers") or {}),
            "fallback": list(fallback) if isinstance(fallback, (list, tuple)) else [],
            "width": size.get("width") or None, "height": size.get("height") or None}


def _cookie_dict(text):
    """name -> value from a Netscape cookies.txt."""
    jar = {}
    for line in (text or "").splitlines():
        part = line.split("\t")
        if len(part) == 7 and (not line.startswith("#") or line.startswith("#HttpOnly_")):
            jar[part[5]] = part[6]
    return jar


def _configure_gallery(config, opts):
    config.clear()
    config.set(("cache",), "file", os.path.join(_files, "gallery-dl-cache.sqlite3"))
    for key, value in (("retries", 2), ("timeout", 20), ("sleep-429", 5), ("cookies-update", False),
                       ("ratelimit", "abort")):
        config.set(("extractor",), key, value)
    config.set(("extractor", "tiktok"), "audio", False)
    if opts.get("cookies"):
        config.set(("extractor", "instagram"), "cookies", _cookie_dict(opts["cookies"]))
        if opts.get("user_agent"):
            config.set(("extractor", "instagram"), "user-agent", opts["user_agent"])


def _analyze_gallery(url, opts, log, cb):
    _loader.module("gallery-dl", _loader_progress(cb, "Downloading the photo engine (first time only)"))
    from gallery_dl import config, extractor
    from gallery_dl.extractor.message import Message
    _configure_gallery(config, opts)
    handler, root, start = _GalleryLog(log), logging.getLogger(), len(log.lines)
    old_level = root.level
    root.addHandler(handler)
    root.setLevel(logging.INFO)
    items, meta, queue = [], {}, [(url, 0)]
    try:
        while queue and len(items) < MAX_ITEMS:
            target, depth = queue.pop(0)
            extr = extractor.find(target)
            if extr is None:
                if depth == 0:
                    raise EngineError("unsupported", "Unsupported URL")
                continue
            sets = extr.category == "facebook"  # every photo of a Facebook post is its own "directory"
            if not sets and _LISTING.search(extr.subcategory or ""):
                raise EngineError("unsupported", "This is a profile or feed, not a single post")
            post = None
            for msg in extr:
                if msg[0] == Message.Directory:
                    found = _gallery_meta(msg[-1])
                    if post is not None and found["post_id"] != post and not sets:
                        break
                    post = found["post_id"]
                    meta = meta or found
                elif msg[0] == Message.Queue and depth < 2:
                    queue.append((msg[1], depth + 1))
                elif msg[0] == Message.Url:
                    videos = sum(i["type"] == "video" for i in items)
                    try:
                        item = _gallery_item(msg[1], dict(msg[2]), extr.session, opts, log, videos)
                    except Exception as e:
                        log.error(f"item {len(items) + 1} could not be read: {e}")
                        item = {"source": "failed", "type": "video", "error": str(e), "ext": "mp4"}
                    if item:
                        items.append(item)
                    if len(items) >= MAX_ITEMS:
                        break
    except EngineError:
        raise
    except Exception as e:
        raise EngineError(classify(f"{e.__class__.__name__} {e}"), f"{e.__class__.__name__}: {e}") from e
    finally:
        root.removeHandler(handler)
        root.setLevel(old_level)
    if all(i["source"] == "failed" for i in items):
        said = " ".join(log.lines[start:])
        raise EngineError(classify(said), said[-400:] or "No photos or videos found in this link")
    return {**meta, "items": items,
            "thumbnail": next((i["url"] for i in items if i["type"] == "image" and i.get("url")), None)}


# --- Threads -------------------------------------------------------------------------------------

def _session():
    import requests
    s = requests.Session()
    s.headers["User-Agent"] = UA
    return s


def _analyze_threads(url, opts, log, cb):
    session = _session()
    found = threads.fetch(url, session)
    if found is None:
        raise EngineError("unsupported", "This is not a link to a single Threads post")
    author, code, media = found
    if not media:
        raise EngineError("login", "No media in the public version of this Threads post")
    items = [{"source": "http", "type": i["type"], "url": i["url"], "ext": "mp4" if i["type"] == "video" else "jpg",
              "session": session, "headers": {}, "fallback": []} for i in media]
    return {"title": f"Threads post by {author}", "author": author, "post_id": code, "items": items,
            "thumbnail": next((i["url"] for i in media if i["type"] == "image"), None)}


# --- analyze -------------------------------------------------------------------------------------

_SHORT = re.compile(r"https?://(?:v[mt]\.tiktok\.com/|(?:www\.)?tiktok\.com/t/|pin\.it/|(?:www\.)?facebook\.com/share/)", re.I)
_STEPS = {"gallery": _analyze_gallery, "ytdlp": _analyze_ytdlp, "threads": _analyze_threads}


def _resolve(url, log):
    """Follows short links, because the engine choice depends on the real address."""
    if not _SHORT.match(url):
        return url
    try:
        with _session().get(url, stream=True, timeout=20) as r:
            final = r.url
    except Exception as e:
        log.warning(f"short link not resolved: {e}")
        return url
    return url if re.search(r"/login|/checkpoint", final) else final


def analyze(url, opts_json="{}", cb=None):
    global _plan
    _plan = None
    log = _Log(cb)
    try:
        if _REDDIT.match(url):
            raise EngineError("reddit", "Reddit is not supported")
        opts = json.loads(opts_json or "{}")
        opts["cap"] = int(opts.get("cap", 1080))
        # "yes": may be downloaded. "ask": stop and ask the user. "skip": the user said no, so only use yt-dlp.
        consent = opts.get("gallery", "skip")
        _loader.allow("gallery-dl", consent == "yes")
        url = _resolve(url, log)
        name = platform_of(url)
        if name != "Instagram":  # the Instagram login is never sent anywhere else
            opts.pop("cookies", None)
            opts.pop("user_agent", None)
        errors, plan = [], None
        for engine in route(url):
            try:
                plan = _STEPS[engine](url, opts, log, cb)
                plan["engine"] = engine
                break
            except Exception as e:
                log.warning(f"{engine}: {e}")
                error = EngineError(getattr(e, "kind", None) or classify(str(e)), str(e))
                # As a fallback, gallery-dl is only worth asking for when the first engine did not understand the post.
                if error.kind == "consent" and consent == "ask" and all(
                        x.kind in ("engine", "unsupported") for x in errors):
                    return json.dumps({"ok": True, "consent": True})
                errors.append(error)
        if plan is None:
            for e in errors:
                if e.kind not in _PRIORITY:
                    e.kind = "engine"
            error = min(errors, key=lambda e: _PRIORITY.index(e.kind))
            if name == "Instagram" and opts.get("cookies") and error.kind == "login":
                error.kind = "login_expired"
            raise error
        if plan.get("ask"):
            return json.dumps({"ok": True, "playlist": plan["ask"]})
        items = plan["items"]
        plan["author"], plan["platform"] = plan.get("author") or name, name
        plan["title"] = plan.get("title") or f"{name} post by {plan['author']}"
        for n, item in enumerate(items, 1):
            item["index"] = n
            single_video = len(items) == 1 and item["type"] == "video"
            item["name"] = (safe_name(plan.get("title")) if single_video
                            else safe_name(f"{n:02d} {item['title']}") if item["source"] == "lazy"
                            else item_name(plan["author"], plan.get("post_id"), n, len(items)))
        _plan = plan
        return json.dumps({
            "ok": True, "platform": name, "engine": plan["engine"], "title": plan["title"],
            "videos_only": any(e.kind == "consent" for e in errors),
            "author": str(plan["author"]), "thumbnail": plan.get("thumbnail"),
            "items": [{k: i.get(k) for k in ("index", "type", "width", "height")} for i in items],
        })
    except Exception as e:
        return _fail(e, log)


# --- download ------------------------------------------------------------------------------------

def _get_http(item, path, log):
    last = None
    for attempt, url in enumerate([item["url"], item["url"], *item["fallback"]]):
        try:
            with item["session"].get(url, headers=item["headers"], stream=True, timeout=(8, 30)) as r:
                r.raise_for_status()
                total, done, t0 = int(r.headers.get("Content-Length") or 0), 0, time.monotonic()
                with open(path, "wb") as f:
                    for chunk in r.iter_content(64 * 1024):
                        f.write(chunk)
                        done += len(chunk)
                        _progress(done, total, done / max(time.monotonic() - t0, 0.001))
                encoded = r.headers.get("Content-Encoding")
            if not done or (total and done != total and not encoded):
                raise EngineError("network", f"Incomplete download ({done} of {total} bytes)")
            with open(path, "rb") as f:
                item["ext"] = sniff_ext(f.read(64), item["ext"])
            item["type"] = "video" if item["ext"] in VIDEO_EXT else "image"
            return path, None
        except Exception as e:
            last = e
            log.warning(f"download attempt {attempt + 1} failed: {e.__class__.__name__}")
            time.sleep(0.5 * attempt)
    raise last


def _get_lazy(item, path, log):
    """A playlist video: read it now, because YouTube's download addresses expire."""
    ydl = _ydl(log, item["opts"])
    _, entries = _extract(ydl, item["url"], log)
    _check_live(entries[0])
    found = _yt_item(ydl, entries[0], item["opts"]["cap"])
    if found is None:
        raise EngineError("engine", "No video found in this link")
    item["ext"], item["video"] = found["ext"], found["video"]
    return _get_ytdlp(found, path, log)


def _get_ytdlp(item, path, log):
    ydl, parts = item["ydl"], []
    for tag, fmt in (("v", item["video"]), ("a", item["audio"])):
        if not fmt:
            continue
        ydl.params["mg_format"] = fmt["format_id"]
        ydl.params["paths"] = {"home": os.path.dirname(path)}
        ydl.params["outtmpl"]["default"] = f"{os.path.basename(path)}.{tag}.%(ext)s"
        info = {k: v for k, v in item["info"].items() if not k.startswith("requested_")}
        done = ydl.process_ie_result(copy.deepcopy(info), download=True)
        out = (done.get("requested_downloads") or [{}])[0].get("filepath")
        if not out or not os.path.exists(out) or not os.path.getsize(out):
            raise EngineError("engine", "Download finished but the file was not found")
        parts.append(out)
    return parts[0], parts[1] if len(parts) > 1 else None


def download(out_dir, cb):
    """Downloads every item in order. A failed item is reported, and the others still continue."""
    global _progress
    log = _Log(cb)
    try:
        if _plan is None:
            raise EngineError("engine", "Nothing to download")
        items, count = _plan["items"], len(_plan["items"])
        os.makedirs(out_dir, exist_ok=True)
        saved, failed = 0, []
        for item in items:
            n, last = item["index"], [0.0]

            def report(done, total, speed, n=n, last=last):
                now = time.monotonic()
                if now - last[0] >= 0.1 or (total and done >= total):
                    last[0] = now
                    cb.onProgress(n, count, min(done / total, 1.0) if total else -1.0, int(done), int(total),
                                  float(speed))

            _progress = report
            try:
                if item["source"] == "failed":
                    raise EngineError("engine", item["error"])
                path = os.path.join(out_dir, f"item{n}")
                get = {"http": _get_http, "lazy": _get_lazy}.get(item["source"], _get_ytdlp)
                main, audio = _retry(lambda: get(item, path, log), log)
                ok = cb.onItem(json.dumps({
                    "index": n, "type": item["type"], "ext": item["ext"], "name": item["name"], "path": main,
                    "audio": audio, "remux": quality.is_manifest(item.get("video") or {}),
                    "platform": _plan["platform"],
                }))
                if not ok:
                    raise EngineError("engine", "could not be saved to the gallery")
                saved += 1
            except Exception as e:
                log.error(f"item {n}/{count} failed: {e}")
                failed.append({"index": n, "kind": getattr(e, "kind", None) or classify(str(e)), "error": str(e)})
        if not saved:
            raise EngineError(failed[0]["kind"], failed[0]["error"])
        return json.dumps({"ok": True, "saved": saved, "count": count, "failed": [f["index"] for f in failed]})
    except Exception as e:
        return _fail(e, log)
    finally:
        _progress = None


if __name__ == "__main__":  # host-side smoke test: python engine.py OUT_DIR URL...
    import sys
    sys.stdout.reconfigure(encoding="utf-8")

    class _Print:
        def onLog(self, line):
            print("  ", line[:200])

        def onStage(self, text):
            pass

        def onProgress(self, *a):
            pass

        def onItem(self, text):
            print("   ITEM", {k: v for k, v in json.loads(text).items() if v})
            return True

    init(os.path.join(sys.argv[1], "files"))
    for number, link in enumerate(sys.argv[2:]):
        print("##", link)
        result = json.loads(analyze(link, "{}", _Print()))
        result.pop("trace", None)
        print("  ", json.dumps(result, ensure_ascii=False)[:600])
        if result["ok"]:
            print("  ", download(os.path.join(sys.argv[1], str(number)), _Print())[:300])
