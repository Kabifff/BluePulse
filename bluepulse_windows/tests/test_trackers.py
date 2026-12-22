"""
Tests for bluepulse_trackers (run from bluepulse_windows: python -m unittest discover tests).
Copyright (C) 2026 Christopher Ferguson — GPL-3.0-or-later
"""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import bluepulse_trackers as bt  # noqa: E402

FEAA = "0000feaa-0000-1000-8000-00805f9b34fb"


class DetectTrackerTest(unittest.TestCase):
    def test_find_hub_frames(self):
        for frame in ("40", "41"):
            svc = {FEAA: bytes.fromhex(frame + "11" * 20 + "00")}
            self.assertEqual(bt.FIND_HUB, bt.detect_tracker("", {}, [FEAA], svc))

    def test_eddystone_is_not_a_tracker(self):
        svc = {FEAA: bytes.fromhex("10F803676F6F676C6507")}
        self.assertEqual("", bt.detect_tracker("", {}, [FEAA], svc))

    def test_apple_find_my(self):
        self.assertEqual(bt.APPLE, bt.detect_tracker("", {0x004C: bytes.fromhex("120210")}, []))
        self.assertEqual(bt.APPLE, bt.detect_tracker("Keys AirTag", {}, []))

    def test_key_finders(self):
        self.assertEqual(bt.KEY_FINDER, bt.detect_tracker("iTAG            ", {}, []))
        self.assertEqual(bt.KEY_FINDER, bt.detect_tracker("", {}, ["00001803-0000-1000-8000-00805f9b34fb"]))

    def test_other_dult_trackers(self):
        svc = {"0000fcb2-0000-1000-8000-00805f9b34fb": bytes.fromhex("0200AABB")}
        self.assertEqual(bt.UNKNOWN, bt.detect_tracker("", {}, [], svc))

    def test_known_makers_still_win(self):
        self.assertEqual(bt.TILE, bt.detect_tracker("", {}, ["0000feed-0000-1000-8000-00805f9b34fb"]))
        self.assertEqual(bt.SMART_TAG, bt.detect_tracker("", {}, ["0000fd5a-0000-1000-8000-00805f9b34fb"]))

    def test_ordinary_devices(self):
        self.assertEqual("", bt.detect_tracker("Bose QC", {0x009E: b"\x01"}, ["0000180f-0000-1000-8000-00805f9b34fb"]))
        self.assertEqual("", bt.detect_tracker(None, None, []))


class BatteryTest(unittest.TestCase):
    def test_levels_from_top_two_bits(self):
        for status, level in ((0x10, "Full"), (0x50, "Medium"), (0x90, "Low"), (0xD4, "Very low")):
            self.assertEqual(level, bt.find_my_battery({0x004C: bytes([0x12, 0x02, status, 0x03])}))

    def test_separated_broadcast(self):
        self.assertEqual("Low", bt.find_my_battery({0x004C: bytes([0x12, 0x19, 0x90]) + bytes(24)}))

    def test_no_battery(self):
        self.assertEqual("", bt.find_my_battery({}))
        self.assertEqual("", bt.find_my_battery({0x004C: bytes.fromhex("1005031C")}))  # not Find My
        self.assertEqual("", bt.find_my_battery({0x004C: bytes.fromhex("1219")}))  # cut short
        self.assertEqual("", bt.find_my_battery(None))

    def test_low_levels(self):
        self.assertTrue(bt.battery_is_low("Low"))
        self.assertTrue(bt.battery_is_low("Very low"))
        self.assertFalse(bt.battery_is_low("Full"))
        self.assertFalse(bt.battery_is_low(""))


if __name__ == "__main__":
    unittest.main()
