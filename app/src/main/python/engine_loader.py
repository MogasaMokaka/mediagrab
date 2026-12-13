"""Installs and updates pure-Python engine packages in the app's private storage.

Layout:  <root>/<package>/<version>/...   one folder per installed version
         <root>/active.json               {"gallery-dl": {"active": "1.2.3", "previous": "1.2.2"}}

The active folders go first on sys.path, so they win over packages bundled in the APK. A new version is
only made active after its SHA-256 matched PyPI's metadata and it passed a smoke test; otherwise the
previous version (or the bundled one) stays in use.
"""

import hashlib
import importlib
import io
import json
import os
import re
import shutil
import sys
import threading
import zipfile

PYPI = "https://pypi.org/pypi/{}/json"
WHEEL_HOST = "https://files.pythonhosted.org/"
MAX_WHEEL = 60 * 1024 * 1024
_VERSION_RE = re.compile(r"^[0-9][0-9A-Za-z.+!_-]{0,40}$")


class LoaderError(Exception):
    """kind is 'network', 'integrity', 'broken', 'unavailable' or 'consent'."""

    def __init__(self, kind, message):
        super().__init__(message)
        self.kind = kind


def _smoke_gallery_dl():
    from gallery_dl import extractor, version
    if extractor.find("https://www.tiktok.com/@user/photo/7553302113757990166") is None:
        raise RuntimeError("gallery-dl did not recognise a TikTok link")
    return version.__version__


def _smoke_yt_dlp():
    import yt_dlp
    with yt_dlp.YoutubeDL({"quiet": True}) as ydl:
        if not ydl.get_info_extractor("TikTok").suitable("https://www.tiktok.com/@user/video/7553302113757990166"):
            raise RuntimeError("yt-dlp did not recognise a TikTok link")
    return yt_dlp.version.__version__


def _ejs_wanted(requires):
    """The yt-dlp-ejs version named in yt-dlp's requirements, or None."""
    for req in requires or []:
        m = re.match(r"yt-dlp-ejs==([0-9A-Za-z.]+)", req)
        if m:
            return m[1]
    return None


def _smoke_ejs():
    import yt_dlp_ejs
    return getattr(yt_dlp_ejs, "version", "ok")


# name -> (import name, bundled in the APK?, smoke test)
PACKAGES = {
    "gallery-dl": ("gallery_dl", False, _smoke_gallery_dl),
    "yt-dlp": ("yt_dlp", True, _smoke_yt_dlp),
    "yt-dlp-ejs": ("yt_dlp_ejs", True, _smoke_ejs),
}


def http_get(url, progress=None):
    import requests
    with requests.get(url, stream=True, timeout=30) as r:
        r.raise_for_status()
        total = int(r.headers.get("Content-Length") or 0)
        buf = io.BytesIO()
        for chunk in r.iter_content(64 * 1024):
            buf.write(chunk)
            if buf.tell() > MAX_WHEEL:
                raise LoaderError("integrity", "Package is larger than expected")
            if progress:
                progress(buf.tell(), total)
        return buf.getvalue()


def version_key(v):
    return tuple(int(x) for x in re.findall(r"\d+", v or ""))


class Loader:
    def __init__(self, root, packages=None, fetch=http_get, ask_first=()):
        self.root = root
        self.packages = packages or PACKAGES
        self.fetch = fetch
        self.ask_first = set(ask_first)  # never downloaded or used until the user agreed, see allow()
        self.lock = threading.RLock()
        os.makedirs(root, exist_ok=True)
        self.state = self._read_state()

    # --- state -----------------------------------------------------------------------------------

    @property
    def _state_file(self):
        return os.path.join(self.root, "active.json")

    def _read_state(self):
        try:
            with open(self._state_file, encoding="utf-8") as f:
                data = json.load(f)
            return {k: v for k, v in data.items() if k in self.packages and isinstance(v, dict)}
        except (OSError, ValueError, AttributeError):
            return {}

    def _write_state(self):
        tmp = self._state_file + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump(self.state, f)
        os.replace(tmp, self._state_file)

    def _dir(self, name, version):
        return os.path.join(self.root, name, version)

    def _active(self, name):
        v = self.state.get(name, {}).get("active")
        return v if v and _VERSION_RE.match(v) and os.path.isdir(self._dir(name, v)) else None

    def _set(self, name, active, previous=None):
        if active:
            self.state[name] = {"active": active, "previous": previous}
        else:
            self.state.pop(name, None)
        self._write_state()

    # --- sys.path --------------------------------------------------------------------------------

    def _purge(self, name):
        mod = self.packages[name][0]
        for key in [k for k in sys.modules if k == mod or k.startswith(mod + ".")]:
            del sys.modules[key]

    def _apply_path(self):
        prefix = os.path.abspath(self.root) + os.sep
        sys.path[:] = [p for p in sys.path if not os.path.abspath(p or ".").startswith(prefix)]
        for name in self.packages:
            v = self._active(name)
            if v:
                sys.path.insert(0, self._dir(name, v))
        importlib.invalidate_caches()

    def _distribution(self, name, version=None):
        """Package metadata of a downloaded version, or of the bundled one."""
        try:
            from importlib.metadata import distributions
            prefix = os.path.abspath(self.root) + os.sep
            paths = ([self._dir(name, version)] if version else
                     [p for p in sys.path if not os.path.abspath(p or ".").startswith(prefix)])
            return next(iter(distributions(name=name, path=paths)), None)
        except Exception:
            return None

    def _bundled_version(self, name):
        dist = self._distribution(name) if self.packages[name][1] else None
        return dist.version if dist else None

    def pair_problem(self):
        """yt-dlp needs one exact yt-dlp-ejs version. Returns a message when the active two do not match."""
        if "yt-dlp" not in self.packages or "yt-dlp-ejs" not in self.packages:
            return None
        dist = self._distribution("yt-dlp", self._active("yt-dlp"))
        wanted = _ejs_wanted(dist.requires if dist else None)
        have = self._active("yt-dlp-ejs") or self._bundled_version("yt-dlp-ejs")
        return f"yt-dlp needs yt-dlp-ejs {wanted}, but {have} is active" if wanted and wanted != have else None

    def activate(self):
        """Puts the active versions on sys.path. Called once when the engine starts."""
        with self.lock:
            for name in self.packages:
                v = self._active(name)
                bundled = self._bundled_version(name)
                if v and bundled and version_key(bundled) >= version_key(v):
                    self._set(name, None)  # an app update shipped the same or a newer version
            if self.pair_problem():  # the bundled two always match
                self._set("yt-dlp", None)
                self._set("yt-dlp-ejs", None)
            self._apply_path()

    def _smoke(self, name):
        self._purge(name)
        self._apply_path()
        problem = self.pair_problem() if name == "yt-dlp" else None
        if problem:
            raise RuntimeError(problem)
        return self.packages[name][2]()

    def _rollback(self, name, previous):
        """Goes back to `previous`, then to the bundled version. Returns the version in use, or None."""
        for candidate in ([previous] if previous else []) + [None]:
            if candidate and not os.path.isdir(self._dir(name, candidate)):
                continue
            if candidate is None and not self.packages[name][1]:
                break
            self._set(name, candidate)
            try:
                return self._smoke(name)
            except Exception:
                continue
        self._set(name, None)
        self._purge(name)
        self._apply_path()
        return None

    # --- public API ------------------------------------------------------------------------------

    def module(self, name, progress=None):
        """Imports a package; downloads it first if missing, and rolls back if it is broken."""
        mod = self.packages[name][0]
        with self.lock:
            if name in self.ask_first:
                raise LoaderError("consent", f"{name} is not used without the user's agreement")
            if mod in sys.modules:
                return sys.modules[mod]
            if not self._active(name) and not self.packages[name][1]:
                self.install(name, progress=progress)
            try:
                return importlib.import_module(mod)
            except Exception as e:
                active = self._active(name)
                previous = self.state.get(name, {}).get("previous")
                if active and self._rollback(name, previous) is not None:
                    return importlib.import_module(mod)
                raise LoaderError("broken", f"{name} could not be loaded: {e}") from e

    def allow(self, name, yes):
        """Records whether the user agreed to download a package from `ask_first`."""
        (self.ask_first.discard if yes else self.ask_first.add)(name)

    def remove(self, name):
        """Deletes every downloaded version of a package."""
        with self.lock:
            self._set(name, None)
            self._purge(name)
            self._apply_path()
            shutil.rmtree(os.path.join(self.root, name), ignore_errors=True)

    def versions(self):
        out = {}
        for name, (_, bundled, _smoke) in self.packages.items():
            v = self._active(name)
            out[name] = {
                "version": v or self._bundled_version(name),
                "source": "downloaded" if v else ("bundled" if bundled else "not installed"),
            }
        return out

    def metadata(self, name, version=None):
        url = PYPI.format(f"{name}/{version}" if version else name)
        try:
            return json.loads(self.fetch(url))
        except LoaderError:
            raise
        except ValueError as e:
            raise LoaderError("integrity", f"PyPI sent unreadable data for {name}") from e
        except Exception as e:
            raise LoaderError("network", f"could not reach PyPI, check the connection ({e.__class__.__name__})") from e

    def install(self, name, version=None, progress=None, meta=None):
        """Installs and activates a version (default: latest). Returns the version now in use."""
        with self.lock:
            if name in self.ask_first:
                raise LoaderError("consent", f"{name} is not downloaded without the user's agreement")
            meta = meta or self.metadata(name, version)
            version = meta["info"]["version"]
            if not _VERSION_RE.match(version):
                raise LoaderError("integrity", f"Unexpected version name for {name}")
            old = self._active(name)
            if version == old:
                return version
            target = self._dir(name, version)
            self._unpack(name, meta, target, progress)
            self._set(name, version, old)
            try:
                self._smoke(name)
            except Exception as e:
                now = self._rollback(name, old)
                shutil.rmtree(target, ignore_errors=True)
                kept = f"still using {now}" if now else "no working version is installed"
                raise LoaderError("broken", f"{name} {version} failed its test ({e}); {kept}") from e
            self._prune(name)
            return version

    def _unpack(self, name, meta, target, progress):
        wheel = next((u for u in meta.get("urls", []) if u.get("packagetype") == "bdist_wheel"
                      and u.get("filename", "").endswith("-none-any.whl") and not u.get("yanked")), None)
        if wheel is None:
            raise LoaderError("unavailable", f"{name} has no pure-Python wheel")
        sha = (wheel.get("digests") or {}).get("sha256")
        if not sha or not wheel["url"].startswith(WHEEL_HOST):
            raise LoaderError("integrity", f"{name}: PyPI metadata is incomplete")
        try:
            data = self.fetch(wheel["url"], progress)
        except LoaderError:
            raise
        except Exception as e:
            raise LoaderError("network", f"could not download {name} ({e.__class__.__name__})") from e
        if hashlib.sha256(data).hexdigest() != sha:
            raise LoaderError("integrity", f"{name}: the download does not match its SHA-256, not installed")
        tmp = target + ".tmp"
        shutil.rmtree(tmp, ignore_errors=True)
        try:
            with zipfile.ZipFile(io.BytesIO(data)) as z:
                base = os.path.abspath(tmp) + os.sep
                for n in z.namelist():
                    if not os.path.abspath(os.path.join(tmp, n)).startswith(base):
                        raise LoaderError("integrity", f"{name}: unsafe path in package")
                z.extractall(tmp)
            shutil.rmtree(target, ignore_errors=True)
            os.replace(tmp, target)
        except (zipfile.BadZipFile, OSError) as e:
            raise LoaderError("broken", f"Could not unpack {name}: {e}") from e
        finally:
            shutil.rmtree(tmp, ignore_errors=True)

    def _prune(self, name):
        keep = {v for v in self.state.get(name, {}).values() if v}
        base = os.path.join(self.root, name)
        for d in os.listdir(base):
            if d not in keep:
                shutil.rmtree(os.path.join(base, d), ignore_errors=True)

    def update_all(self, progress=None):
        """Updates every engine package. Returns {name: message}; one failure does not stop the others."""
        with self.lock:
            result = {}
            for name in ("gallery-dl", "yt-dlp"):
                try:
                    result[name] = self._update(name, progress)
                except LoaderError as e:
                    result[name] = f"not updated: {e}"
            return result

    def _update(self, name, progress):
        if name in self.ask_first:
            return f"skipped, because you have not agreed to download it ({self._active(name) or 'not installed'})"
        meta = self.metadata(name)
        latest = meta["info"]["version"]
        current = self.versions()[name]["version"]
        if current and version_key(latest) <= version_key(current):
            return f"{current} is up to date"
        before = json.dumps(self.state)
        try:
            if name == "yt-dlp" and "yt-dlp-ejs" in self.packages:
                # yt-dlp only works with the exact yt-dlp-ejs version it names, so both move together.
                wanted = _ejs_wanted(meta["info"].get("requires_dist"))
                if wanted and wanted != self.versions()["yt-dlp-ejs"]["version"]:
                    self.install("yt-dlp-ejs", wanted, progress)
            self.install(name, progress=progress, meta=meta)
        except LoaderError as e:
            # Go back to the exact set of versions that worked before.
            self.state = json.loads(before)
            self._write_state()
            for p in self.packages:
                self._purge(p)
            self._apply_path()
            raise LoaderError(e.kind, f"{latest} was not installed, staying on {current or 'nothing'} ({e})") from e
        return f"updated {current or 'nothing'} -> {latest}"
