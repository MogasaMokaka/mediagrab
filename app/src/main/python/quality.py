"""Picks the best video format: highest resolution up to the cap, then H.264/AAC, then bitrate."""


def short_side(f):
    """1080x1920 and 1920x1080 are both "1080p"."""
    w, h = f.get("width") or 0, f.get("height") or 0
    return min(w, h) if w and h else (h or w)


def describe(formats, video, cap):
    """One log line: what the site offered and what was picked."""
    sizes = sorted({short_side(f) for f in formats or [] if f.get("vcodec") != "none" and short_side(f)})
    offered = ", ".join(f"{s}p" for s in sizes) or "sizes not listed"
    got = f"{video.get('width') or '?'}x{video.get('height') or '?'} {video.get('vcodec') or 'codec not listed'}"
    return f"quality: limit {f'{cap}p' if cap else 'none'}; offered {offered}; picked {got}"


def _codec_rank(f):
    v = (f.get("vcodec") or "").lower()
    if not v or v.startswith(("avc", "h264")):
        return 4  # sites that do not name the codec of a plain mp4 serve H.264
    if v.startswith(("hev", "hvc", "h265", "bytevc1")):
        return 3
    return 2 if v.startswith("vp") else 1


def is_manifest(f):
    return (f.get("protocol") or "").startswith("m3u8")


def _pick_audio(formats, video):
    """AAC for mp4 video, Opus/Vorbis for VP8/VP9 (Android's muxer cannot mix these families)."""
    webm = (video.get("vcodec") or "").lower().startswith("vp")
    audio = [f for f in formats if f.get("vcodec") == "none" and f.get("acodec") != "none" and f.get("url")
             and not f.get("has_drm")]
    ok = [f for f in audio if (f.get("acodec") or "").lower().startswith(("opus", "vorbis")) == webm]
    best = max(range(len(ok)), default=None, key=lambda i: (
        ok[i].get("language_preference") or -1, not is_manifest(ok[i]), ok[i].get("abr") or ok[i].get("tbr") or 0, i))
    return None if best is None else ok[best]


def pick(formats, cap=1080):
    """Returns (video, separate_audio_or_None), or (None, None). cap=0 means no limit."""
    videos = []
    for f in formats or []:
        if f.get("has_drm") or f.get("vcodec") == "none" or not f.get("url"):
            continue
        if f.get("ext") in ("mhtml", "jpg", "png", "webp"):
            continue
        audio = _pick_audio(formats, f) if f.get("acodec") == "none" else None
        videos.append((f, audio))
    if not videos:
        return None, None

    def watermarked(f):
        return "watermark" in (f.get("format_note") or "").lower()

    clean = [x for x in videos if not watermarked(x[0])] or videos
    # A silent video is only acceptable when the post has no version with sound.
    sound = [x for x in clean if x[0].get("acodec") != "none" or x[1]] or clean
    allowed = sound
    if cap:
        allowed = [x for x in sound if short_side(x[0]) <= cap]
        if not allowed:
            smallest = min(short_side(x[0]) for x in sound)
            allowed = [x for x in sound if short_side(x[0]) == smallest]

    def key(i):
        f, audio = allowed[i]
        return (short_side(f), _codec_rank(f), not is_manifest(f), f.get("tbr") or f.get("vbr") or 0, audio is None,
                i)  # yt-dlp lists formats from worst to best, which decides when a site gives no sizes

    return allowed[max(range(len(allowed)), key=key)]
