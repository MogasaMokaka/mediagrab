import hashlib
import io
import json
import os
import sys
import tempfile
import unittest
import zipfile

from engine_loader import Loader, LoaderError


def smoke():
    import fakepkg
    if fakepkg.VERSION == "broken":
        raise RuntimeError("bad build")
    return fakepkg.VERSION


def wheel(body, extra=None):
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w") as z:
        z.writestr("fakepkg/__init__.py", body)
        for k, v in (extra or {}).items():
            z.writestr(k, v)
    return buf.getvalue()


class FakePyPI:
    def __init__(self):
        self.offline = False
        self.calls = 0

    def publish(self, version, data, sha=None):
        self.version, self.data = version, data
        self.sha = sha or hashlib.sha256(data).hexdigest()

    def __call__(self, url, progress=None):
        self.calls += 1
        if self.offline:
            raise OSError("no network")
        if url.startswith("https://pypi.org/"):
            return json.dumps({"info": {"version": self.version}, "urls": [{
                "packagetype": "bdist_wheel", "filename": f"fakepkg-{self.version}-py3-none-any.whl",
                "url": "https://files.pythonhosted.org/x.whl", "digests": {"sha256": self.sha}}]}).encode()
        if progress:
            progress(len(self.data), len(self.data))
        return self.data


class LoaderTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.path = list(sys.path)
        self.pypi = FakePyPI()
        self.pypi.publish("1.0", wheel("VERSION = '1.0'"))
        self.loader = self.new_loader()

    def tearDown(self):
        sys.path[:] = self.path
        sys.modules.pop("fakepkg", None)
        self.tmp.cleanup()

    def new_loader(self, bundled=False):
        return Loader(os.path.join(self.tmp.name, "engine"), {"fakepkg": ("fakepkg", bundled, smoke)}, self.pypi)

    def assert_kind(self, kind, fn, *a):
        with self.assertRaises(LoaderError) as c:
            fn(*a)
        self.assertEqual(kind, c.exception.kind)

    def test_first_use_downloads_once_and_reports_progress(self):
        seen = []
        self.assertEqual("1.0", self.loader.module("fakepkg", lambda d, t: seen.append((d, t))).VERSION)
        calls = self.pypi.calls
        self.loader.module("fakepkg")
        self.assertEqual(calls, self.pypi.calls)
        self.assertTrue(seen)

    def test_survives_restart_offline(self):
        self.loader.install("fakepkg")
        sys.modules.pop("fakepkg")
        self.pypi.offline = True
        again = self.new_loader()
        again.activate()
        self.assertEqual("1.0", again.module("fakepkg").VERSION)

    def test_upgrade_keeps_previous(self):
        self.loader.install("fakepkg")
        self.pypi.publish("2.0", wheel("VERSION = '2.0'"))
        self.assertIn("2.0", self.loader._update("fakepkg", None))
        self.assertEqual("2.0", self.loader.module("fakepkg").VERSION)
        self.assertEqual("1.0", self.loader.state["fakepkg"]["previous"])

    def test_failed_smoke_test_rolls_back(self):
        self.loader.install("fakepkg")
        self.pypi.publish("2.0", wheel("VERSION = 'broken'"))
        self.assert_kind("broken", self.loader.install, "fakepkg")
        self.assertEqual("1.0", self.loader.module("fakepkg").VERSION)
        self.assertEqual("1.0", self.new_loader().versions()["fakepkg"]["version"])

    def test_failed_import_rolls_back(self):
        self.loader.install("fakepkg")
        self.pypi.publish("2.0", wheel("import does_not_exist_anywhere"))
        self.assert_kind("broken", self.loader.install, "fakepkg")
        self.assertEqual("1.0", self.loader.module("fakepkg").VERSION)

    def test_rolls_back_to_bundled(self):
        bundled = os.path.join(self.tmp.name, "apk", "fakepkg")
        os.makedirs(bundled)
        with open(os.path.join(bundled, "__init__.py"), "w") as f:
            f.write("VERSION = 'bundled'")
        sys.path.append(os.path.dirname(bundled))
        loader = self.new_loader(bundled=True)
        self.pypi.publish("2.0", wheel("VERSION = 'broken'"))
        self.assert_kind("broken", loader.install, "fakepkg")
        self.assertEqual("bundled", loader.module("fakepkg").VERSION)

    def test_active_version_damaged_on_disk_uses_previous(self):
        self.loader.install("fakepkg")
        self.pypi.publish("2.0", wheel("VERSION = '2.0'"))
        self.loader.install("fakepkg")
        with open(os.path.join(self.loader._dir("fakepkg", "2.0"), "fakepkg", "__init__.py"), "w") as f:
            f.write("raise RuntimeError('damaged')")
        sys.modules.pop("fakepkg")
        again = self.new_loader()
        again.activate()
        self.assertEqual("1.0", again.module("fakepkg").VERSION)

    def test_bad_hash_is_not_installed(self):
        self.pypi.publish("1.0", wheel("VERSION = '1.0'"), sha="0" * 64)
        self.assert_kind("integrity", self.loader.module, "fakepkg")
        self.assertIsNone(self.loader.versions()["fakepkg"]["version"])

    def test_unsafe_zip_path_is_rejected(self):
        self.pypi.publish("1.0", wheel("VERSION = '1.0'", {"../../evil.py": "x"}))
        self.assert_kind("integrity", self.loader.install, "fakepkg")
        self.assertFalse(os.path.exists(os.path.join(self.tmp.name, "engine", "evil.py")))

    def test_offline_first_use(self):
        self.pypi.offline = True
        self.assert_kind("network", self.loader.module, "fakepkg")

    def test_offline_update_keeps_current(self):
        self.loader.install("fakepkg")
        self.pypi.offline = True
        self.assert_kind("network", self.loader._update, "fakepkg", None)
        self.assertEqual("1.0", self.loader.module("fakepkg").VERSION)

    def test_damaged_state_file_is_ignored(self):
        self.loader.install("fakepkg")
        with open(self.loader._state_file, "w") as f:
            f.write("{oops")
        self.assertEqual({}, self.new_loader().state)


if __name__ == "__main__":
    unittest.main()
