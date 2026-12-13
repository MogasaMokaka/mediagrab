"""MediaGrab download engine (runs inside Chaquopy on Android).

Public API used from Kotlin:
    versions()                          -> JSON string with Python / yt-dlp / gallery-dl versions
    get_info(url)                       -> JSON string {ok, title, thumbnail, ...} or {ok: false, error}
    download(url, out_dir, on_progress) -> JSON string {ok, filepath, ...}     or {ok: false, error}

`on_progress` is a Kotlin object implementing com.mediagrab.app.EngineCallback:
    onProgress(downloaded: Long, total: Long, speed: Double, eta: Long)   (-1 when unknown)
    onLog(line: String)
"""

import json
import os
import platform
import sys
import traceback

import yt_dlp

# Output template mirrors the Termux `dl` script ("%(title)s.%(ext)s"), but caps the
# title at 150 bytes so long TikTok captions never exceed Android's 255-byte filename limit.
OUTTMPL = "%(title).150B.%(ext)s"

# There is no ffmpeg in the app (Phase 1), so pick the best format that already contains
# both video and audio, preferring mp4. TikTok serves such single-file mp4s.
FORMAT = "b[ext=mp4]/b"


class _Logger:
    """Forwards yt-dlp log lines to Kotlin (Details panel) and keeps a copy."""

    def __init__(self, cb=None):
        self.cb = cb
        self.lines = []

    def _emit(self, level, msg):
        line = f"[{level}] {msg}"
        self.lines.append(line)
        if self.cb is not None:
            try:
                self.cb.onLog(line)
            except Exception:
                pass

    def debug(self, msg):
        # yt-dlp sends info-level messages through debug() prefixed with "[debug] " only for real debug.
        if msg.startswith("[debug] "):
            return
        self._emit("info", msg)

    def info(self, msg):
        self._emit("info", msg)

    def warning(self, msg):
        self._emit("warn", msg)

    def error(self, msg):
        self._emit("error", msg)


def _base_opts(logger):
    return {
        "logger": logger,
        "quiet": True,
        "no_warnings": False,
        "noplaylist": True,
        "noprogress": True,
        "socket_timeout": 20,
        "retries": 3,
        "format": FORMAT,
    }


# TikTok sometimes answers the first request with "Your IP address is blocked" and then
# works a second later (yt-dlp has no browser impersonation on Android). Retry those.
_RETRYABLE = ("ip address is blocked", "unable to extract", "timed out", "http error 5",
              "connection reset", "remote end closed")
_ATTEMPTS = 3


def _with_retries(fn, logger):
    import time
    last = None
    for attempt in range(1, _ATTEMPTS + 1):
        try:
            return fn()
        except Exception as e:
            last = e
            text = str(e).lower()
            if attempt == _ATTEMPTS or not any(k in text for k in _RETRYABLE):
                raise
            logger.warning(f"attempt {attempt} failed, retrying: {e}")
            time.sleep(1.5 * attempt)
    raise last


def _error(exc, logger=None):
    msg = str(exc) or exc.__class__.__name__
    if msg.startswith("ERROR: "):
        msg = msg[len("ERROR: "):]
    return json.dumps({
        "ok": False,
        "error": msg,
        "error_class": exc.__class__.__name__,
        "trace": traceback.format_exc(),
        "log": logger.lines if logger else [],
    })


def versions():
    out = {
        "python": platform.python_version(),
        "yt_dlp": yt_dlp.version.__version__,
        "gallery_dl": None,
        "optional": {},
    }
    try:
        import gallery_dl.version
        out["gallery_dl"] = gallery_dl.version.__version__
    except Exception as e:  # gallery-dl only has to import cleanly in Phase 1
        out["gallery_dl"] = f"import failed: {e}"
    for mod in ("certifi", "brotli", "Cryptodome", "mutagen", "websockets", "requests", "urllib3",
                "curl_cffi", "yt_dlp_ejs"):
        try:
            m = __import__(mod)
            out["optional"][mod] = getattr(m, "__version__", "ok")
        except Exception as e:
            out["optional"][mod] = f"missing ({e.__class__.__name__})"
    return json.dumps(out)


def get_info(url):
    logger = _Logger()
    try:
        opts = _base_opts(logger)
        opts["skip_download"] = True

        def run():
            with yt_dlp.YoutubeDL(opts) as ydl:
                return ydl.sanitize_info(ydl.extract_info(url, download=False))

        info = _with_retries(run, logger)
        if info.get("_type") == "playlist" and info.get("entries"):
            info = info["entries"][0]
        return json.dumps({
            "ok": True,
            "id": info.get("id"),
            "title": info.get("title") or info.get("id"),
            "thumbnail": info.get("thumbnail"),
            "duration": info.get("duration"),
            "uploader": info.get("uploader"),
            "extractor": info.get("extractor_key") or info.get("extractor"),
            "ext": info.get("ext"),
            "width": info.get("width"),
            "height": info.get("height"),
            "vcodec": info.get("vcodec"),
            "format_id": info.get("format_id"),
            "log": logger.lines,
        })
    except Exception as e:
        return _error(e, logger)


def download(url, out_dir, on_progress=None):
    logger = _Logger(on_progress)
    finished = {}

    def hook(d):
        status = d.get("status")
        if status == "downloading" and on_progress is not None:
            total = d.get("total_bytes") or d.get("total_bytes_estimate") or -1
            try:
                on_progress.onProgress(
                    int(d.get("downloaded_bytes") or 0),
                    int(total),
                    float(d.get("speed") or -1.0),
                    int(d.get("eta") if d.get("eta") is not None else -1),
                )
            except Exception:
                pass
        elif status == "finished":
            finished["filename"] = d.get("filename")
            finished["elapsed"] = d.get("elapsed")
            finished["bytes"] = d.get("total_bytes") or d.get("downloaded_bytes")

    try:
        os.makedirs(out_dir, exist_ok=True)
        opts = _base_opts(logger)
        opts.update({
            "paths": {"home": out_dir, "temp": out_dir},
            "outtmpl": OUTTMPL,
            "progress_hooks": [hook],
            "overwrites": True,
            "continuedl": False,
        })
        def run():
            with yt_dlp.YoutubeDL(opts) as ydl:
                return ydl.sanitize_info(ydl.extract_info(url, download=True))

        info = _with_retries(run, logger)
        if info.get("_type") == "playlist" and info.get("entries"):
            info = info["entries"][0]
        path = None
        req = info.get("requested_downloads") or []
        if req:
            path = req[0].get("filepath")
        path = path or finished.get("filename")
        if not path or not os.path.exists(path):
            raise RuntimeError("Download finished but the output file was not found")
        return json.dumps({
            "ok": True,
            "filepath": path,
            "title": info.get("title"),
            "ext": info.get("ext") or os.path.splitext(path)[1].lstrip("."),
            "bytes": os.path.getsize(path),
            "elapsed": finished.get("elapsed"),
            "width": info.get("width"),
            "height": info.get("height"),
            "vcodec": info.get("vcodec"),
            "acodec": info.get("acodec"),
            "format_id": info.get("format_id"),
            "log": logger.lines,
        })
    except Exception as e:
        return _error(e, logger)


if __name__ == "__main__":  # host-side smoke test: python engine.py URL OUT_DIR
    class _PrintCb:
        def onProgress(self, done, total, speed, eta):
            pct = (100.0 * done / total) if total > 0 else -1
            print(f"progress {pct:.1f}% speed={speed}", file=sys.stderr)

        def onLog(self, line):
            print(line, file=sys.stderr)

    print(versions())
    print(get_info(sys.argv[1]))
    print(download(sys.argv[1], sys.argv[2], _PrintCb()))
