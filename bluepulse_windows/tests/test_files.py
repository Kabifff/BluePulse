"""
Tests for bluepulse_files (run from bluepulse_windows: python -m unittest discover tests).
Copyright (C) 2026 Christopher Ferguson — GPL-3.0-or-later
"""
import json
import os
import sys
import tempfile
import unittest
from unittest import mock

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import bluepulse_files as files  # noqa: E402


class ConfigTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        self.path = os.path.join(self.dir.name, "config.json")

    def write(self, text):
        with open(self.path, "w", encoding="utf-8") as f:
            f.write(text)

    def test_missing_file_gives_defaults(self):
        self.assertEqual(files.DEFAULT_CONFIG, files.load_config(self.path))

    def test_round_trip(self):
        config = {**files.DEFAULT_CONFIG, "whitelist": ["AA"], "favorites": {"BB": {"nickname": "Café"}}, "extra": 1}
        files.save_config(self.path, config)
        self.assertEqual(config, files.load_config(self.path))
        self.assertEqual(["config.json"], os.listdir(self.dir.name))

    def test_damaged_file_is_kept_aside(self):
        self.write('{"favorites": {"BB": {"nick')
        self.assertEqual(files.DEFAULT_CONFIG, files.load_config(self.path))
        with open(self.path + ".bad", encoding="utf-8") as f:
            self.assertIn("favorites", f.read())

    def test_wrong_kinds_of_value_fall_back(self):
        self.write(json.dumps({"theme": 5, "whitelist": ["AA", 7], "favorites": {"BB": None, "CC": {}}, "alert_new": True}))
        config = files.load_config(self.path)
        self.assertEqual("Dark", config["theme"])
        self.assertEqual(["AA"], config["whitelist"])
        self.assertEqual({"CC": {}}, config["favorites"])
        self.assertTrue(config["alert_new"])

    def test_failed_save_leaves_the_old_file(self):
        files.save_config(self.path, {**files.DEFAULT_CONFIG, "whitelist": ["AA"]})
        with mock.patch("os.fsync", side_effect=OSError("disk full")), self.assertRaises(OSError):
            files.save_config(self.path, files.DEFAULT_CONFIG)
        self.assertEqual(["AA"], files.load_config(self.path)["whitelist"])

    def test_defaults_are_not_shared(self):
        files.load_config(self.path)["favorites"]["AA"] = {}
        self.assertEqual({}, files.load_config(self.path)["favorites"])


class CsvTest(unittest.TestCase):
    def test_formulas_are_defused(self):
        for text in ("=1+1", "+cmd", "-cmd", "@SUM(A1)", "\t=1"):
            self.assertEqual("'" + text, files.csv_text(text))

    def test_everything_else_is_untouched(self):
        for value in ("Heltec V4", "", "-70", "+4.5", -70, 1.5, True, None):
            self.assertEqual(value, files.csv_text(value))
