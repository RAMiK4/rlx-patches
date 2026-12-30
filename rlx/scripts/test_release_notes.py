"""Tests for release_notes.py. Run: python3 -m unittest discover -s rlx/scripts"""

import json
import os
import tempfile
import unittest
from unittest import mock

import release_notes

CHANGELOG = """# Changelog

## [2.4.0](https://example.com) (2026-11-26)

### ✨ New Features

* **YouTube - Navigation bar:** Add a setting ([abc1234](https://example.com))
* **Spoof video streams:** Add a client ([abc1234](https://example.com))
* **Reddit - Copy text:** Make titles selectable ([abc1234](https://example.com))
* List contributors for all time, 6 months, 3 months ([abc1234](https://example.com))
* Redesign of the About dialog ([abc1234](https://example.com))
* **Settings - Credits:** Blur the header ([abc1234](https://example.com))
* **YouTube Music:** Add `Glass menus` patch ([abc1234](https://example.com))
"""


PIKO_CHANGELOG = """## [3.13.0-dev.1](https://example.com) (2026-12-12)

### ✨ New Features

* **Twitter:** Add Native text selection menu patch for NewX ([#2505](https://example.com)) ([664b3b9](https://example.com))
* **Twitter:** Add staggered layout to NewX download picker ([664b3b9](https://example.com))
* **NewX:** automatically translate posts and quotes ([99bd046](https://example.com))

## [3.12.0](https://example.com) (2026-12-06)

### ✨ New Features

* **Instagram:** Add Change app icon patch ([abc1234](https://example.com))
* **Instagram:** Add recommended flags ([abc1234](https://example.com))
* **Instagram:** Add recommended flags ([abc1234](https://example.com))
* **Twitter:** Add `Fix 20 photos support` patch for old X ([abc1234](https://example.com))
* **Twitter:** Add support for X 12.44.0 and 12.45.1 ([abc1234](https://example.com))

### 🚀 Updated App Support

* **Instagram:** Add support for 456.0.0.53.78 ([abc1234](https://example.com))

## [3.12.0-dev.1](https://example.com) (2026-11-17)

### ✨ New Features

* **Instagram:** Add Change app icon patch ([abc1234](https://example.com))

## [3.11.1](https://example.com) (2026-11-10)

### ✨ New Features

* **Instagram:** An older feature ([abc1234](https://example.com))
"""


def in_root(files, function, *args):
    with tempfile.TemporaryDirectory() as root:
        for name, text in files.items():
            os.makedirs(os.path.dirname(os.path.join(root, name)), exist_ok=True)
            with open(os.path.join(root, name), "w", encoding="utf-8") as f:
                f.write(text)
        old, release_notes.ROOT = release_notes.ROOT, root
        try:
            return function(*args)
        finally:
            release_notes.ROOT = old


class FeaturesTest(unittest.TestCase):
    def test_features_without_reddit(self):
        found = in_root({"CHANGELOG.md": CHANGELOG}, release_notes.features, "2.4.0", None)
        self.assertEqual(found, [
            "**YouTube - Navigation bar:** Add a setting",
            "**Spoof video streams:** Add a client",
            "List contributors for all time, 6 months, 3 months",
            "Redesign of the About dialog",
            "**YouTube Music:** Add `Glass menus` patch",
        ])

    def test_piko_features_of_the_first_release(self):
        # Since the release before the last stable one (3.11.1): the features of 3.12.0 and later.
        found = in_root({release_notes.PIKO_CHANGELOG: PIKO_CHANGELOG}, release_notes.piko_features,
                        "3.13.0-dev.1", None)
        self.assertEqual(found, [
            "**X:** Add Native text selection menu patch",
            "**X:** Add staggered layout to download picker",
            "**X:** Automatically translate posts and quotes",
            "**Instagram:** Add Change app icon patch",
            "**Instagram:** Add recommended flags",
        ])

    def test_piko_features_since_the_last_release(self):
        found = in_root({release_notes.PIKO_CHANGELOG: PIKO_CHANGELOG}, release_notes.piko_features,
                        "3.13.0-dev.1", "3.12.0")
        self.assertEqual(found, [
            "**X:** Add Native text selection menu patch",
            "**X:** Add staggered layout to download picker",
            "**X:** Automatically translate posts and quotes",
        ])

    def test_piko_since(self):
        def since(version):
            return in_root({release_notes.PIKO_CHANGELOG: PIKO_CHANGELOG}, release_notes.piko_since, version)

        self.assertEqual(since("v3.12.0"), "3.12.0")
        self.assertIsNone(since(""))
        with self.assertRaises(SystemExit):
            since("3.12.5")


class CondenseTest(unittest.TestCase):
    def test_rlx_features(self):
        with tempfile.TemporaryDirectory() as root:
            os.makedirs(os.path.join(root, "rlx"))
            with open(os.path.join(root, "rlx", "features.md"), "w", encoding="utf-8") as f:
                f.write("# RLX features\n\n## 2.7.7\n\n### Features\n\n* **X:** Later\n\n"
                        "## 2.7.6\n\n### Features\n\n* **Instagram:** Add a theme setting\n"
                        "* **YouTube:** Add a button\n\n## 2.7.5\n\n### Features\n\n* **X:** Earlier\n")
            old, release_notes.ROOT = release_notes.ROOT, root
            try:
                self.assertEqual(release_notes.rlx_features("2.7.6", "2.7.5"),
                                 (["**YouTube:** Add a button"], ["**Instagram:** Add a theme setting"]))
                self.assertEqual(release_notes.rlx_features("2.7.6", "2.6.0")[1],
                                 ["**Instagram:** Add a theme setting", "**X:** Earlier"])
                # PIKO_SINCE: Instagram and X also of the earlier releases with a newer Piko, not YouTube.
                with mock.patch.object(release_notes, "piko_version", {"v2.7.6": "3.13.0-dev.2"}.get):
                    self.assertEqual(release_notes.rlx_features("2.7.7", "2.7.6", "3.12.0"),
                                     ([], ["**X:** Later", "**Instagram:** Add a theme setting"]))
                    self.assertEqual(release_notes.rlx_features("2.7.7", "2.7.6", "3.13.0-dev.2"),
                                     ([], ["**X:** Later"]))
            finally:
                release_notes.ROOT = old

    def test_one_line_per_patch(self):
        self.assertEqual(release_notes.condense([
            "**YouTube Music:** Add `Casting` patch",
            "**YouTube - Ghost mode:** Redraw the icons",
            "**Settings:** Search on every settings page",
            "**YouTube:** Add `Video bookmarks` patch",
            "**YouTube - Ghost mode:** Allow commenting while Ghost mode is active",
            "**YouTube - Ghost mode:** Ghost mode videos in the watch history",
            "**X:** Add client-side bookmark folders",
            "**Instagram:** Add Change app icon patch",
            "**YouTube - Ambient mode:** Add a setting",
            "**YouTube:** Add `Playlist cleanup` patch",
        ]), [
            "**YouTube:** Add `Video bookmarks` patch",
            "**YouTube:** Add `Playlist cleanup` patch",
            "**YouTube - Ambient mode:** Add a setting",
            "**YouTube - Ghost mode:** Redraw the icons; allow commenting while Ghost mode is active; "
            "Ghost mode videos in the watch history",
            "**YouTube Music:** Add `Casting` patch",
            "**Settings:** Search on every settings page",
            "**Instagram:** Add Change app icon patch",
            "**X:** Add client-side bookmark folders",
        ])

    def test_changes_that_start_alike(self):
        self.assertEqual(release_notes.condense([
            "**YouTube - Force animations:** Fade and zoom the floating menus also when the animations are default",
            "**YouTube - Force animations:** Fade and zoom the floating menus when the animations are always on",
        ]), [
            "**YouTube - Force animations:** Fade and zoom the floating menus when the animations are always on,"
            " also when the animations are default",
        ])


class AppFeaturesTest(unittest.TestCase):
    def test_one_app(self):
        entries = ["**Instagram:** Comment bar hidden", "**Instagram - Glass effect:** Settings for the blur",
                   "**X:** Automatically translate posts", "**X - Glass effect:** Settings for the height"]
        self.assertEqual(release_notes.app_features("Instagram", entries),
                         ["Comment bar hidden", "**Glass effect:** Settings for the blur"])
        self.assertEqual(release_notes.app_features("X", entries),
                         ["Automatically translate posts", "**Glass effect:** Settings for the height"])

    def test_unknown_app(self):
        with self.assertRaises(SystemExit):
            release_notes.app_notes("NewX")


class SupportedVersionsTest(unittest.TestCase):
    def test_every_app(self):
        def package(name, *versions, experimental=()):
            targets = [{"version": v, "isExperimental": False} for v in versions]
            targets += [{"version": v, "isExperimental": True} for v in experimental]
            return {"name": name, "targets": targets}

        patches = {"patches": [
            {"compatiblePackages": [package("YouTube", "21.30.216", "21.35.448", experimental=["21.40.100"])]},
            {"compatiblePackages": [package("YouTube Music", "9.35.54")]},
            {"compatiblePackages": [package("Instagram", "456.0.0.53.78")]},
            {"compatiblePackages": [package("NewX", "12.47.0-prod.01", "12.48.1-prod.01")]},
            {"compatiblePackages": None},
        ]}
        with tempfile.TemporaryDirectory() as root:
            with open(os.path.join(root, "patches-list.json"), "w", encoding="utf-8") as f:
                json.dump(patches, f)
            old, release_notes.ROOT = release_notes.ROOT, root
            try:
                found = release_notes.supported_versions()
            finally:
                release_notes.ROOT = old
        self.assertEqual(found, [
            "* **YouTube** 21.35.448 - 21.40.100",
            "* **YouTube Music** 9.35.54",
            "* **Instagram** 456.0.0.53.78",
            "* **X** 12.48.1-prod.01",
        ])



class SectionTest(unittest.TestCase):
    def test_collapsed(self):
        self.assertEqual(release_notes.section("📥 Install", "Text", True),
                         ["<details>", "<summary><b>📥 Install</b></summary>", "", "Text", "", "</details>", ""])
        self.assertEqual(release_notes.section("📥 Install", "Text", False), ["## 📥 Install", "", "Text", ""])


if __name__ == "__main__":
    unittest.main()
