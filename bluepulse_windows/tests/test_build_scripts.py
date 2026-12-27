"""
Checks that the Windows builds include every module (run from bluepulse_windows: python -m unittest discover tests).
Copyright (C) 2026 Christopher Ferguson — GPL-3.0-or-later
"""
import fnmatch
import os
import re
import unittest

APP_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WORKFLOW = os.path.join(os.path.dirname(APP_DIR), ".github", "workflows", "windows.yml")
BATCH = os.path.join(APP_DIR, "build_windows.bat")


def read(path):
    with open(path, encoding="utf-8") as f:
        return f.read()


class BuildScriptsTest(unittest.TestCase):
    """The 1.5.0 EXEs left out bluepulse_trackers.py and couldn't start."""

    def assert_all_copied(self, patterns):
        modules = [f for f in os.listdir(APP_DIR) if f.startswith("bluepulse_") and f.endswith(".py")]
        self.assertIn("bluepulse_trackers.py", modules)
        missing = [m for m in modules if not any(fnmatch.fnmatch(m, p) for p in patterns)]
        self.assertEqual([], missing)

    def test_workflow_copies_every_module(self):
        self.assert_all_copied(re.findall(r"Copy-Item (\S+\.py)", read(WORKFLOW)))

    def test_batch_file_copies_every_module_for_both_flavors(self):
        text = read(BATCH)
        for flavor in ("installed", "portable"):
            with self.subTest(flavor=flavor):
                self.assert_all_copied(re.findall(r"copy /y (\S+\.py) build\\" + flavor, text))


if __name__ == "__main__":
    unittest.main()
