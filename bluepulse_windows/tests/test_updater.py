"""
Tests for bluepulse_updater (run from bluepulse_windows: python -m unittest discover tests).
Copyright (C) 2026 Christopher Ferguson — GPL-3.0-or-later
"""
from __future__ import annotations

import hashlib
import os
import sys
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import bluepulse_updater as upd  # noqa: E402


class BluePulseUpdaterTests(unittest.TestCase):
    def test_opt_in_modes_intervals_and_schedule_logic(self) -> None:
        self.assertEqual(upd.normalize_update_mode(None), upd.UPDATE_MODE_MANUAL)
        self.assertEqual(upd.normalize_update_mode("bogus"), upd.UPDATE_MODE_MANUAL)
        self.assertEqual(upd.normalize_update_mode("manual"), upd.UPDATE_MODE_MANUAL)
        self.assertEqual(upd.normalize_update_mode("auto_check"), upd.UPDATE_MODE_AUTO_CHECK)
        self.assertEqual(upd.normalize_update_mode("auto_install"), upd.UPDATE_MODE_AUTO_INSTALL)

        self.assertEqual(upd.normalize_update_interval("startup_only"), upd.UPDATE_INTERVAL_STARTUP_ONLY)
        self.assertEqual(upd.normalize_update_interval("6h"), upd.UPDATE_INTERVAL_6H)
        self.assertEqual(upd.normalize_update_interval("12h"), upd.UPDATE_INTERVAL_12H)
        self.assertEqual(upd.normalize_update_interval("24h"), upd.UPDATE_INTERVAL_24H)
        self.assertEqual(upd.normalize_update_interval("weekly"), upd.UPDATE_INTERVAL_WEEKLY)
        self.assertEqual(upd.normalize_update_interval("unknown"), upd.UPDATE_INTERVAL_24H)

        now = 1_800_000_000.0
        self.assertFalse(upd.should_run_scheduled_check(upd.UPDATE_MODE_MANUAL, True, upd.UPDATE_INTERVAL_6H, 0.0, now, True))
        self.assertTrue(upd.should_run_scheduled_check(upd.UPDATE_MODE_AUTO_CHECK, True, upd.UPDATE_INTERVAL_STARTUP_ONLY, now - 5, now, True))
        self.assertFalse(upd.should_run_scheduled_check(upd.UPDATE_MODE_AUTO_CHECK, True, upd.UPDATE_INTERVAL_STARTUP_ONLY, 0.0, now, False))
        self.assertFalse(upd.should_run_scheduled_check(upd.UPDATE_MODE_AUTO_INSTALL, False, upd.UPDATE_INTERVAL_6H, now - 3600, now, False))
        self.assertTrue(upd.should_run_scheduled_check(upd.UPDATE_MODE_AUTO_INSTALL, False, upd.UPDATE_INTERVAL_6H, now - 6 * 3600, now, False))
        self.assertFalse(upd.should_run_scheduled_check(upd.UPDATE_MODE_AUTO_CHECK, False, upd.UPDATE_INTERVAL_12H, now - 11 * 3600, now, False))
        self.assertTrue(upd.should_run_scheduled_check(upd.UPDATE_MODE_AUTO_CHECK, False, upd.UPDATE_INTERVAL_12H, now - 12 * 3600, now, False))
        self.assertFalse(upd.should_run_scheduled_check(upd.UPDATE_MODE_AUTO_CHECK, False, upd.UPDATE_INTERVAL_24H, now - 23 * 3600, now, False))
        self.assertTrue(upd.should_run_scheduled_check(upd.UPDATE_MODE_AUTO_CHECK, False, upd.UPDATE_INTERVAL_24H, now - 24 * 3600, now, False))
        self.assertFalse(upd.should_run_scheduled_check(upd.UPDATE_MODE_AUTO_CHECK, False, upd.UPDATE_INTERVAL_WEEKLY, now - 6 * 86400, now, False))
        self.assertTrue(upd.should_run_scheduled_check(upd.UPDATE_MODE_AUTO_CHECK, False, upd.UPDATE_INTERVAL_WEEKLY, now - 7 * 86400, now, False))

    def test_release_parsing_and_evaluation_for_installed_and_portable(self) -> None:
        port_sha = "a" * 64
        setup_sha = "b" * 64
        sums = upd.parse_sha256sums(f"{port_sha}  BluePulse-Portable-2.0.0.exe\n{setup_sha} *BluePulse-Setup-2.0.0.exe\n")
        self.assertEqual(sums["BluePulse-Portable-2.0.0.exe"], port_sha)
        self.assertEqual(sums["BluePulse-Setup-2.0.0.exe"], setup_sha)

        doc = {
            "tag_name": "v2.0.0",
            "name": "Blue Pulse 2.0.0",
            "html_url": "https://github.com/Kabifff/BluePulse/releases/tag/v2.0.0",
            "body": "Adds opt-in Windows updater.",
            "published_at": "2027-01-01T12:00:00Z",
            "assets": [
                {
                    "name": "BluePulse-2.0.0.apk",
                    "browser_download_url": "https://example.com/BluePulse-2.0.0.apk",
                    "size": 2_500_000,
                },
                {
                    "name": "BluePulse-Portable-2.0.0.exe",
                    "browser_download_url": "https://example.com/BluePulse-Portable-2.0.0.exe",
                    "size": 14_500_000,
                    "digest": f"sha256:{port_sha}",
                    "updated_at": "2027-01-01T12:00:00Z",
                },
                {
                    "name": "BluePulse-Setup-2.0.0.exe",
                    "browser_download_url": "https://example.com/BluePulse-Setup-2.0.0.exe",
                    "size": 11_100_000,
                    "digest": f"sha256:{setup_sha}",
                    "updated_at": "2027-01-01T12:00:00Z",
                },
            ],
        }
        portable_rel = upd.parse_release_document(doc, flavor="portable")
        setup_rel = upd.parse_release_document(doc, flavor="installed")
        self.assertEqual(portable_rel.asset_name, "BluePulse-Portable-2.0.0.exe")
        self.assertEqual(portable_rel.sha256, port_sha)
        self.assertEqual(setup_rel.asset_name, "BluePulse-Setup-2.0.0.exe")
        self.assertEqual(setup_rel.sha256, setup_sha)

        local_old = upd.LocalBuildInfo("1.9.0", "portable", True, Path("/tmp/BluePulse-Portable.exe"), "c" * 64)
        res = upd.evaluate_update_availability(local_old, portable_rel)
        self.assertTrue(res.update_available)
        self.assertFalse(res.skipped)

        res_skipped = upd.evaluate_update_availability(local_old, portable_rel, config={"skipped_update_id": port_sha})
        self.assertTrue(res_skipped.update_available)
        self.assertTrue(res_skipped.skipped)

        res_same_sha = upd.evaluate_update_availability(
            upd.LocalBuildInfo("1.9.0", "portable", True, Path("/tmp/BluePulse-Portable.exe"), port_sha),
            portable_rel,
        )
        self.assertFalse(res_same_sha.update_available)

        res_current = upd.evaluate_update_availability(
            upd.LocalBuildInfo("2.0.0", "installed", True, Path("/tmp/BluePulse.exe"), ""),
            setup_rel,
        )
        self.assertFalse(res_current.update_available)

    def test_download_verification_and_nsis_portable_scripts(self) -> None:
        payload = b"MZ_FAKE_BLUEPULSE_UPDATE" * 128
        payload_sha = hashlib.sha256(payload).hexdigest()

        class _Handler(BaseHTTPRequestHandler):
            def do_GET(self) -> None:  # noqa: N802
                self.send_response(200)
                self.send_header("Content-Length", str(len(payload)))
                self.end_headers()
                self.wfile.write(payload)

            def log_message(self, format: str, *args: object) -> None:  # noqa: A002
                pass

        server = HTTPServer(("127.0.0.1", 0), _Handler)
        port = server.server_address[1]
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            with tempfile.TemporaryDirectory() as tmp:
                upd_dir = Path(tmp) / "updates"
                ok_rel = upd.ReleaseUpdateInfo(
                    tag_name="v2.0.0",
                    release_name="Blue Pulse 2.0.0",
                    version_label="v2.0.0",
                    html_url="https://example.com",
                    notes="",
                    asset_name="BluePulse-Portable-2.0.0.exe",
                    download_url=f"http://127.0.0.1:{port}/BluePulse-Portable-2.0.0.exe",
                    size_bytes=len(payload),
                    sha256=payload_sha,
                    updated_at="2027-01-01T12:00:00Z",
                )
                downloaded = upd.download_update_asset(ok_rel, upd_dir)
                self.assertEqual(downloaded.read_bytes(), payload)

                bad_rel = upd.ReleaseUpdateInfo(
                    tag_name="v2.0.0",
                    release_name="Blue Pulse 2.0.0",
                    version_label="v2.0.0",
                    html_url="https://example.com",
                    notes="",
                    asset_name="BluePulse-Bad.exe",
                    download_url=f"http://127.0.0.1:{port}/BluePulse-Bad.exe",
                    size_bytes=len(payload),
                    sha256="0" * 64,
                    updated_at="2027-01-01T12:00:00Z",
                )
                with self.assertRaises(upd.UpdateError):
                    upd.download_update_asset(bad_rel, upd_dir)
                self.assertFalse((upd_dir / "BluePulse-Bad.exe.part").exists())

                p_cmd = upd.build_portable_swap_script(9001, downloaded, Path(tmp) / "BluePulse-Portable.exe")
                self.assertIn("set PID=9001", p_cmd)
                self.assertIn("move /y", p_cmd)

                n_cmd = upd.build_nsis_installer_script(9001, downloaded, Path(tmp) / "BluePulse.exe", silent=True)
                self.assertIn(" /S", n_cmd)
                self.assertIn("BluePulse.exe", n_cmd)

                non_frozen = upd.LocalBuildInfo("1.9.0", "source", False, None, "")
                self.assertEqual(upd.launch_windows_update_install(downloaded, non_frozen, upd_dir), "downloaded_only")
        finally:
            server.shutdown()
            server.server_close()


if __name__ == "__main__":
    unittest.main()
