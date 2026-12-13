"""Reads public Threads posts from the official embed page. Neither yt-dlp nor gallery-dl supports Threads."""

import re
from html.parser import HTMLParser

URL_RE = re.compile(r"https?://(?:www\.)?threads\.(?:com|net)/(?:@([\w.]+)/post|t)/([\w-]+)", re.I)

# The type in the address: -15 is a photo of a post, -19 a profile picture, -9 a topic icon.
_PHOTO = re.compile(r"/t\d+\.\d+-15/")
_AVATAR = re.compile(r"/t\d+\.\d+-19/")


class _Embed(HTMLParser):
    def __init__(self):
        super().__init__()
        self.items, self.video, self.author = [], False, None

    def _add(self, kind, url):
        if url and url.startswith("https://") and url not in [i["url"] for i in self.items]:
            self.items.append({"type": kind, "url": url})

    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        src = a.get("src") or ""
        if tag == "video":
            self.video = True
            self._add("video", src)
        elif tag == "source" and self.video:
            self._add("video", src)
        elif tag == "img":
            if _AVATAR.search(src):
                self.author = a.get("alt") or self.author
            elif _PHOTO.search(src) and ("cdninstagram.com/" in src or "fbcdn.net/" in src):
                self._add("image", src)

    def handle_endtag(self, tag):
        if tag == "video":
            self.video = False


def parse(html):
    p = _Embed()
    p.feed(html)
    return p.items, p.author


def fetch(url, session):
    """Returns (author, post_id, items), or None when the link is not a single post."""
    m = URL_RE.match(url)
    if not m:
        return None
    user, code = m[1], m[2]
    page = f"https://www.threads.com/@{user}/post/{code}" if user else f"https://www.threads.com/t/{code}"
    r = session.get(page + "/embed", timeout=20, headers={"Sec-Fetch-Mode": "navigate", "Sec-Fetch-Dest": "document"})
    r.raise_for_status()
    if "Thread not available" in r.text:
        raise ValueError("Threads says: content isn't available")
    items, author = parse(r.text)
    return user or author or "threads", code, items
